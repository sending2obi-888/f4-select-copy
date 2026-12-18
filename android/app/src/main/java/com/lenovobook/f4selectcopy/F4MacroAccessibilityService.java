package com.lenovobook.f4selectcopy;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.InputMethod;
import android.annotation.TargetApi;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.SparseArray;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.SurroundingText;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * System-Wide Hardware Key Macro Engine for Lenovo Googlebook (Googlebook OS / Android 17 Desktop) v2.2.0.
 *
 * Execution Priority for F4 (Ctrl+A -> Ctrl+C -> Alt+V) & F5 (Alt+V):
 *   1. Built-in Shizuku Privileged Bridge (`ShizukuBridge`):
 *      1-tap authorization (zero Terminal needed). Runs `/system/bin/cmd input keycombination`
 *      directly through `system_server`'s InputManagerService (`uid 2000`), triggering 100% of
 *      Googlebook OS System UI global `Alt+V` shortcuts, CDK CRM, Chrome, and unfocused windows.
 *   2. Loopback OS Hardware `KeyInjectorDaemon` (`127.0.0.1:45454` via Wireless Debugging):
 *      Runs `/system/bin/cmd input keycombination` (`uid 2000`) when Shizuku is not installed.
 *   3. Zero-ADB Android 17 `AccessibilityInputConnection` (`FLAG_INPUT_METHOD_EDITOR`) + Multi-Display Tree:
 *      Dispatches in-window `KeyEvent` sequences (`flags = 0`, progressive `metaState`) + clipboard actions.
 */
public class F4MacroAccessibilityService extends AccessibilityService {

    private static volatile boolean sServiceConnected = false;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int suppressedKeyCode = -1;
    private int suppressedScanCode = -1;
    private boolean isRunningSequence = false;

    public static boolean isRunning() {
        return sServiceConnected;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        sServiceConnected = true;

        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info != null) {
                info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                        | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                        | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                        | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    info.flags |= AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR;
                }
                setServiceInfo(info);
            }
        } catch (Throwable ignored) {
        }

        KeyInjectorClient.pingAsync(null);
        MacroPrefs.notifyStateUpdated(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Focus and active InputConnection are queried on-demand when F4 or F5 is pressed (zero idle CPU drain).
    }

    @Override
    public void onInterrupt() {
        suppressedKeyCode = -1;
        suppressedScanCode = -1;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        sServiceConnected = false;
        suppressedKeyCode = -1;
        suppressedScanCode = -1;
        MacroPrefs.notifyStateUpdated(this);
        return super.onUnbind(intent);
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event == null) {
            return false;
        }

        int action = event.getAction();
        int keyCode = event.getKeyCode();
        int scanCode = event.getScanCode();

        // Capture any physical Googlebook key when user taps "Record Key" for F4 or F5
        int recordTarget = MacroPrefs.getRecordingTarget();
        if (recordTarget != MacroPrefs.RECORD_TARGET_NONE) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (MacroPrefs.isModifierOnlyKey(keyCode)) {
                    return false;
                }
                suppressedKeyCode = keyCode;
                suppressedScanCode = scanCode;
                MacroPrefs.setRecordingTarget(MacroPrefs.RECORD_TARGET_NONE);

                String recorded;
                String actionDesc;
                if (recordTarget == MacroPrefs.RECORD_TARGET_F5) {
                    MacroPrefs.setAltVTriggerKeyWithScanCode(
                            this,
                            keyCode,
                            scanCode,
                            event.isCtrlPressed(),
                            event.isAltPressed(),
                            event.isShiftPressed()
                    );
                    recorded = MacroPrefs.formatAltVTriggerLabel(this);
                    actionDesc = "Alt+V trigger";
                } else {
                    MacroPrefs.setTriggerKeyWithScanCode(
                            this,
                            keyCode,
                            scanCode,
                            event.isCtrlPressed(),
                            event.isAltPressed(),
                            event.isShiftPressed()
                    );
                    recorded = MacroPrefs.formatTriggerLabel(this);
                    actionDesc = "Select+Copy trigger";
                }
                MacroPrefs.notifyKeyObserved(
                        this,
                        "Recorded " + actionDesc + ": " + recorded + " (keyCode=" + keyCode + ", scanCode=" + scanCode + ")"
                );
                Toast.makeText(this, actionDesc + " updated to " + recorded, Toast.LENGTH_SHORT).show();
                return true;
            }
            if (action == KeyEvent.ACTION_UP
                    && (keyCode == suppressedKeyCode || (scanCode > 0 && scanCode == suppressedScanCode))) {
                suppressedKeyCode = -1;
                suppressedScanCode = -1;
                return true;
            }
            return false;
        }

        if (action == KeyEvent.ACTION_UP
                && ((suppressedKeyCode != -1 && keyCode == suppressedKeyCode)
                || (suppressedScanCode > 0 && scanCode == suppressedScanCode))) {
            suppressedKeyCode = -1;
            suppressedScanCode = -1;
            return true;
        }

        boolean matchesF4Sequence = MacroPrefs.matchesTriggerEvent(this, event);
        boolean matchesF5AltV = !matchesF4Sequence && MacroPrefs.matchesAltVTriggerEvent(this, event);

        if (!matchesF4Sequence && !matchesF5AltV) {
            return false;
        }

        if (MacroPrefs.isPassThroughInChrome(this) && isFocusedWindowChromeBrowser()) {
            return false;
        }

        if (action == KeyEvent.ACTION_DOWN) {
            suppressedKeyCode = keyCode;
            suppressedScanCode = scanCode;
            if (event.getRepeatCount() == 0 && !isRunningSequence) {
                if (matchesF5AltV) {
                    dispatchSystemWideAltVOnly();
                } else {
                    dispatchSystemWideMacro();
                }
            }
            return true;
        }

        return true;
    }

    /**
     * Standalone F5 -> Alt+V execution across ANY app & Googlebook OS System UI.
     */
    private void dispatchSystemWideAltVOnly() {
        isRunningSequence = true;
        final String trigLabel = MacroPrefs.formatAltVTriggerLabel(this);

        // Engine 1: Built-in Shizuku 1-Tap Bridge (`cmd input keycombination KEYCODE_ALT_LEFT KEYCODE_V`)
        if (ShizukuBridge.isReadyAndAuthorized()) {
            ShizukuBridge.tryRunAltVAsync(ok -> {
                if (ok) {
                    notifyInternalAltVListeners("f5-standalone");
                    try {
                        MacroPrefs.recordExecution(this, "shizuku-f5-altv");
                        if (MacroPrefs.isToastFeedback(this)) {
                            Toast.makeText(this, trigLabel + " → Alt+V (OS)", Toast.LENGTH_SHORT).show();
                        }
                    } finally {
                        isRunningSequence = false;
                    }
                    return;
                }
                tryDaemonThenFallbackAltV(trigLabel);
            });
            return;
        }

        tryDaemonThenFallbackAltV(trigLabel);
    }

    private void tryDaemonThenFallbackAltV(final String trigLabel) {
        // Engine 2: Wireless Debugging Loopback KeyInjectorDaemon (`127.0.0.1:45454`)
        KeyInjectorClient.tryRunAltVOnlyAsync(handledByDaemon -> {
            if (handledByDaemon) {
                notifyInternalAltVListeners("f5-standalone");
                try {
                    MacroPrefs.recordExecution(this, "daemon-f5-altv");
                    if (MacroPrefs.isToastFeedback(this)) {
                        Toast.makeText(this, trigLabel + " → Alt+V (OS)", Toast.LENGTH_SHORT).show();
                    }
                } finally {
                    isRunningSequence = false;
                }
                return;
            }

            // Engine 3: Zero-ADB AccessibilityInputConnection + Multi-Display UI Shortcut Fallback
            try {
                boolean sentAltVKey = false;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    sentAltVKey = Api33InputBridge.performAltV(F4MacroAccessibilityService.this);
                }
                boolean clickedUi = false;
                if (!sentAltVKey) {
                    clickedUi = clickAltVShortcutAcrossDisplays();
                }
                notifyInternalAltVListeners("f5-standalone");
                MacroPrefs.recordExecution(
                        this,
                        sentAltVKey ? "a11y-ic-f5-altv" : "a11y-ui-f5-altv"
                );
                if (MacroPrefs.isToastFeedback(this)) {
                    if (ShizukuBridge.isBinderAlive() && !ShizukuBridge.isReadyAndAuthorized()) {
                        Toast.makeText(
                                this,
                                "Open F4 & F5 Macro and tap 'Authorize Shizuku' so OS-wide Alt+V can fire!",
                                Toast.LENGTH_LONG
                        ).show();
                    } else if (sentAltVKey || clickedUi) {
                        Toast.makeText(this, trigLabel + " → Alt+V (in-window)", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(
                                this,
                                "For global Googlebook OS Alt+V: open F4 & F5 Macro and connect Shizuku or Wireless Debugging",
                                Toast.LENGTH_LONG
                        ).show();
                    }
                }
            } finally {
                isRunningSequence = false;
            }
        });
    }

    private void dispatchSystemWideMacro() {
        isRunningSequence = true;
        final int delayMs = MacroPrefs.getStepDelayMs(this);
        final boolean runAltV = MacroPrefs.isEnableAltV(this);

        // Engine 1: Built-in Shizuku 1-Tap Bridge (`cmd input keycombination`)
        if (ShizukuBridge.isReadyAndAuthorized()) {
            ShizukuBridge.tryRunFullMacroAsync(delayMs, runAltV, ok -> {
                if (ok) {
                    if (runAltV) {
                        notifyInternalAltVListeners("f4-step3");
                    }
                    finishSequence(
                            true,
                            runAltV,
                            -1,
                            runAltV ? "shizuku-3step" : "shizuku-2step"
                    );
                    return;
                }
                tryDaemonThenNativeMacro(delayMs, runAltV);
            });
            return;
        }

        tryDaemonThenNativeMacro(delayMs, runAltV);
    }

    private void tryDaemonThenNativeMacro(final int delayMs, final boolean runAltV) {
        // Engine 2: Wireless Debugging KeyInjectorDaemon (`127.0.0.1:45454`)
        KeyInjectorClient.tryRunMacroAsync(delayMs, runAltV, handledByDaemon -> {
            if (handledByDaemon) {
                if (runAltV) {
                    notifyInternalAltVListeners("f4-step3");
                }
                finishSequence(
                        true,
                        runAltV,
                        -1,
                        runAltV ? "daemon-3step" : "daemon-2step"
                );
                return;
            }

            // Engine 3: Zero-ADB Native Googlebook OS Engine (AccessibilityInputConnection + Multi-Display Tree)
            executeNativeGooglebookSequence(delayMs, runAltV);
        });
    }

    private void executeNativeGooglebookSequence(final int delayMs, final boolean runAltV) {
        final boolean hasIc = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && Api33InputBridge.hasActiveInputConnection(this);
        final AccessibilityNodeInfo targetNode = findActiveEditableOrFocusedTextNode();

        if (!hasIc && targetNode == null) {
            if (runAltV && clickAltVShortcutAcrossDisplays()) {
                notifyInternalAltVListeners("f4-step3");
                finishSequence(false, true, 0, "googlebook-a11y-altv");
                return;
            }
            isRunningSequence = false;
            if (MacroPrefs.isToastFeedback(this)) {
                Toast.makeText(
                        this,
                        "F4 Macro: Focus a text field or connect Shizuku in F4 & F5 Macro for global OS keystrokes",
                        Toast.LENGTH_SHORT
                ).show();
            }
            return;
        }

        final String preCopyClipboard = readCurrentClipboardText();
        final boolean isPasswordField = targetNode != null && targetNode.isPassword();

        CharSequence nodeRawText = extractActualText(targetNode);
        String initialSnapshot = nodeRawText != null ? nodeRawText.toString() : "";
        if (initialSnapshot.isEmpty() && hasIc && !isPasswordField) {
            initialSnapshot = Api33InputBridge.readAllSurroundingText(this);
        }

        // ACTION 1: Ctrl + A (Select All in active Googlebook window)
        if (hasIc) {
            Api33InputBridge.performSelectAll(this);
        }
        if (!hasIc && targetNode != null && !initialSnapshot.isEmpty()) {
            Bundle selectionArgs = new Bundle();
            selectionArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0);
            selectionArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, initialSnapshot.length());
            targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selectionArgs);
        }

        final String fallbackInitialSnapshot = initialSnapshot;

        // ACTION 2: Ctrl + C (Copy after configured sequence pause)
        mainHandler.postDelayed(() -> {
            String selectedSnapshot = "";
            if (hasIc && !isPasswordField) {
                selectedSnapshot = Api33InputBridge.readSelectedOrAllText(F4MacroAccessibilityService.this);
            }
            if (selectedSnapshot.isEmpty()) {
                selectedSnapshot = fallbackInitialSnapshot;
            }

            boolean copiedActionDispatched = false;
            if (hasIc) {
                copiedActionDispatched = Api33InputBridge.performCopy(
                        F4MacroAccessibilityService.this,
                        preCopyClipboard
                );
            }
            if (targetNode != null) {
                targetNode.refresh();
                if (!copiedActionDispatched) {
                    copiedActionDispatched = targetNode.performAction(AccessibilityNodeInfo.ACTION_COPY);
                }
            }

            final String finalSnapshot = selectedSnapshot;
            final boolean actionSent = copiedActionDispatched;

            // Allow 20ms for async WebView / Chrome / CRM IPC clipboard commit, then verify clipboard
            mainHandler.postDelayed(() -> {
                String postClip = readCurrentClipboardText();
                boolean clipboardUpdated = !postClip.isEmpty()
                        && (!TextUtils.equals(postClip, preCopyClipboard)
                        || TextUtils.equals(postClip, finalSnapshot));

                if (!clipboardUpdated && !isPasswordField && !finalSnapshot.isEmpty()) {
                    writeClipboardText(finalSnapshot);
                    postClip = finalSnapshot;
                    clipboardUpdated = true;
                }

                final boolean didCopy = clipboardUpdated || actionSent;
                final int copiedLen = !postClip.isEmpty() ? postClip.length() : finalSnapshot.length();

                if (!runAltV) {
                    finishSequence(
                            didCopy,
                            false,
                            copiedLen,
                            hasIc ? "googlebook-ic-2step" : "googlebook-a11y-2step"
                    );
                    return;
                }

                // ACTION 3: Alt + V (after configured sequence pause)
                mainHandler.postDelayed(() -> {
                    try {
                        boolean sentAltVKey = false;
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            sentAltVKey = Api33InputBridge.performAltV(F4MacroAccessibilityService.this);
                        }
                        if (!sentAltVKey) {
                            clickAltVShortcutAcrossDisplays();
                        }
                        notifyInternalAltVListeners("f4-step3");
                        finishSequence(
                                didCopy,
                                true,
                                copiedLen,
                                sentAltVKey ? "googlebook-ic-3step" : "googlebook-a11y-3step"
                        );
                    } finally {
                        isRunningSequence = false;
                    }
                }, Math.max(25, delayMs));
            }, 20);
        }, Math.max(0, delayMs));
    }

    private void finishSequence(boolean didCopy, boolean didAltV, int charCount, String engineName) {
        try {
            MacroPrefs.recordExecution(this, engineName);
            String trig = MacroPrefs.formatTriggerLabel(this);
            if (MacroPrefs.isToastFeedback(this)) {
                String countSuffix = charCount >= 0 ? " (" + charCount + " chars)" : "";
                String msg;
                if (didCopy && didAltV) {
                    msg = trig + " → Ctrl+A, Ctrl+C" + countSuffix + " & Alt+V";
                } else if (didCopy) {
                    msg = trig + " → Ctrl+A & Ctrl+C" + countSuffix;
                } else {
                    msg = didAltV ? trig + " → Ctrl+A & Alt+V" : trig + " → Ctrl+A";
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            }
        } finally {
            isRunningSequence = false;
        }
    }

    private void notifyInternalAltVListeners(String source) {
        Intent altVIntent = new Intent(MacroPrefs.ACTION_ALT_V_TRIGGERED);
        altVIntent.setPackage(getPackageName());
        altVIntent.putExtra(MacroPrefs.EXTRA_ALT_V_SOURCE, source);
        sendBroadcast(altVIntent);
    }

    private String readCurrentClipboardText() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                ClipData clip = cm.getPrimaryClip();
                if (clip != null && clip.getItemCount() > 0) {
                    CharSequence cs = clip.getItemAt(0).coerceToText(this);
                    return cs != null ? cs.toString() : "";
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private void writeClipboardText(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("F4 Select & Copy", text));
            }
        } catch (Throwable ignored) {
        }
    }

    private boolean isFocusedWindowChromeBrowser() {
        for (AccessibilityWindowInfo win : getAllInteractiveWindows()) {
            if (win.isFocused() || win.isActive()) {
                AccessibilityNodeInfo root = win.getRoot();
                if (root != null && root.getPackageName() != null) {
                    String pkg = root.getPackageName().toString();
                    if ("com.android.chrome".equals(pkg)
                            || "com.chrome.beta".equals(pkg)
                            || "com.chrome.dev".equals(pkg)
                            || "com.chrome.canary".equals(pkg)) {
                        return true;
                    }
                }
            }
        }
        AccessibilityNodeInfo activeRoot = getRootInActiveWindow();
        if (activeRoot != null && activeRoot.getPackageName() != null) {
            String pkg = activeRoot.getPackageName().toString();
            return pkg.startsWith("com.android.chrome") || pkg.startsWith("com.chrome.");
        }
        return false;
    }

    private List<AccessibilityWindowInfo> getAllInteractiveWindows() {
        List<AccessibilityWindowInfo> result = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                SparseArray<List<AccessibilityWindowInfo>> byDisplay = getWindowsOnAllDisplays();
                if (byDisplay != null) {
                    for (int i = 0; i < byDisplay.size(); i++) {
                        List<AccessibilityWindowInfo> list = byDisplay.valueAt(i);
                        if (list != null) {
                            result.addAll(list);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (result.isEmpty()) {
            List<AccessibilityWindowInfo> fallback = getWindows();
            if (fallback != null) {
                result.addAll(fallback);
            }
        }
        return result;
    }

    private boolean clickAltVShortcutAcrossDisplays() {
        for (AccessibilityWindowInfo win : getAllInteractiveWindows()) {
            if (win.isFocused() || win.isActive()) {
                AccessibilityNodeInfo root = win.getRoot();
                if (root != null && clickAltVShortcutNode(root)) {
                    return true;
                }
            }
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        return root != null && clickAltVShortcutNode(root);
    }

    private boolean clickAltVShortcutNode(AccessibilityNodeInfo node) {
        if (node == null) return false;
        CharSequence desc = node.getContentDescription();
        CharSequence tip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? node.getTooltipText() : null;
        String combined = ((desc != null ? desc.toString() : "") + " " + (tip != null ? tip.toString() : "")).toLowerCase();
        if ((combined.contains("alt+v") || combined.contains("alt + v")) && node.isClickable()) {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            if (clickAltVShortcutNode(node.getChild(i))) {
                return true;
            }
        }
        return false;
    }

    private static CharSequence extractActualText(AccessibilityNodeInfo node) {
        if (node == null) return "";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && node.isShowingHintText()) {
            return "";
        }
        CharSequence t = node.getText();
        return t != null ? t : "";
    }

    private static boolean supportsTextSelectionOrEditable(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (node.isEditable()) return true;
        List<AccessibilityNodeInfo.AccessibilityAction> actions = node.getActionList();
        if (actions != null) {
            for (AccessibilityNodeInfo.AccessibilityAction act : actions) {
                int id = act.getId();
                if (id == AccessibilityNodeInfo.ACTION_SET_SELECTION
                        || id == AccessibilityNodeInfo.ACTION_SET_TEXT
                        || id == AccessibilityNodeInfo.ACTION_PASTE
                        || id == AccessibilityNodeInfo.ACTION_COPY) {
                    return true;
                }
            }
        }
        return false;
    }

    private AccessibilityNodeInfo findActiveEditableOrFocusedTextNode() {
        AccessibilityNodeInfo directFocus = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (directFocus != null) {
            if (supportsTextSelectionOrEditable(directFocus)) {
                return directFocus;
            }
            AccessibilityNodeInfo inner = searchEditableOrFocused(directFocus);
            return inner != null ? inner : directFocus;
        }

        List<AccessibilityWindowInfo> allWindows = getAllInteractiveWindows();
        for (int pass = 0; pass < 2; pass++) {
            for (AccessibilityWindowInfo win : allWindows) {
                boolean match = (pass == 0) ? win.isFocused() : win.isActive();
                if (!match) continue;
                AccessibilityNodeInfo root = win.getRoot();
                if (root != null) {
                    AccessibilityNodeInfo focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                    if (focus != null && supportsTextSelectionOrEditable(focus)) {
                        return focus;
                    }
                    AccessibilityNodeInfo candidate = searchEditableOrFocused(root);
                    if (candidate != null) return candidate;
                    if (focus != null) return focus;
                }
            }
        }

        AccessibilityNodeInfo activeRoot = getRootInActiveWindow();
        if (activeRoot != null) {
            AccessibilityNodeInfo rootInputFocus = activeRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (rootInputFocus != null && supportsTextSelectionOrEditable(rootInputFocus)) {
                return rootInputFocus;
            }
            AccessibilityNodeInfo found = searchEditableOrFocused(activeRoot);
            if (found != null) {
                return found;
            }
        }

        return null;
    }

    private AccessibilityNodeInfo searchEditableOrFocused(AccessibilityNodeInfo node) {
        if (node == null) return null;
        int count = node.getChildCount();
        AccessibilityNodeInfo fallbackEditable = null;
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                AccessibilityNodeInfo hit = searchEditableOrFocused(child);
                if (hit != null) {
                    if (hit.isFocused()) return hit;
                    if (fallbackEditable == null) fallbackEditable = hit;
                }
            }
        }
        if (node.isFocused() && (supportsTextSelectionOrEditable(node) || node.getText() != null)) {
            return node;
        }
        if (fallbackEditable != null) {
            return fallbackEditable;
        }
        if (supportsTextSelectionOrEditable(node)) {
            return node;
        }
        return null;
    }

    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private static final class Api33InputBridge {

        private Api33InputBridge() {}

        static InputMethod.AccessibilityInputConnection getConnection(AccessibilityService service) {
            try {
                InputMethod im = service.getInputMethod();
                return im != null ? im.getCurrentInputConnection() : null;
            } catch (Throwable t) {
                return null;
            }
        }

        static boolean hasActiveInputConnection(AccessibilityService service) {
            return getConnection(service) != null;
        }

        static void performSelectAll(AccessibilityService service) {
            InputMethod.AccessibilityInputConnection ic = getConnection(service);
            if (ic == null) return;
            try {
                sendModifierKeyCombo(
                        ic,
                        KeyEvent.KEYCODE_CTRL_LEFT,
                        KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON,
                        KeyEvent.KEYCODE_A
                );
                ic.performContextMenuAction(android.R.id.selectAll);
            } catch (Throwable ignored) {
            }
        }

        static boolean performCopy(F4MacroAccessibilityService service, String preCopyClipboard) {
            InputMethod.AccessibilityInputConnection ic = getConnection(service);
            if (ic == null) return false;
            try {
                sendModifierKeyCombo(
                        ic,
                        KeyEvent.KEYCODE_CTRL_LEFT,
                        KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON,
                        KeyEvent.KEYCODE_C
                );
                String currentClip = service.readCurrentClipboardText();
                if (TextUtils.equals(currentClip, preCopyClipboard)) {
                    ic.performContextMenuAction(android.R.id.copy);
                }
                return true;
            } catch (Throwable t) {
                return false;
            }
        }

        static boolean performAltV(AccessibilityService service) {
            InputMethod.AccessibilityInputConnection ic = getConnection(service);
            if (ic == null) return false;
            try {
                sendModifierKeyCombo(
                        ic,
                        KeyEvent.KEYCODE_ALT_LEFT,
                        KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON,
                        KeyEvent.KEYCODE_V
                );
                return true;
            } catch (Throwable t) {
                return false;
            }
        }

        static String readAllSurroundingText(AccessibilityService service) {
            InputMethod.AccessibilityInputConnection ic = getConnection(service);
            if (ic == null) return "";
            try {
                SurroundingText st = ic.getSurroundingText(100000, 100000, 0);
                if (st != null && st.getText() != null) {
                    return st.getText().toString();
                }
            } catch (Throwable ignored) {
            }
            return "";
        }

        static String readSelectedOrAllText(AccessibilityService service) {
            InputMethod.AccessibilityInputConnection ic = getConnection(service);
            if (ic == null) return "";
            try {
                SurroundingText st = ic.getSurroundingText(100000, 100000, 0);
                if (st != null && st.getText() != null) {
                    CharSequence full = st.getText();
                    int selStart = Math.max(0, Math.min(st.getSelectionStart(), st.getSelectionEnd()));
                    int selEnd = Math.min(full.length(), Math.max(st.getSelectionStart(), st.getSelectionEnd()));
                    if (selEnd > selStart) {
                        return full.subSequence(selStart, selEnd).toString();
                    }
                    return full.toString();
                }
            } catch (Throwable ignored) {
            }
            return "";
        }

        /**
         * Matches proven Googlebook ImeKeyDispatcher sequence (`flags = 0`, same `downTime`,
         * `+10ms` keyUp, `+15ms` modUp).
         */
        private static void sendModifierKeyCombo(
                InputMethod.AccessibilityInputConnection ic,
                int modifierKeyCode,
                int modifierMeta,
                int targetKeyCode) {
            long downTime = SystemClock.uptimeMillis();
            ic.sendKeyEvent(new KeyEvent(
                    downTime, downTime, KeyEvent.ACTION_DOWN,
                    modifierKeyCode, 0, modifierMeta,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                    0, InputDevice.SOURCE_KEYBOARD
            ));
            ic.sendKeyEvent(new KeyEvent(
                    downTime, downTime, KeyEvent.ACTION_DOWN,
                    targetKeyCode, 0, modifierMeta,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                    0, InputDevice.SOURCE_KEYBOARD
            ));
            ic.sendKeyEvent(new KeyEvent(
                    downTime, downTime + 10L, KeyEvent.ACTION_UP,
                    targetKeyCode, 0, modifierMeta,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                    0, InputDevice.SOURCE_KEYBOARD
            ));
            ic.sendKeyEvent(new KeyEvent(
                    downTime, downTime + 15L, KeyEvent.ACTION_UP,
                    modifierKeyCode, 0, 0,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                    0, InputDevice.SOURCE_KEYBOARD
            ));
        }
    }
}
