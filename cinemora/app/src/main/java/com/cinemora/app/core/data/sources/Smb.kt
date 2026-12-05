package com.cinemora.app.core.data.sources

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.cinemora.app.core.player.Playable
import com.cinemora.app.core.security.SecretStore
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/**
 * A shared folder on the home network (Windows share, NAS, Samba), over SMB 2/3. The login is stored
 * encrypted on the phone. Videos stream straight from the share; nothing is copied.
 */
class Smb(private val secrets: SecretStore) : BrowsableSource, MultiLocation {
    override val id = "smb"
    override val title = "Network folder"

    data class Config(val host: String, val share: String, val user: String, val password: String, val domain: String) {
        /** One saved share per computer and share name. */
        val key get() = "${host.lowercase()}/${share.lowercase()}"
    }

    private var locs: List<Config> = load()
    private val _locations = MutableStateFlow(locs.map(::label))
    override val locations: StateFlow<List<String>> = _locations
    private val _status = MutableStateFlow(statusOf(locs))
    override val status: StateFlow<String?> = _status

    private fun label(c: Config) = (if (c.user.isNotBlank()) "${c.user} · " else "Guest · ") + "\\\\${c.host}\\${c.share}"
    private fun statusOf(list: List<Config>) = when (list.size) { 0 -> null; 1 -> label(list[0]); else -> "${list.size} shared folders" }

    private fun load(): List<Config> {
        secrets.get(K_LIST)?.let { text ->
            return LocationCodec.decode(text).map { m -> Config(m["h"].orEmpty(), m["s"].orEmpty(), m["u"].orEmpty(), m["p"].orEmpty(), m["d"].orEmpty()) }
                .filter { it.host.isNotEmpty() && it.share.isNotEmpty() }
        }
        // Before 1.6: one share in five secrets. Moved into the list once.
        val host = secrets.get(K_HOST) ?: return emptyList()
        val list = listOf(Config(host, secrets.get(K_SHARE).orEmpty(), secrets.get(K_USER).orEmpty(), secrets.get(K_PASS).orEmpty(), secrets.get(K_DOMAIN).orEmpty()))
        persist(list) // only the stored list: this runs while the object is being built
        listOf(K_HOST, K_SHARE, K_USER, K_PASS, K_DOMAIN).forEach(secrets::remove)
        return list
    }

    private fun persist(list: List<Config>) {
        if (list.isEmpty()) secrets.remove(K_LIST) else secrets.put(K_LIST, LocationCodec.encode(list.map { mapOf("h" to it.host, "s" to it.share, "u" to it.user, "p" to it.password, "d" to it.domain) }))
    }

    private fun save(list: List<Config>) {
        locs = list
        persist(list)
        _locations.value = list.map(::label)
        _status.value = statusOf(list)
    }

    private val client by lazy { SMBClient(SmbConfig.builder().withTimeout(15, TimeUnit.SECONDS).withSoTimeout(30, TimeUnit.SECONDS).build()) }
    /** Open shares by [Config.key]. Connections to the same computer are shared by SMBClient. */
    private val open = HashMap<String, Pair<Session, DiskShare>>()

    private fun auth(user: String, password: String, domain: String) =
        if (user.isBlank()) AuthenticationContext.guest() else AuthenticationContext(user, password.toCharArray(), domain.ifBlank { null })

    private fun cleanHost(host: String) = host.trim().removePrefix("smb://").removePrefix("\\\\").trimEnd('/', '\\')

    /** Opens the share with this login, then adds it (replacing a saved login for the same share). */
    suspend fun connect(host: String, share: String, user: String, password: String, domain: String) {
        val h = cleanHost(host)
        val s = share.trim().trim('/', '\\')
        if (h.isEmpty()) throw SourceException("Enter the computer or NAS name, or its address (e.g. 192.168.1.20)")
        if (s.isEmpty()) throw SourceException("Enter the shared folder's name, or tap Find shared folders")
        val c = Config(h, s, user.trim(), password, domain.trim())
        withContext(Dispatchers.IO) { close(c.key); share(c); list(c, "") }
        save(locs.filter { it.key != c.key } + c)
    }

    /** The computer's ordinary shared folders (hidden and system shares like C$ and IPC$ left out), to pick from. */
    suspend fun listShares(host: String, user: String, password: String, domain: String): List<String> = withContext(Dispatchers.IO) {
        val h = cleanHost(host)
        if (h.isEmpty()) throw SourceException("Enter the computer or NAS name first")
        try {
            val ses = client.connect(h).authenticate(auth(user.trim(), password, domain.trim()))
            try {
                val transport = com.rapid7.client.dcerpc.transport.SMBTransportFactories.SRVSVC.getTransport(ses)
                com.rapid7.client.dcerpc.mssrvs.ServerService(transport).shares1
                    .filter { isBrowsableShare(it.type, it.netName) }.map { it.netName }.sortedBy { it.lowercase() }
            } finally { runCatching { ses.close() } }
        } catch (e: SourceException) {
            throw e
        } catch (e: Throwable) {
            // Also catches NoClassDefFoundError from the RPC library's java.rmi use on a malformed reply.
            throw SourceException(if (e is Exception) friendly(e, null) else "Couldn't list this computer's shared folders. You can still type the folder's name.")
        }
    }

    override fun signOut() {
        locs.forEach { close(it.key) }
        save(emptyList())
    }

    override fun removeLocation(index: Int) {
        val c = locs.getOrNull(index) ?: return
        close(c.key)
        save(locs.filterIndexed { i, _ -> i != index })
    }

    @Synchronized private fun close(key: String) {
        open.remove(key)?.let { (ses, disk) -> runCatching { disk.close() }; runCatching { ses.close() } }
    }

    private fun friendly(e: Exception, share: String?): String {
        val m = e.message.orEmpty()
        return when {
            "LOGON_FAILURE" in m || "ACCESS_DENIED" in m -> if (share == null) "Wrong user name or password for this computer" else "Wrong user name or password for this folder"
            "BAD_NETWORK_NAME" in m -> "There's no shared folder called “$share” on that computer"
            e is java.net.UnknownHostException -> "Couldn't find that computer on the network"
            share == null -> "Couldn't list this computer's shared folders. You can still type the folder's name."
            else -> "Couldn't connect to the shared folder. Check the address, and that your phone is on the same network."
        }
    }

    /** The open share, reconnecting if the connection dropped (e.g. after the phone slept). */
    @Synchronized private fun share(c: Config): DiskShare {
        open[c.key]?.second?.takeIf { it.isConnected }?.let { return it }
        close(c.key)
        try {
            val ses = client.connect(c.host).authenticate(auth(c.user, c.password, c.domain))
            val share = ses.connectShare(c.share) as? DiskShare ?: run { runCatching { ses.close() }; throw SourceException("“${c.share}” isn't a shared folder") }
            open[c.key] = ses to share
            return share
        } catch (e: SourceException) {
            throw e
        } catch (e: Exception) {
            close(c.key)
            throw SourceException(friendly(e, c.share))
        }
    }

    /** Node ids are "computer/share|path", so a folder knows which saved share it is on. */
    private fun list(c: Config, path: String): List<SourceNode> {
        val share = share(c)
        return share.list(path).asSequence()
            .filter { it.fileName != "." && it.fileName != ".." && !it.fileName.startsWith(".") }
            .map { f ->
                val dir = f.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L
                val p = if (path.isEmpty()) f.fileName else "$path\\${f.fileName}"
                SourceNode("${c.key}|$p", f.fileName, dir, NodeStyle.File, if (dir) "dir" else "file", detail = if (dir) null else formatBytes(f.endOfFile))
            }
            .filter { it.folder || isVideoFile(it.name) }
            .sortedWith(compareBy<SourceNode>({ !it.folder }, { it.name.lowercase() }))
            .toList()
    }

    private fun locate(nodeId: String): Pair<Config, String> {
        val key = nodeId.substringBefore('|')
        val c = locs.firstOrNull { it.key == key } ?: throw SourceException("This shared folder was removed")
        return c to nodeId.substringAfter('|', "")
    }

    override suspend fun root(): List<SourceNode> = when (locs.size) {
        0 -> throw SourceException("Connect a network folder first")
        1 -> children(SourceNode("${locs[0].key}|", "", true, NodeStyle.File))
        else -> locs.map { SourceNode("${it.key}|", it.share, folder = true, style = NodeStyle.Row, kind = "location", detail = label(it)) }
    }

    override suspend fun children(node: SourceNode): List<SourceNode> {
        val (c, path) = locate(node.id)
        return withContext(Dispatchers.IO) {
            try { list(c, path) } catch (e: SourceException) { throw e } catch (e: Exception) { close(c.key); list(c, path) }
        }
    }

    override suspend fun playable(node: SourceNode): Playable {
        val (c, path) = locate(node.id)
        val uri = uriFor(c.host, c.share, path)
        return Playable(uri, node.name.substringBeforeLast('.'), "smb:${c.host}/${c.share}/$path", title)
    }

    override fun headersFor(url: String): Map<String, String> = emptyMap()

    /** Opens a file for the player: the smb:// address says which saved share it is on. */
    internal fun openFile(uri: Uri): com.hierynomus.smbj.share.File {
        val host = uri.host.orEmpty()
        val shareName = uri.pathSegments.firstOrNull().orEmpty()
        val c = locs.firstOrNull { it.host.equals(host, true) && it.share.equals(shareName, true) }
            ?: throw IOException("This network folder isn't saved any more. Add it again in Watch.")
        val path = pathOf(uri)
        fun attempt() = share(c).openFile(path, EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null)
        return try { attempt() } catch (e: Exception) { close(c.key); attempt() }
    }

    companion object {
        private const val K_HOST = "smb_host"
        private const val K_SHARE = "smb_share"
        private const val K_USER = "smb_user"
        private const val K_PASS = "smb_pass"
        private const val K_DOMAIN = "smb_domain"
        private const val K_LIST = "smb_locations"

        /** Ordinary folder shares only: not printers, IPC or the hidden admin shares ending in $. */
        fun isBrowsableShare(type: Int, name: String?): Boolean =
            !name.isNullOrBlank() && !name.endsWith("$") && (type and 0x0FFFFFFF) == 0 && (type and 0x80000000.toInt()) == 0

        /** smb://host/share/folder/file.mkv, for the player and history. No login in it. */
        fun uriFor(host: String, share: String, path: String): String =
            "smb://$host/" + (listOf(share) + path.split('\\').filter { it.isNotEmpty() }).joinToString("/") { Uri.encode(it) }

        /** The share-relative path ("folder\\file.mkv") of an smb:// address. */
        fun pathOf(uri: Uri): String = uri.pathSegments.drop(1).joinToString("\\")
    }
}

/**
 * Plays smb:// addresses. Reads ahead in 1 MB blocks: the player asks for small pieces, and one network
 * round trip per piece would stall on Wi-Fi.
 */
@UnstableApi
class SmbDataSource(private val smb: Smb) : BaseDataSource(true) {
    private var file: com.hierynomus.smbj.share.File? = null
    private var uri: Uri? = null
    private var position = 0L
    private var remaining = 0L
    private var opened = false
    private val block = ByteArray(1 shl 20)
    private var blockStart = -1L
    private var blockLength = 0

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        uri = dataSpec.uri
        val f = try { smb.openFile(dataSpec.uri) } catch (e: Exception) { throw IOException(e.message ?: "Couldn't open the file", e) }
        file = f
        val size = f.fileInformation.standardInformation.endOfFile
        position = dataSpec.position
        remaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else size - position
        if (remaining < 0) throw IOException("Read past the end of the file")
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        if (position < blockStart || position >= blockStart + blockLength) {
            val f = file ?: throw IOException("File not open")
            val n = f.read(block, position, 0, block.size)
            if (n <= 0) return C.RESULT_END_OF_INPUT
            blockStart = position; blockLength = n
        }
        val inBlock = (blockStart + blockLength - position).toInt()
        val n = minOf(length.toLong(), remaining, inBlock.toLong()).toInt()
        System.arraycopy(block, (position - blockStart).toInt(), buffer, offset, n)
        position += n; remaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        runCatching { file?.close() }
        file = null
        blockStart = -1; blockLength = 0
        if (opened) { opened = false; transferEnded() }
    }

    class Factory(private val smb: Smb) : DataSource.Factory {
        override fun createDataSource(): DataSource = SmbDataSource(smb)
    }
}
