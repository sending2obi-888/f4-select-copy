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
 * Lenovo Googlebook (Googlebook OS / Android 17 Desktop) System-Wide Dashboard + Shizuku 1-Tap OS Alt+V Bridge (v2.2.0).
 */
public class MainActivity extends Activity {

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView serviceStatusBadge;
    private TextView serviceStatusDetail;
    private TextView hwInjectorBadge;
    private TextView hwInjectorDetail;
    private Button shizukuActionBtn;
    private Switch masterSwitch;
    private Switch altVSwitch;
    private Switch f5AltVSwitch;
    private Switch toastSwitch;
    private Switch chromePassSwitch;
    private TextView triggerBadgeView;
    private TextView f5TriggerBadgeView;
    private TextView pipelineSummaryView;
    private TextView delayValueView;
    private SeekBar delaySeekBar;
    private TextView runStatsView;
    private Button recordKeyButton;
    private Button recordF5KeyButton;
    private EditText sandboxEditText;
    private TextView keyInspectorView;
    private TextView clipboardResultView;
    private boolean autoPromptedShizukuOnce = false;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null) {
                String action = intent.getAction();
                if (MacroPrefs.ACTION_ALT_V_TRIGGERED.equals(action)) {
                    String src = intent.getStringExtra(MacroPrefs.EXTRA_ALT_V_SOURCE);
                    boolean fromF5 = "f5-standalone".equals(src);
                    if (keyInspectorView != null) {
                        keyInspectorView.setText(
                                fromF5
                                        ? "Last key detected: " + MacroPrefs.formatAltVTriggerLabel(MainActivity.this) + " → Alt+V triggered system-wide!"
                                        : "Last key detected: Alt+V (Step 3 triggered system-wide)"
                        );
                    }
                    if (clipboardResultView != null) {
                        clipboardResultView.setText(
                                fromF5
                                        ? "Executed " + MacroPrefs.formatAltVTriggerLabel(MainActivity.this) + " → Alt+V!"
                                        : "All 3 steps executed: 1) Ctrl+A → 2) Ctrl+C → 3) Alt+V!"
                        );
                        clipboardResultView.setVisibility(View.VISIBLE);
                    }
                } else if (MacroPrefs.ACTION_KEY_OBSERVED.equals(action)) {
                    String label = intent.getStringExtra(MacroPrefs.EXTRA_KEY_LABEL);
                    if (label != null && keyInspectorView != null) {
                        keyInspectorView.setText(label);
                    }
                    if (recordKeyButton != null) {
                        recordKeyButton.setText("Record Key");
                    }
                    if (recordF5KeyButton != null) {
                        recordF5KeyButton.setText("Record Key");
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
        probePrivilegedEngines();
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
        probePrivilegedEngines();
    }

    @Override
    protected void onPause() {
        super.onPause();
        MacroPrefs.setRecordingTarget(MacroPrefs.RECORD_TARGET_NONE);
        try {
            unregisterReceiver(stateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void probePrivilegedEngines() {
        if (ShizukuBridge.isReadyAndAuthorized()) {
            ShizukuBridge.autoBootstrapSystemAccessAsync(this);
        } else if (ShizukuBridge.isBinderAlive() && !autoPromptedShizukuOnce) {
            autoPromptedShizukuOnce = true;
            ShizukuBridge.requestPermission(1001);
        }
        KeyInjectorClient.pingAsync((active, info) -> refreshUiState());
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            int scan = event.getScanCode();
            String keyName = MacroPrefs.formatKeyCodeName(code);

            int recordTarget = MacroPrefs.getRecordingTarget();
            if (recordTarget != MacroPrefs.RECORD_TARGET_NONE) {
                if (MacroPrefs.isModifierOnlyKey(code)) {
                    Button activeBtn = recordTarget == MacroPrefs.RECORD_TARGET_F5
                            ? recordF5KeyButton
                            : recordKeyButton;
                    if (activeBtn != null) {
                        activeBtn.setText("Press non-modifier…");
                    }
                    return true;
                }
                MacroPrefs.setRecordingTarget(MacroPrefs.RECORD_TARGET_NONE);
                if (recordTarget == MacroPrefs.RECORD_TARGET_F5) {
                    MacroPrefs.setAltVTriggerKeyWithScanCode(
                            this,
                            code,
                            scan,
                            event.isCtrlPressed(),
                            event.isAltPressed(),
                            event.isShiftPressed()
                    );
                    recordF5KeyButton.setText("Record Key");
                    Toast.makeText(
                            this,
                            "Alt+V trigger updated to " + MacroPrefs.formatAltVTriggerLabel(this),
                            Toast.LENGTH_SHORT
                    ).show();
                } else {
                    MacroPrefs.setTriggerKeyWithScanCode(
                            this,
                            code,
                            scan,
                            event.isCtrlPressed(),
                            event.isAltPressed(),
                            event.isShiftPressed()
                    );
                    recordKeyButton.setText("Record Key");
                    Toast.makeText(
                            this,
                            "Select+Copy trigger updated to " + MacroPrefs.formatTriggerLabel(this),
                            Toast.LENGTH_SHORT
                    ).show();
                }
                refreshUiState();
                return true;
            }

            if (keyInspectorView != null) {
                String prefix = event.isAltPressed() ? "Alt+" : (event.isCtrlPressed() ? "Ctrl+" : "");
                keyInspectorView.setText(
                        "Last key detected: " + prefix + keyName + " (keyCode=" + code + ", scanCode=" + scan + ")"
                );
            }

            if (!F4MacroAccessibilityService.isRunning() && event.getRepeatCount() == 0) {
                if (MacroPrefs.matchesTriggerEvent(this, event)) {
                    runLocalSandboxMacro();
                    return true;
                }
                if (MacroPrefs.matchesAltVTriggerEvent(this, event)) {
                    runLocalSandboxAltVOnly();
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void runLocalSandboxAltVOnly() {
        final String f5Trig = MacroPrefs.formatAltVTriggerLabel(this);

        // If Shizuku or Daemon is active, test REAL OS-wide `cmd input keycombination KEYCODE_ALT_LEFT KEYCODE_V`!
        if (ShizukuBridge.isReadyAndAuthorized()) {
            ShizukuBridge.tryRunAltVAsync(ok -> {
                MacroPrefs.recordExecution(MainActivity.this, ok ? "shizuku-f5-altv" : "in-app-f5-altv");
                clipboardResultView.setText(
                        ok
                                ? "Dispatched REAL Googlebook OS Alt+V via Shizuku (`cmd input keycombination KEYCODE_ALT_LEFT KEYCODE_V`)!"
                                : "Executed " + f5Trig + " → Alt+V!"
                );
                clipboardResultView.setVisibility(View.VISIBLE);
                refreshUiState();
            });
            return;
        }
        if (KeyInjectorClient.isLastKnownActive()) {
            KeyInjectorClient.tryRunAltVOnlyAsync(ok -> {
                MacroPrefs.recordExecution(MainActivity.this, ok ? "daemon-f5-altv" : "in-app-f5-altv");
                clipboardResultView.setText(
                        ok
                                ? "Dispatched REAL Googlebook OS Alt+V via Hardware Daemon (`cmd input keycombination`)!"
                                : "Executed " + f5Trig + " → Alt+V!"
                );
                clipboardResultView.setVisibility(View.VISIBLE);
                refreshUiState();
            });
            return;
        }

        long now = SystemClock.uptimeMillis();
        int meta = KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
        dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_V, 0, meta));
        dispatchKeyEvent(new KeyEvent(now, now + 5, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_V, 0, meta));

        MacroPrefs.recordExecution(MainActivity.this, "in-app-f5-altv");
        if (keyInspectorView != null) {
            keyInspectorView.setText("Last key detected: " + f5Trig + " → Alt+V (sandbox)");
        }
        clipboardResultView.setText(
                "In-window Alt+V simulated! Note: For Googlebook OS System UI Alt+V shortcuts, connect Shizuku or Wireless Debugging above."
        );
        clipboardResultView.setVisibility(View.VISIBLE);
        refreshUiState();
    }

    private void runLocalSandboxMacro() {
        View focused = getCurrentFocus();
        final EditText target = (focused instanceof EditText) ? (EditText) focused : sandboxEditText;
        if (target == null) return;

        target.requestFocus();
        target.selectAll();

        final int delay = MacroPrefs.getStepDelayMs(this);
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

            mainHandler.postDelayed(() -> {
                if (ShizukuBridge.isReadyAndAuthorized()) {
                    ShizukuBridge.tryRunAltVAsync(ok -> {
                        MacroPrefs.recordExecution(MainActivity.this, "shizuku-3step");
                        clipboardResultView.setText(
                                "Executed all 3 steps: 1) Ctrl+A → 2) Ctrl+C (" + selected.length() + " chars) → 3) OS Alt+V (Shizuku)!"
                        );
                        clipboardResultView.setVisibility(View.VISIBLE);
                        refreshUiState();
                    });
                    return;
                }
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
        boolean shizukuReady = ShizukuBridge.isReadyAndAuthorized();
        boolean shizukuBinderAlive = ShizukuBridge.isBinderAlive();
        boolean shizukuInstalled = ShizukuBridge.isShizukuInstalled(this);
        boolean hwDaemonActive = KeyInjectorClient.isLastKnownActive();

        boolean masterOn = MacroPrefs.isEnabled(this);
        boolean altVOn = MacroPrefs.isEnableAltV(this);
        boolean f5On = MacroPrefs.isF5AltVEnabled(this);
        int delay = MacroPrefs.getStepDelayMs(this);
        String trigger = MacroPrefs.formatTriggerLabel(this);
        String f5Trigger = MacroPrefs.formatAltVTriggerLabel(this);
        int runs = MacroPrefs.getRunCount(this);
        String lastEngine = MacroPrefs.getLastEngine(this);

        masterSwitch.setChecked(masterOn);
        if (altVSwitch != null) {
            altVSwitch.setChecked(altVOn);
        }
        if (f5AltVSwitch != null) {
            f5AltVSwitch.setChecked(f5On);
        }
        toastSwitch.setChecked(MacroPrefs.isToastFeedback(this));
        if (chromePassSwitch != null) {
            chromePassSwitch.setChecked(MacroPrefs.isPassThroughInChrome(this));
        }
        delaySeekBar.setProgress(delay);
        delayValueView.setText(delay + " ms");
        triggerBadgeView.setText(trigger);
        if (f5TriggerBadgeView != null) {
            f5TriggerBadgeView.setText(f5Trigger);
        }

        String line1 = altVOn
                ? "[" + trigger + "] → 1. Ctrl+A → 2. Ctrl+C → 3. Alt+V (" + delay + "ms)"
                : "[" + trigger + "] → 1. Ctrl+A → 2. Ctrl+C (" + delay + "ms)";
        String line2 = f5On
                ? "\n[" + f5Trigger + "] → Alt+V (direct)"
                : "\n[" + f5Trigger + "] → Off";
        pipelineSummaryView.setText(line1 + line2);

        runStatsView.setText(
                "Runs: " + runs + (lastEngine.isEmpty() ? "" : " · " + lastEngine)
        );

        // OS-Wide Alt+V Bridge Card (Shizuku / Wireless Debugging)
        if (hwInjectorBadge != null && hwInjectorDetail != null && shizukuActionBtn != null) {
            if (shizukuReady) {
                hwInjectorBadge.setText("SHIZUKU ACTIVE (OS ALT+V ON)");
                hwInjectorBadge.setTextColor(Color.parseColor("#15803D"));
                hwInjectorBadge.setBackground(roundedRect("#DCFCE7", "#86EFAC", 999));
                hwInjectorDetail.setText(
                        "Connected to Shizuku (uid=" + ShizukuBridge.getServerUid() + ")! "
                                + "Both F4 and F5 now dispatch genuine Googlebook OS `cmd input keycombination KEYCODE_ALT_LEFT KEYCODE_V` across ALL apps, unfocused windows, and System UI."
                );
                shizukuActionBtn.setText("Shizuku Connected ✓ (Tap to Re-Sync)");
            } else if (hwDaemonActive) {
                hwInjectorBadge.setText("DAEMON ACTIVE (OS ALT+V ON)");
                hwInjectorBadge.setTextColor(Color.parseColor("#15803D"));
                hwInjectorBadge.setBackground(roundedRect("#DCFCE7", "#86EFAC", 999));
                hwInjectorDetail.setText(
                        "Wireless Debugging Hardware Key Injector is active (" + KeyInjectorClient.getLastBackendInfo() + ")! "
                                + "Dispatching genuine Googlebook OS `cmd input keycombination KEYCODE_ALT_LEFT KEYCODE_V` across ALL apps and System UI."
                );
                shizukuActionBtn.setText(shizukuInstalled ? "Switch to Shizuku (Optional)" : "Hardware Daemon Active ✓");
            } else if (shizukuBinderAlive) {
                hwInjectorBadge.setText("TAP TO ALLOW SHIZUKU");
                hwInjectorBadge.setTextColor(Color.parseColor("#B45309"));
                hwInjectorBadge.setBackground(roundedRect("#FEF3C7", "#FCD34D", 999));
                hwInjectorDetail.setText(
                        "Shizuku is running on your Lenovo Googlebook! Tap \"1-Tap Authorize Shizuku\" below and click Allow so F4 & F5 can fire real OS-level Alt+V across Googlebook System UI and all apps."
                );
                shizukuActionBtn.setText("1-Tap Authorize Shizuku (Enable OS Alt+V)");
            } else if (shizukuInstalled) {
                hwInjectorBadge.setText("START SHIZUKU FOR ALT+V");
                hwInjectorBadge.setTextColor(Color.parseColor("#B45309"));
                hwInjectorBadge.setBackground(roundedRect("#FEF3C7", "#FCD34D", 999));
                hwInjectorDetail.setText(
                        "Why Alt+V needs Shizuku or Wireless Debugging: Googlebook OS handles Alt+V at the System UI / InputManager level. Tap below to open Shizuku (start Wireless Debugging inside Shizuku), then return here!"
                );
                shizukuActionBtn.setText("Open Shizuku App on Googlebook");
            } else {
                hwInjectorBadge.setText("REQUIRED FOR GLOBAL ALT+V");
                hwInjectorBadge.setTextColor(Color.parseColor("#B45309"));
                hwInjectorBadge.setBackground(roundedRect("#FEF3C7", "#FCD34D", 999));
                hwInjectorDetail.setText(
                        "Why Alt+V needs Shizuku or Wireless Debugging: Googlebook OS intercepts Alt+V at the OS InputManager / System UI level (outside normal app permissions). "
                                + "Either use Shizuku (1 tap, zero Terminal) OR paste the fixed Googlebook User-" + ShizukuBridge.resolveCurrentAndroidUserId() + " Terminal command below!"
                );
                shizukuActionBtn.setText("Check Shizuku Connection");
            }
        }

        if (accEnabled) {
            serviceStatusBadge.setText("INTERCEPTING F4 & F5");
            serviceStatusBadge.setTextColor(Color.parseColor("#15803D"));
            serviceStatusBadge.setBackground(roundedRect("#DCFCE7", "#86EFAC", 999));
            serviceStatusDetail.setText(
                    "F4 & F5 physical key listener is ON (your normal keyboard stays active)!"
            );
        } else {
            serviceStatusBadge.setText("TURN ON ACCESSIBILITY");
            serviceStatusBadge.setTextColor(Color.parseColor("#B45309"));
            serviceStatusBadge.setBackground(roundedRect("#FEF3C7", "#FCD34D", 999));
            serviceStatusDetail.setText(
                    "Note: Authorizing Shizuku above automatically turns this ON for you! Or enable manually in 2 taps below:"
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
        keyIcon.setText("F4·F5");
        keyIcon.setTextColor(Color.WHITE);
        keyIcon.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        keyIcon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        keyIcon.setPadding(dp(12), dp(8), dp(12), dp(8));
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
        appTitle.setText("F4 (Select/Copy/Alt+V) & F5 (Alt+V)");
        appTitle.setTextColor(Color.parseColor("#0F172A"));
        appTitle.setTypeface(Typeface.DEFAULT_BOLD);
        appTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        titleCol.addView(appTitle);

        TextView appSubtitle = new TextView(this);
        appSubtitle.setText("Lenovo Googlebook OS (v2.2.0) · Shizuku + InputManager Alt+V");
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

        // 2. OS-Wide Alt+V Bridge Card (Shizuku 1-Tap + Fixed Googlebook User-10 Wireless Debugging)
        LinearLayout hwCard = createCard();
        LinearLayout hwHeader = new LinearLayout(this);
        hwHeader.setOrientation(LinearLayout.HORIZONTAL);
        hwHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView hwTitle = createSectionTitle("1. OS-Wide Alt+V Engine (Shizuku / ADB)");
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
        hwInjectorDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        LinearLayout.LayoutParams hwdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hwdLp.topMargin = dp(8);
        hwdLp.bottomMargin = dp(10);
        hwInjectorDetail.setLayoutParams(hwdLp);
        hwCard.addView(hwInjectorDetail);

        shizukuActionBtn = createStyledButton("1-Tap Authorize Shizuku (Enable OS Alt+V)", true);
        LinearLayout.LayoutParams shzLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        shzLp.bottomMargin = dp(8);
        shizukuActionBtn.setLayoutParams(shzLp);
        shizukuActionBtn.setOnClickListener(v -> {
            if (ShizukuBridge.isReadyAndAuthorized()) {
                ShizukuBridge.autoBootstrapSystemAccessAsync(this);
                refreshUiState();
                Toast.makeText(this, "Shizuku OS Alt+V engine is active!", Toast.LENGTH_SHORT).show();
            } else if (ShizukuBridge.isBinderAlive()) {
                ShizukuBridge.requestPermission(1001);
            } else if (ShizukuBridge.isShizukuInstalled(this)) {
                ShizukuBridge.openShizukuManagerApp(this);
            } else {
                Toast.makeText(
                        this,
                        "Shizuku not running — install/start Shizuku or use Copy Terminal Command below.",
                        Toast.LENGTH_LONG
                ).show();
            }
        });
        hwCard.addView(shizukuActionBtn);

        LinearLayout hwBtns = new LinearLayout(this);
        hwBtns.setOrientation(LinearLayout.HORIZONTAL);

        Button copyCmdBtn = createStyledButton("Copy Terminal Command (No Shizuku)", false);
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        ccLp.setMarginEnd(dp(6));
        copyCmdBtn.setLayoutParams(ccLp);
        copyCmdBtn.setOnClickListener(v -> {
            String cmd = KeyInjectorClient.buildGooglebookActivationCommand(this);
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Googlebook F4/F5 Injector Command", cmd));
            }
            Toast.makeText(
                    this,
                    "Copied fixed Googlebook User-" + ShizukuBridge.resolveCurrentAndroidUserId() + " command! Paste into Googlebook Linux Terminal after `adb connect`.",
                    Toast.LENGTH_LONG
            ).show();
        });
        hwBtns.addView(copyCmdBtn);

        Button checkHwBtn = createStyledButton("Check Status", false);
        checkHwBtn.setOnClickListener(v -> {
            KeyInjectorClient.pingAsync((active, info) -> {
                refreshUiState();
                String statusMsg;
                if (ShizukuBridge.isReadyAndAuthorized()) {
                    statusMsg = "Shizuku OS Alt+V CONNECTED (uid=" + ShizukuBridge.getServerUid() + ")";
                } else if (active) {
                    statusMsg = "Hardware Daemon OS Alt+V CONNECTED (" + info + ")";
                } else {
                    statusMsg = "Not connected yet — authorize Shizuku or run Terminal command for OS-wide Alt+V";
                }
                Toast.makeText(MainActivity.this, statusMsg, Toast.LENGTH_LONG).show();
            });
        });
        hwBtns.addView(checkHwBtn);
        hwCard.addView(hwBtns);

        container.addView(hwCard);

        // 3. Googlebook OS F4 & F5 Key Listener Card
        LinearLayout statusCard = createCard();

        LinearLayout statusHeader = new LinearLayout(this);
        statusHeader.setOrientation(LinearLayout.HORIZONTAL);
        statusHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView statusTitle = createSectionTitle("2. Physical F4 & F5 Key Listener");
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
        serviceStatusDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        LinearLayout.LayoutParams sdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sdLp.topMargin = dp(6);
        sdLp.bottomMargin = dp(10);
        serviceStatusDetail.setLayoutParams(sdLp);
        statusCard.addView(serviceStatusDetail);

        LinearLayout accBtnsRow = new LinearLayout(this);
        accBtnsRow.setOrientation(LinearLayout.HORIZONTAL);

        Button allowRestrictedBtn = createStyledButton("App Info (Allow Restricted)", false);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        arLp.setMarginEnd(dp(6));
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
                        "In App Info: click ⋮ (top-right) → Allow restricted settings",
                        Toast.LENGTH_LONG
                ).show();
            } catch (Exception e) {
                Toast.makeText(
                        this,
                        "Open Googlebook Settings → Apps → F4 & F5 Macro → ⋮ → Allow restricted settings",
                        Toast.LENGTH_LONG
                ).show();
            }
        });
        accBtnsRow.addView(allowRestrictedBtn);

        Button openAccBtn = createStyledButton("Open Accessibility", false);
        LinearLayout.LayoutParams oaLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        oaLp.setMarginStart(dp(6));
        openAccBtn.setLayoutParams(oaLp);
        openAccBtn.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(
                        this,
                        "Open Googlebook Settings → Accessibility → F4 (Select/Copy/Alt+V) & F5 (Alt+V)",
                        Toast.LENGTH_LONG
                ).show();
            }
        });
        accBtnsRow.addView(openAccBtn);
        statusCard.addView(accBtnsRow);

        container.addView(statusCard);

        // 4. Live Test Text Window Card
        LinearLayout sandboxCard = createCard();
        LinearLayout sbHeader = new LinearLayout(this);
        sbHeader.setOrientation(LinearLayout.HORIZONTAL);
        sbHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView sbTitle = createSectionTitle("Live F4 & F5 Test Window");
        sbTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sbHeader.addView(sbTitle);

        runStatsView = new TextView(this);
        runStatsView.setTextColor(Color.parseColor("#64748B"));
        runStatsView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sbHeader.addView(runStatsView);
        sandboxCard.addView(sbHeader);

        TextView sbHint = new TextView(this);
        sbHint.setText("Click inside the box below and press F4 (Ctrl+A → Ctrl+C → Alt+V) or F5 (Alt+V):");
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
                "Click inside this active text window on your Lenovo Googlebook!\n"
                        + "• Press F4 → 1) Ctrl+A → 2) Ctrl+C → 3) Alt+V\n"
                        + "• Press F5 → Alt+V directly across ANY Googlebook OS app & System UI!"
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

        Button simBtn = createStyledButton("Test F4", true);
        LinearLayout.LayoutParams simLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        simLp.setMarginEnd(dp(4));
        simBtn.setLayoutParams(simLp);
        simBtn.setOnClickListener(v -> runLocalSandboxMacro());
        sbButtons.addView(simBtn);

        Button simF5Btn = createStyledButton("Test F5 (Alt+V)", false);
        LinearLayout.LayoutParams simF5Lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        simF5Lp.setMarginStart(dp(4));
        simF5Lp.setMarginEnd(dp(4));
        simF5Btn.setLayoutParams(simF5Lp);
        simF5Btn.setOnClickListener(v -> runLocalSandboxAltVOnly());
        sbButtons.addView(simF5Btn);

        Button verifyClipBtn = createStyledButton("Verify Clip", false);
        LinearLayout.LayoutParams verLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        verLp.setMarginStart(dp(4));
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

        // 5. Trigger Keys & Sequence Options Card
        LinearLayout settingsCard = createCard();
        settingsCard.addView(createSectionTitle("Trigger Keys & Sequence Options"));

        // F4 Row
        LinearLayout trigRow = new LinearLayout(this);
        trigRow.setOrientation(LinearLayout.HORIZONTAL);
        trigRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        trLp.topMargin = dp(12);
        trigRow.setLayoutParams(trLp);

        TextView trigLabel = new TextView(this);
        trigLabel.setText("Select+Copy Key:");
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

        recordKeyButton = createStyledButton("Record Key", false);
        recordKeyButton.setOnClickListener(v -> {
            boolean startRec = MacroPrefs.getRecordingTarget() != MacroPrefs.RECORD_TARGET_F4;
            MacroPrefs.setRecordingTarget(startRec ? MacroPrefs.RECORD_TARGET_F4 : MacroPrefs.RECORD_TARGET_NONE);
            recordKeyButton.setText(startRec ? "Press any key…" : "Record Key");
            if (recordF5KeyButton != null) {
                recordF5KeyButton.setText("Record Key");
            }
        });
        trigRow.addView(recordKeyButton);

        Button resetBtn = createStyledButton("Reset F4", false);
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rbLp.setMarginStart(dp(8));
        resetBtn.setLayoutParams(rbLp);
        resetBtn.setOnClickListener(v -> {
            MacroPrefs.setRecordingTarget(MacroPrefs.RECORD_TARGET_NONE);
            recordKeyButton.setText("Record Key");
            MacroPrefs.resetTriggerToF4(this);
            refreshUiState();
        });
        trigRow.addView(resetBtn);
        settingsCard.addView(trigRow);

        // F5 -> Alt+V Row
        LinearLayout f5TrigRow = new LinearLayout(this);
        f5TrigRow.setOrientation(LinearLayout.HORIZONTAL);
        f5TrigRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams f5TrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        f5TrLp.topMargin = dp(12);
        f5TrigRow.setLayoutParams(f5TrLp);

        TextView f5TrigLabel = new TextView(this);
        f5TrigLabel.setText("Direct Alt+V Key:");
        f5TrigLabel.setTextColor(Color.parseColor("#0F172A"));
        f5TrigLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        f5TrigRow.addView(f5TrigLabel);

        f5TriggerBadgeView = new TextView(this);
        f5TriggerBadgeView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        f5TriggerBadgeView.setTextColor(Color.WHITE);
        f5TriggerBadgeView.setBackground(roundedRect("#0F766E", "#115E59", 6));
        f5TriggerBadgeView.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams f5TbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        f5TbLp.setMarginStart(dp(10));
        f5TriggerBadgeView.setLayoutParams(f5TbLp);
        f5TrigRow.addView(f5TriggerBadgeView);

        View f5Spacer = new View(this);
        f5Spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        f5TrigRow.addView(f5Spacer);

        recordF5KeyButton = createStyledButton("Record Key", false);
        recordF5KeyButton.setOnClickListener(v -> {
            boolean startRec = MacroPrefs.getRecordingTarget() != MacroPrefs.RECORD_TARGET_F5;
            MacroPrefs.setRecordingTarget(startRec ? MacroPrefs.RECORD_TARGET_F5 : MacroPrefs.RECORD_TARGET_NONE);
            recordF5KeyButton.setText(startRec ? "Press any key…" : "Record Key");
            if (recordKeyButton != null) {
                recordKeyButton.setText("Record Key");
            }
        });
        f5TrigRow.addView(recordF5KeyButton);

        Button resetF5Btn = createStyledButton("Reset F5", false);
        LinearLayout.LayoutParams rf5Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rf5Lp.setMarginStart(dp(8));
        resetF5Btn.setLayoutParams(rf5Lp);
        resetF5Btn.setOnClickListener(v -> {
            MacroPrefs.setRecordingTarget(MacroPrefs.RECORD_TARGET_NONE);
            recordF5KeyButton.setText("Record Key");
            MacroPrefs.resetAltVTriggerToF5(this);
            refreshUiState();
        });
        f5TrigRow.addView(resetF5Btn);
        settingsCard.addView(f5TrigRow);

        // Standalone F5 -> Alt+V Enable toggle row
        LinearLayout f5EnableRow = new LinearLayout(this);
        f5EnableRow.setOrientation(LinearLayout.HORIZONTAL);
        f5EnableRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams f5EnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        f5EnLp.topMargin = dp(14);
        f5EnableRow.setLayoutParams(f5EnLp);

        TextView f5EnableLabel = new TextView(this);
        f5EnableLabel.setText("Enable F5 → Alt+V standalone hotkey");
        f5EnableLabel.setTextColor(Color.parseColor("#0F172A"));
        f5EnableLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        f5EnableLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        f5EnableRow.addView(f5EnableLabel);

        f5AltVSwitch = new Switch(this);
        f5AltVSwitch.setChecked(MacroPrefs.isF5AltVEnabled(this));
        f5AltVSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
            MacroPrefs.setF5AltVEnabled(MainActivity.this, isChecked);
            refreshUiState();
        });
        f5EnableRow.addView(f5AltVSwitch);
        settingsCard.addView(f5EnableRow);

        // Delay slider row
        LinearLayout delayHeader = new LinearLayout(this);
        delayHeader.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams dhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        dhLp.topMargin = dp(16);
        delayHeader.setLayoutParams(dhLp);

        TextView delayTitle = new TextView(this);
        delayTitle.setText("Pause between F4 steps (Ctrl+A, Ctrl+C, Alt+V):");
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
        altVLabel.setText("F4 Step 3: Also perform Alt+V automatically after Ctrl+C");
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
        chromeLabel.setText("Bypass OS engine in Chrome (keep OFF for OS-level Alt+V)");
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
        toastLabel.setText("Show confirmation toast when F4 or F5 runs");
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
