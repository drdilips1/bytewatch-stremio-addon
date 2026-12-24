package app.inkwell.books;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipFile;

/**
 * Getting the book file once the site starts the download: first the app fetches it itself
 * (browser name and page address, no cookies); if that fails, Android's downloader saves it into the
 * app's own folder and the app watches it to the end. Either way the file is checked (a real PDF or
 * EPUB) and handed back, so the book can open.
 */
final class OceanDownload {
    interface Done {
        void got(File file, String format, String name, String why);
    }

    private static final long MAX_BYTES = 200L * 1024 * 1024;

    /** PDF or EPUB by what the file is (an EPUB is a zip with META-INF/container.xml). */
    static String sniff(File f) {
        byte[] b = new byte[4];
        int n;
        try (InputStream in = new java.io.FileInputStream(f)) {
            n = in.read(b);
        } catch (Exception e) {
            return null;
        }
        if (n >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return "PDF";
        if (n >= 2 && b[0] == 'P' && b[1] == 'K') {
            try (ZipFile z = new ZipFile(f)) {
                if (z.getEntry("META-INF/container.xml") != null || z.getEntry("mimetype") != null) return "EPUB";
            } catch (Exception ignored) {}
        }
        return null;
    }

    static void get(Context ctx, String link, String ua, String referer, String name0, Done done) {
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            File dir = new File(ctx.getCacheDir(), "ocean");
            String[] name = { name0 };
            String why = direct(dir, link, ua, referer, name);
            File part = new File(dir, "download.part");
            String fmt = why == null ? sniff(part) : null;
            if (fmt != null) {
                File f = finalFile(dir, part, name[0], fmt);
                main.post(() -> done.got(f, fmt, f.getName(), null));
                return;
            }
            part.delete();
            main.post(() -> viaDownloader(ctx, link, ua, referer, name[0], done, why == null ? "not a book" : why));
        }).start();
    }

    private static File finalFile(File dir, File part, String name, String fmt) {
        String base = name.replaceAll("\\.[A-Za-z0-9]{1,5}$", "");
        File named = new File(dir, base + "." + fmt.toLowerCase(java.util.Locale.ROOT));
        named.delete();
        return part.renameTo(named) ? named : part;
    }

    /** The app's own fetch into cache/ocean/download.part; null when it worked. */
    private static String direct(File dir, String link, String ua, String referer, String[] name) {
        java.net.HttpURLConnection c = null;
        try {
            if (dir.isDirectory()) for (File old : dir.listFiles()) old.delete();
            dir.mkdirs();
            java.net.URL u = new java.net.URL(link);
            for (int hop = 0; ; hop++) {
                c = (java.net.HttpURLConnection) u.openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(20000);
                c.setReadTimeout(30000);
                if (ua != null) c.setRequestProperty("User-Agent", ua);
                if (referer != null) c.setRequestProperty("Referer", referer);
                c.setRequestProperty("Accept", "*/*");
                int code = c.getResponseCode();
                if (code >= 300 && code < 400 && hop < 6) {
                    String to = c.getHeaderField("Location");
                    c.disconnect();
                    if (to == null) return "HTTP " + code;
                    u = new java.net.URL(u, to);
                    if (!"https".equals(u.getProtocol()) && !"http".equals(u.getProtocol())) return "bad address";
                    continue;
                }
                if (code != 200) return "HTTP " + code;
                break;
            }
            String cd = c.getHeaderField("Content-Disposition");
            if (cd != null) name[0] = OceanPDFActivity.fileName(link, cd, c.getContentType());
            long total = 0;
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(new File(dir, "download.part"))) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) {
                    total += n;
                    if (total > MAX_BYTES) return "too big";
                    out.write(buf, 0, n);
                }
            }
            return null;
        } catch (Exception e) {
            return String.valueOf(e.getMessage());
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Android's downloader into the app's own folder, watched until it's done (3 minutes at most). */
    private static void viaDownloader(Context ctx, String link, String ua, String referer, String name, Done done, String first) {
        try {
            DownloadManager dm = (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
            String safe = name.replaceAll("[\\\\/:*?\"<>|]", "_");
            File target = new File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "ocean/" + safe);
            target.delete();
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(link))
                .setTitle(safe)
                .setDescription("OceanofPDF")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, "ocean/" + safe);
            if (ua != null) r.addRequestHeader("User-Agent", ua);
            if (referer != null) r.addRequestHeader("Referer", referer);
            long id = dm.enqueue(r);
            Handler main = new Handler(Looper.getMainLooper());
            long start = System.currentTimeMillis();
            Runnable[] poll = new Runnable[1];
            poll[0] = () -> {
                int status = -1;
                try (Cursor q = dm.query(new DownloadManager.Query().setFilterById(id))) {
                    if (q != null && q.moveToFirst()) status = q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                } catch (Exception ignored) {}
                boolean over = status == DownloadManager.STATUS_SUCCESSFUL || status == DownloadManager.STATUS_FAILED || status == -1;
                if (!over && System.currentTimeMillis() - start < 180000) {
                    main.postDelayed(poll[0], 1500);
                    return;
                }
                // Done (whatever it says: it has said "unsuccessful" with the file all there): check the file.
                File dir = new File(ctx.getCacheDir(), "ocean");
                dir.mkdirs();
                File part = new File(dir, "download.part");
                String fmt = null;
                if (target.isFile() && target.length() > 0) {
                    try (InputStream in = new java.io.FileInputStream(target); FileOutputStream out = new FileOutputStream(part)) {
                        byte[] buf = new byte[65536];
                        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                        fmt = sniff(part);
                    } catch (Exception ignored) {}
                    target.delete();
                }
                if (fmt != null) {
                    File f = finalFile(dir, part, safe, fmt);
                    done.got(f, fmt, f.getName(), null);
                } else {
                    part.delete();
                    done.got(null, null, safe, first + "; downloader: " + (status == DownloadManager.STATUS_SUCCESSFUL ? "not a book" : "failed"));
                }
            };
            main.postDelayed(poll[0], 1500);
        } catch (Exception e) {
            done.got(null, null, name, first + "; downloader: " + e.getMessage());
        }
    }
}
