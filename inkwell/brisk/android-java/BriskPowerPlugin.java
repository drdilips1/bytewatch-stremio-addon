package app.inkwell.books;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Audibrisk only (copied into the Android project by brisk/rebrand.mjs, never part of the shared
 * code): keep playing with the screen off. With the battery on "Optimized", Android won't let the
 * app pick its player back up from the background (after a part ends or a short network hiccup),
 * so the book stops a few minutes after the screen goes off. Asking Android to leave the app's
 * battery alone fixes that; the user is asked once, and can change it in Settings.
 */
@CapacitorPlugin(name = "BriskPower")
public class BriskPowerPlugin extends Plugin {

    private boolean free() {
        if (Build.VERSION.SDK_INT < 23) return true;
        PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getContext().getPackageName());
    }

    /** { free, torboxQueue }: battery left alone; the player opens torbox:// parts by itself. */
    @PluginMethod
    public void isFree(PluginCall call) {
        JSObject o = new JSObject();
        o.put("free", free());
        o.put("torboxQueue", true);
        call.resolve(o);
    }

    /** Android's own "Let the app always run in the background?" question. */
    @PluginMethod
    public void askFree(PluginCall call) {
        if (!free()) {
            Context c = getActivity() != null ? getActivity() : getContext();
            String pkg = getContext().getPackageName();
            if (!open(c, new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + pkg))))
                // Some phones hide that question: the app's own page, where Battery can be set.
                open(c, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)));
        }
        JSObject o = new JSObject();
        o.put("free", free());
        call.resolve(o);
    }

    /** The app's page in Android's settings (Battery: Unrestricted / Optimized). */
    @PluginMethod
    public void openAppSettings(PluginCall call) {
        Context c = getActivity() != null ? getActivity() : getContext();
        open(c, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getContext().getPackageName())));
        call.resolve();
    }

    private static boolean open(Context c, Intent i) {
        try {
            if (!(c instanceof android.app.Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
