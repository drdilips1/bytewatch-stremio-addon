package app.inkwell.books;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.RemoteViews;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Home-screen widget: a quote from your highlights, a new one each day; tapping it opens the
 * book at that passage. The app hands over the quotes (InkwellPlayer.setQuotes).
 */
public class QuoteWidget extends AppWidgetProvider {
    static final String PREFS = "inkwell_quotes";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) manager.updateAppWidget(id, views(context));
    }

    /** Save the quotes ([{ t, title, author, uid, id }]) and redraw any widgets. */
    static void save(Context context, String json) {
        Context app = context.getApplicationContext();
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("list", json).apply();
        AppWidgetManager m = AppWidgetManager.getInstance(app);
        int[] ids = m.getAppWidgetIds(new ComponentName(app, QuoteWidget.class));
        if (ids.length > 0) for (int id : ids) m.updateAppWidget(id, views(app));
    }

    private static RemoteViews views(Context context) {
        RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_quote);
        JSONObject q = today(context);
        String link = "app.inkwell.books://quote";
        if (q == null) {
            v.setTextViewText(R.id.widget_quote_text, context.getString(R.string.widget_quote_empty));
            v.setTextViewText(R.id.widget_quote_from, context.getString(R.string.widget_quote));
        } else {
            String t = q.optString("t", "");
            v.setTextViewText(R.id.widget_quote_text, "“" + t + "”");
            String from = q.optString("title", "");
            String by = q.optString("author", "");
            v.setTextViewText(R.id.widget_quote_from, by.isEmpty() ? from : from + " · " + by);
            link += "/" + Uri.encode(q.optString("uid", "")) + "/" + Uri.encode(q.optString("id", ""));
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
        intent.setClass(context, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        v.setOnClickPendingIntent(R.id.widget_quote, PendingIntent.getActivity(context, 3, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return v;
    }

    /** Today's quote: the same all day, the next one tomorrow. */
    private static JSONObject today(Context context) {
        try {
            JSONArray a = new JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", "[]"));
            if (a.length() == 0) return null;
            java.util.Calendar c = java.util.Calendar.getInstance();
            long day = (c.getTimeInMillis() + c.get(java.util.Calendar.ZONE_OFFSET) + c.get(java.util.Calendar.DST_OFFSET)) / 86400000L;
            return a.optJSONObject((int) (day % a.length()));
        } catch (Exception e) {
            return null;
        }
    }
}
