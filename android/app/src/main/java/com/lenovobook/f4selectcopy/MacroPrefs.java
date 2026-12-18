package com.lenovobook.f4selectcopy;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.KeyEvent;

public final class MacroPrefs {
    public static final String PREFS_NAME = "f4_select_copy_prefs";
    public static final String ACTION_STATE_UPDATED = "com.lenovobook.f4selectcopy.ACTION_STATE_UPDATED";
    public static final String ACTION_ALT_V_TRIGGERED = "com.lenovobook.f4selectcopy.ACTION_ALT_V_TRIGGERED";
    public static final String ACTION_KEY_OBSERVED = "com.lenovobook.f4selectcopy.ACTION_KEY_OBSERVED";
    public static final String EXTRA_KEY_LABEL = "extra_key_label";
    public static final String EXTRA_ALT_V_SOURCE = "extra_alt_v_source";

    public static final int RECORD_TARGET_NONE = 0;
    public static final int RECORD_TARGET_F4 = 1;
    public static final int RECORD_TARGET_F5 = 2;

    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_ENABLE_ALT_V = "enable_alt_v";
    private static final String KEY_ENABLE_F5_ALT_V = "enable_f5_alt_v";
    private static final String KEY_PASS_THROUGH_CHROME = "pass_through_chrome";

    private static final String KEY_TRIGGER_KEYCODE = "trigger_keycode";
    private static final String KEY_TRIGGER_SCANCODE = "trigger_scancode";
    private static final String KEY_REQUIRE_CTRL = "require_ctrl";
    private static final String KEY_REQUIRE_ALT = "require_alt";
    private static final String KEY_REQUIRE_SHIFT = "require_shift";

    private static final String KEY_ALTV_TRIGGER_KEYCODE = "altv_trigger_keycode";
    private static final String KEY_ALTV_TRIGGER_SCANCODE = "altv_trigger_scancode";
    private static final String KEY_ALTV_REQUIRE_CTRL = "altv_require_ctrl";
    private static final String KEY_ALTV_REQUIRE_ALT = "altv_require_alt";
    private static final String KEY_ALTV_REQUIRE_SHIFT = "altv_require_shift";

    private static final String KEY_STEP_DELAY_MS = "step_delay_ms";
    private static final String KEY_TOAST_FEEDBACK = "toast_feedback";
    private static final String KEY_RUN_COUNT = "run_count";
    private static final String KEY_LAST_RUN_TS = "last_run_ts";
    private static final String KEY_LAST_ENGINE = "last_engine";

    private static volatile int sRecordingTarget = RECORD_TARGET_NONE;

    private MacroPrefs() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isRecordingKey() {
        return sRecordingTarget != RECORD_TARGET_NONE;
    }

    public static int getRecordingTarget() {
        return sRecordingTarget;
    }

    public static void setRecordingTarget(int target) {
        sRecordingTarget = target;
    }

    public static void setRecordingKey(boolean recording) {
        sRecordingTarget = recording ? RECORD_TARGET_F4 : RECORD_TARGET_NONE;
    }

    public static boolean isEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply();
        notifyStateUpdated(ctx);
    }

    public static boolean isEnableAltV(Context ctx) {
        return prefs(ctx).getBoolean(KEY_ENABLE_ALT_V, true);
    }

    public static void setEnableAltV(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_ENABLE_ALT_V, enabled).apply();
        notifyStateUpdated(ctx);
    }

    public static boolean isF5AltVEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_ENABLE_F5_ALT_V, true);
    }

    public static void setF5AltVEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_ENABLE_F5_ALT_V, enabled).apply();
        notifyStateUpdated(ctx);
    }

    public static boolean isPassThroughInChrome(Context ctx) {
        return prefs(ctx).getBoolean(KEY_PASS_THROUGH_CHROME, false);
    }

    public static void setPassThroughInChrome(Context ctx, boolean passThrough) {
        prefs(ctx).edit().putBoolean(KEY_PASS_THROUGH_CHROME, passThrough).apply();
        notifyStateUpdated(ctx);
    }

    public static int getTriggerKeyCode(Context ctx) {
        return prefs(ctx).getInt(KEY_TRIGGER_KEYCODE, KeyEvent.KEYCODE_F4);
    }

    public static int getTriggerScanCode(Context ctx) {
        return prefs(ctx).getInt(KEY_TRIGGER_SCANCODE, 0);
    }

    public static boolean isRequireCtrl(Context ctx) {
        return prefs(ctx).getBoolean(KEY_REQUIRE_CTRL, false);
    }

    public static boolean isRequireAlt(Context ctx) {
        return prefs(ctx).getBoolean(KEY_REQUIRE_ALT, false);
    }

    public static boolean isRequireShift(Context ctx) {
        return prefs(ctx).getBoolean(KEY_REQUIRE_SHIFT, false);
    }

    public static void setTriggerKey(
            Context ctx,
            int keyCode,
            boolean requireCtrl,
            boolean requireAlt,
            boolean requireShift) {
        setTriggerKeyWithScanCode(ctx, keyCode, 0, requireCtrl, requireAlt, requireShift);
    }

    public static void setTriggerKeyWithScanCode(
            Context ctx,
            int keyCode,
            int scanCode,
            boolean requireCtrl,
            boolean requireAlt,
            boolean requireShift) {
        prefs(ctx).edit()
                .putInt(KEY_TRIGGER_KEYCODE, keyCode)
                .putInt(KEY_TRIGGER_SCANCODE, keyCode == KeyEvent.KEYCODE_UNKNOWN ? scanCode : 0)
                .putBoolean(KEY_REQUIRE_CTRL, requireCtrl)
                .putBoolean(KEY_REQUIRE_ALT, requireAlt)
                .putBoolean(KEY_REQUIRE_SHIFT, requireShift)
                .apply();
        notifyStateUpdated(ctx);
    }

    public static void resetTriggerToF4(Context ctx) {
        setTriggerKeyWithScanCode(ctx, KeyEvent.KEYCODE_F4, 0, false, false, false);
    }

    // F5 -> Alt+V standalone hotkey configuration
    public static int getAltVTriggerKeyCode(Context ctx) {
        return prefs(ctx).getInt(KEY_ALTV_TRIGGER_KEYCODE, KeyEvent.KEYCODE_F5);
    }

    public static int getAltVTriggerScanCode(Context ctx) {
        return prefs(ctx).getInt(KEY_ALTV_TRIGGER_SCANCODE, 0);
    }

    public static boolean isAltVRequireCtrl(Context ctx) {
        return prefs(ctx).getBoolean(KEY_ALTV_REQUIRE_CTRL, false);
    }

    public static boolean isAltVRequireAlt(Context ctx) {
        return prefs(ctx).getBoolean(KEY_ALTV_REQUIRE_ALT, false);
    }

    public static boolean isAltVRequireShift(Context ctx) {
        return prefs(ctx).getBoolean(KEY_ALTV_REQUIRE_SHIFT, false);
    }

    public static void setAltVTriggerKeyWithScanCode(
            Context ctx,
            int keyCode,
            int scanCode,
            boolean requireCtrl,
            boolean requireAlt,
            boolean requireShift) {
        prefs(ctx).edit()
                .putInt(KEY_ALTV_TRIGGER_KEYCODE, keyCode)
                .putInt(KEY_ALTV_TRIGGER_SCANCODE, keyCode == KeyEvent.KEYCODE_UNKNOWN ? scanCode : 0)
                .putBoolean(KEY_ALTV_REQUIRE_CTRL, requireCtrl)
                .putBoolean(KEY_ALTV_REQUIRE_ALT, requireAlt)
                .putBoolean(KEY_ALTV_REQUIRE_SHIFT, requireShift)
                .apply();
        notifyStateUpdated(ctx);
    }

    public static void resetAltVTriggerToF5(Context ctx) {
        setAltVTriggerKeyWithScanCode(ctx, KeyEvent.KEYCODE_F5, 0, false, false, false);
    }

    public static int getStepDelayMs(Context ctx) {
        return prefs(ctx).getInt(KEY_STEP_DELAY_MS, 40);
    }

    public static void setStepDelayMs(Context ctx, int delayMs) {
        int clamped = Math.max(0, Math.min(250, delayMs));
        prefs(ctx).edit().putInt(KEY_STEP_DELAY_MS, clamped).apply();
        notifyStateUpdated(ctx);
    }

    public static boolean isToastFeedback(Context ctx) {
        return prefs(ctx).getBoolean(KEY_TOAST_FEEDBACK, true);
    }

    public static void setToastFeedback(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_TOAST_FEEDBACK, enabled).apply();
        notifyStateUpdated(ctx);
    }

    public static int getRunCount(Context ctx) {
        return prefs(ctx).getInt(KEY_RUN_COUNT, 0);
    }

    public static long getLastRunTimestamp(Context ctx) {
        return prefs(ctx).getLong(KEY_LAST_RUN_TS, 0L);
    }

    public static String getLastEngine(Context ctx) {
        return prefs(ctx).getString(KEY_LAST_ENGINE, "");
    }

    public static void recordExecution(Context ctx, String engine) {
        SharedPreferences p = prefs(ctx);
        int next = p.getInt(KEY_RUN_COUNT, 0) + 1;
        p.edit()
                .putInt(KEY_RUN_COUNT, next)
                .putLong(KEY_LAST_RUN_TS, System.currentTimeMillis())
                .putString(KEY_LAST_ENGINE, engine)
                .apply();
        notifyStateUpdated(ctx);
    }

    public static boolean isModifierOnlyKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_CTRL_LEFT
                || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT
                || keyCode == KeyEvent.KEYCODE_SHIFT_LEFT
                || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT
                || keyCode == KeyEvent.KEYCODE_ALT_LEFT
                || keyCode == KeyEvent.KEYCODE_ALT_RIGHT
                || keyCode == KeyEvent.KEYCODE_META_LEFT
                || keyCode == KeyEvent.KEYCODE_META_RIGHT
                || keyCode == KeyEvent.KEYCODE_FUNCTION;
    }

    public static boolean matchesTriggerEvent(Context ctx, KeyEvent event) {
        if (!isEnabled(ctx) || event == null) return false;
        int expectedKey = getTriggerKeyCode(ctx);
        int expectedScan = getTriggerScanCode(ctx);
        if (expectedKey != KeyEvent.KEYCODE_UNKNOWN) {
            if (event.getKeyCode() != expectedKey) return false;
        } else if (expectedScan > 0) {
            if (event.getScanCode() != expectedScan) return false;
        } else {
            return false;
        }
        if (event.isCtrlPressed() != isRequireCtrl(ctx)) return false;
        if (event.isAltPressed() != isRequireAlt(ctx)) return false;
        if (event.isShiftPressed() != isRequireShift(ctx)) return false;
        return true;
    }

    public static boolean matchesAltVTriggerEvent(Context ctx, KeyEvent event) {
        if (!isEnabled(ctx) || !isF5AltVEnabled(ctx) || event == null) return false;
        int expectedKey = getAltVTriggerKeyCode(ctx);
        int expectedScan = getAltVTriggerScanCode(ctx);
        if (expectedKey != KeyEvent.KEYCODE_UNKNOWN) {
            if (event.getKeyCode() != expectedKey) return false;
        } else if (expectedScan > 0) {
            if (event.getScanCode() != expectedScan) return false;
        } else {
            return false;
        }
        if (event.isCtrlPressed() != isAltVRequireCtrl(ctx)) return false;
        if (event.isAltPressed() != isAltVRequireAlt(ctx)) return false;
        if (event.isShiftPressed() != isAltVRequireShift(ctx)) return false;
        return true;
    }

    public static String formatKeyCodeName(int keyCode) {
        String raw = KeyEvent.keyCodeToString(keyCode);
        if (raw == null) return "KEY_" + keyCode;
        if (raw.startsWith("KEYCODE_")) {
            return raw.substring("KEYCODE_".length());
        }
        return raw;
    }

    public static String formatTriggerLabel(Context ctx) {
        StringBuilder sb = new StringBuilder();
        if (isRequireCtrl(ctx)) sb.append("Ctrl+");
        if (isRequireAlt(ctx)) sb.append("Alt+");
        if (isRequireShift(ctx)) sb.append("Shift+");
        int kc = getTriggerKeyCode(ctx);
        int sc = getTriggerScanCode(ctx);
        if (kc == KeyEvent.KEYCODE_UNKNOWN && sc > 0) {
            sb.append("SCAN_").append(sc);
        } else {
            sb.append(formatKeyCodeName(kc));
        }
        return sb.toString();
    }

    public static String formatAltVTriggerLabel(Context ctx) {
        StringBuilder sb = new StringBuilder();
        if (isAltVRequireCtrl(ctx)) sb.append("Ctrl+");
        if (isAltVRequireAlt(ctx)) sb.append("Alt+");
        if (isAltVRequireShift(ctx)) sb.append("Shift+");
        int kc = getAltVTriggerKeyCode(ctx);
        int sc = getAltVTriggerScanCode(ctx);
        if (kc == KeyEvent.KEYCODE_UNKNOWN && sc > 0) {
            sb.append("SCAN_").append(sc);
        } else {
            sb.append(formatKeyCodeName(kc));
        }
        return sb.toString();
    }

    public static boolean isAccessibilityServiceEnabled(Context ctx) {
        ComponentName expected = new ComponentName(ctx, F4MacroAccessibilityService.class);
        String enabledServices = Settings.Secure.getString(
                ctx.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        );
        if (TextUtils.isEmpty(enabledServices)) return false;
        TextUtils.SimpleStringSplitter splitter = new TextUtils.SimpleStringSplitter(':');
        splitter.setString(enabledServices);
        while (splitter.hasNext()) {
            String componentStr = splitter.next();
            ComponentName enabled = ComponentName.unflattenFromString(componentStr);
            if (enabled != null && enabled.equals(expected)) {
                return true;
            }
        }
        return false;
    }

    public static void notifyStateUpdated(Context ctx) {
        Intent intent = new Intent(ACTION_STATE_UPDATED);
        intent.setPackage(ctx.getPackageName());
        ctx.getApplicationContext().sendBroadcast(intent);
    }

    public static void notifyKeyObserved(Context ctx, String label) {
        Intent intent = new Intent(ACTION_KEY_OBSERVED);
        intent.setPackage(ctx.getPackageName());
        intent.putExtra(EXTRA_KEY_LABEL, label);
        ctx.getApplicationContext().sendBroadcast(intent);
    }
}
