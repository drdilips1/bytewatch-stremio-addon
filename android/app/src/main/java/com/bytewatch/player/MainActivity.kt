package com.bytewatch.player

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Hosts the bundled web UI (assets/app) in a WebView. The page talks to the native side through
 * `window.BWNative`: playback goes to [PlayerActivity] (ExoPlayer), and the result comes back via
 * `window.bwNativeResult(...)`.
 */
class MainActivity : ComponentActivity() {

    private lateinit var web: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val assetLoader by lazy {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
    }

    private val pickFile = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        fileCallback?.onReceiveValue(uri?.let { arrayOf(it) })
        fileCallback = null
    }

    private val playerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val json = res.data?.getStringExtra(PlayerActivity.EXTRA_RESULT) ?: return@registerForActivityResult
            web.evaluateJavascript("window.bwNativeResult && window.bwNativeResult($json)", null)
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.setBackgroundColor(0xFF0F0F23.toInt())
        setContentView(web)
        // Android 15 draws apps edge-to-edge: keep the page clear of the status bar, camera cutout,
        // navigation bar and keyboard.
        WindowCompat.getInsetsController(window, web).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(web) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            setSupportMultipleWindows(false) // window.open() navigates, and is sent to the browser below
        }
        web.addJavascriptInterface(Bridge(), "BWNative")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assetLoader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.url.host == APP_HOST) return false
                openUri(request.url) // trailers, YouTube and other links open outside the app
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                pickFile.launch("*/*")
                return true
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })

        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("https://$APP_HOST/assets/app/index.html")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    private fun openUri(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show()
        }
    }

    /** Methods callable from JavaScript as window.BWNative.*  (they run on a background thread). */
    inner class Bridge {
        @JavascriptInterface
        fun serverUrl(): String = BuildConfig.BYTEWATCH_URL

        @JavascriptInterface
        fun play(requestJson: String) = runOnUiThread {
            playerLauncher.launch(
                Intent(this@MainActivity, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_REQUEST, requestJson)
            )
        }

        @JavascriptInterface
        fun openExternal(url: String, title: String) = runOnUiThread {
            PlayerActivity.openInExternalPlayer(this@MainActivity, url, title)
        }

        @JavascriptInterface
        fun copy(text: String) = runOnUiThread {
            val cm = getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("link", text))
            Toast.makeText(this@MainActivity, "Link copied", Toast.LENGTH_SHORT).show()
        }

        /** Fetches text without the browser's CORS rules (for IPTV playlists). Answers via window.bwNativeCb. */
        @JavascriptInterface
        fun fetchText(url: String, callbackId: Int) {
            thread {
                val (ok, body) = try {
                    val scheme = Uri.parse(url).scheme?.lowercase()
                    require(scheme == "http" || scheme == "https") { "Only http(s) links are supported" }
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 15000
                    conn.readTimeout = 30000
                    conn.instanceFollowRedirects = true
                    conn.setRequestProperty("User-Agent", PlayerActivity.USER_AGENT)
                    try {
                        if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
                        true to conn.inputStream.bufferedReader().use { it.readText() }
                    } finally {
                        conn.disconnect()
                    }
                } catch (e: Exception) {
                    false to (e.message ?: e.javaClass.simpleName)
                }
                val js = "window.bwNativeCb($callbackId, $ok, ${JSONObject.quote(body)})"
                runOnUiThread { web.evaluateJavascript(js, null) }
            }
        }
    }

    companion object {
        const val APP_HOST = "appassets.androidplatform.net"
    }
}
