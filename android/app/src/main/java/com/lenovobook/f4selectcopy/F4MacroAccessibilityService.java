package com.lenovobook.f4selectcopy;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;

import java.util.List;

/**
 * Primary System-Wide Hardware Key Macro Service for Android & Lenovo Chromebook (ARCVM).
 *
 * Intercepts physical F4 presses via flagRequestFilterKeyEvents and performs:
 *   Action 1: Select All (Ctrl+A equivalent via ACTION_SET_SELECTION 0..length)
 *   Action 2: Copy (Ctrl+C equivalent via ACTION_COPY + shared ChromeOS clipboard fallback)
 * in whichever active text window currently holds input focus.
 */
public class F4MacroAccessibilityService extends AccessibilityService {

    private static volatile boolean sServiceConnected = false;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int suppressedKeyCode = -1;
    private boolean isRunningSequence = false;

    public static boolean isRunning() {
        return sServiceConnected;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        sServiceConnected = true;
        MacroPrefs.notifyStateUpdated(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Focus lookup is performed on-demand when F4 is pressed so there is zero background CPU drain.
    }

    @Override
    public void onInterrupt() {
        suppressedKeyCode = -1;
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        sServiceConnected = false;
        suppressedKeyCode = -1;
        MacroPrefs.notifyStateUpdated(this);
        return super.onUnbind(intent);
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event == null || MacroPrefs.isRecordingKey()) {
            return false;
        }

        int action = event.getAction();
        int keyCode = event.getKeyCode();

        if (action == KeyEvent.ACTION_UP && keyCode == suppressedKeyCode) {
            suppressedKeyCode = -1;
            return true;
        }

        if (!MacroPrefs.matchesTriggerEvent(this, event)) {
            return false;
        }

        if (action == KeyEvent.ACTION_DOWN) {
            suppressedKeyCode = keyCode;
            if (event.getRepeatCount() == 0 && !isRunningSequence) {
                executeSelectAllThenCopy();
            }
            return true;
        }

        return true;
    }

    private void executeSelectAllThenCopy() {
        AccessibilityNodeInfo target = findActiveEditableOrFocusedTextNode();
        if (target == null) {
            if (MacroPrefs.isToastFeedback(this)) {
                Toast.makeText(this, "F4 Macro: No active text box focused", Toast.LENGTH_SHORT).show();
            }
            return;
        }

        isRunningSequence = true;

        CharSequence rawText = extractActualText(target);
        final String snapshotText = rawText != null ? rawText.toString() : "";
        int textLength = snapshotText.length();

        // Action 1: Ctrl+A (Select All in active text node)
        if (textLength > 0) {
            Bundle selectionArgs = new Bundle();
            selectionArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0);
            selectionArgs.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, textLength);
            target.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selectionArgs);
        }

        int delayMs = MacroPrefs.getStepDelayMs(this);
        final AccessibilityNodeInfo heldNode = target;

        // Action 2: Ctrl+C (Copy after configured sequence pause)
        mainHandler.postDelayed(() -> {
            heldNode.refresh();
            boolean copiedByAction = heldNode.performAction(AccessibilityNodeInfo.ACTION_COPY);

            // Fallback for custom Compose/WebView nodes that expose text without ACTION_COPY
            if (!copiedByAction && !heldNode.isPassword() && !snapshotText.isEmpty()) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("F4 Select & Copy", snapshotText));
                    copiedByAction = true;
                }
            }

            final boolean didCopy = copiedByAction;
            final boolean runAltV = MacroPrefs.isEnableAltV(F4MacroAccessibilityService.this);

            if (!runAltV) {
                finishSequence(didCopy, false, snapshotText.length());
                return;
            }

            // Action 3: Alt+V after configured sequence pause
            mainHandler.postDelayed(() -> {
                try {
                    triggerAltVAction();
                    finishSequence(didCopy, true, snapshotText.length());
                } finally {
                    isRunningSequence = false;
                }
            }, Math.max(0, delayMs));
        }, Math.max(0, delayMs));
    }

    private void finishSequence(boolean didCopy, boolean didAltV, int charCount) {
        try {
            MacroPrefs.recordExecution(this, didAltV ? "android-3step" : "android-2step");
            if (MacroPrefs.isToastFeedback(this)) {
                String msg;
                if (didCopy && didAltV) {
                    msg = "F4 → Ctrl+A, Ctrl+C (" + charCount + " chars) & Alt+V";
                } else if (didCopy) {
                    msg = "F4 → Selected All & Copied (" + charCount + " chars)";
                } else {
                    msg = didAltV ? "F4 → Selected All & Alt+V" : "F4 → Selected All";
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            }
        } finally {
            isRunningSequence = false;
        }
    }

    private void triggerAltVAction() {
        // 1. Activate any clickable UI control advertising an Alt+V / accesskey="v" shortcut in the active window
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) {
            clickAltVShortcutNode(root);
        }
        // 2. Notify internal/listening views (including MainActivity live test window)
        android.content.Intent altVIntent = new android.content.Intent(MacroPrefs.ACTION_ALT_V_TRIGGERED);
        altVIntent.setPackage(getPackageName());
        sendBroadcast(altVIntent);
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
                        || id == AccessibilityNodeInfo.ACTION_PASTE) {
                    return true;
                }
            }
        }
        return false;
    }

    private AccessibilityNodeInfo findActiveEditableOrFocusedTextNode() {
        // 1. Direct input focus lookup (and drill inside if focus is an outer WebView / FlutterView host)
        AccessibilityNodeInfo directFocus = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (directFocus != null) {
            if (supportsTextSelectionOrEditable(directFocus)) {
                return directFocus;
            }
            AccessibilityNodeInfo inner = searchEditableOrFocused(directFocus);
            return inner != null ? inner : directFocus;
        }

        // 2. Multi-window Chromebook desktop traversal (prioritize focused window first!)
        List<AccessibilityWindowInfo> windows = getWindows();
        if (windows != null) {
            for (AccessibilityWindowInfo win : windows) {
                if (win.isFocused() || win.isActive()) {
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
        }

        // 3. Active window root fallback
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
        // Depth-first into children first so inner WebView/Flutter input nodes win over outer containers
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
}
