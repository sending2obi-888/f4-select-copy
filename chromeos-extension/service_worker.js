/**
 * F4 Select, Copy & Alt+V — All-Apps Background Service Worker (v1.3.0)
 *
 * Pressing F4 executes three actions in sequence across all Chrome tabs, standalone
 * ChromeOS Web Apps / PWAs (including CDK CRM), nested/sandboxed iframes, closed
 * Shadow DOM, and Canvas/Citrix apps—regardless of which keyboard layout is active:
 *   1. Ctrl + A (Select All)
 *   2. Ctrl + C (Copy)
 *   3. Alt  + V (Third Action)
 */

const DEFAULT_SETTINGS = Object.freeze({
  enabled: true,
  triggerCode: 'F4',
  triggerKey: 'F4',
  requireCtrl: false,
  requireAlt: false,
  requireShift: false,
  stepDelayMs: 40,
  enableAltV: true,
  enableF5AltV: true,
  altVTriggerCode: 'F5',
  altVTriggerKey: 'F5',
  altVRequireCtrl: false,
  altVRequireAlt: false,
  altVRequireShift: false,
  badgeFeedback: true,
  allowInPasswordFields: false,
  forceNativeKeystrokes: false
});

const DEFAULT_STATS = Object.freeze({
  runCount: 0,
  lastTriggeredAt: null,
  lastEngine: null
});

let settings = { ...DEFAULT_SETTINGS };
let stats = { ...DEFAULT_STATS };
let creatingOffscreenPromise = null;
const activeDebuggerTabs = new Set();

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, Math.max(0, ms)));
}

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

function isInjectableUrl(url) {
  if (!url) return false;
  if (/^(chrome|chrome-extension|chrome-untrusted|devtools|edge|view-source):/i.test(url)) {
    return false;
  }
  if (url.startsWith('https://chromewebstore.google.com') || url.startsWith('https://chrome.google.com/webstore')) {
    return false;
  }
  return true;
}

async function injectIntoTab(tabId, frameIds = null) {
  if (!tabId || !chrome.scripting?.executeScript) return;
  const target = frameIds ? { tabId, frameIds } : { tabId, allFrames: true };

  try {
    await chrome.scripting.executeScript({
      target,
      files: ['page_hook.js'],
      world: 'MAIN'
    });
  } catch (_) {}

  try {
    await chrome.scripting.executeScript({
      target,
      files: ['content_script.js']
    });
  } catch (_) {}
}

async function injectIntoAllOpenWindows() {
  if (!chrome.tabs?.query) return;
  try {
    const tabs = await chrome.tabs.query({});
    for (const tab of tabs) {
      if (tab.id && (!tab.url || isInjectableUrl(tab.url))) {
        await injectIntoTab(tab.id);
      }
    }
  } catch (_) {}
}

void injectIntoAllOpenWindows();

chrome.runtime.onInstalled.addListener(async (details) => {
  await initPromise;
  await chrome.storage.local.set({ settings, stats });
  updateActionBadge();
  await injectIntoAllOpenWindows();
  if (details.reason === 'install') {
    chrome.tabs.create({ url: chrome.runtime.getURL('dashboard.html?welcome=1') });
  }
});

chrome.runtime.onStartup?.addListener(async () => {
  await initPromise;
  updateActionBadge();
  await injectIntoAllOpenWindows();
});

chrome.tabs?.onActivated?.addListener(({ tabId }) => {
  void injectIntoTab(tabId);
});

chrome.windows?.onFocusChanged?.addListener(async (windowId) => {
  if (!windowId || windowId === chrome.windows.WINDOW_ID_NONE) return;
  try {
    const tabs = await chrome.tabs.query({ windowId });
    for (const tab of tabs) {
      if (tab.id && (!tab.url || isInjectableUrl(tab.url))) {
        void injectIntoTab(tab.id);
      }
    }
  } catch (_) {}
});

chrome.webNavigation?.onDOMContentLoaded?.addListener((details) => {
  if (details.tabId && isInjectableUrl(details.url)) {
    void injectIntoTab(details.tabId, [details.frameId]);
  }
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

function flashDoneBadge() {
  if (!settings.badgeFeedback || !chrome.action) return;
  updateActionBadge('DONE');
  setTimeout(() => {
    updateActionBadge();
  }, 950);
}

async function recordExecution(engineName) {
  stats = {
    ...stats,
    runCount: (stats.runCount || 0) + 1,
    lastTriggeredAt: Date.now(),
    lastEngine: engineName
  };
  flashDoneBadge();
  try {
    await chrome.storage.local.set({ stats });
  } catch (err) {
    console.warn('[F4 Macro] Could not persist stats:', err);
  }
}

async function ensureOffscreenDocument() {
  if (!chrome.offscreen) return false;
  const offscreenUrl = chrome.runtime.getURL('offscreen.html');

  if (chrome.runtime.getContexts) {
    const existing = await chrome.runtime.getContexts({
      contextTypes: ['OFFSCREEN_DOCUMENT'],
      documentUrls: [offscreenUrl]
    });
    if (existing.length > 0) return true;
  }

  if (creatingOffscreenPromise) {
    await creatingOffscreenPromise;
    return true;
  }

  creatingOffscreenPromise = chrome.offscreen
    .createDocument({
      url: 'offscreen.html',
      reasons: ['CLIPBOARD'],
      justification: 'Write selected text from F4 macro to clipboard across sandboxed CRM iframes.'
    })
    .catch((err) => {
      if (!String(err?.message || '').includes('Only a single offscreen')) {
        throw err;
      }
    })
    .finally(() => {
      creatingOffscreenPromise = null;
    });

  await creatingOffscreenPromise;
  return true;
}

async function writeClipboardViaOffscreen(text) {
  try {
    const ready = await ensureOffscreenDocument();
    if (!ready) return false;
    const resp = await chrome.runtime.sendMessage({
      type: 'OFFSCREEN_WRITE_CLIPBOARD',
      text
    });
    return Boolean(resp?.ok);
  } catch (err) {
    console.warn('[F4 Macro] Offscreen clipboard write failed:', err);
    return false;
  }
}

function sendCdpCommand(target, method, params) {
  return new Promise((resolve, reject) => {
    chrome.debugger.sendCommand(target, method, params, (result) => {
      const err = chrome.runtime.lastError;
      if (err) {
        reject(new Error(err.message));
      } else {
        resolve(result);
      }
    });
  });
}

function attachDebugger(target) {
  return new Promise((resolve, reject) => {
    chrome.debugger.attach(target, '1.3', () => {
      const err = chrome.runtime.lastError;
      if (err && !String(err.message || '').includes('Already attached')) {
        reject(new Error(err.message));
      } else {
        resolve();
      }
    });
  });
}

function detachDebugger(target) {
  return new Promise((resolve) => {
    chrome.debugger.detach(target, () => {
      void chrome.runtime.lastError;
      resolve();
    });
  });
}

/**
 * Helper to dispatch native C++ Alt+V (`modifiers: 1` = `kAltKey` in Chromium InputHandler)
 * onto an already-attached CDP target. Triggers `isTrusted: true` Alt+V keydown/keyup AND
 * native Blink `accesskey="v"` activation inside the focused frame.
 */
async function dispatchNativeAltV(target) {
  await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
    type: 'rawKeyDown',
    modifiers: 1,
    key: 'Alt',
    code: 'AltLeft',
    windowsVirtualKeyCode: 18,
    nativeVirtualKeyCode: 18
  });
  await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
    type: 'keyDown',
    modifiers: 1,
    key: 'v',
    code: 'KeyV',
    unmodifiedText: 'v',
    windowsVirtualKeyCode: 86,
    nativeVirtualKeyCode: 86
  });
  await sleep(12);
  await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
    type: 'keyUp',
    modifiers: 1,
    key: 'v',
    code: 'KeyV',
    windowsVirtualKeyCode: 86,
    nativeVirtualKeyCode: 86
  });
  await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
    type: 'keyUp',
    modifiers: 0,
    key: 'Alt',
    code: 'AltLeft',
    windowsVirtualKeyCode: 18,
    nativeVirtualKeyCode: 18
  });
  await sleep(25);
}

/**
 * Dispatches ONLY Step 3 (Native C++ Alt+V) after DOM + Offscreen already completed
 * Step 1 (Ctrl+A) and Step 2 (Ctrl+C).
 */
async function executeNativeAltVOnly(tabId, forceAltV = false) {
  if (!tabId || !chrome.debugger) return false;
  if (!forceAltV && !settings.enableAltV) return true;
  if (activeDebuggerTabs.has(tabId)) return false;

  activeDebuggerTabs.add(tabId);
  const target = { tabId };

  try {
    await attachDebugger(target);
    await dispatchNativeAltV(target);
    return true;
  } catch (err) {
    console.warn('[F4 Macro] Native Alt+V CDP dispatch failed (will use in-frame fallback):', err);
    return false;
  } finally {
    await detachDebugger(target);
    activeDebuggerTabs.delete(tabId);
  }
}

/**
 * Dispatches the full 3-step sequence via browser-process C++ RenderWidgetHost Input.dispatchKeyEvent:
 *   Action 1: Ctrl + A (`selectAll`)
 *   Delay:    settings.stepDelayMs (default 40ms)
 *   Action 2: Ctrl + C (`copy`)
 *   Delay:    settings.stepDelayMs (default 40ms)
 *   Action 3: Alt  + V
 */
async function executeNativeFullSequence(tabId, delayMs) {
  if (!tabId || !chrome.debugger) return false;
  if (activeDebuggerTabs.has(tabId)) return false;

  activeDebuggerTabs.add(tabId);
  const target = { tabId };

  try {
    await attachDebugger(target);

    // Action 1: Native Ctrl + A (Select All)
    await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
      type: 'rawKeyDown',
      modifiers: 2,
      key: 'Control',
      code: 'ControlLeft',
      windowsVirtualKeyCode: 17,
      nativeVirtualKeyCode: 17
    });
    await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
      type: 'rawKeyDown',
      modifiers: 2,
      key: 'a',
      code: 'KeyA',
      windowsVirtualKeyCode: 65,
      nativeVirtualKeyCode: 65,
      commands: ['selectAll']
    });
    await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
      type: 'keyUp',
      modifiers: 2,
      key: 'a',
      code: 'KeyA',
      windowsVirtualKeyCode: 65,
      nativeVirtualKeyCode: 65
    });
    await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
      type: 'keyUp',
      modifiers: 0,
      key: 'Control',
      code: 'ControlLeft',
      windowsVirtualKeyCode: 17,
      nativeVirtualKeyCode: 17
    });

    if (delayMs > 0) {
      await sleep(delayMs);
    }

    // Action 2: Native Ctrl + C (Copy)
    await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
      type: 'rawKeyDown',
      modifiers: 2,
      key: 'Control',
      code: 'ControlLeft',
      windowsVirtualKeyCode: 17,
      nativeVirtualKeyCode: 17
    });
    await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
      type: 'rawKeyDown',
      modifiers: 2,
      key: 'c',
      code: 'KeyC',
      windowsVirtualKeyCode: 67,
      nativeVirtualKeyCode: 67,
      commands: ['copy']
    });
    await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
      type: 'keyUp',
      modifiers: 2,
      key: 'c',
      code: 'KeyC',
      windowsVirtualKeyCode: 67,
      nativeVirtualKeyCode: 67
    });
    await sendCdpCommand(target, 'Input.dispatchKeyEvent', {
      type: 'keyUp',
      modifiers: 0,
      key: 'Control',
      code: 'ControlLeft',
      windowsVirtualKeyCode: 17,
      nativeVirtualKeyCode: 17
    });

    // Action 3: Native Alt + V
    if (settings.enableAltV) {
      if (delayMs > 0) {
        await sleep(delayMs);
      }
      await dispatchNativeAltV(target);
    }

    await recordExecution('native-browser-sequence');
    return true;
  } catch (err) {
    console.warn('[F4 Macro] Native CDP full sequence failed:', err);
    return false;
  } finally {
    await detachDebugger(target);
    activeDebuggerTabs.delete(tabId);
  }
}

chrome.runtime.onMessage.addListener((message, sender, sendResponse) => {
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
        stats = { runCount: 0, lastTriggeredAt: null, lastEngine: null };
        await chrome.storage.local.set({ stats });
        sendResponse({ ok: true, stats });
      });
      return true;
    }

    case 'COPY_VIA_OFFSCREEN': {
      initPromise.then(async () => {
        const ok = await writeClipboardViaOffscreen(message.text || '');
        sendResponse({ ok });
      });
      return true;
    }

    case 'EXECUTE_STANDALONE_ALT_V':
    case 'EXECUTE_NATIVE_ALT_V': {
      initPromise.then(async () => {
        const tabId = sender?.tab?.id || message.tabId;
        const isStandalone = message.type === 'EXECUTE_STANDALONE_ALT_V' || Boolean(message.force);
        const ok = await executeNativeAltVOnly(tabId, isStandalone);
        await recordExecution(
          isStandalone
            ? (ok ? 'f5-native-alt-v' : 'f5-synthetic-alt-v')
            : (ok ? 'dom+native-alt-v' : 'dom+synthetic-alt-v')
        );
        sendResponse({ ok, stats });
      });
      return true;
    }

    case 'EXECUTE_NATIVE_FULL_SEQUENCE':
    case 'EXECUTE_NATIVE_CTRL_A_CTRL_C': {
      initPromise.then(async () => {
        const tabId = sender?.tab?.id || message.tabId;
        const delayMs = Number(message.stepDelayMs ?? settings.stepDelayMs ?? 40);
        const ok = await executeNativeFullSequence(tabId, delayMs);
        sendResponse({ ok, stats });
      });
      return true;
    }

    case 'REINJECT_ALL': {
      initPromise.then(async () => {
        await injectIntoAllOpenWindows();
        sendResponse({ ok: true });
      });
      return true;
    }

    case 'RECORD_MACRO_RUN': {
      initPromise.then(async () => {
        await recordExecution(message.engine || 'dom-direct');
        sendResponse({ ok: true, stats });
      });
      return true;
    }

    default:
      return false;
  }
});
