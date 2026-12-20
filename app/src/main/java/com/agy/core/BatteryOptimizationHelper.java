package com.agy.core;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;

/**
 * Queries and prompts once for Android Doze / battery optimization exemption so
 * background MCP server sockets and sidecars are not suspended prematurely.
 */
public final class BatteryOptimizationHelper {

    private static final String TAG = "BatteryOptHelper";
    private static final String PREFS_NAME = "agy_prefs";
    private static final String KEY_PROMPTED = "battery_opt_prompted";

    private BatteryOptimizationHelper() {
    }

    /** Returns true when Android Doze battery optimization is already disabled for this app. */
    public static boolean isIgnoringBatteryOptimizations(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isIgnoringBatteryOptimizations(context.getPackageName());
        } catch (Throwable t) {
            Log.w(TAG, "battery optimization query failed: " + t.getMessage());
            return true;
        }
    }

    /**
     * Prompts the user once (persisted in {@code agy_prefs}) to exempt Antigravity
     * from Android battery optimization if not already exempted.
     */
    public static void maybePromptOnce(Activity activity) {
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return;
        }
        if (isIgnoringBatteryOptimizations(activity)) {
            return;
        }
        SharedPreferences prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_PROMPTED, false)) {
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
            prefs.edit().putBoolean(KEY_PROMPTED, true).apply();
        } catch (Throwable e) {
            Log.w(TAG, "cannot launch battery optimization prompt: " + e.getMessage());
        }
    }
}
