package app.inkwell.books;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONArray;

/**
 * Private, user-initiated OceanofPDF catalogue access.
 *
 * Search is performed by navigating the in-app WebView to the public WordPress
 * search endpoint. The user completes any site verification manually, then
 * explicitly taps Import results. No challenge tokens or cookies are extracted.
 */
@CapacitorPlugin(name = "OceanPDF")
public class OceanPDFPlugin extends Plugin {
    private static OceanPDFPlugin instance;

    @Override
    public void load() {
        instance = this;
        // Results imported while the app's page was gone (Android closed it behind the browser).
        android.content.SharedPreferences sp = getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String file = sp.getString("pendingFile", null);
        if (file != null) {
            sp.edit().remove("pendingFile").apply();
            try {
                notifyListeners("file", new JSObject(file), true);
            } catch (Exception ignored) {}
        }
        String pending = sp.getString("pending", null);
        if (pending != null) {
            sp.edit().remove("pending").apply();
            try {
                JSObject payload = new JSObject(pending);
                notifyListeners("results", payload, true);
            } catch (Exception ignored) {}
        }
    }

    @Override
    protected void handleOnDestroy() {
        if (instance == this) instance = null;
    }

    private static final String PREFS = "oceanPdf";

    /** oceanofpdf.com (or www.), over https only. */
    static boolean isOcean(Uri u) {
        if (u == null || !"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null) return false;
        String h = u.getHost().toLowerCase(java.util.Locale.ROOT);
        return h.equals("oceanofpdf.com") || h.equals("www.oceanofpdf.com");
    }

    /** The posts list (with covers and excerpts); the plain search list is the fallback. */
    static String postsUrl(String query) {
        return Uri.parse("https://oceanofpdf.com/wp-json/wp/v2/posts").buildUpon()
            .appendQueryParameter("search", query)
            .appendQueryParameter("per_page", "20")
            .appendQueryParameter("_embed", "wp:featuredmedia")
            .build().toString();
    }

    static String searchUrl(String query) {
        return Uri.parse("https://oceanofpdf.com/wp-json/wp/v2/search").buildUpon()
            .appendQueryParameter("search", query)
            .build().toString();
    }

    @PluginMethod
    public void search(PluginCall call) {
        String query = call.getString("query", "").trim();
        if (query.isEmpty() || query.length() > 200) {
            call.reject("Enter a search term (up to 200 characters)");
            return;
        }

        String url = postsUrl(query);

        Intent intent = new Intent(getContext(), OceanPDFActivity.class);
        intent.putExtra("url", url);
        intent.putExtra("query", query);
        intent.putExtra("searchMode", true);
        getActivity().runOnUiThread(() -> {
            try {
                getActivity().startActivity(intent);
                call.resolve();
            } catch (Exception e) {
                call.reject("Couldn't open OceanofPDF: " + e.getMessage());
            }
        });
    }

    // ------------------------------------------------------------------ the hidden search

    private static boolean quietBusy = false;

    /**
     * Searches in a hidden browser (a real WebView, as the sheet uses): the results are read when
     * the page loads. If the site's check needs you, it gives up with "check" and the app offers
     * the visible sheet. One at a time; the browser is thrown away after.
     */
    @PluginMethod
    public void quietSearch(PluginCall call) {
        String query = call.getString("query", "").trim();
        if (query.isEmpty() || query.length() > 200) {
            call.reject("Enter a search term (up to 200 characters)");
            return;
        }
        if (getActivity() == null) {
            call.reject("busy", "busy");
            return;
        }
        getActivity().runOnUiThread(() -> {
            if (quietBusy) {
                call.reject("busy", "busy");
                return;
            }
            quietBusy = true;
            new Quiet(getActivity(), query, call).start();
        });
    }

    private static final class Quiet {
        final android.app.Activity act;
        final String query;
        final PluginCall call;
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        android.webkit.WebView web;
        boolean done, sawCheck, triedPlain;

        Quiet(android.app.Activity act, String query, PluginCall call) {
            this.act = act;
            this.query = query;
            this.call = call;
        }

        void start() {
            try {
                web = new android.webkit.WebView(act);
                OceanParse.configure(web);
                // On screen but invisible (1 px), so the page runs as in a normal browser.
                web.setAlpha(0.01f);
                ((android.view.ViewGroup) act.getWindow().getDecorView()).addView(web, new android.widget.FrameLayout.LayoutParams(1, 1));
                web.setWebViewClient(new android.webkit.WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(android.webkit.WebView v, android.webkit.WebResourceRequest r) {
                        String sc = r.getUrl().getScheme();
                        return !("https".equalsIgnoreCase(sc) || "http".equalsIgnoreCase(sc));
                    }

                    @Override
                    public void onReceivedHttpError(android.webkit.WebView v, android.webkit.WebResourceRequest r, android.webkit.WebResourceResponse res) {
                        int code = res == null ? 0 : res.getStatusCode();
                        String path = r.getUrl().getPath();
                        if (r.isForMainFrame() && !triedPlain && (code == 400 || code == 401 || code == 404) && path != null && path.startsWith("/wp-json/wp/v2/posts")) {
                            triedPlain = true;
                            v.post(() -> v.loadUrl(searchUrl(query)));
                        }
                    }

                    @Override
                    public void onPageFinished(android.webkit.WebView v, String url) {
                        if (done) return;
                        v.evaluateJavascript(OceanParse.PARSE_JS, value -> {
                            if (done) return;
                            OceanParse.Result r = OceanParse.read(value);
                            if (r.items != null) {
                                JSObject o = new JSObject();
                                o.put("items", r.items);
                                o.put("query", query);
                                finish(o, null);
                            } else if (r.challenge) {
                                sawCheck = true; // Cloudflare is checking: it reloads the page when done
                            } else if (!triedPlain) {
                                triedPlain = true;
                                v.loadUrl(searchUrl(query));
                            } else {
                                finish(null, "unreadable");
                            }
                        });
                    }
                });
                main.postDelayed(() -> finish(null, sawCheck ? "check" : "timeout"), 15000);
                web.loadUrl(postsUrl(query));
            } catch (Exception e) {
                finish(null, "failed");
            }
        }

        void finish(JSObject result, String error) {
            if (done) return;
            done = true;
            quietBusy = false;
            main.removeCallbacksAndMessages(null);
            if (result != null) call.resolve(result);
            else call.reject(error, error);
            android.webkit.WebView w = web;
            web = null;
            if (w != null) {
                main.post(() -> {
                    try {
                        w.stopLoading();
                        if (w.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) w.getParent()).removeView(w);
                        w.destroy();
                    } catch (Exception ignored) {}
                });
            }
        }
    }

    // ------------------------------------------------------------------ a book with no window

    /** Gets a book in a hidden browser; the site's code page comes to the app as "step" events. */
    @PluginMethod
    public void startBook(PluginCall call) {
        String url = call.getString("url", "");
        String format = call.getString("format", "").toLowerCase(java.util.Locale.ROOT);
        if (!OceanBook.isOceanUrl(url) || !(format.equals("epub") || format.equals("pdf")) || getActivity() == null) {
            call.reject("Only OceanofPDF EPUB / PDF books");
            return;
        }
        String key = call.getString("key", "");
        String mode = "save".equals(call.getString("mode", "")) ? "save" : "read";
        String title = call.getString("title", "");
        getActivity().runOnUiThread(() -> {
            OceanBook.start(getActivity(), url, format, key, mode, title);
            call.resolve();
        });
    }

    @PluginMethod
    public void submitCode(PluginCall call) {
        String code = call.getString("code", "");
        if (getActivity() == null) {
            call.reject("gone");
            return;
        }
        getActivity().runOnUiThread(() -> {
            if (OceanBook.submit(code)) call.resolve();
            else call.reject("gone");
        });
    }

    @PluginMethod
    public void cancelBook(PluginCall call) {
        if (getActivity() != null) getActivity().runOnUiThread(OceanBook::cancel);
        call.resolve();
    }

    static void step(JSObject o) {
        OceanPDFPlugin plugin = instance;
        if (plugin != null && plugin.getBridge() != null) plugin.notifyListeners("step", o, false);
    }

    @PluginMethod
    public void openBook(PluginCall call) {
        String url = call.getString("url", "");
        String title = call.getString("title", "OceanofPDF");
        Uri uri;
        try {
            uri = Uri.parse(url);
        } catch (Exception e) {
            call.reject("Invalid book link");
            return;
        }
        if (!isOcean(uri)) {
            call.reject("Only OceanofPDF book pages can be opened here");
            return;
        }

        Intent intent = new Intent(getContext(), OceanPDFActivity.class);
        intent.putExtra("url", uri.toString());
        intent.putExtra("title", title);
        intent.putExtra("searchMode", false);
        // Read / Save on a source row: press that format's button on the page for you (the site's
        // own check stays yours), and what to do with the file.
        String format = call.getString("format", "");
        if ("epub".equalsIgnoreCase(format) || "pdf".equalsIgnoreCase(format)) intent.putExtra("format", format.toLowerCase(java.util.Locale.ROOT));
        intent.putExtra("key", call.getString("key", ""));
        intent.putExtra("mode", "save".equals(call.getString("mode", "")) ? "save" : "read");
        getActivity().runOnUiThread(() -> {
            try {
                getActivity().startActivity(intent);
                call.resolve();
            } catch (Exception e) {
                call.reject("Couldn't open the book page: " + e.getMessage());
            }
        });
    }

    static void imported(Context ctx, JSONArray items, String query) {
        JSObject payload = new JSObject();
        payload.put("items", items);
        payload.put("query", query == null ? "" : query);
        OceanPDFPlugin plugin = instance;
        if (plugin != null && plugin.getBridge() != null) {
            plugin.notifyListeners("results", payload, true);
        } else {
            // No page to tell yet: kept until the plugin loads again.
            ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("pending", payload.toString()).apply();
        }
    }

    /** A book file the browser got for you: the app keeps it and opens it in the reader. */
    static void gotFile(Context ctx, String path, String name, String format, String title, long size, String key, String mode) {
        JSObject payload = new JSObject();
        payload.put("key", key == null ? "" : key);
        payload.put("mode", mode == null ? "read" : mode);
        payload.put("path", path);
        payload.put("name", name);
        payload.put("format", format);
        payload.put("title", title == null ? "" : title);
        payload.put("size", String.valueOf(size));
        OceanPDFPlugin plugin = instance;
        if (plugin != null && plugin.getBridge() != null) plugin.notifyListeners("file", payload, true);
        else ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("pendingFile", payload.toString()).apply();
    }

    static void cancelled(String query) {
        OceanPDFPlugin plugin = instance;
        if (plugin == null) return;
        JSObject payload = new JSObject();
        payload.put("query", query == null ? "" : query);
        plugin.notifyListeners("cancelled", payload, true);
    }
}
