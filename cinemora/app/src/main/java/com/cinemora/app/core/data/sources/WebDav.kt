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
class WebDav(private val http: OkHttpClient, private val secrets: SecretStore) : BrowsableSource {
    override val id = "webdav"
    override val title = "WebDAV"
    private val _status = MutableStateFlow(secrets.get(K_BASE)?.let { label(it) })
    override val status: StateFlow<String?> = _status

    private fun label(base: String) = (secrets.get(K_USER)?.takeIf { it.isNotEmpty() }?.let { "$it · " } ?: "") + base.substringAfter("://").trimEnd('/')

    data class Entry(val href: String, val name: String, val folder: Boolean, val bytes: Long)

    /** Checks the folder can be listed with this login, then keeps it. */
    suspend fun connect(address: String, user: String, password: String) {
        val base = normalise(address) ?: throw SourceException("Enter the folder address, e.g. https://cloud.example.com/remote.php/dav/files/me/")
        list(base, auth(user, password))
        secrets.put(K_BASE, base); secrets.put(K_USER, user.trim()); secrets.put(K_PASS, password)
        _status.value = label(base)
    }

    override fun signOut() { listOf(K_BASE, K_USER, K_PASS).forEach(secrets::remove); _status.value = null }

    private fun auth(user: String?, password: String?) = if (user.isNullOrBlank()) null else Credentials.basic(user.trim(), password.orEmpty(), Charsets.UTF_8)
    private fun savedAuth() = auth(secrets.get(K_USER), secrets.get(K_PASS))
    private fun base() = secrets.get(K_BASE) ?: throw SourceException("Connect a WebDAV folder first")

    override suspend fun root(): List<SourceNode> = list(base(), savedAuth()).map { it.toNode() }
    override suspend fun children(node: SourceNode): List<SourceNode> = list(node.id, savedAuth()).map { it.toNode() }

    private fun Entry.toNode() = SourceNode(href, name, folder, NodeStyle.File, if (folder) "dir" else "file", detail = if (folder) null else formatBytes(bytes))

    override suspend fun playable(node: SourceNode): Playable = Playable(node.id, node.name.substringBeforeLast('.'), "webdav:${node.id}", "WebDAV", headers = headersFor(node.id))

    override fun headersFor(url: String): Map<String, String> {
        val base = secrets.get(K_BASE) ?: return emptyMap()
        val a = savedAuth() ?: return emptyMap()
        return if (sameServer(url, base)) mapOf("Authorization" to a) else emptyMap()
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
