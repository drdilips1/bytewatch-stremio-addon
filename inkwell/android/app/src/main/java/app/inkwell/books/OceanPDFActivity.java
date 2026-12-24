package app.inkwell.books;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.webkit.URLUtil;
import android.webkit.WebResourceResponse;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.FileInputStream;

/**
 * Dedicated personal OceanofPDF browser. It shares Android's normal WebView
 * cookie store with other WebViews, but never reads or exports cookies.
 */
public class OceanPDFActivity extends Activity {
    private WebView web;
    private ProgressBar progress;
    private TextView note;
    private TextView subtitle;
    private TextView cover;
    private boolean pressedLoaded;
    private int sheetPresses;
    private LinearLayout sheetView;
    private android.widget.FrameLayout.LayoutParams sheetParams;
    private boolean trimming;
    private String pressedOn = "";
    private static final String CHECK_NOTE = "Wait for the timer and type the code — the book then opens here.";
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private long started;
    // Presses the format button as soon as it's on the page — every second for up to 12 seconds.
    private final Runnable tryPress = new Runnable() {
        @Override
        public void run() {
            if (web == null || pressed || searchMode) return;
            Uri at = web.getUrl() == null ? null : Uri.parse(web.getUrl());
            if (OceanPDFPlugin.isOcean(at)) pressFormat(web);
            if (!pressed && System.currentTimeMillis() - started < 40000) ui.postDelayed(this, 1000);
        }
    };
    private String query = "";
    private boolean searchMode;
    private boolean importedResults;
    private boolean triedPlain;
    private boolean pressed;

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()
        );
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String url = getIntent().getStringExtra("url");
        query = getIntent().getStringExtra("query");
        if (query == null) query = "";
        searchMode = getIntent().getBooleanExtra("searchMode", false);

        // A sheet over AudioYam (the app stays dimmed behind it), not a separate browser screen.
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(0x8C000000);
        root.setOnClickListener(v -> finish()); // tap outside: cancel

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.rgb(27, 26, 34));
        float r = dp(22);
        bg.setCornerRadii(new float[] { r, r, r, r, 0, 0, 0, 0 });
        sheet.setBackground(bg);
        sheet.setClipToOutline(true);
        // Book downloads: a short strip (just the site's code box). Search, or a page we can't trim: tall.
        boolean strip = !searchMode && getIntent().getStringExtra("format") != null;
        int h = strip ? dp(250) : (int) (getResources().getDisplayMetrics().heightPixels * 0.82f);
        sheetParams = new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h, Gravity.BOTTOM);
        sheetView = sheet;
        root.addView(sheet, sheetParams);

        View grip = new View(this);
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setColor(0xFF55545E);
        gd.setCornerRadius(dp(2));
        grip.setBackground(gd);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(40), dp(4));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.topMargin = dp(8);
        sheet.addView(grip, gp);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(18), dp(8), dp(8), dp(8));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView heading = new TextView(this);
        String hf = getIntent().getStringExtra("format");
        heading.setText(searchMode || hf == null ? "OceanofPDF" : "OceanofPDF · " + hf.toUpperCase(java.util.Locale.ROOT));
        heading.setTextColor(Color.rgb(243, 238, 228));
        heading.setTextSize(15);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setSingleLine(true);
        texts.addView(heading);
        subtitle = new TextView(this);
        subtitle.setTextColor(Color.rgb(169, 163, 154));
        subtitle.setTextSize(12);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        String bookTitle = getIntent().getStringExtra("title");
        subtitle.setText(searchMode ? "Searching for “" + query + "”" : (bookTitle == null ? "" : bookTitle));
        texts.addView(subtitle);
        top.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = new TextView(this);
        close.setText("✕");
        close.setTextColor(Color.rgb(169, 163, 154));
        close.setTextSize(20);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Close");
        close.setOnClickListener(v -> finish());
        top.addView(close, new LinearLayout.LayoutParams(dp(44), dp(44)));
        sheet.addView(top);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        sheet.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        note = new TextView(this);
        note.setTextColor(Color.rgb(243, 238, 228));
        note.setTextSize(13);
        note.setPadding(dp(18), dp(6), dp(18), dp(8));
        note.setVisibility(View.GONE);
        sheet.addView(note);

        android.widget.FrameLayout holder = new android.widget.FrameLayout(this);
        holder.setPadding(dp(10), 0, dp(10), dp(10));
        web = new WebView(this);
        holder.addView(web, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // While the app does its part (searching, pressing the format), this covers the page.
        cover = new TextView(this);
        cover.setBackgroundColor(Color.rgb(27, 26, 34));
        cover.setTextColor(Color.rgb(169, 163, 154));
        cover.setTextSize(14);
        cover.setGravity(Gravity.CENTER);
        String fmt = getIntent().getStringExtra("format");
        cover.setText(searchMode ? "Searching OceanofPDF…" : fmt != null ? "Getting the " + fmt.toUpperCase(java.util.Locale.ROOT) + " ready…" : "Opening…");
        cover.setVisibility(searchMode || fmt != null ? View.VISIBLE : View.GONE);
        holder.addView(cover, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sheet.addView(holder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        OceanParse.configure(web);
        // Cloudflare asks for a click now and then: show the page if it's still checking after a few seconds.
        web.postDelayed(() -> {
            if (cover != null && cover.getVisibility() == View.VISIBLE && searchMode) reveal("If the site asks, tick its check — results then appear in AudioYam.");
        }, 6000);

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int value) {
                progress.setProgress(value);
                progress.setVisibility(value >= 100 ? View.GONE : View.VISIBLE);
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri target = request.getUrl();
                String scheme = target.getScheme() == null ? "" : target.getScheme();
                // Keep ordinary web navigation in this browser. Never launch arbitrary
                // custom schemes from content returned by the catalogue site.
                return !("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme));
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return OceanParse.blockAds(request);
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                int code = response == null ? 0 : response.getStatusCode();
                if (!searchMode || triedPlain || !request.isForMainFrame()) return;
                String path = request.getUrl().getPath();
                if ((code == 400 || code == 401 || code == 404) && path != null && path.startsWith("/wp-json/wp/v2/posts")) {
                    triedPlain = true;
                    view.post(() -> view.loadUrl(OceanPDFPlugin.searchUrl(query)));
                }
            }

            @Override
            public void onPageFinished(WebView view, String pageUrl) {
                CookieManager.getInstance().flush();
                Uri at = pageUrl == null ? null : Uri.parse(pageUrl);
                if (searchMode) {
                    if (OceanPDFPlugin.isOcean(at) && at.getPath() != null && at.getPath().startsWith("/wp-json/wp/v2/")) autoImport();
                    return;
                }
                if (!pressed) {
                    if (OceanPDFPlugin.isOcean(at)) pressFormat(view);
                } else if (!pressedLoaded && pageUrl != null && !pageUrl.equals(pressedOn)) {
                    pressedLoaded = true; // a new page (not the book page finishing its load)
                    showCode();
                }
            }

            @Override
            public void onPageStarted(WebView view, String pageUrl, android.graphics.Bitmap icon) {
                if (trimming && !searchMode) showNote("Getting the book…");
            }

            // The next page is on screen (ad-heavy pages may never "finish" loading).
            @Override
            public void onPageCommitVisible(WebView view, String pageUrl) {
                if (!searchMode && pressed && !pressedLoaded && pageUrl != null && !pageUrl.equals(pressedOn)) {
                    pressedLoaded = true;
                    showCode();
                }
            }
        });

        // A download you start on the site goes to Android's own downloader (shown in the
        // notification shade, saved to Downloads). No site cookies are handed over.
        // A download you start on the site: the browser fetches the file itself (as part of the page
        // you're on), and the app opens it in its reader. Android's downloader only if that fails.
        web.addJavascriptInterface(new Grab(), "AudioYamGrab");
        web.setDownloadListener((link, userAgent, disposition, mime, length) -> grab(link, userAgent, disposition, mime));

        if (url == null || !OceanPDFPlugin.isOcean(Uri.parse(url))) {
            showNote("Invalid OceanofPDF address.");
            return;
        }
        if (state != null) web.restoreState(state);
        else web.loadUrl(url);
        started = System.currentTimeMillis();
        if (!searchMode && getIntent().getStringExtra("format") != null) {
            ui.postDelayed(tryPress, 700);
            // Never stuck behind the cover: the page shows after 30 seconds whatever happened.
            ui.postDelayed(() -> {
                if (cover != null && cover.getVisibility() == View.VISIBLE) {
                    String f = getIntent().getStringExtra("format").toUpperCase(java.util.Locale.ROOT);
                    reveal(pressed ? CHECK_NOTE : "Press " + f + " on the page — the book then opens here.");
                }
            }, 30000);
        }
    }

    /** Presses the EPUB / PDF button you picked in the app (once); the site's check comes next. */
    private void pressFormat(WebView view) {
        String f = getIntent().getStringExtra("format");
        if (f == null || !(f.equals("epub") || f.equals("pdf"))) return;
        // A normal click first; if it led nowhere (an ad script took it), the format's form itself.
        String js = OceanParse.pressJs(f, sheetPresses % 3, System.currentTimeMillis() - started > 6000);
        view.evaluateJavascript(js, v -> {
            if (pressed || v == null || !v.contains("ok")) return; // not there yet: tried again in a second
            pressed = true;
            sheetPresses++;
            pressedOn = view.getUrl() == null ? "" : view.getUrl();
            ui.postDelayed(() -> {
                if (pressedLoaded || web == null) return;
                String now = web.getUrl() == null ? "" : web.getUrl();
                if (now.replaceAll("#.*$", "").equals(pressedOn.replaceAll("#.*$", "")) && sheetPresses < 6) {
                    pressed = false; // still on the book page: press again
                    ui.post(tryPress);
                } else {
                    pressedLoaded = true;
                    showCode();
                }
            }, 6000);
        });
    }

    private void showNote(String message) {
        runOnUiThread(() -> {
            note.setText(message);
            note.setVisibility(View.VISIBLE);
        });
    }

    private static boolean isChallengeTitle(String t) {
        return t != null && t.matches("(?i).*(just a moment|attention required|checking your browser).*");
    }

    /**
     * Only the site's code box is shown (the rest of its page stays loaded but out of sight, so its
     * timer runs as normal), with the keyboard up. You read and type the code; the app doesn't.
     */
    private static final String TRIM_JS = "(function(){"
        + "var ins=document.querySelectorAll('input');var inp=null;"
        + "for(var i=0;i<ins.length;i++){var t=(ins[i].type||'text').toLowerCase();"
        + "if((t==='text'||t==='tel'||t==='number')&&ins[i].offsetParent!==null&&!/^(s|q|search)$/i.test(ins[i].name||'')&&!/search/i.test(ins[i].placeholder||'')&&!ins[i].closest('header,nav,[role=search],.search-form,#searchform')){inp=ins[i];break;}}"
        + "if(!inp)return 'none';"
        + "var box=inp.form||inp.parentElement;"
        + "for(var n=0;n<5&&box.parentElement&&box.parentElement!==document.body;n++){"
        + "if(/verif|code|human|second/i.test(box.innerText||'')&&box.querySelector('img,canvas,b,strong,span,label,p'))break;box=box.parentElement;}"
        + "if(!document.getElementById('ayk-style')){var st=document.createElement('style');st.id='ayk-style';"
        + "st.textContent='html,body{background:#fff!important;overflow:hidden!important}body *{visibility:hidden!important}"
        + ".ayk,.ayk *{visibility:visible!important}.ayk{position:fixed!important;left:0!important;right:0!important;top:0!important;"
        + "margin:0!important;padding:10px!important;background:#fff!important;color:#111!important;z-index:2147483647!important;"
        + "max-height:100vh!important;overflow:auto!important;box-sizing:border-box!important;text-align:center!important}"
        + ".ayk input{font-size:20px!important;letter-spacing:4px!important;padding:6px!important}';"
        + "document.head.appendChild(st);}"
        + "box.classList.add('ayk');inp.setAttribute('autocomplete','off');inp.focus();return 'ok';})()";

    private void showCode() {
        if (trimming) return;
        trimming = true;
        tryTrim(0);
    }

    private void tryTrim(int attempt) {
        if (web == null) return;
        web.evaluateJavascript(TRIM_JS, v -> {
            if (v != null && v.contains("ok")) {
                reveal("Type the code from OceanofPDF — the book then opens.");
                web.requestFocus();
                web.postDelayed(() -> {
                    android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (im != null) im.showSoftInput(web, 0);
                }, 300);
            } else if (attempt < 10) {
                web.postDelayed(() -> tryTrim(attempt + 1), 1000);
            } else {
                // No code box found: the whole page, in the tall sheet.
                if (sheetParams != null) {
                    sheetParams.height = (int) (getResources().getDisplayMetrics().heightPixels * 0.82f);
                    sheetView.setLayoutParams(sheetParams);
                }
                reveal(CHECK_NOTE);
            }
        });
    }

    /** Shows the page (your turn on the site), with a line saying what to do. */
    private void reveal(String message) {
        runOnUiThread(() -> {
            if (cover != null) cover.setVisibility(View.GONE);
            if (message != null) showNote(message);
        });
    }

    /** The results page loaded (the site's check passed): import it straight away. */
    private void autoImport() {
        if (importedResults || web == null) return;
        web.evaluateJavascript(OceanParse.PARSE_JS, value -> {
            OceanParse.Result r = OceanParse.read(value);
            if (r.items == null) {
                if (!r.challenge) reveal("This page couldn't be read: " + r.error);
                return; // still checking: the next page load tries again
            }
            importedResults = true;
            OceanPDFPlugin.imported(this, r.items, query);
            runOnUiThread(this::finish);
        });
    }

    // ------------------------------------------------------------------ downloads

    private static final long MAX_BYTES = 200L * 1024 * 1024;
    // The grab in progress (only one at a time; the page can't write unless we asked).
    private String grabToken = null;
    private File grabFile;
    private FileOutputStream grabOut;
    private long grabBytes;
    private String grabName, grabLink, grabUa, grabDisposition, grabMime;

    /** The file name the site gave (Content-Disposition), else the link's; never ".bin" for a book. */
    static String fileName(String link, String disposition, String mime) {
        String name = null;
        if (disposition != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("filename\\*\\s*=\\s*(?:UTF-8|utf-8)?''([^;]+)").matcher(disposition);
            if (m.find()) {
                try {
                    name = java.net.URLDecoder.decode(m.group(1).trim(), "UTF-8");
                } catch (Exception ignored) {}
            }
            if (name == null) {
                m = java.util.regex.Pattern.compile("filename\\s*=\\s*\"?([^\";]+)\"?").matcher(disposition);
                if (m.find()) name = m.group(1).trim();
            }
        }
        if (name == null || name.isEmpty()) name = URLUtil.guessFileName(link, disposition, mime);
        name = name.replaceAll("[\\\\/:*?\"<>|]+", " ").trim();
        if (name.isEmpty()) name = "book";
        return name.length() > 120 ? name.substring(name.length() - 120) : name;
    }

    /** EPUB or PDF from the file's first bytes; null when it's neither (an error page, a zip). */
    static String sniff(File f) {
        return OceanDownload.sniff(f);
    }

    private void grab(String link, String userAgent, String disposition, String mime) {
        Uri u = Uri.parse(link);
        if (u == null || !("https".equalsIgnoreCase(u.getScheme()) || "http".equalsIgnoreCase(u.getScheme()))) {
            showNote("This download can't be saved from here.");
            return;
        }
        if (grabToken != null) {
            showNote("A download is already on its way…");
            return;
        }
        grabLink = link;
        grabUa = userAgent;
        grabDisposition = disposition;
        grabMime = mime;
        grabName = fileName(link, disposition, mime);
        grabToken = java.util.UUID.randomUUID().toString();
        grabBytes = 0;
        try {
            File dir = new File(getCacheDir(), "ocean");
            if (dir.isDirectory()) for (File old : dir.listFiles()) old.delete(); // the last one is in the app by now
            dir.mkdirs();
            grabFile = new File(dir, "download.part");
            grabOut = new FileOutputStream(grabFile);
        } catch (Exception e) {
            grabToken = null;
            download(link, userAgent, disposition, mime);
            return;
        }
        showNote("Getting " + grabName + "…");
        String js = "(function(){var T=" + JSONObject.quote(grabToken) + ",G=window.AudioYamGrab;"
            + "fetch(" + JSONObject.quote(link) + ",{credentials:'include'}).then(function(r){"
            + "if(!r.ok)throw new Error('HTTP '+r.status);var rd=r.body.getReader();"
            + "function pump(){return rd.read().then(function(x){if(x.done){G.end(T,'');return;}"
            + "var v=x.value,i=0;for(;i<v.length;i+=393216){var s='',c=v.subarray(i,i+393216);"
            + "for(var k=0;k<c.length;k+=8192)s+=String.fromCharCode.apply(null,c.subarray(k,k+8192));"
            + "if(!G.chunk(T,btoa(s)))throw new Error('stopped');}return pump();});}return pump();"
            + "}).catch(function(e){G.end(T,String(e&&e.message||e)||'failed');});})()";
        web.evaluateJavascript(js, null);
    }

    private void grabFailed(String why) {
        closeGrab();
        if (grabFile != null) grabFile.delete();
        // The page couldn't fetch it (the file is on another server): the app fetches it itself.
        fetchDirect();
    }

    /**
     * The app fetches the file itself, as Android's downloader would (same browser name and page
     * address, no cookies), so it can open the book when it arrives. Android's downloader only if this fails.
     */
    private void fetchDirect() {
        showNote("Getting " + grabName + "…");
        final String token = java.util.UUID.randomUUID().toString();
        grabToken = token;
        OceanDownload.get(this, grabLink, grabUa, web == null ? null : web.getUrl(), grabName, (file, fmt, name, why) -> {
            if (!token.equals(grabToken)) return;
            grabToken = null;
            if (file == null) {
                showNote("Couldn't get the book (" + why + ").");
                return;
            }
            String base = name.replaceAll("\\.[A-Za-z0-9]{1,5}$", "");
            String title = getIntent().getStringExtra("title");
            OceanPDFPlugin.gotFile(this, file.getAbsolutePath(), file.getName(), fmt, title == null ? base : title, file.length(),
                getIntent().getStringExtra("key"), getIntent().getStringExtra("mode"));
            Toast.makeText(this, "Opening " + file.getName() + " in AudioYam", Toast.LENGTH_LONG).show();
            finish();
        });
    }

    private void closeGrab() {
        grabToken = null;
        try {
            if (grabOut != null) grabOut.close();
        } catch (Exception ignored) {}
        grabOut = null;
    }

    private void grabDone() {
        closeGrab();
        String format = sniff(grabFile);
        if (format == null) {
            grabFile.delete();
            fetchDirect();
            return;
        }
        String base = grabName.replaceAll("\\.[A-Za-z0-9]{1,5}$", "");
        File done = new File(grabFile.getParentFile(), base + "." + format.toLowerCase(java.util.Locale.ROOT));
        if (!grabFile.renameTo(done)) done = grabFile;
        String title = getIntent().getStringExtra("title");
        OceanPDFPlugin.gotFile(this, done.getAbsolutePath(), done.getName(), format, title == null ? base : title, done.length(),
            getIntent().getStringExtra("key"), getIntent().getStringExtra("mode"));
        Toast.makeText(this, "Opening " + done.getName() + " in AudioYam", Toast.LENGTH_LONG).show();
        finish();
    }

    /** What the page's fetch hands over: only to the download we asked for, and only so much. */
    private class Grab {
        @JavascriptInterface
        public boolean chunk(String token, String b64) {
            if (token == null || !token.equals(grabToken) || grabOut == null) return false;
            try {
                byte[] b = Base64.decode(b64, Base64.DEFAULT);
                grabBytes += b.length;
                if (grabBytes > MAX_BYTES) {
                    runOnUiThread(() -> grabFailed("too big"));
                    return false;
                }
                grabOut.write(b);
                return true;
            } catch (Exception e) {
                runOnUiThread(() -> grabFailed(String.valueOf(e.getMessage())));
                return false;
            }
        }

        @JavascriptInterface
        public void end(String token, String error) {
            if (token == null || !token.equals(grabToken)) return;
            runOnUiThread(() -> {
                if (error == null || error.isEmpty()) grabDone();
                else grabFailed(error);
            });
        }
    }

    /** Hands a download you started on the site to Android's downloader. */
    private void download(String link, String userAgent, String disposition, String mime) {
        try {
            Uri u = Uri.parse(link);
            if (u == null || !("https".equalsIgnoreCase(u.getScheme()) || "http".equalsIgnoreCase(u.getScheme()))) {
                showNote("This download can't be saved from here.");
                return;
            }
            String name = fileName(link, disposition, mime);
            DownloadManager.Request r = new DownloadManager.Request(u)
                .setMimeType(mime)
                .setTitle(name)
                .setDescription("OceanofPDF")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            if (userAgent != null) r.addRequestHeader("User-Agent", userAgent);
            String referer = web == null ? null : web.getUrl();
            if (referer != null) r.addRequestHeader("Referer", referer);
            // Android 10+: Downloads, no permission needed. Older: the app's own folder.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            else r.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name);
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            dm.enqueue(r);
            Toast.makeText(this, "Downloading " + name + " — see your notifications", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            showNote("Couldn't start the download: " + e.getMessage());
        }
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        if (web != null) web.saveState(out);
        super.onSaveInstanceState(out);
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (grabToken != null) {
            closeGrab();
            if (grabFile != null) grabFile.delete();
        }
        if (searchMode && !importedResults) OceanPDFPlugin.cancelled(query);
        CookieManager.getInstance().flush();
        if (web != null) {
            web.stopLoading();
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
