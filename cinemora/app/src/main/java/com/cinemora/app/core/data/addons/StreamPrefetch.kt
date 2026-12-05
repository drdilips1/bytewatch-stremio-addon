package com.cinemora.app.core.data.addons

import com.cinemora.app.core.data.debrid.DebridRegistry
import com.cinemora.app.core.data.settings.SettingsRepository
import com.cinemora.app.core.model.TitleType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Asks the stream add-ons for a title once, when its page opens, so a tap on Play usually finds the
 * answer already there. Results are shared by the title page, one-tap Play and the source list, and kept
 * for a few minutes (a handful of titles at most). Each add-on is asked once per title: one small request.
 * Cached-torrent checks (TorBox, Premiumize) run as each add-on answers, not after the slowest one.
 */
class StreamPrefetch(
    private val addons: AddonRepository,
    private val debrid: DebridRegistry,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Result(
        val groups: List<AddonStreams> = emptyList(),
        /** Hashes the debrid service reports cached, or null when it can't tell. */
        val cached: Set<String>? = null,
        /** Every add-on has answered (or failed). */
        val done: Boolean = false,
        val hasStreamAddons: Boolean = true,
        val debridName: String? = null,
    ) {
        val debridConnected get() = debridName != null
    }

    private class Entry(val flow: MutableStateFlow<Result>, val job: Job, val at: Long)

    private val entries = LinkedHashMap<String, Entry>()

    /** Starts (or reuses) the request for this video. [refresh] asks again even if a recent answer exists. */
    fun get(type: TitleType, videoId: String, refresh: Boolean = false): StateFlow<Result> = synchronized(entries) {
        val key = "${type.key}:$videoId"
        val old = entries[key]
        val stale = old == null || clock() - old.at > TTL_MS || (old.flow.value.done && old.flow.value.groups.all { it.error != null })
        if (old != null && !refresh && !stale) return old.flow
        old?.job?.cancel()
        val flow = MutableStateFlow(Result())
        val job = scope.launch { load(type, videoId, flow) }
        entries.remove(key)
        entries[key] = Entry(flow, job, clock())
        while (entries.size > MAX) entries.remove(entries.keys.first())?.job?.cancel()
        flow
    }

    private suspend fun load(type: TitleType, videoId: String, flow: MutableStateFlow<Result>) {
        val svc = debrid.active(settings.settings.first().preferredDebrid)
        flow.value = Result(debridName = svc?.name)
        val any = addons.addons.first().any { it.entry.enabled && "stream" in it.manifest.resourceNames }
        if (!any) { flow.value = flow.value.copy(hasStreamAddons = false, done = true); return }
        val checked = HashSet<String>()
        val lock = Mutex()
        val checks = mutableListOf<Job>()
        addons.streams(type, videoId).collect { g ->
            flow.value = flow.value.copy(groups = g)
            if (svc == null) return@collect
            val fresh = g.flatMap { it.streams }.filter { it.url == null }.mapNotNull { it.infoHash?.lowercase() }.filter { it !in checked }
            if (fresh.isEmpty()) return@collect
            checked += fresh
            checks += scope.launch {
                val found = runCatching { svc.cachedHashes(fresh) }.getOrNull() ?: return@launch
                lock.withLock { flow.value = flow.value.copy(cached = (flow.value.cached.orEmpty() + found)) }
            }
        }
        checks.forEach { it.join() }
        flow.value = flow.value.copy(done = true)
        syncQuietly(type, videoId, flow, svc)
    }

    /** When each add-on's library sync last ran, by add-on name. */
    private val lastSync = HashMap<String, Long>()

    /**
     * Some add-ons (Comet) list "Sync debrid account library" as a stream. It runs here, out of sight, at most
     * every half hour per add-on; the list is then fetched again and swapped in only once the new answer is
     * complete, so nothing on screen jumps or empties.
     */
    private suspend fun syncQuietly(type: TitleType, videoId: String, flow: MutableStateFlow<Result>, svc: com.cinemora.app.core.data.debrid.DebridService?) {
        val due = flow.value.groups.flatMap { it.streams }.filter { it.isAction }.distinctBy { it.addonName }.filter { a ->
            synchronized(lastSync) {
                val last = lastSync[a.addonName]
                if (last != null && clock() - last < SYNC_EVERY_MS) false else { lastSync[a.addonName] = clock(); true }
            }
        }
        if (due.isEmpty()) return
        due.forEach { a -> runCatching { addons.triggerAction(a.url!!) } }
        kotlinx.coroutines.delay(SYNC_SETTLE_MS) // the add-on needs a moment before its list reflects the sync
        var latest: List<AddonStreams>? = null
        runCatching { addons.streams(type, videoId).collect { latest = it } }
        val groups = latest?.takeIf { g -> g.any { it.streams.isNotEmpty() } } ?: return
        val known = flow.value.cached
        val fresh = groups.flatMap { it.streams }.filter { it.url == null }.mapNotNull { it.infoHash?.lowercase() }.filter { known == null || it !in known }
        val more = if (svc != null && fresh.isNotEmpty()) runCatching { svc.cachedHashes(fresh) }.getOrNull() else null
        flow.value = flow.value.copy(groups = groups, cached = if (more != null) known.orEmpty() + more else known)
    }

    companion object {
        private const val TTL_MS = 10 * 60_000L
        private const val MAX = 6
        private const val SYNC_EVERY_MS = 30 * 60_000L
        private const val SYNC_SETTLE_MS = 4_000L
    }
}
