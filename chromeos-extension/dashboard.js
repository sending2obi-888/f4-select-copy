const masterToggle = document.getElementById('masterToggle');
const statusBadge = document.getElementById('statusBadge');
const heroKeycap = document.getElementById('heroKeycap');
const pipeKey = document.getElementById('pipeKey');
const pipeAltV = document.getElementById('pipeAltV');
const pipeDelay = document.getElementById('pipeDelay');
const sandboxTriggerName = document.getElementById('sandboxTriggerName');
const currentTriggerBadge = document.getElementById('currentTriggerBadge');
const totalRuns = document.getElementById('totalRuns');
const sandboxTextarea = document.getElementById('sandboxTextarea');
const lastKeyInspector = document.getElementById('lastKeyInspector');
const sandboxToast = document.getElementById('sandboxToast');
const pasteVerifyBtn = document.getElementById('pasteVerifyBtn');
const recordKeyBtn = document.getElementById('recordKeyBtn');
const resetF4Btn = document.getElementById('resetF4Btn');
const dashboardDelayRange = document.getElementById('dashboardDelayRange');
const dashboardDelayValue = document.getElementById('dashboardDelayValue');
const enableAltVDashboardToggle = document.getElementById('enableAltVDashboardToggle');
const enableF5AltVDashboardToggle = document.getElementById('enableF5AltVDashboardToggle');
const badgeFeedbackToggle = document.getElementById('badgeFeedbackToggle');
const forceNativeDashboardToggle = document.getElementById('forceNativeDashboardToggle');
const copyKeyboardSettingsUrlBtn = document.getElementById('copyKeyboardSettingsUrlBtn');
const copyPathBanner = document.getElementById('copyPathBanner');

let isRecordingKey = false;
let lastCopyObservedAt = 0;

function formatTrigger(settings) {
  const parts = [];
  if (settings.requireCtrl) parts.push('Ctrl');
  if (settings.requireAlt) parts.push('Alt');
  if (settings.requireShift) parts.push('Shift');
  parts.push(settings.triggerKey || settings.triggerCode || 'F4');
  return parts.join('+');
}

function showToast(el, text) {
  el.textContent = text;
  el.classList.add('visible');
  clearTimeout(el._hideTimer);
  el._hideTimer = setTimeout(() => {
    el.classList.remove('visible');
  }, 4200);
}

function render(state) {
  const { settings, stats } = state;
  const altVOn = settings.enableAltV !== false;
  const f5On = settings.enableF5AltV !== false;
  masterToggle.checked = Boolean(settings.enabled);
  if (enableAltVDashboardToggle) {
    enableAltVDashboardToggle.checked = altVOn;
  }
  if (enableF5AltVDashboardToggle) {
    enableF5AltVDashboardToggle.checked = f5On;
  }
  if (pipeAltV) {
    pipeAltV.style.opacity = altVOn ? '1' : '0.4';
  }
  badgeFeedbackToggle.checked = Boolean(settings.badgeFeedback);
  if (forceNativeDashboardToggle) {
    forceNativeDashboardToggle.checked = Boolean(settings.forceNativeKeystrokes);
  }

  const delay = Number(settings.stepDelayMs ?? 40);
  dashboardDelayRange.value = delay;
  dashboardDelayValue.textContent = `${delay}ms`;
  pipeDelay.textContent = `${delay}ms`;

  const label = formatTrigger(settings);
  heroKeycap.textContent = f5On ? `${label}·F5` : label;
  pipeKey.textContent = label;
  sandboxTriggerName.textContent = f5On ? `${label} or F5` : label;
  currentTriggerBadge.textContent = label;

  totalRuns.textContent = String(stats.runCount || 0);

  if (settings.enabled) {
    statusBadge.className = 'status-pill ok';
    statusBadge.textContent = f5On ? 'Active — F4 & F5' : 'Active — All Apps';
  } else {
    statusBadge.className = 'status-pill warn';
    statusBadge.textContent = 'Paused';
  }
}

function refresh() {
  chrome.runtime.sendMessage({ type: 'GET_STATE' }, (resp) => {
    if (!chrome.runtime.lastError && resp) {
      render(resp);
    }
  });
}

function updateSettings(partial) {
  chrome.runtime.sendMessage({ type: 'UPDATE_SETTINGS', settings: partial }, () => {
    refresh();
  });
}

masterToggle.addEventListener('change', () => {
  updateSettings({ enabled: masterToggle.checked });
});

enableAltVDashboardToggle?.addEventListener('change', () => {
  updateSettings({ enableAltV: enableAltVDashboardToggle.checked });
});

enableF5AltVDashboardToggle?.addEventListener('change', () => {
  updateSettings({ enableF5AltV: enableF5AltVDashboardToggle.checked });
});

badgeFeedbackToggle.addEventListener('change', () => {
  updateSettings({ badgeFeedback: badgeFeedbackToggle.checked });
});

forceNativeDashboardToggle?.addEventListener('change', () => {
  updateSettings({ forceNativeKeystrokes: forceNativeDashboardToggle.checked });
});

dashboardDelayRange.addEventListener('input', () => {
  dashboardDelayValue.textContent = `${dashboardDelayRange.value}ms`;
  pipeDelay.textContent = `${dashboardDelayRange.value}ms`;
});

dashboardDelayRange.addEventListener('change', () => {
  updateSettings({ stepDelayMs: Number(dashboardDelayRange.value) });
});

window.addEventListener(
  'keydown',
  (e) => {
    if (isRecordingKey) {
      e.preventDefault();
      e.stopPropagation();

      if (['Control', 'Shift', 'Alt', 'Meta'].includes(e.key)) {
        recordKeyBtn.textContent = 'Press non-modifier key…';
        return;
      }

      isRecordingKey = false;
      delete document.documentElement.dataset.f4RecordingKey;
      recordKeyBtn.textContent = 'Record Key…';

      updateSettings({
        triggerCode: e.code || e.key,
        triggerKey: e.key || e.code,
        requireCtrl: Boolean(e.ctrlKey),
        requireAlt: Boolean(e.altKey),
        requireShift: Boolean(e.shiftKey)
      });
      return;
    }

    const mods = [];
    if (e.ctrlKey) mods.push('Ctrl');
    if (e.altKey) mods.push('Alt');
    if (e.shiftKey) mods.push('Shift');
    const prefix = mods.length ? `${mods.join('+')}+` : '';
    lastKeyInspector.textContent = `${prefix}${e.key} (code="${e.code}")`;

    if (e.altKey && (e.code === 'KeyV' || e.key.toLowerCase() === 'v')) {
      const hadCopy = Date.now() - lastCopyObservedAt < 1000;
      showToast(
        sandboxToast,
        hadCopy
          ? 'All 3 steps succeeded! 1) Ctrl+A (Selected All) → 2) Ctrl+C (Copied) → 3) Alt+V fired!'
          : 'Step 3 Alt+V detected!'
      );
      setTimeout(refresh, 100);
    }
  },
  true
);

sandboxTextarea.addEventListener('copy', () => {
  lastCopyObservedAt = Date.now();
  showToast(sandboxToast, 'Step 1 (Ctrl+A) + Step 2 (Ctrl+C) copied text — firing Step 3 (Alt+V)…');
  setTimeout(refresh, 120);
});

pasteVerifyBtn.addEventListener('click', async () => {
  try {
    const clip = await navigator.clipboard.readText();
    const preview = clip.length > 90 ? `${clip.slice(0, 90)}…` : clip;
    showToast(sandboxToast, `Clipboard verified (${clip.length} chars): "${preview}"`);
  } catch (_) {
    showToast(sandboxToast, 'Click inside the text box and press Ctrl+V to verify your copied text!');
  }
});

recordKeyBtn.addEventListener('click', () => {
  isRecordingKey = !isRecordingKey;
  if (isRecordingKey) {
    document.documentElement.dataset.f4RecordingKey = 'true';
    recordKeyBtn.textContent = 'Press desired key now…';
  } else {
    delete document.documentElement.dataset.f4RecordingKey;
    recordKeyBtn.textContent = 'Record Key…';
  }
});

resetF4Btn.addEventListener('click', () => {
  isRecordingKey = false;
  delete document.documentElement.dataset.f4RecordingKey;
  recordKeyBtn.textContent = 'Record Key…';
  updateSettings({
    triggerCode: 'F4',
    triggerKey: 'F4',
    requireCtrl: false,
    requireAlt: false,
    requireShift: false
  });
});

copyKeyboardSettingsUrlBtn.addEventListener('click', async () => {
  const pathText = 'chrome://os-settings/per-device-keyboard';
  try {
    await navigator.clipboard.writeText(pathText);
    copyPathBanner.textContent =
      'Copied "chrome://os-settings/per-device-keyboard" — paste it into your Chromebook address bar!';
    copyPathBanner.classList.add('visible');
  } catch (_) {
    copyPathBanner.textContent =
      'Paste chrome://os-settings/per-device-keyboard into your Chromebook address bar.';
    copyPathBanner.classList.add('visible');
  }
});

chrome.storage?.onChanged?.addListener(() => {
  refresh();
});

refresh();
