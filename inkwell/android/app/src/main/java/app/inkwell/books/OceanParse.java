package app.inkwell.books;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * What the OceanofPDF browsers share (the visible sheet and the hidden search): the same browser
 * settings, so the site sees one ordinary browser, and the reader for its search-results JSON.
 * Cookies stay inside Android's WebView cookie store; nothing here reads or copies them.
 */
final class OceanParse {
    private OceanParse() {}

    @SuppressLint("SetJavaScriptEnabled")
    static void configure(WebView web) {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUserAgentString(s.getUserAgentString().replace("; wv)", ")").replaceAll("Version/[\\d.]+ ", ""));
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, true);
    }

    /** Reads the page's JSON: the posts list (title, link, cover, excerpt) or the plain search list. */
    static final String PARSE_JS = "(function(){try{"
        + "var data=JSON.parse(document.body.innerText);"
        + "if(!Array.isArray(data))throw new Error('This page is not a search-results list');"
        + "var t=document.createElement('textarea');"
        + "function text(h){t.innerHTML=String(h||'');var d=document.createElement('div');d.innerHTML=t.value;return (d.textContent||'').replace(/\\s+/g,' ').trim();}"
        + "var items=data.map(function(x){if(!x)return null;"
        + "var title=typeof x.title==='string'?x.title:(x.title&&x.title.rendered);"
        + "var url=x.url||x.link;var cover='';var author='';"
        + "try{var m=x._embedded&&x._embedded['wp:featuredmedia']&&x._embedded['wp:featuredmedia'][0];"
        + "if(m){var s=m.media_details&&m.media_details.sizes;cover=(s&&(s.medium||s.thumbnail)&&(s.medium||s.thumbnail).source_url)||m.source_url||'';}}catch(e){}"
        + "var ex=text(x.excerpt&&x.excerpt.rendered);"
        + "var a=/Author(?:\\s*Name)?\\s*:\\s*(.+?)(?=\\s+(?:Language|Genre|ISBN|Publisher|Book|File|Total|Pages|Full)\\b|$)/i.exec(ex);"
        + "if(a)author=a[1].slice(0,120);"
        + "return title&&url?{id:String(x.id||url),title:text(title),url:String(url),cover:String(cover||''),author:author}:null;"
        + "}).filter(Boolean);"
        + "return JSON.stringify({items:items});"
        + "}catch(e){return JSON.stringify({error:String(e&&e.message||e),title:String(document.title||'')});}})()";

    /** Presses the EPUB / PDF button on a book page; 'ok' when pressed, 'none' when it isn't there yet. */
    static String pressJs(String f) {
        return pressJs(f, false);
    }

    /**
     * Presses the EPUB / PDF button. how: 0 a normal click, 1 the form's submit (its own submit
     * handlers run, click-grabbing ad scripts don't), 2 a direct submit. Answers 'wait' while the
     * page's own scripts are still loading (unless force), 'none' when the button isn't there yet.
     */
    static String pressJs(String f, int how, boolean force) {
        return "(function(f,how,force){if(!force&&document.readyState!=='complete')return 'wait';"
            + "var fs=document.querySelectorAll('form[action*=\"Fetching_Resource.php\"],form[action*=\"fetching-ebook-php\"]');"
            + "for(var i=0;i<fs.length;i++){var n=fs[i].querySelector('input[name=\"filename\"]');"
            + "if(n&&new RegExp('\\\\.'+f+'(\\\\s|$)','i').test(String(n.value||''))){"
            + "var b=fs[i].querySelector('input[type=image],button,input[type=submit]');"
            + "if(how===0&&b){b.click();}else if(how===1&&fs[i].requestSubmit){try{fs[i].requestSubmit(b||undefined);}catch(e){fs[i].requestSubmit();}}"
            + "else{HTMLFormElement.prototype.submit.call(fs[i]);}return 'ok';}}"
            + "return 'none';})('" + f + "'," + how + "," + force + ")";
    }

    static String pressJs(String f, boolean submit) {
        return pressJs(f, submit ? 2 : 0, true);
    }

    /** Other sites' ads and scripts inside the page: not loaded (the site, Cloudflare and files still are). */
    static android.webkit.WebResourceResponse blockAds(android.webkit.WebResourceRequest r) {
        if (r == null || r.isForMainFrame()) return null;
        String h = r.getUrl().getHost();
        if (h == null) return null;
        h = h.toLowerCase(java.util.Locale.ROOT);
        // Pictures always load (the site's code might be one); other sites' scripts and frames don't.
        String path = String.valueOf(r.getUrl().getPath()).toLowerCase(java.util.Locale.ROOT);
        String accept = r.getRequestHeaders() == null ? "" : String.valueOf(r.getRequestHeaders().get("Accept"));
        if (path.matches(".*\\.(png|jpe?g|gif|webp|svg|bmp)$") || accept.startsWith("image/") || path.contains("captcha")) return null;
        if (h.equals("oceanofpdf.com") || h.endsWith(".oceanofpdf.com") || h.endsWith("cloudflare.com") || h.endsWith("wp.com") || h.endsWith("gravatar.com")) return null;
        return new android.webkit.WebResourceResponse("text/plain", "utf-8", new java.io.ByteArrayInputStream(new byte[0]));
    }

    /** What PARSE_JS found: items (maybe none), or why not. */
    static final class Result {
        JSONArray items; // null when the page isn't a results list
        String error = "";
        boolean challenge; // Cloudflare's "Just a moment…" page, still checking
    }

    static Result read(String evalValue) {
        Result r = new Result();
        try {
            Object decoded = new JSONTokener(evalValue).nextValue();
            JSONObject payload = new JSONObject(decoded instanceof String ? (String) decoded : String.valueOf(decoded));
            if (payload.has("error")) {
                r.error = payload.optString("error");
                String title = payload.optString("title", "");
                r.challenge = title.matches("(?i).*(just a moment|attention required|checking your browser|un instant|einen moment).*");
                return r;
            }
            r.items = clean(payload.optJSONArray("items"));
        } catch (Exception e) {
            r.error = String.valueOf(e.getMessage());
        }
        return r;
    }

    /** Only results on the site itself, at most 50, with https covers. */
    static JSONArray clean(JSONArray raw) throws Exception {
        JSONArray safe = new JSONArray();
        if (raw == null) return safe;
        for (int i = 0; i < raw.length() && safe.length() < 50; i++) {
            JSONObject item = raw.optJSONObject(i);
            if (item == null) continue;
            String title = item.optString("title", "").trim();
            Uri book = Uri.parse(item.optString("url", ""));
            if (title.isEmpty() || title.length() > 300 || !OceanPDFPlugin.isOcean(book)) continue;
            String cover = item.optString("cover", "");
            Uri c = cover.isEmpty() ? null : Uri.parse(cover);
            JSONObject o = new JSONObject();
            o.put("id", item.optString("id", ""));
            o.put("title", title);
            o.put("url", book.toString());
            o.put("cover", c != null && "https".equalsIgnoreCase(c.getScheme()) ? cover : "");
            o.put("author", item.optString("author", "").trim());
            safe.put(o);
        }
        return safe;
    }
}
