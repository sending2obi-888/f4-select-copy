/**
 * F4 Select All & Copy — Keyboard-Independent Background Service Worker (Manifest V3)
 *
 * Works immediately regardless of which keyboard layout / input method is active on
 * the Lenovo Chromebook (no custom keyboard selection needed). Automatically injects
 * `content_script.js` into already-open tabs upon install or startup so existing windows
 * respond to F4 right away without reloading.
 */

const DEFAULT_SETTINGS = Object.freeze({
  enabled: true,
  triggerCode: 'F4',
  triggerKey: 'F4',
  requireCtrl: false,
  requireAlt: false,
  requireShift: false,
  stepDelayMs: 40,
  badgeFeedback: true,
  allowInPasswordFields: false
});

const DEFAULT_STATS = Object.freeze({
  runCount: 0,
  lastTriggeredAt: null
});

let settings = { ...DEFAULT_SETTINGS };
let stats = { ...DEFAULT_STATS };

async function loadState() {
  try {
    const stored = await chrome.storage.local.get(['settings', 'stats']);
    if (stored.settings) {
      settings = { ...DEFAULT_SETTINGS, ...stored.settings };
    }
    if (stored.stats) {
      stats = { ...DEFAULT_STATS, ...stored.stats };
    }
  } catch (err) {
    console.warn('[F4 Macro] Failed to load storage, using defaults:', err);
  } finally {
    updateActionBadge();
  }
}

const initPromise = loadState();

chrome.storage.onChanged.addListener((changes, area) => {
  if (area !== 'local') return;
  if (changes.settings?.newValue) {
    settings = { ...DEFAULT_SETTINGS, ...changes.settings.newValue };
    updateActionBadge();
  }
  if (changes.stats?.newValue) {
    stats = { ...DEFAULT_STATS, ...changes.stats.newValue };
  }
});

async function injectIntoExistingTabs() {
  if (!chrome.tabs?.query || !chrome.scripting?.executeScript) return;
  try {
    const tabs = await chrome.tabs.query({});
    for (const tab of tabs) {
      if (!tab.id || !tab.url) continue;
      if (!/^(https?|file):/i.test(tab.url)) continue;
      try {
        await chrome.scripting.executeScript({
          target: { tabId: tab.id, allFrames: true },
          files: ['content_script.js']
        });
      } catch (_) {
        // Ignore restricted chrome:// or webstore tabs
      }
    }
  } catch (_) {
    // Ignore tab query errors
  }
}

chrome.runtime.onInstalled.addListener(async (details) => {
  await initPromise;
  await chrome.storage.local.set({ settings, stats });
  updateActionBadge();
  await injectIntoExistingTabs();
  if (details.reason === 'install') {
    chrome.tabs.create({ url: chrome.runtime.getURL('dashboard.html?welcome=1') });
  }
});

chrome.runtime.onStartup?.addListener(async () => {
  await initPromise;
  updateActionBadge();
  await injectIntoExistingTabs();
});

function updateActionBadge(temporaryText = null) {
  if (!chrome.action) return;
  if (temporaryText) {
    chrome.action.setBadgeBackgroundColor({ color: '#16a34a' });
    chrome.action.setBadgeText({ text: temporaryText });
    return;
  }
  if (!settings.enabled) {
    chrome.action.setBadgeBackgroundColor({ color: '#64748b' });
    chrome.action.setBadgeText({ text: 'OFF' });
  } else {
    chrome.action.setBadgeText({ text: '' });
  }
}

function flashCopiedBadge() {
  if (!settings.badgeFeedback || !chrome.action) return;
  updateActionBadge('COPY');
  setTimeout(() => {
    updateActionBadge();
  }, 950);
}

async function recordExecution() {
  stats = {
    ...stats,
    runCount: (stats.runCount || 0) + 1,
    lastTriggeredAt: Date.now()
  };
  flashCopiedBadge();
  try {
    await chrome.storage.local.set({ stats });
  } catch (err) {
    console.warn('[F4 Macro] Could not persist stats:', err);
  }
}

chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
  if (!message || typeof message !== 'object') return false;

  switch (message.type) {
    case 'GET_STATE': {
      initPromise.then(() => {
        sendResponse({
          settings,
          stats,
          keyboardIndependent: true
        });
      });
      return true;
    }

    case 'UPDATE_SETTINGS': {
      initPromise.then(async () => {
        settings = { ...DEFAULT_SETTINGS, ...settings, ...(message.settings || {}) };
        await chrome.storage.local.set({ settings });
        updateActionBadge();
        sendResponse({ ok: true, settings });
      });
      return true;
    }

    case 'RESET_STATS': {
      initPromise.then(async () => {
        stats = { runCount: 0, lastTriggeredAt: null };
        await chrome.storage.local.set({ stats });
        sendResponse({ ok: true, stats });
      });
      return true;
    }

    case 'RECORD_MACRO_RUN': {
      initPromise.then(async () => {
        await recordExecution();
        sendResponse({ ok: true, stats });
      });
      return true;
    }

    default:
      return false;
  }
});
