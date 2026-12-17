package com.lenovobook.f4selectcopy;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Lenovo Googlebook (Googlebook OS / Android 17 Desktop) System-Wide Dashboard + Live F4 Test Window.
 */
public class MainActivity extends Activity {

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView serviceStatusBadge;
    private TextView serviceStatusDetail;
    private TextView hwInjectorBadge;
    private TextView hwInjectorDetail;
    private Switch masterSwitch;
    private Switch altVSwitch;
    private Switch toastSwitch;
    private Switch chromePassSwitch;
    private TextView triggerBadgeView;
    private TextView pipelineSummaryView;
    private TextView delayValueView;
    private SeekBar delaySeekBar;
    private TextView runStatsView;
    private Button recordKeyButton;
    private EditText sandboxEditText;
    private TextView keyInspectorView;
    private TextView clipboardResultView;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null) {
                String action = intent.getAction();
                if (MacroPrefs.ACTION_ALT_V_TRIGGERED.equals(action)) {
                    if (keyInspectorView != null) {
                        keyInspectorView.setText("Last key detected: Alt+V (Step 3 triggered system-wide)");
                    }
                    if (clipboardResultView != null) {
                        clipboardResultView.setText(
                                "All 3 steps executed: 1) Ctrl+A → 2) Ctrl+C → 3) Alt+V!"
                        );
                        clipboardResultView.setVisibility(View.VISIBLE);
                    }
                } else if (MacroPrefs.ACTION_KEY_OBSERVED.equals(action)) {
                    String label = intent.getStringExtra(MacroPrefs.EXTRA_KEY_LABEL);
                    if (label != null && keyInspectorView != null) {
                        keyInspectorView.setText(label);
                    }
                    if (recordKeyButton != null) {
                        recordKeyButton.setText("Record Custom Key");
                    }
                }
            }
            refreshUiState();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildRootLayout());
        refreshUiState();
        probeHardwareInjector();
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(MacroPrefs.ACTION_STATE_UPDATED);
        filter.addAction(MacroPrefs.ACTION_ALT_V_TRIGGERED);
        filter.addAction(MacroPrefs.ACTION_KEY_OBSERVED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, filter);
        }
        refreshUiState();
        probeHardwareInjector();
    }

    @Override
    protected void onPause() {
        super.onPause();
        MacroPrefs.setRecordingKey(false);
        try {
            unregisterReceiver(stateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void probeHardwareInjector() {
        KeyInjectorClient.pingAsync((active, info) -> refreshUiState());
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            int scan = event.getScanCode();
            String keyName = MacroPrefs.formatKeyCodeName(code);

            if (MacroPrefs.isRecordingKey()) {
                if (MacroPrefs.isModifierOnlyKey(code)) {
                    recordKeyButton.setText("Press a non-modifier key…");
                    return true;
                }
                MacroPrefs.setRecordingKey(false);
                MacroPrefs.setTriggerKeyWithScanCode(
                        this,
                        code,
                        scan,
                        event.isCtrlPressed(),
                        event.isAltPressed(),
                        event.isShiftPressed()
                );
                recordKeyButton.setText("Record Custom Key");
                refreshUiState();
                Toast.makeText(
                        this,
                        "Trigger updated to " + MacroPrefs.formatTriggerLabel(this),
                        Toast.LENGTH_SHORT
                ).show();
                return true;
            }

            if (keyInspectorView != null) {
                String prefix = event.isAltPressed() ? "Alt+" : (event.isCtrlPressed() ? "Ctrl+" : "");
                keyInspectorView.setText(
                        "Last key detected: " + prefix + keyName + " (keyCode=" + code + ", scanCode=" + scan + ")"
                );
            }

            // Local sandbox fallback when testing inside MainActivity before AccessibilityService is toggled on
            if (!F4MacroAccessibilityService.isRunning()
                    && MacroPrefs.matchesTriggerEvent(this, event)
                    && event.getRepeatCount() == 0) {
                runLocalSandboxMacro();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void runLocalSandboxMacro() {
        View focused = getCurrentFocus();
        final EditText target = (focused instanceof EditText) ? (EditText) focused : sandboxEditText;
        if (target == null) return;

        target.requestFocus();
        // Action 1: Ctrl+A (Select All)
        target.selectAll();

        final int delay = MacroPrefs.getStepDelayMs(this);
        // Action 2: Ctrl+C (Copy)
        mainHandler.postDelayed(() -> {
            int start = Math.max(0, Math.min(target.getSelectionStart(), target.getSelectionEnd()));
            int end = Math.max(0, Math.max(target.getSelectionStart(), target.getSelectionEnd()));
            final CharSequence selected = target.getText().subSequence(start, end);
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("F4 Select & Copy", selected));
            }

            if (!MacroPrefs.isEnableAltV(MainActivity.this)) {
                MacroPrefs.recordExecution(MainActivity.this, "in-app-2step");
                clipboardResultView.setText(
                        "Copied " + selected.length() + " chars via 1) Ctrl+A → 2) Ctrl+C!"
                );
                clipboardResultView.setVisibility(View.VISIBLE);
                refreshUiState();
                return;
            }

            // Action 3: Alt+V
            mainHandler.postDelayed(() -> {
                long now = SystemClock.uptimeMillis();
                int meta = KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
                dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_V, 0, meta));
                dispatchKeyEvent(new KeyEvent(now, now + 5, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_V, 0, meta));

                MacroPrefs.recordExecution(MainActivity.this, "in-app-3step");
                clipboardResultView.setText(
                        "Executed all 3 steps: 1) Ctrl+A → 2) Ctrl+C (" + selected.length() + " chars) → 3) Alt+V!"
                );
                clipboardResultView.setVisibility(View.VISIBLE);
                refreshUiState();
            }, Math.max(0, delay));
        }, Math.max(0, delay));
    }

    private void refreshUiState() {
        boolean accEnabled = F4MacroAccessibilityService.isRunning()
                || MacroPrefs.isAccessibilityServiceEnabled(this);
        boolean hwDaemonActive = KeyInjectorClient.isLastKnownActive();
        boolean masterOn = MacroPrefs.isEnabled(this);
        boolean altVOn = MacroPrefs.isEnableAltV(this);
        int delay = MacroPrefs.getStepDelayMs(this);
        String trigger = MacroPrefs.formatTriggerLabel(this);
        int runs = MacroPrefs.getRunCount(this);
        String lastEngine = MacroPrefs.getLastEngine(this);

        masterSwitch.setChecked(masterOn);
        if (altVSwitch != null) {
            altVSwitch.setChecked(altVOn);
        }
        toastSwitch.setChecked(MacroPrefs.isToastFeedback(this));
        if (chromePassSwitch != null) {
            chromePassSwitch.setChecked(MacroPrefs.isPassThroughInChrome(this));
        }
        delaySeekBar.setProgress(delay);
        delayValueView.setText(delay + " ms");
        triggerBadgeView.setText(trigger);
        pipelineSummaryView.setText(
                altVOn
                        ? "Press [" + trigger + "]  →  1. Ctrl+A  →  2. Ctrl+C  →  3. Alt+V  (" + delay + "ms)"
                        : "Press [" + trigger + "]  →  1. Ctrl+A  →  2. Ctrl+C  (" + delay + "ms)"
        );
        runStatsView.setText(
                "Runs: " + runs + (lastEngine.isEmpty() ? "" : " · " + lastEngine)
        );

        if (accEnabled) {
            serviceStatusBadge.setText("ACTIVE SYSTEM-WIDE");
            serviceStatusBadge.setTextColor(Color.parseColor("#15803D"));
            serviceStatusBadge.setBackground(roundedRect("#DCFCE7", "#86EFAC", 999));
            serviceStatusDetail.setText(
                    "Googlebook OS System-Wide Accessibility + Input Bridge is ON! Pressing " + trigger
                            + " in ANY Googlebook app (CDK CRM, Chrome, Notes, Docs, desktop apps) runs "
                            + (altVOn ? "1) Ctrl+A → 2) Ctrl+C → 3) Alt+V" : "1) Ctrl+A → 2) Ctrl+C")
                            + " without changing your active keyboard."
            );
        } else {
            serviceStatusBadge.setText("SETUP REQUIRED (2 TAPS)");
            serviceStatusBadge.setTextColor(Color.parseColor("#B45309"));
            serviceStatusBadge.setBackground(roundedRect("#FEF3C7", "#FCD34D", 999));
            serviceStatusDetail.setText(
                    "To make " + trigger + " work outside Chrome across ALL Googlebook OS apps:\n"
                            + "1. If Googlebook OS grays out the Accessibility toggle (\"Restricted setting\"), tap Step 1 below → ⋮ (top right) → Allow restricted settings.\n"
                            + "2. Tap Step 2 below and turn ON \"F4 Select, Copy & Alt+V (Googlebook OS)\"."
            );
        }

        if (hwInjectorBadge != null && hwInjectorDetail != null) {
            if (hwDaemonActive) {
                hwInjectorBadge.setText("CONNECTED (KERNEL KEYS)");
                hwInjectorBadge.setTextColor(Color.parseColor("#15803D"));
                hwInjectorBadge.setBackground(roundedRect("#DCFCE7", "#86EFAC", 999));
                String backend = KeyInjectorClient.getLastBackendInfo();
                hwInjectorDetail.setText(
                        "Full OS Hardware Keystroke Injector is running (" + backend + ")! "
                                + "Injecting genuine OS-level Ctrl+A, Ctrl+C, and Alt+V hardware keys across 100% of Googlebook windows, Linux Apps Lab, and global shortcuts."
                );
            } else {
                hwInjectorBadge.setText("OPTIONAL POWER MODE");
                hwInjectorBadge.setTextColor(Color.parseColor("#1D4ED8"));
                hwInjectorBadge.setBackground(roundedRect("#DBEAFE", "#93C5FD", 999));
                hwInjectorDetail.setText(
                        "Standard Googlebook OS apps (including CDK CRM, WebViews, Compose & native apps) already work via Step 2 above with ZERO Terminal setup! "
                                + "If you also use Linux Apps Lab windows, Citrix/RDP remote desktops, or global OS hotkeys outside text fields, copy the 1-line Googlebook Terminal command below."
                );
            }
        }
    }

    private View buildRootLayout() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#F1F5F9"));
        scroll.setFillViewport(true);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        container.setPadding(pad, pad, pad, dp(36));

        // 1. Header Card
        LinearLayout headerCard = createCard();
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView keyIcon = new TextView(this);
        keyIcon.setText("F4");
        keyIcon.setTextColor(Color.WHITE);
        keyIcon.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        keyIcon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        keyIcon.setPadding(dp(14), dp(8), dp(14), dp(8));
        keyIcon.setBackground(roundedRect("#2563EB", "#1D4ED8", 10));
        titleRow.addView(keyIcon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleColLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        titleColLp.setMarginStart(dp(12));
        titleCol.setLayoutParams(titleColLp);

        TextView appTitle = new TextView(this);
        appTitle.setText("F4 → Ctrl+A → Ctrl+C → Alt+V");
        appTitle.setTextColor(Color.parseColor("#0F172A"));
        appTitle.setTypeface(Typeface.DEFAULT_BOLD);
        appTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        titleCol.addView(appTitle);

        TextView appSubtitle = new TextView(this);
        appSubtitle.setText("Lenovo Googlebook OS (v2.0.0) · System-Wide Across All Apps");
        appSubtitle.setTextColor(Color.parseColor("#475569"));
        appSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        titleCol.addView(appSubtitle);
        titleRow.addView(titleCol);

        masterSwitch = new Switch(this);
        masterSwitch.setChecked(MacroPrefs.isEnabled(this));
        masterSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
            MacroPrefs.setEnabled(MainActivity.this, isChecked);
            refreshUiState();
        });
        titleRow.addView(masterSwitch);
        headerCard.addView(titleRow);

        pipelineSummaryView = new TextView(this);
        pipelineSummaryView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        pipelineSummaryView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        pipelineSummaryView.setTextColor(Color.parseColor("#1E3A8A"));
        pipelineSummaryView.setBackground(roundedRect("#EFF6FF", "#BFDBFE", 8));
        pipelineSummaryView.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams pipeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        pipeLp.topMargin = dp(14);
        pipelineSummaryView.setLayoutParams(pipeLp);
        headerCard.addView(pipelineSummaryView);

        container.addView(headerCard);

        // 2. Googlebook OS System-Wide Activation Card (Works Outside Chrome Across All Apps!)
        LinearLayout statusCard = createCard();

        LinearLayout statusHeader = new LinearLayout(this);
        statusHeader.setOrientation(LinearLayout.HORIZONTAL);
        statusHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView statusTitle = createSectionTitle("Googlebook OS System-Wide Activation");
        statusTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusHeader.addView(statusTitle);

        serviceStatusBadge = new TextView(this);
        serviceStatusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        serviceStatusBadge.setTypeface(Typeface.DEFAULT_BOLD);
        serviceStatusBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        statusHeader.addView(serviceStatusBadge);
        statusCard.addView(statusHeader);

        serviceStatusDetail = new TextView(this);
        serviceStatusDetail.setTextColor(Color.parseColor("#334155"));
        serviceStatusDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        LinearLayout.LayoutParams sdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sdLp.topMargin = dp(8);
        sdLp.bottomMargin = dp(12);
        serviceStatusDetail.setLayoutParams(sdLp);
        statusCard.addView(serviceStatusDetail);

        Button allowRestrictedBtn = createStyledButton(
                "Step 1 (If Toggle Grayed Out): Open App Info → ⋮ → Allow Restricted Settings",
                false
        );
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        arLp.bottomMargin = dp(8);
        allowRestrictedBtn.setLayoutParams(arLp);
        allowRestrictedBtn.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null)
                );
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                Toast.makeText(
                        this,
                        "In App Info: click ⋮ (top-right corner) → Allow restricted settings",
                        Toast.LENGTH_LONG
                ).show();
            } catch (Exception e) {
                Toast.makeText(
                        this,
                        "Open Googlebook Settings → Apps → F4 Select & Copy → ⋮ → Allow restricted settings",
                        Toast.LENGTH_LONG
                ).show();
            }
        });
        statusCard.addView(allowRestrictedBtn);

        Button openAccBtn = createStyledButton(
                "Step 2: Turn ON in Googlebook Accessibility Settings",
                true
        );
        openAccBtn.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(
                        this,
                        "Open Googlebook Settings → Accessibility → F4 Select, Copy & Alt+V (Googlebook OS)",
                        Toast.LENGTH_LONG
                ).show();
            }
        });
        statusCard.addView(openAccBtn);

        TextView googlebookNote = new TextView(this);
        googlebookNote.setText(
                "• Works With Any Active Keyboard: Uses Android 17's parallel AccessibilityInputConnection bridge (FLAG_INPUT_METHOD_EDITOR) — keep your normal physical keyboard & Gboard active at all times!\n"
                        + "• Lenovo Googlebook Top-Row F4 Tip: Press Fn + Esc once to lock top-row function keys (F1–F12) so tapping F4 fires in a single press, or use \"Record Custom Key\" below."
        );
        googlebookNote.setTextColor(Color.parseColor("#475569"));
        googlebookNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        noteLp.topMargin = dp(10);
        googlebookNote.setLayoutParams(noteLp);
        statusCard.addView(googlebookNote);

        container.addView(statusCard);

        // 3. Optional Full OS Hardware Keystroke Injector Card (Wireless Debugging / Googlebook Terminal)
        LinearLayout hwCard = createCard();
        LinearLayout hwHeader = new LinearLayout(this);
        hwHeader.setOrientation(LinearLayout.HORIZONTAL);
        hwHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView hwTitle = createSectionTitle("Full OS Hardware Key Injector (Linux / Global)");
        hwTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hwHeader.addView(hwTitle);

        hwInjectorBadge = new TextView(this);
        hwInjectorBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hwInjectorBadge.setTypeface(Typeface.DEFAULT_BOLD);
        hwInjectorBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        hwHeader.addView(hwInjectorBadge);
        hwCard.addView(hwHeader);

        hwInjectorDetail = new TextView(this);
        hwInjectorDetail.setTextColor(Color.parseColor("#334155"));
        hwInjectorDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        LinearLayout.LayoutParams hwdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hwdLp.topMargin = dp(8);
        hwdLp.bottomMargin = dp(10);
        hwInjectorDetail.setLayoutParams(hwdLp);
        hwCard.addView(hwInjectorDetail);

        LinearLayout hwBtns = new LinearLayout(this);
        hwBtns.setOrientation(LinearLayout.HORIZONTAL);

        Button copyCmdBtn = createStyledButton("Copy 1-Line Terminal Activator", false);
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        ccLp.setMarginEnd(dp(6));
        copyCmdBtn.setLayoutParams(ccLp);
        copyCmdBtn.setOnClickListener(v -> {
            String cmd = KeyInjectorClient.buildGooglebookActivationCommand(this);
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Googlebook F4 Injector Command", cmd));
            }
            Toast.makeText(
                    this,
                    "Copied! After pairing Wireless Debugging (`adb connect <IP:PORT>`) in Googlebook Terminal, paste & press Enter.",
                    Toast.LENGTH_LONG
            ).show();
        });
        hwBtns.addView(copyCmdBtn);

        Button checkHwBtn = createStyledButton("Check Status", false);
        checkHwBtn.setOnClickListener(v -> {
            KeyInjectorClient.pingAsync((active, info) -> {
                refreshUiState();
                Toast.makeText(
                        MainActivity.this,
                        active
                                ? "Hardware Key Injector CONNECTED (" + info + ")"
                                : "Using Built-in AccessibilityInputConnection Engine (Hardware daemon not started)",
                        Toast.LENGTH_SHORT
                ).show();
            });
        });
        hwBtns.addView(checkHwBtn);
        hwCard.addView(hwBtns);

        container.addView(hwCard);

        // 4. Live Test Text Window Card
        LinearLayout sandboxCard = createCard();
        LinearLayout sbHeader = new LinearLayout(this);
        sbHeader.setOrientation(LinearLayout.HORIZONTAL);
        sbHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView sbTitle = createSectionTitle("Live Test Text Window");
        sbTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sbHeader.addView(sbTitle);

        runStatsView = new TextView(this);
        runStatsView.setTextColor(Color.parseColor("#64748B"));
        runStatsView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sbHeader.addView(runStatsView);
        sandboxCard.addView(sbHeader);

        TextView sbHint = new TextView(this);
        sbHint.setText("Click inside the box below, type anything, and press F4 on your Lenovo Googlebook:");
        sbHint.setTextColor(Color.parseColor("#475569"));
        sbHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams sbHintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sbHintLp.topMargin = dp(6);
        sbHintLp.bottomMargin = dp(10);
        sbHint.setLayoutParams(sbHintLp);
        sandboxCard.addView(sbHint);

        sandboxEditText = new EditText(this);
        sandboxEditText.setText(
                "Click inside this active text window on your Lenovo Googlebook and press F4!\n"
                        + "1) Ctrl+A selects all text in the active window.\n"
                        + "2) Ctrl+C copies it straight to your Googlebook clipboard.\n"
                        + "3) Alt+V automatically fires right after Ctrl+C across ANY Googlebook OS app!"
        );
        sandboxEditText.setTextColor(Color.parseColor("#0F172A"));
        sandboxEditText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sandboxEditText.setMinLines(4);
        sandboxEditText.setGravity(Gravity.TOP | Gravity.START);
        sandboxEditText.setPadding(dp(12), dp(12), dp(12), dp(12));
        sandboxEditText.setBackground(roundedRect("#F8FAFC", "#CBD5E1", 8));
        sandboxCard.addView(sandboxEditText);

        keyInspectorView = new TextView(this);
        keyInspectorView.setText("Last key detected: waiting for keypress…");
        keyInspectorView.setTypeface(Typeface.MONOSPACE);
        keyInspectorView.setTextColor(Color.parseColor("#475569"));
        keyInspectorView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams kiLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        kiLp.topMargin = dp(8);
        keyInspectorView.setLayoutParams(kiLp);
        sandboxCard.addView(keyInspectorView);

        LinearLayout sbButtons = new LinearLayout(this);
        sbButtons.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams sbBtnsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sbBtnsLp.topMargin = dp(10);
        sbButtons.setLayoutParams(sbBtnsLp);

        Button simBtn = createStyledButton("Simulate F4 Now", true);
        LinearLayout.LayoutParams simLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        simLp.setMarginEnd(dp(6));
        simBtn.setLayoutParams(simLp);
        simBtn.setOnClickListener(v -> runLocalSandboxMacro());
        sbButtons.addView(simBtn);

        Button verifyClipBtn = createStyledButton("Verify Clipboard", false);
        LinearLayout.LayoutParams verLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        verLp.setMarginStart(dp(6));
        verifyClipBtn.setLayoutParams(verLp);
        verifyClipBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            String clipText = "";
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                    && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                clipText = cs != null ? cs.toString() : "";
            }
            String preview = clipText.length() > 80 ? clipText.substring(0, 80) + "…" : clipText;
            clipboardResultView.setText(
                    clipText.isEmpty()
                            ? "Clipboard is currently empty."
                            : "Clipboard verified (" + clipText.length() + " chars): \"" + preview + "\""
            );
            clipboardResultView.setVisibility(View.VISIBLE);
        });
        sbButtons.addView(verifyClipBtn);
        sandboxCard.addView(sbButtons);

        clipboardResultView = new TextView(this);
        clipboardResultView.setVisibility(View.GONE);
        clipboardResultView.setTextColor(Color.parseColor("#15803D"));
        clipboardResultView.setBackground(roundedRect("#DCFCE7", "#86EFAC", 8));
        clipboardResultView.setPadding(dp(12), dp(8), dp(12), dp(8));
        clipboardResultView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        crLp.topMargin = dp(10);
        clipboardResultView.setLayoutParams(crLp);
        sandboxCard.addView(clipboardResultView);

        container.addView(sandboxCard);

        // 5. Trigger Key & Sequence Timing Customization Card
        LinearLayout settingsCard = createCard();
        settingsCard.addView(createSectionTitle("Trigger Key & Sequence Options"));

        LinearLayout trigRow = new LinearLayout(this);
        trigRow.setOrientation(LinearLayout.HORIZONTAL);
        trigRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        trLp.topMargin = dp(12);
        trigRow.setLayoutParams(trLp);

        TextView trigLabel = new TextView(this);
        trigLabel.setText("Active Trigger Key:");
        trigLabel.setTextColor(Color.parseColor("#0F172A"));
        trigLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        trigRow.addView(trigLabel);

        triggerBadgeView = new TextView(this);
        triggerBadgeView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        triggerBadgeView.setTextColor(Color.WHITE);
        triggerBadgeView.setBackground(roundedRect("#2563EB", "#1D4ED8", 6));
        triggerBadgeView.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        tbLp.setMarginStart(dp(10));
        triggerBadgeView.setLayoutParams(tbLp);
        trigRow.addView(triggerBadgeView);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        trigRow.addView(spacer);

        recordKeyButton = createStyledButton("Record Custom Key", false);
        recordKeyButton.setOnClickListener(v -> {
            boolean next = !MacroPrefs.isRecordingKey();
            MacroPrefs.setRecordingKey(next);
            recordKeyButton.setText(next ? "Press any key…" : "Record Custom Key");
        });
        trigRow.addView(recordKeyButton);

        Button resetBtn = createStyledButton("Reset F4", false);
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rbLp.setMarginStart(dp(8));
        resetBtn.setLayoutParams(rbLp);
        resetBtn.setOnClickListener(v -> {
            MacroPrefs.setRecordingKey(false);
            recordKeyButton.setText("Record Custom Key");
            MacroPrefs.resetTriggerToF4(this);
            refreshUiState();
        });
        trigRow.addView(resetBtn);
        settingsCard.addView(trigRow);

        // Delay slider row
        LinearLayout delayHeader = new LinearLayout(this);
        delayHeader.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams dhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        dhLp.topMargin = dp(16);
        delayHeader.setLayoutParams(dhLp);

        TextView delayTitle = new TextView(this);
        delayTitle.setText("Pause between Ctrl+A, Ctrl+C, and Alt+V:");
        delayTitle.setTextColor(Color.parseColor("#0F172A"));
        delayTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        delayTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        delayHeader.addView(delayTitle);

        delayValueView = new TextView(this);
        delayValueView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        delayValueView.setTextColor(Color.parseColor("#2563EB"));
        delayHeader.addView(delayValueView);
        settingsCard.addView(delayHeader);

        delaySeekBar = new SeekBar(this);
        delaySeekBar.setMax(250);
        delaySeekBar.setProgress(MacroPrefs.getStepDelayMs(this));
        delaySeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int snapped = (progress / 10) * 10;
                delayValueView.setText(snapped + " ms");
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                int snapped = (seekBar.getProgress() / 10) * 10;
                MacroPrefs.setStepDelayMs(MainActivity.this, snapped);
                refreshUiState();
            }
        });
        settingsCard.addView(delaySeekBar);

        // Step 3 Alt+V toggle row
        LinearLayout altVRow = new LinearLayout(this);
        altVRow.setOrientation(LinearLayout.HORIZONTAL);
        altVRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams altVLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        altVLp.topMargin = dp(14);
        altVRow.setLayoutParams(altVLp);

        TextView altVLabel = new TextView(this);
        altVLabel.setText("Step 3: Automatically perform Alt+V after Ctrl+C");
        altVLabel.setTextColor(Color.parseColor("#0F172A"));
        altVLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        altVLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        altVRow.addView(altVLabel);

        altVSwitch = new Switch(this);
        altVSwitch.setChecked(MacroPrefs.isEnableAltV(this));
        altVSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
            MacroPrefs.setEnableAltV(MainActivity.this, isChecked);
            refreshUiState();
        });
        altVRow.addView(altVSwitch);
        settingsCard.addView(altVRow);

        // Chrome Extension pass-through toggle row
        LinearLayout chromeRow = new LinearLayout(this);
        chromeRow.setOrientation(LinearLayout.HORIZONTAL);
        chromeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams chrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        chrLp.topMargin = dp(14);
        chromeRow.setLayoutParams(chrLp);

        TextView chromeLabel = new TextView(this);
        chromeLabel.setText("Let Chrome Extension handle F4 when Chrome is focused (optional)");
        chromeLabel.setTextColor(Color.parseColor("#0F172A"));
        chromeLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        chromeLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        chromeRow.addView(chromeLabel);

        chromePassSwitch = new Switch(this);
        chromePassSwitch.setChecked(MacroPrefs.isPassThroughInChrome(this));
        chromePassSwitch.setOnCheckedChangeListener((btn, isChecked) ->
                MacroPrefs.setPassThroughInChrome(MainActivity.this, isChecked));
        chromeRow.addView(chromePassSwitch);
        settingsCard.addView(chromeRow);

        // Toast toggle row
        LinearLayout toastRow = new LinearLayout(this);
        toastRow.setOrientation(LinearLayout.HORIZONTAL);
        toastRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tstLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        tstLp.topMargin = dp(14);
        toastRow.setLayoutParams(tstLp);

        TextView toastLabel = new TextView(this);
        toastLabel.setText("Show confirmation toast when F4 runs sequence");
        toastLabel.setTextColor(Color.parseColor("#0F172A"));
        toastLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        toastLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        toastRow.addView(toastLabel);

        toastSwitch = new Switch(this);
        toastSwitch.setChecked(MacroPrefs.isToastFeedback(this));
        toastSwitch.setOnCheckedChangeListener((btn, isChecked) ->
                MacroPrefs.setToastFeedback(MainActivity.this, isChecked));
        toastRow.addView(toastSwitch);
        settingsCard.addView(toastRow);

        container.addView(settingsCard);
        scroll.addView(container);
        return scroll;
    }

    private LinearLayout createCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundedRect("#FFFFFF", "#E2E8F0", 12));
        int p = dp(16);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView createSectionTitle(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(Color.parseColor("#0F172A"));
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        return tv;
    }

    private Button createStyledButton(String text, boolean primary) {
        Button btn = new Button(this);
        btn.setAllCaps(false);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setPadding(dp(14), dp(10), dp(14), dp(10));
        if (primary) {
            btn.setTextColor(Color.WHITE);
            btn.setBackground(roundedRect("#2563EB", "#1D4ED8", 8));
        } else {
            btn.setTextColor(Color.parseColor("#0F172A"));
            btn.setBackground(roundedRect("#F8FAFC", "#CBD5E1", 8));
        }
        return btn;
    }

    private GradientDrawable roundedRect(String fillHex, String strokeHex, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(fillHex));
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(1), Color.parseColor(strokeHex));
        return gd;
    }

    private int dp(int value) {
        return Math.round(
                TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP,
                        value,
                        getResources().getDisplayMetrics()
                )
        );
    }
}
