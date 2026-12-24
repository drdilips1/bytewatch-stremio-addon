package app.inkwell.books;

import android.app.Activity;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import com.getcapacitor.JSObject;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Getting one OceanofPDF book with no window: a hidden browser opens the book page and presses the
 * format you picked; the site's code page is passed to the app as text (shown under the result row),
 * and the code you type there goes back into the page. You read and type the code; the app doesn't.
 * The file is then fetched (browser name and page address, no cookies) and opened.
 * Steps go to the app as "step" events: pressing, code, getting, done, failed.
 */
final class OceanBook {
    private static OceanBook current;
    private static final long MAX_BYTES = 200L * 1024 * 1024;

    private final Activity act;
    private final String url, format, key, mode, title;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView web;
    private boolean pressed, submitted, fetching, done;
    private boolean moved; // a new page started after the press
    private int presses;
    private long pressedAt, submittedAt;
    private String lastCode = "";

    private OceanBook(Activity act, String url, String format, String key, String mode, String title) {
        this.act = act;
        this.url = url;
        this.format = format;
        this.key = key;
        this.mode = mode;
        this.title = title;
    }

    static void start(Activity act, String url, String format, String key, String mode, String title) {
        if (current != null) current.finish(null, null); // the other row: stopped quietly
        current = new OceanBook(act, url, format, key, mode, title);
        current.begin();
    }

    static boolean submit(String code) {
        OceanBook b = current;
        if (b == null || b.web == null) return false;
        b.sendCode(code);
        return true;
    }

    static void cancel() {
        if (current != null) current.finish(null, null);
    }

    private void step(String stage, JSObject extra) {
        JSObject o = extra == null ? new JSObject() : extra;
        o.put("key", key);
        o.put("stage", stage);
        // What the hidden page is on (for the row and, if it fails, the problem report).
        try {
            if (web != null) {
                o.put("page", String.valueOf(web.getTitle()));
                o.put("at", String.valueOf(web.getUrl()));
            }
        } catch (Exception ignored) {}
        OceanPDFPlugin.step(o);
    }

    private void begin() {
        try {
            web = new WebView(act);
            OceanParse.configure(web);
            // Full size (the site lays out as on a phone), behind the app and invisible.
            web.setAlpha(0.01f);
            web.setFocusable(false);
            // Invisible, but at full speed (Android slows pages it thinks no one sees).
            if (android.os.Build.VERSION.SDK_INT >= 26) web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
            ((ViewGroup) act.getWindow().getDecorView()).addView(web, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            web.setWebViewClient(new WebViewClient() {
                @Override
                public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                    String sc = r.getUrl().getScheme();
                    return !("https".equalsIgnoreCase(sc) || "http".equalsIgnoreCase(sc));
                }

                @Override
                public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                    return OceanParse.blockAds(r);
                }

                @Override
                public void onPageStarted(WebView v, String u, android.graphics.Bitmap icon) {
                    if (pressed) moved = true;
                }
            });
            web.setDownloadListener((link, ua, disposition, mime, length) -> fetch(link, ua, disposition, mime));
            step("pressing", null);
            web.loadUrl(url);
            main.postDelayed(this::tick, 700);
            main.postDelayed(() -> finish("failed", "timeout"), 420000); // book page, the site's timer, your typing, the download
        } catch (Exception e) {
            finish("failed", String.valueOf(e.getMessage()));
        }
    }

    /** Every second: press the format (once), then read the code page and pass it on. */
    private static String bare(String u) {
        if (u == null) return "";
        int h = u.indexOf('#');
        return (h < 0 ? u : u.substring(0, h)).replaceAll("/+$", "");
    }

    /** Still on the book page (the press didn't go anywhere, or the site sent it back). */
    private boolean onBookPage() {
        return web != null && bare(web.getUrl()).equals(bare(url));
    }

    private long leftBookAt;

    private void tick() {
        if (done || web == null || fetching) return;
        long now = System.currentTimeMillis();
        if (!pressed) {
            if (now - startedAt() > 60000 || presses >= 6) {
                String t = web.getTitle();
                finish("failed", t != null && t.matches("(?i).*(just a moment|attention required|checking your browser).*") ? "check" : presses > 0 ? "press-bounced" : "no-button");
                return;
            }
            // Once the page's own scripts are ready (6 s at most): click, then submit, then a direct submit.
            boolean force = now - startedAt() > 6000;
            int how = presses % 3;
            web.evaluateJavascript(OceanParse.pressJs(format, how, force), v -> {
                if (v != null && v.contains("ok") && !pressed) {
                    pressed = true;
                    presses++;
                    pressedAt = System.currentTimeMillis();
                    step("pressed", null);
                }
            });
        } else if (onBookPage() && lastCode.isEmpty()) {
            if (now - pressedAt > 7000) pressed = false; // still on the book page: press again, another way
        } else {
            if (leftBookAt == 0) leftBookAt = now;
            web.evaluateJavascript(CODE_JS, this::gotCode);
            if (!submitted && lastCode.isEmpty() && now - leftBookAt > 30000) {
                finish("failed", "no-code");
                return;
            }
        }
        if (++ticks % 5 == 0 && lastCode.isEmpty()) step(pressed ? "pressed" : "pressing", null);
        main.postDelayed(this::tick, 1000);
    }

    private int ticks;

    private final long began = System.currentTimeMillis();

    private long startedAt() {
        return began;
    }

    private void gotCode(String value) {
        try {
            Object decoded = new JSONTokener(value).nextValue();
            if (!(decoded instanceof String)) return;
            JSONObject o = new JSONObject((String) decoded);
            if (!o.optBoolean("ok")) return;
            String text = o.optString("text", "");
            JSONArray imgs = o.optJSONArray("imgs");
            String sig = text + "|" + (imgs == null ? "" : imgs.toString());
            // Wrong only when the page says so ("Code accepted" then the download is right).
            boolean wrong = submitted && o.optBoolean("wrong");
            if (sig.equals(lastCode) && !wrong) return;
            lastCode = sig;
            if (wrong) submitted = false;
            JSObject s = new JSObject();
            s.put("text", text.length() > 400 ? text.substring(0, 400) : text);
            JSONArray safe = new JSONArray();
            for (int i = 0; imgs != null && i < imgs.length() && i < 3; i++) {
                String src = imgs.optString(i, "");
                if (src.startsWith("https://") || src.startsWith("data:image/")) safe.put(src);
            }
            s.put("imgs", safe);
            s.put("wrong", wrong);
            s.put("ready", o.optBoolean("ready", true));
            step("code", s);
        } catch (Exception ignored) {}
    }

    private void sendCode(String code) {
        String c = code == null ? "" : code.trim();
        if (c.isEmpty() || c.length() > 20) return;
        web.evaluateJavascript(submitJs(c), v -> {
            if (v != null && v.contains("ok")) {
                submitted = true;
                submittedAt = System.currentTimeMillis();
                step("getting", null);
            } else {
                JSObject s = new JSObject();
                s.put("note", v != null && v.contains("wait") ? "wait" : "none");
                step("code-not-sent", s);
            }
        });
    }

    /** The site's code box: its text (the timer, the code) and any pictures in it. */
    private static final String CODE_JS = "(function(){try{"
        + "var ins=document.querySelectorAll('input');var inp=null;"
        + "for(var i=0;i<ins.length;i++){var t=(ins[i].type||'text').toLowerCase();"
        + "if((t==='text'||t==='tel'||t==='number')&&ins[i].offsetParent!==null&&!/^(s|q|search)$/i.test(ins[i].name||'')&&!/search/i.test(ins[i].placeholder||'')&&!ins[i].closest('header,nav,[role=search],.search-form,#searchform')){inp=ins[i];break;}}"
        + "if(!inp){var tw=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT);var nd,hit=null;"
        + "while((nd=tw.nextNode())){if(/verify you are human|please wait|wait for the timer|type (this|the) code|checking your connection/i.test(nd.nodeValue)){hit=nd.parentElement;break;}}"
        + "if(!hit)return JSON.stringify({ok:false});var hb=hit.parentElement||hit;"
        + "return JSON.stringify({ok:true,ready:false,imgs:[],text:(hb.innerText||'').split('\\n').map(function(s){return s.trim();}).filter(Boolean).join('\\n').slice(0,400)});}"
        + "var box=inp.form||inp.parentElement;"
        + "for(var n=0;n<5&&box.parentElement&&box.parentElement!==document.body;n++){"
        + "if(/verif|code|human/i.test(box.innerText||'')&&/second|wait|verif|timer/i.test(box.innerText||''))break;box=box.parentElement;}"
        + "var text=(box.innerText||'').split('\\n').map(function(s){return s.trim();}).filter(Boolean).join('\\n');"
        + "var imgs=[];var im=box.querySelectorAll('img');for(var j=0;j<im.length&&imgs.length<3;j++){if(im[j].offsetWidth>20)imgs.push(im[j].src);}"
        + "return JSON.stringify({ok:true,ready:true,text:text,imgs:imgs,wrong:/wrong|incorrect|invalid|does not match|try again/i.test(text)});"
        + "}catch(e){return JSON.stringify({ok:false});}})()";

    private static String submitJs(String code) {
        return "(function(c){var ins=document.querySelectorAll('input');var inp=null;"
            + "for(var i=0;i<ins.length;i++){var t=(ins[i].type||'text').toLowerCase();"
            + "if((t==='text'||t==='tel'||t==='number')&&ins[i].offsetParent!==null&&!/^(s|q|search)$/i.test(ins[i].name||'')&&!/search/i.test(ins[i].placeholder||'')&&!ins[i].closest('header,nav,[role=search],.search-form,#searchform')){inp=ins[i];break;}}"
            + "if(!inp)return 'none';"
            + "var set=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;set.call(inp,c);"
            + "inp.dispatchEvent(new Event('input',{bubbles:true}));inp.dispatchEvent(new Event('change',{bubbles:true}));"
            + "var f=inp.form;var b=(f||document).querySelector('button[type=submit],input[type=submit],input[type=image],button:not([type])');"
            + "if(b&&b.disabled)return 'ok';"
            + "if(b)b.click();else if(f)f.submit();else return 'none';return 'ok';})(" + JSONObject.quote(code) + ")";
    }

    /** The file: the app's own fetch, else Android's downloader watched to the end; then it opens. */
    private void fetch(String link, String ua, String disposition, String mime) {
        if (fetching || done) return;
        fetching = true;
        step("getting", null);
        String referer = web == null ? null : web.getUrl();
        OceanDownload.get(act, link, ua, referer, OceanPDFActivity.fileName(link, disposition, mime), (file, fmt, name, why) -> {
            if (done) return;
            if (file == null) {
                finish("failed", "download: " + why);
                return;
            }
            String base = name.replaceAll("\\.[A-Za-z0-9]{1,5}$", "");
            OceanPDFPlugin.gotFile(act, file.getAbsolutePath(), file.getName(), fmt, title == null || title.isEmpty() ? base : title, file.length(), key, mode);
            finish("done", null);
        });
    }

    private void finish(String stage, String why) {
        if (done) return;
        done = true;
        if (current == this) current = null;
        main.removeCallbacksAndMessages(null);
        if (stage != null) {
            JSObject s = new JSObject();
            if (why != null) s.put("why", why);
            step(stage, s);
        }
        WebView w = web;
        web = null;
        if (w != null) {
            main.post(() -> {
                try {
                    w.stopLoading();
                    if (w.getParent() instanceof ViewGroup) ((ViewGroup) w.getParent()).removeView(w);
                    w.destroy();
                } catch (Exception ignored) {}
            });
        }
    }

    static boolean isOceanUrl(String u) {
        try {
            return OceanPDFPlugin.isOcean(Uri.parse(u));
        } catch (Exception e) {
            return false;
        }
    }
}
