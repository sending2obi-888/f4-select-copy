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
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
 * Lenovo Chromebook & Android Configuration Dashboard + Live F4 Test Window.
 */
public class MainActivity extends Activity {

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView serviceStatusBadge;
    private TextView serviceStatusDetail;
    private Switch masterSwitch;
    private Switch altVSwitch;
    private Switch toastSwitch;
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
            if (intent != null && MacroPrefs.ACTION_ALT_V_TRIGGERED.equals(intent.getAction())) {
                if (keyInspectorView != null) {
                    keyInspectorView.setText("Last key detected: Alt+V (Step 3 triggered)");
                }
                if (clipboardResultView != null) {
                    clipboardResultView.setText("All 3 steps executed: 1) Ctrl+A → 2) Ctrl+C → 3) Alt+V!");
                    clipboardResultView.setVisibility(View.VISIBLE);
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
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(MacroPrefs.ACTION_STATE_UPDATED);
        filter.addAction(MacroPrefs.ACTION_ALT_V_TRIGGERED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, filter);
        }
        refreshUiState();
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

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            String keyName = MacroPrefs.formatKeyCodeName(code);

            if (MacroPrefs.isRecordingKey()) {
                if (isModifierOnlyKey(code)) {
                    recordKeyButton.setText("Press a non-modifier key…");
                    return true;
                }
                MacroPrefs.setRecordingKey(false);
                MacroPrefs.setTriggerKey(
                        this,
                        code,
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
                keyInspectorView.setText("Last key detected: " + prefix + keyName + " (keyCode=" + code + ")");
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
                long now = android.os.SystemClock.uptimeMillis();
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

    private static boolean isModifierOnlyKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_CTRL_LEFT
                || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT
                || keyCode == KeyEvent.KEYCODE_SHIFT_LEFT
                || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT
                || keyCode == KeyEvent.KEYCODE_ALT_LEFT
                || keyCode == KeyEvent.KEYCODE_ALT_RIGHT
                || keyCode == KeyEvent.KEYCODE_META_LEFT
                || keyCode == KeyEvent.KEYCODE_META_RIGHT;
    }

    private void refreshUiState() {
        boolean accEnabled = F4MacroAccessibilityService.isRunning()
                || MacroPrefs.isAccessibilityServiceEnabled(this);
        boolean masterOn = MacroPrefs.isEnabled(this);
        boolean altVOn = MacroPrefs.isEnableAltV(this);
        int delay = MacroPrefs.getStepDelayMs(this);
        String trigger = MacroPrefs.formatTriggerLabel(this);
        int runs = MacroPrefs.getRunCount(this);

        masterSwitch.setChecked(masterOn);
        if (altVSwitch != null) {
            altVSwitch.setChecked(altVOn);
        }
        toastSwitch.setChecked(MacroPrefs.isToastFeedback(this));
        delaySeekBar.setProgress(delay);
        delayValueView.setText(delay + " ms");
        triggerBadgeView.setText(trigger);
        pipelineSummaryView.setText(
                altVOn
                        ? "Press [" + trigger + "]  →  1. Ctrl+A  →  2. Ctrl+C  →  3. Alt+V  (" + delay + "ms)"
                        : "Press [" + trigger + "]  →  1. Ctrl+A  →  2. Ctrl+C  (" + delay + "ms)"
        );
        runStatsView.setText("Total executions: " + runs);

        if (accEnabled) {
            serviceStatusBadge.setText("ACTIVE ACROSS ANDROID APPS");
            serviceStatusBadge.setTextColor(Color.parseColor("#15803D"));
            serviceStatusBadge.setBackground(roundedRect("#DCFCE7", "#86EFAC", 999));
            serviceStatusDetail.setText(
                    "Hardware key interception is active! Pressing " + trigger
                            + " in any active Android text field selects all text and copies it to your Chromebook clipboard."
            );
        } else {
            serviceStatusBadge.setText("ENABLE ACCESSIBILITY SERVICE");
            serviceStatusBadge.setTextColor(Color.parseColor("#B45309"));
            serviceStatusBadge.setBackground(roundedRect("#FEF3C7", "#FCD34D", 999));
            serviceStatusDetail.setText(
                    "Tap \"1. Enable in Accessibility Settings\" below and switch ON \"F4 Select & Copy Macro\" so "
                            + trigger + " works across every Android app on your Lenovo Chromebook."
            );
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
        appTitle.setText("F4 → Select All & Copy");
        appTitle.setTextColor(Color.parseColor("#0F172A"));
        appTitle.setTypeface(Typeface.DEFAULT_BOLD);
        appTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        titleCol.addView(appTitle);

        TextView appSubtitle = new TextView(this);
        appSubtitle.setText("Lenovo Chromebook & Android Hardware Key Macro");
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

        // 2. Service Activation Card
        LinearLayout statusCard = createCard();

        LinearLayout statusHeader = new LinearLayout(this);
        statusHeader.setOrientation(LinearLayout.HORIZONTAL);
        statusHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView statusTitle = createSectionTitle("System Activation (Lenovo Chromebook)");
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        statusTitle.setLayoutParams(stLp);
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

        Button openAccBtn = createStyledButton("1. Enable in Accessibility Settings", true);
        openAccBtn.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(this, "Open Android Settings → Accessibility → F4 Select & Copy Macro", Toast.LENGTH_LONG).show();
            }
        });
        statusCard.addView(openAccBtn);

        TextView chromebookNote = new TextView(this);
        chromebookNote.setText(
                "Works With Any Active Keyboard: You never have to switch or select a custom keyboard! "
                        + "Keep your normal US, UK, Gboard, or international keyboard active.\n\n"
                        + "Lenovo Chromebook Tip: In ChromeOS Settings → Device → Keyboard and inputs, enable "
                        + "\"Treat top-row keys as function keys\" so pressing the 4th top-row key sends F4 in one tap "
                        + "(or press Launcher/Search + 4th top-row key)."
        );
        chromebookNote.setTextColor(Color.parseColor("#475569"));
        chromebookNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        noteLp.topMargin = dp(10);
        chromebookNote.setLayoutParams(noteLp);
        statusCard.addView(chromebookNote);

        container.addView(statusCard);

        // 3. Live Test Text Window Card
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
        sbHint.setText("Click inside the box below, type anything, and press F4 on your Lenovo Chromebook:");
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
                "Click inside this active text window on your Lenovo Chromebook and press F4!\n"
                        + "Action 1 (Ctrl+A) selects all text in this window.\n"
                        + "Action 2 (Ctrl+C) copies it straight to your shared Chromebook clipboard."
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

        // 4. Trigger Key & Timing Customization Card
        LinearLayout settingsCard = createCard();
        settingsCard.addView(createSectionTitle("Trigger Key & Sequence Timing"));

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
        delayTitle.setText("Pause between Ctrl+A and Ctrl+C:");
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
