package com.cinemora.app.core.design.components

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** What happened with the last background trailer, shown in Settings → Diagnostics. */
object TrailerLog {
    var last by mutableStateOf<String?>(null)
}

/** Android's reserved host for app-served pages: gives the player a real https origin and referrer, which YouTube requires. */
private const val HOST = "https://appassets.androidplatform.net"

/** YouTube video ids are short and URL-safe; anything else is refused before it reaches the page. */
private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{6,20}")

/**
 * A muted trailer behind the artwork, through YouTube's official embedded player.
 * It stays invisible until YouTube reports that it is actually playing ([onPlaying]), so a
 * failure leaves the still artwork in place. Battery: it plays once, not on a loop; [onEnded]
 * lets the page remove it (freeing the video decoder); it pauses whenever the app leaves the
 * foreground and is torn down when the page closes or scrolls it away.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrailerBackdrop(youtubeId: String, muted: Boolean, onPlaying: (Boolean) -> Unit, modifier: Modifier = Modifier, alpha: Float = 1f, onEnded: () -> Unit = {}) {
    if (!YOUTUBE_ID.matches(youtubeId)) return
    val playing by rememberUpdatedState(onPlaying)
    val ended by rememberUpdatedState(onEnded)
    var view by remember { mutableStateOf<WebView?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, view) {
        val w = view
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> { w?.evaluateJavascript("player&&player.pauseVideo&&player.pauseVideo()", null); w?.onPause(); w?.pauseTimers() }
                Lifecycle.Event.ON_RESUME -> { w?.resumeTimers(); w?.onResume(); w?.evaluateJavascript("player&&player.playVideo&&player.playVideo()", null) }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(muted, view) { view?.evaluateJavascript("setMuted($muted)", null) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                // The video is decoration: it must not take taps or focus from the page.
                isClickable = false
                isFocusable = false
                setOnTouchListener { _, _ -> true }
                settings.javaScriptEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.domStorageEnabled = true
                webChromeClient = WebChromeClient()
                val html = page(youtubeId)
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                        if (request.url.toString().startsWith("$HOST/trailer")) {
                            WebResourceResponse("text/html", "utf-8", html.byteInputStream())
                        } else null
                }
                val main = Handler(Looper.getMainLooper())
                addJavascriptInterface(object {
                    @JavascriptInterface fun state(s: Int) {
                        main.post {
                            if (s == 1) TrailerLog.last = "Playing ($youtubeId)"
                            if (s == 0) { TrailerLog.last = "Played once ($youtubeId)"; playing(false); ended(); return@post }
                            playing(s == 1 || s == 3)
                        }
                    }
                    @JavascriptInterface fun failed(code: String) {
                        main.post {
                            TrailerLog.last = when (code) {
                                "101", "150" -> "The trailer's owner doesn't allow it inside apps (YouTube $code)"
                                "153" -> "YouTube refused the player setup (153)"
                                "load" -> "Couldn't reach YouTube"
                                else -> "YouTube error $code"
                            }
                            playing(false)
                        }
                    }
                }, "Bridge")
                TrailerLog.last = "Loading ($youtubeId)"
                loadUrl("$HOST/trailer.html")
                view = this
            }
        },
        update = { it.alpha = alpha },
        onRelease = { w ->
            playing(false)
            w.stopLoading()
            w.loadUrl("about:blank")
            w.removeJavascriptInterface("Bridge")
            w.destroy()
        },
    )
}

private fun page(id: String) = """
<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>
html,body{margin:0;height:100%;overflow:hidden;background:#000}
#p{position:absolute;top:50%;left:50%;width:max(100vw,177.78vh);height:max(100vh,56.25vw);transform:translate(-50%,-50%) scale(1.2);pointer-events:none}
</style></head><body><div id="p"></div>
<script>
var player;var started=false;
function onYouTubeIframeAPIReady(){
 player=new YT.Player('p',{videoId:'$id',
  playerVars:{autoplay:1,mute:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,playsinline:1,rel:0,origin:'$HOST',widget_referrer:'$HOST'},
  events:{
   onReady:function(e){e.target.mute();e.target.playVideo();},
   onStateChange:function(e){if(e.data==1)started=true;Bridge.state(started?e.data:-1);},
   onError:function(e){Bridge.failed(String(e.data));}
  }});
}
function setMuted(m){if(!player||!player.mute)return;if(m){player.mute();}else{player.unMute();player.setVolume(100);}}
</script>
<script src="https://www.youtube.com/iframe_api" onerror="Bridge.failed('load')"></script>
</body></html>
"""
