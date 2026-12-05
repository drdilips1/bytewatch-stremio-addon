package com.cinemora.app.core.data.sources

import com.cinemora.app.core.player.Playable
import com.cinemora.app.core.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.IOException
import java.net.URLDecoder
import javax.xml.parsers.SAXParserFactory

/**
 * A WebDAV folder (a NAS, Nextcloud, ownCloud or any WebDAV server). The login is stored encrypted and
 * sent as a header to that server only; videos play straight from it.
 */
class WebDav(private val http: OkHttpClient, private val secrets: SecretStore) : BrowsableSource, MultiLocation, FolderProbe {
    override val id = "webdav"
    override val title = "WebDAV"

    /** One saved folder. Several can be kept (a NAS and a cloud, say); all logins sit encrypted in one secret. */
    data class Location(val base: String, val user: String, val password: String)

    private var locs: List<Location> = load()
    private val _locations = MutableStateFlow(locs.map(::label))
    override val locations: StateFlow<List<String>> = _locations
    private val _status = MutableStateFlow(statusOf(locs))
    override val status: StateFlow<String?> = _status

    private fun label(l: Location) = (l.user.takeIf { it.isNotEmpty() }?.let { "$it · " } ?: "") + l.base.substringAfter("://").trimEnd('/')
    private fun statusOf(list: List<Location>) = when (list.size) { 0 -> null; 1 -> label(list[0]); else -> "${list.size} folders" }

    private fun load(): List<Location> {
        secrets.get(K_LIST)?.let { return LocationCodec.decode(it).map { m -> Location(m["b"].orEmpty(), m["u"].orEmpty(), m["p"].orEmpty()) }.filter { it.base.isNotEmpty() } }
        // Before 1.6: a single folder in three secrets. Moved into the list once.
        val base = secrets.get(K_BASE) ?: return emptyList()
        val list = listOf(Location(base, secrets.get(K_USER).orEmpty(), secrets.get(K_PASS).orEmpty()))
        persist(list) // only the stored list: this runs while the object is being built
        listOf(K_BASE, K_USER, K_PASS).forEach(secrets::remove)
        return list
    }

    private fun persist(list: List<Location>) {
        if (list.isEmpty()) secrets.remove(K_LIST) else secrets.put(K_LIST, LocationCodec.encode(list.map { mapOf("b" to it.base, "u" to it.user, "p" to it.password) }))
    }

    private fun save(list: List<Location>) {
        locs = list
        persist(list)
        _locations.value = list.map(::label)
        _status.value = statusOf(list)
    }

    data class Entry(val href: String, val name: String, val folder: Boolean, val bytes: Long)

    /** Checks the folder can be listed with this login, then adds it (replacing a saved login for the same address). */
    suspend fun connect(address: String, user: String, password: String) {
        val base = normalise(address) ?: throw SourceException("Enter the folder address, e.g. https://cloud.example.com/remote.php/dav/files/me/")
        list(base, auth(user, password))
        save(locs.filter { it.base != base } + Location(base, user.trim(), password))
    }

    override fun signOut() = save(emptyList())
    override fun removeLocation(index: Int) { if (index in locs.indices) save(locs.filterIndexed { i, _ -> i != index }) }

    private fun auth(user: String?, password: String?) = if (user.isNullOrBlank()) null else Credentials.basic(user.trim(), password.orEmpty(), Charsets.UTF_8)

    /** The saved folder an address belongs to: the longest matching folder address, else one on the same server. */
    private fun locationFor(url: String): Location? =
        locs.filter { url.startsWith(it.base) }.maxByOrNull { it.base.length } ?: locs.firstOrNull { sameServer(url, it.base) }

    override suspend fun root(): List<SourceNode> = when (locs.size) {
        0 -> throw SourceException("Connect a WebDAV folder first")
        1 -> list(locs[0].base, auth(locs[0].user, locs[0].password)).map { it.toNode() }
        else -> locs.map { SourceNode(it.base, label(it), folder = true, style = NodeStyle.Row, kind = "location", detail = "WebDAV folder") }
    }
    override suspend fun children(node: SourceNode): List<SourceNode> {
        val l = locationFor(node.id) ?: throw SourceException("This folder was removed")
        return list(node.id, auth(l.user, l.password)).map { it.toNode() }
    }

    /** Folders already checked: address → has videos. Kept while the app runs. */
    private val probed = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /**
     * Whether a folder holds a video, looking one level in and, for folders of folders (a series with season folders),
     * one more level in up to [PROBE_SUBFOLDERS] sub-folders. Audiobook and ebook folders come out false.
     */
    override suspend fun hasVideos(folder: SourceNode): Boolean {
        if (!folder.folder || folder.kind == "location") return true
        probed[folder.id]?.let { return it }
        val l = locationFor(folder.id) ?: return true
        val auth = auth(l.user, l.password)
        val answer = try {
            val inside = list(folder.id, auth)
            when {
                inside.any { !it.folder } -> true
                inside.isEmpty() -> false
                else -> inside.take(PROBE_SUBFOLDERS).any { sub -> list(sub.href, auth).any { !it.folder || probed[it.href] == true } }
                    || inside.size > PROBE_SUBFOLDERS // too many to check: keep it rather than guess
            }
        } catch (e: SourceException) {
            true
        }
        probed[folder.id] = answer
        return answer
    }

    private fun Entry.toNode() = SourceNode(href, name, folder, NodeStyle.File, if (folder) "dir" else "file", detail = if (folder) null else formatBytes(bytes))

    override suspend fun playable(node: SourceNode): Playable = Playable(node.id, node.name.substringBeforeLast('.'), "webdav:${node.id}", "WebDAV", headers = headersFor(node.id))

    override fun headersFor(url: String): Map<String, String> {
        val l = locationFor(url) ?: return emptyMap()
        val a = auth(l.user, l.password) ?: return emptyMap()
        return mapOf("Authorization" to a)
    }

    private fun sameServer(url: String, base: String): Boolean {
        val u = url.toHttpUrlOrNull() ?: return false
        val b = base.toHttpUrlOrNull() ?: return false
        return u.scheme == b.scheme && u.host == b.host && u.port == b.port
    }

    /** One level of the folder: sub-folders first, then videos (other files are left out). */
    private suspend fun list(url: String, authorization: String?): List<Entry> = withContext(Dispatchers.IO) {
        val body = """<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:displayname/></d:prop></d:propfind>"""
        val req = Request.Builder().url(url).method("PROPFIND", body.toRequestBody("application/xml".toMediaType()))
            .header("Depth", "1").apply { if (authorization != null) header("Authorization", authorization) }.build()
        val (code, text) = try {
            http.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
        } catch (e: IOException) {
            throw SourceException("Couldn't reach the WebDAV server. Check the address and your connection.")
        }
        when (code) {
            401 -> throw SourceException("Wrong user name or password")
            403 -> throw SourceException("This login isn't allowed to open that folder")
            404 -> throw SourceException("That folder doesn't exist on the server")
        }
        if (code !in 200..299) throw SourceException("The WebDAV server answered $code")
        val self = url.toHttpUrlOrNull()!!
        parse(text).mapNotNull { e ->
            val abs = self.resolve(e.href)?.toString() ?: return@mapNotNull null
            if (abs.trimEnd('/') == url.trimEnd('/')) return@mapNotNull null // the folder itself
            e.copy(href = if (e.folder && !abs.endsWith("/")) "$abs/" else abs)
        }.filter { it.folder || isVideoFile(it.name) }
            .sortedWith(compareBy<Entry>({ !it.folder }, { it.name.lowercase() }))
    }

    companion object {
        private const val K_BASE = "dav_base"
        private const val K_USER = "dav_user"
        private const val K_PASS = "dav_pass"
        private const val K_LIST = "dav_locations"
        const val PROBE_SUBFOLDERS = 3

        fun normalise(address: String): String? {
            var a = address.trim()
            if (a.isEmpty()) return null
            if (!a.startsWith("http://", true) && !a.startsWith("https://", true)) a = "https://$a"
            val u = a.toHttpUrlOrNull() ?: return null
            return u.toString().let { if (it.endsWith("/")) it else "$it/" }
        }

        /** Reads a PROPFIND multistatus answer. Namespace prefixes vary by server, so only local names count. */
        fun parse(xml: String): List<Entry> {
            val out = ArrayList<Entry>()
            val handler = object : DefaultHandler() {
                var href: String? = null; var name: String? = null; var folder = false; var bytes = 0L
                val text = StringBuilder()
                override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                    val n = local(localName, qName)
                    text.setLength(0)
                    when (n) {
                        "response" -> { href = null; name = null; folder = false; bytes = 0 }
                        "collection" -> folder = true
                    }
                }
                override fun characters(ch: CharArray, start: Int, length: Int) { text.append(ch, start, length) }
                override fun endElement(uri: String?, localName: String?, qName: String?) {
                    when (local(localName, qName)) {
                        "href" -> href = text.toString().trim()
                        "displayname" -> name = text.toString().trim().ifEmpty { null }
                        "getcontentlength" -> bytes = text.toString().trim().toLongOrNull() ?: 0
                        "response" -> href?.let { h ->
                            val fallback = URLDecoder.decode(h.trimEnd('/').substringAfterLast('/'), "UTF-8")
                            out += Entry(h, name ?: fallback, folder, bytes)
                        }
                    }
                }
            }
            val f = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
            runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            try {
                f.newSAXParser().parse(xml.byteInputStream(), handler)
            } catch (e: Exception) {
                throw SourceException("The WebDAV server's answer wasn't readable")
            }
            return out
        }

        private fun local(localName: String?, qName: String?) =
            (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty().substringAfter(':')).lowercase()
    }
}
