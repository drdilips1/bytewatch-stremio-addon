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
import com.hierynomus.smbj.connection.Connection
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
class Smb(private val secrets: SecretStore) : BrowsableSource {
    override val id = "smb"
    override val title = "Network folder"
    private val _status = MutableStateFlow(config()?.let { label(it) })
    override val status: StateFlow<String?> = _status

    data class Config(val host: String, val share: String, val user: String, val password: String, val domain: String)

    private fun label(c: Config) = (if (c.user.isNotBlank()) "${c.user} · " else "Guest · ") + "\\\\${c.host}\\${c.share}"

    private fun config(): Config? {
        val host = secrets.get(K_HOST) ?: return null
        return Config(host, secrets.get(K_SHARE).orEmpty(), secrets.get(K_USER).orEmpty(), secrets.get(K_PASS).orEmpty(), secrets.get(K_DOMAIN).orEmpty())
    }

    private val client by lazy { SMBClient(SmbConfig.builder().withTimeout(15, TimeUnit.SECONDS).withSoTimeout(30, TimeUnit.SECONDS).build()) }
    private var connection: Connection? = null
    private var session: Session? = null
    private var disk: DiskShare? = null

    /** Opens the share with this login, then keeps it. */
    suspend fun connect(host: String, share: String, user: String, password: String, domain: String) {
        val h = host.trim().removePrefix("smb://").removePrefix("\\\\").trimEnd('/', '\\')
        val s = share.trim().trim('/', '\\')
        if (h.isEmpty()) throw SourceException("Enter the computer or NAS name, or its address (e.g. 192.168.1.20)")
        if (s.isEmpty()) throw SourceException("Enter the shared folder's name (e.g. Movies)")
        val c = Config(h, s, user.trim(), password, domain.trim())
        withContext(Dispatchers.IO) { close(); open(c); list(c, "") }
        secrets.put(K_HOST, c.host); secrets.put(K_SHARE, c.share); secrets.put(K_USER, c.user); secrets.put(K_PASS, c.password); secrets.put(K_DOMAIN, c.domain)
        _status.value = label(c)
    }

    override fun signOut() {
        close()
        listOf(K_HOST, K_SHARE, K_USER, K_PASS, K_DOMAIN).forEach(secrets::remove)
        _status.value = null
    }

    @Synchronized private fun close() {
        runCatching { disk?.close() }; runCatching { session?.close() }; runCatching { connection?.close() }
        disk = null; session = null; connection = null
    }

    /** The open share, reconnecting if the connection dropped (e.g. after the phone slept). */
    @Synchronized private fun open(c: Config): DiskShare {
        disk?.takeIf { it.isConnected }?.let { return it }
        close()
        try {
            val conn = client.connect(c.host)
            val auth = if (c.user.isBlank()) AuthenticationContext.guest() else AuthenticationContext(c.user, c.password.toCharArray(), c.domain.ifBlank { null })
            val ses = conn.authenticate(auth)
            val share = ses.connectShare(c.share) as? DiskShare ?: throw SourceException("“${c.share}” isn't a shared folder")
            connection = conn; session = ses; disk = share
            return share
        } catch (e: SourceException) {
            throw e
        } catch (e: Exception) {
            close()
            val m = e.message.orEmpty()
            throw SourceException(when {
                "LOGON_FAILURE" in m || "ACCESS_DENIED" in m -> "Wrong user name or password for this folder"
                "BAD_NETWORK_NAME" in m -> "There's no shared folder called “${c.share}” on that computer"
                e is java.net.UnknownHostException -> "Couldn't find that computer on the network"
                else -> "Couldn't connect to the shared folder. Check the address, and that your phone is on the same network."
            })
        }
    }

    private fun list(c: Config, path: String): List<SourceNode> {
        val share = open(c)
        return share.list(path).asSequence()
            .filter { it.fileName != "." && it.fileName != ".." && !it.fileName.startsWith(".") }
            .map { f ->
                val dir = f.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L
                val p = if (path.isEmpty()) f.fileName else "$path\\${f.fileName}"
                SourceNode(p, f.fileName, dir, NodeStyle.File, if (dir) "dir" else "file", detail = if (dir) null else formatBytes(f.endOfFile))
            }
            .filter { it.folder || isVideoFile(it.name) }
            .sortedWith(compareBy<SourceNode>({ !it.folder }, { it.name.lowercase() }))
            .toList()
    }

    override suspend fun root(): List<SourceNode> = children(SourceNode("", "", true, NodeStyle.File))
    override suspend fun children(node: SourceNode): List<SourceNode> {
        val c = config() ?: throw SourceException("Connect a network folder first")
        return withContext(Dispatchers.IO) {
            try { list(c, node.id) } catch (e: SourceException) { throw e } catch (e: Exception) { close(); list(c, node.id) }
        }
    }

    override suspend fun playable(node: SourceNode): Playable {
        val c = config() ?: throw SourceException("Connect a network folder first")
        val uri = uriFor(c.host, c.share, node.id)
        return Playable(uri, node.name.substringBeforeLast('.'), "smb:${c.host}/${c.share}/${node.id}", title)
    }

    override fun headersFor(url: String): Map<String, String> = emptyMap()

    /** Opens a file on the configured share for the player. */
    internal fun openFile(path: String): com.hierynomus.smbj.share.File {
        val c = config() ?: throw IOException("Connect a network folder first")
        fun attempt() = open(c).openFile(path, EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null)
        return try { attempt() } catch (e: Exception) { close(); attempt() }
    }

    companion object {
        private const val K_HOST = "smb_host"
        private const val K_SHARE = "smb_share"
        private const val K_USER = "smb_user"
        private const val K_PASS = "smb_pass"
        private const val K_DOMAIN = "smb_domain"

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
        val f = try { smb.openFile(Smb.pathOf(dataSpec.uri)) } catch (e: Exception) { throw IOException(e.message ?: "Couldn't open the file", e) }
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
