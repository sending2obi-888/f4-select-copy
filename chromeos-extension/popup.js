const enabledToggle = document.getElementById('enabledToggle');
const forceNativeToggle = document.getElementById('forceNativeToggle');
const delayRange = document.getElementById('delayRange');
const delayLabel = document.getElementById('delayLabel');
const statusPill = document.getElementById('statusPill');
const statusHelp = document.getElementById('statusHelp');
const runCountEl = document.getElementById('runCount');
const lastRunText = document.getElementById('lastRunText');
const triggerKeycap = document.getElementById('triggerKeycap');
const pipeTrigger = document.getElementById('pipeTrigger');
const reinjectBtn = document.getElementById('reinjectBtn');
const openDashboardBtn = document.getElementById('openDashboardBtn');

function formatTrigger(settings) {
  const parts = [];
  if (settings.requireCtrl) parts.push('Ctrl');
  if (settings.requireAlt) parts.push('Alt');
  if (settings.requireShift) parts.push('Shift');
  parts.push(settings.triggerKey || settings.triggerCode || 'F4');
  return parts.join('+');
}

function renderState(state) {
  const { settings, stats } = state;
  enabledToggle.checked = Boolean(settings.enabled);
  forceNativeToggle.checked = Boolean(settings.forceNativeKeystrokes);
  delayRange.value = Number(settings.stepDelayMs ?? 40);
  delayLabel.textContent = `${delayRange.value}ms`;

  const trig = formatTrigger(settings);
  triggerKeycap.textContent = trig;
  pipeTrigger.textContent = trig;

  runCountEl.textContent = String(stats.runCount || 0);
  if (stats.lastTriggeredAt) {
    const secs = Math.max(1, Math.round((Date.now() - stats.lastTriggeredAt) / 1000));
    lastRunText.textContent = secs < 60 ? `${secs}s ago` : `${Math.round(secs / 60)}m ago`;
  } else {
    lastRunText.textContent = settings.enabled ? 'Ready' : 'Paused';
  }

  if (settings.enabled) {
    statusPill.className = 'status-pill ok';
    statusPill.textContent = settings.forceNativeKeystrokes ? 'Native Keystrokes' : 'Active — All Apps';
    statusHelp.textContent = settings.forceNativeKeystrokes
      ? 'Dispatches native browser Ctrl+A then Ctrl+C directly into every app, iframe, and Citrix/CRM window.'
      : 'Covers Chrome, PWAs (CDK CRM), dynamic iframes, Shadow DOM, and Citrix/Canvas—with any active keyboard.';
  } else {
    statusPill.className = 'status-pill warn';
    statusPill.textContent = 'Paused';
    statusHelp.textContent = 'Turn the switch above back ON to resume F4 → Ctrl+A → Ctrl+C.';
  }
}

function refresh() {
  chrome.runtime.sendMessage({ type: 'GET_STATE' }, (resp) => {
    if (!chrome.runtime.lastError && resp) {
      renderState(resp);
    }
  });
}

enabledToggle.addEventListener('change', () => {
  chrome.runtime.sendMessage(
    { type: 'UPDATE_SETTINGS', settings: { enabled: enabledToggle.checked } },
    () => refresh()
  );
});

forceNativeToggle.addEventListener('change', () => {
  chrome.runtime.sendMessage(
    { type: 'UPDATE_SETTINGS', settings: { forceNativeKeystrokes: forceNativeToggle.checked } },
    () => refresh()
  );
});

delayRange.addEventListener('input', () => {
  delayLabel.textContent = `${delayRange.value}ms`;
});

delayRange.addEventListener('change', () => {
  chrome.runtime.sendMessage(
    { type: 'UPDATE_SETTINGS', settings: { stepDelayMs: Number(delayRange.value) } },
    () => refresh()
  );
});

reinjectBtn.addEventListener('click', () => {
  const prev = reinjectBtn.textContent;
  reinjectBtn.textContent = 'Syncing open app windows…';
  chrome.runtime.sendMessage({ type: 'REINJECT_ALL' }, () => {
    reinjectBtn.textContent = 'Synced All Open Apps!';
    setTimeout(() => {
      reinjectBtn.textContent = prev;
    }, 1500);
  });
});

openDashboardBtn.addEventListener('click', () => {
  chrome.tabs.create({ url: chrome.runtime.getURL('dashboard.html') });
  window.close();
});

refresh();
