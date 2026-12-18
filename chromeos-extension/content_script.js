/**
 * F4 Select, Copy & Alt+V — All-Apps & Enterprise CRM Content Script (v1.3.0)
 *
 * Pressing F4 sequentially performs:
 *   1. Action 1: Ctrl + A (Select All in active text window)
 *   2. Action 2: Ctrl + C (Copy to Chromebook clipboard)
 *   3. Action 3: Alt  + V (Dispatched natively via browser Input.dispatchKeyEvent,
 *                          with automatic in-frame KeyboardEvent + accesskey="v" fallback)
 *
 * Works across Chrome tabs, standalone ChromeOS Web Apps / PWAs (including CDK CRM),
 * dynamic `about:blank` / `document.write()` iframes, closed Shadow DOM, and Citrix/Canvas—
 * regardless of which keyboard layout is active.
 */
(() => {
  if (window.__f4SelectCopyV22Installed) return;
  window.__f4SelectCopyV22Installed = true;

  const DEFAULT_CACHE = {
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
    allowInPasswordFields: false,
    forceNativeKeystrokes: false
  };

  let cachedSettings = { ...DEFAULT_CACHE };
  const suppressedKeyUps = new Set();
  const hookedWindows = new WeakSet();
  let reqCounter = 0;

  function syncSettings() {
    try {
      if (!chrome?.storage?.local) return;
      chrome.storage.local.get(['settings'], (res) => {
        if (chrome.runtime?.lastError) return;
        if (res?.settings) {
          cachedSettings = { ...DEFAULT_CACHE, ...res.settings };
        }
      });
    } catch (_) {}
  }

  syncSettings();

  try {
    chrome?.storage?.onChanged?.addListener((changes, area) => {
      if (area === 'local' && changes.settings?.newValue) {
        cachedSettings = { ...DEFAULT_CACHE, ...changes.settings.newValue };
      }
    });
  } catch (_) {}

  function sleep(ms) {
    return new Promise((resolve) => setTimeout(resolve, Math.max(0, ms)));
  }

  function matchesTrigger(e) {
    if (!cachedSettings.enabled) return false;
    if (e.isComposing || e.keyCode === 229 || e.key === 'Process') return false;

    const codeMatch = Boolean(cachedSettings.triggerCode && e.code === cachedSettings.triggerCode);
    const keyMatch = Boolean(cachedSettings.triggerKey && e.key === cachedSettings.triggerKey);
    if (!codeMatch && !keyMatch) return false;

    if (Boolean(e.ctrlKey) !== Boolean(cachedSettings.requireCtrl)) return false;
    if (Boolean(e.altKey) !== Boolean(cachedSettings.requireAlt)) return false;
    if (Boolean(e.shiftKey) !== Boolean(cachedSettings.requireShift)) return false;

    return true;
  }

  function matchesAltVTrigger(e) {
    if (!cachedSettings.enabled || cachedSettings.enableF5AltV === false) return false;
    if (e.isComposing || e.keyCode === 229 || e.key === 'Process') return false;

    const trigCode = cachedSettings.altVTriggerCode || 'F5';
    const trigKey = cachedSettings.altVTriggerKey || 'F5';
    const codeMatch = Boolean(trigCode && e.code === trigCode);
    const keyMatch = Boolean(trigKey && e.key === trigKey);
    if (!codeMatch && !keyMatch) return false;

    if (Boolean(e.ctrlKey) !== Boolean(cachedSettings.altVRequireCtrl)) return false;
    if (Boolean(e.altKey) !== Boolean(cachedSettings.altVRequireAlt)) return false;
    if (Boolean(e.shiftKey) !== Boolean(cachedSettings.altVRequireShift)) return false;

    return true;
  }

  function resolveTargetFromEventAndDom(e, doc) {
    if (typeof e.composedPath === 'function') {
      const path = e.composedPath();
      if (path && path.length > 0 && path[0] instanceof Element) {
        const first = path[0];
        const tag = (first.tagName || '').toUpperCase();
        if (tag === 'INPUT' || tag === 'TEXTAREA' || first.isContentEditable) {
          return first;
        }
      }
    }

    let cur = (doc || document).activeElement;
    const visited = new Set();
    while (cur && !visited.has(cur)) {
      visited.add(cur);
      if (cur.shadowRoot && cur.shadowRoot.activeElement) {
        cur = cur.shadowRoot.activeElement;
        continue;
      }
      const tag = (cur.tagName || '').toUpperCase();
      if (tag === 'IFRAME' || tag === 'FRAME') {
        try {
          if (cur.contentDocument && cur.contentDocument.activeElement) {
            cur = cur.contentDocument.activeElement;
            continue;
          }
        } catch (_) {
          return cur;
        }
      }
      break;
    }
    return cur;
  }

  function requestMainWorldSelection(targetWin) {
    let result = null;
    const reqId = `f4_${Date.now()}_${++reqCounter}`;
    const listener = (ev) => {
      if (ev?.detail?.reqId === reqId) {
        result = ev.detail;
      }
    };
    try {
      targetWin.addEventListener('__f4_macro_select_response__', listener);
      targetWin.dispatchEvent(
        new CustomEvent('__f4_macro_select_request__', { detail: { reqId } })
      );
      targetWin.removeEventListener('__f4_macro_select_response__', listener);
    } catch (_) {}
    return result;
  }

  function requiresNativeBrowserKeystrokes(el) {
    if (cachedSettings.forceNativeKeystrokes) return true;
    const host = location.hostname || '';
    if (host.includes('docs.google.com')) return true;
    if (!el) return false;

    const tag = (el.tagName || '').toUpperCase();
    if (tag === 'CANVAS' || tag === 'EMBED' || tag === 'OBJECT' || tag === 'WEBVIEW' || tag === 'FLT-GLASS-PANE') {
      return true;
    }
    if (tag === 'IFRAME' || tag === 'FRAME') {
      try {
        if (!el.contentDocument) return true;
      } catch (_) {
        return true;
      }
    }
    const cls = String(el.className || '');
    if (cls.includes('docs-texteventtarget') || cls.includes('citrix') || cls.includes('ica-')) {
      return true;
    }
    return false;
  }

  function selectAllInStandardControl(el) {
    if (!el) return null;
    const doc = el.ownerDocument || document;
    const win = doc.defaultView || window;
    const tag = (el.tagName || '').toUpperCase();

    if (tag === 'TEXTAREA' || tag === 'INPUT') {
      const inputType = (el.type || 'text').toLowerCase();
      if (inputType === 'password' && !cachedSettings.allowInPasswordFields) {
        return { aborted: true };
      }
      const nonTextTypes = new Set([
        'button', 'checkbox', 'color', 'file', 'hidden', 'image', 'radio', 'range', 'reset', 'submit'
      ]);
      if (tag === 'INPUT' && nonTextTypes.has(inputType)) {
        return null;
      }
      el.focus();
      if (typeof el.select === 'function') {
        el.select();
      }
      try {
        if (typeof el.setSelectionRange === 'function' && typeof el.value === 'string') {
          el.setSelectionRange(0, el.value.length);
        }
      } catch (_) {}
      return {
        handled: true,
        text: typeof el.value === 'string' ? el.value : '',
        doc,
        target: el
      };
    }

    if (el.isContentEditable) {
      el.focus();
      let ok = false;
      try {
        ok = doc.execCommand('selectAll');
      } catch (_) {}
      const sel = win.getSelection?.();
      if (!ok && sel) {
        const range = doc.createRange();
        range.selectNodeContents(el);
        sel.removeAllRanges();
        sel.addRange(range);
      }
      return {
        handled: true,
        text: sel ? sel.toString() : (el.innerText || ''),
        doc,
        target: el
      };
    }

    return null;
  }

  async function copyWithGuaranteedFallback(doc, text) {
    let copiedInDoc = false;
    try {
      copiedInDoc = (doc || document).execCommand('copy');
    } catch (_) {
      copiedInDoc = false;
    }

    if (copiedInDoc) {
      return true;
    }

    if (typeof text === 'string' && text.length > 0) {
      if (navigator.clipboard?.writeText) {
        try {
          await navigator.clipboard.writeText(text);
          return true;
        } catch (_) {}
      }

      const offscreenOk = await new Promise((resolve) => {
        try {
          chrome.runtime.sendMessage({ type: 'COPY_VIA_OFFSCREEN', text }, (resp) => {
            resolve(Boolean(!chrome.runtime?.lastError && resp?.ok));
          });
        } catch (_) {
          resolve(false);
        }
      });
      if (offscreenOk) return true;
    }

    return false;
  }

  /**
   * Local in-frame Alt+V fallback (used only when chrome.debugger cannot attach, e.g. on
   * chrome-extension:// pages like dashboard.html). Dispatches Alt+V keydown/keyup AND
   * activates any HTML [accesskey="v"] element if JS did not call preventDefault().
   */
  function dispatchLocalFallbackAltV(doc, targetEl) {
    const activeDoc = doc || document;
    const dispatchTarget = targetEl || activeDoc.activeElement || activeDoc.body || activeDoc;
    const altDownInit = {
      key: 'Alt',
      code: 'AltLeft',
      keyCode: 18,
      which: 18,
      altKey: true,
      bubbles: true,
      cancelable: true,
      composed: true
    };
    const vDownInit = {
      key: 'v',
      code: 'KeyV',
      keyCode: 86,
      which: 86,
      altKey: true,
      bubbles: true,
      cancelable: true,
      composed: true
    };
    const vUpInit = { ...vDownInit };
    const altUpInit = { ...altDownInit, altKey: false };

    let handledByJs = false;
    try {
      dispatchTarget.dispatchEvent(new KeyboardEvent('keydown', altDownInit));
      const notCanceled = dispatchTarget.dispatchEvent(new KeyboardEvent('keydown', vDownInit));
      if (!notCanceled) handledByJs = true;
      dispatchTarget.dispatchEvent(new KeyboardEvent('keyup', vUpInit));
      dispatchTarget.dispatchEvent(new KeyboardEvent('keyup', altUpInit));
    } catch (_) {}

    if (!handledByJs) {
      try {
        const accessEl = activeDoc.querySelector('[accesskey="v" i]');
        if (accessEl && typeof accessEl.click === 'function') {
          accessEl.click();
        }
      } catch (_) {}
    }
  }

  function refocusTargetQuietly(targetEl) {
    try {
      if (targetEl && typeof targetEl.focus === 'function') {
        targetEl.focus({ preventScroll: true });
      }
    } catch (_) {}
  }

  function executeStep3AltV(doc, targetEl) {
    if (!cachedSettings.enableAltV) {
      try {
        chrome.runtime.sendMessage({ type: 'RECORD_MACRO_RUN', engine: 'dom-2step' });
      } catch (_) {}
      return;
    }

    refocusTargetQuietly(targetEl);
    try {
      chrome.runtime.sendMessage({ type: 'EXECUTE_NATIVE_ALT_V' }, (resp) => {
        if (chrome.runtime?.lastError || !resp?.ok) {
          dispatchLocalFallbackAltV(doc, targetEl);
        }
      });
    } catch (_) {
      dispatchLocalFallbackAltV(doc, targetEl);
    }
  }

  function triggerNativeFullSequence(delayMs, doc, targetEl) {
    refocusTargetQuietly(targetEl);
    try {
      chrome.runtime.sendMessage(
        {
          type: 'EXECUTE_NATIVE_FULL_SEQUENCE',
          stepDelayMs: delayMs
        },
        (resp) => {
          if ((chrome.runtime?.lastError || !resp?.ok) && cachedSettings.enableAltV) {
            dispatchLocalFallbackAltV(doc, targetEl);
          }
        }
      );
    } catch (_) {}
  }

  function executeStandaloneAltV(doc, targetEl) {
    refocusTargetQuietly(targetEl);
    try {
      chrome.runtime.sendMessage({ type: 'EXECUTE_STANDALONE_ALT_V', force: true }, (resp) => {
        if (chrome.runtime?.lastError || !resp?.ok) {
          dispatchLocalFallbackAltV(doc, targetEl);
        }
      });
    } catch (_) {
      dispatchLocalFallbackAltV(doc, targetEl);
    }
  }

  function onCaptureKeyDown(e) {
    if (document.documentElement?.dataset?.f4RecordingKey === 'true') {
      return;
    }

    const isF4Seq = matchesTrigger(e);
    const isF5AltV = !isF4Seq && matchesAltVTrigger(e);

    // Never intercept our own Alt+V or Ctrl+A / Ctrl+C
    if (!isF4Seq && !isF5AltV) {
      return;
    }

    const token = e.code || e.key || (isF5AltV ? 'F5' : 'F4');
    const isRepeat = e.repeat || suppressedKeyUps.has(token);
    suppressedKeyUps.add(token);

    e.preventDefault();
    e.stopPropagation();
    if (typeof e.stopImmediatePropagation === 'function') {
      e.stopImmediatePropagation();
    }

    if (isRepeat) return;

    const ownerDoc = e.currentTarget?.document || e.target?.ownerDocument || document;
    const ownerWin = ownerDoc.defaultView || window;
    const delay = Math.max(0, Number(cachedSettings.stepDelayMs ?? 40));
    const targetEl = resolveTargetFromEventAndDom(e, ownerDoc);

    if (isF5AltV) {
      executeStandaloneAltV(ownerDoc, targetEl);
      return;
    }

    // Path A: Canvas / Citrix / Google Docs / Cross-origin iframe / Forced Native Mode
    // Runs all 3 steps (Ctrl+A -> delay -> Ctrl+C -> delay -> Alt+V) natively via C++ Input.dispatchKeyEvent
    if (requiresNativeBrowserKeystrokes(targetEl)) {
      triggerNativeFullSequence(delay, ownerDoc, targetEl);
      return;
    }

    // Path B: Step 1 (Ctrl+A / Select All) in <input>, <textarea>, or [contenteditable]
    let step1 = selectAllInStandardControl(targetEl);
    if (step1?.aborted) return;

    // Path C: Step 1 (Ctrl+A / Select All) in Closed Shadow DOM or MAIN-world CRM editor
    if (!step1) {
      const mainRes = requestMainWorldSelection(ownerWin);
      if (mainRes?.isPassword && !cachedSettings.allowInPasswordFields) return;
      if (mainRes?.handled) {
        step1 = {
          handled: true,
          text: mainRes.text || '',
          doc: ownerDoc,
          target: targetEl
        };
      }
    }

    // If no standard or Shadow-DOM text input was found, run full 3-step Native C++ sequence
    if (!step1 || !step1.handled) {
      triggerNativeFullSequence(delay, ownerDoc, targetEl);
      return;
    }

    // Step 2 (Ctrl+C) after delay -> then Step 3 (Alt+V) after delay
    setTimeout(async () => {
      const activeSel = ownerWin.getSelection ? ownerWin.getSelection().toString() : '';
      const textToCopy = step1.text || activeSel;
      const copied = await copyWithGuaranteedFallback(step1.doc, textToCopy);

      if (!copied) {
        // Escalate full 3-step sequence (Ctrl+A -> Ctrl+C -> Alt+V) to Native C++
        triggerNativeFullSequence(delay, step1.doc, step1.target);
        return;
      }

      // Wait sequence delay, then execute Step 3: Alt + V!
      if (delay > 0) {
        await sleep(delay);
      }
      executeStep3AltV(step1.doc, step1.target);
    }, delay);
  }

  function onCaptureKeyUp(e) {
    const token = e.code || e.key || 'F4';
    if (suppressedKeyUps.has(token) || matchesTrigger(e) || matchesAltVTrigger(e)) {
      suppressedKeyUps.delete(token);
      e.preventDefault();
      e.stopPropagation();
      if (typeof e.stopImmediatePropagation === 'function') {
        e.stopImmediatePropagation();
      }
    }
  }

  function attachWindowListeners(win) {
    if (!win || hookedWindows.has(win)) return;
    try {
      void win.document;
    } catch (_) {
      return;
    }

    hookedWindows.add(win);
    win.addEventListener('keydown', onCaptureKeyDown, true);
    win.addEventListener('keyup', onCaptureKeyUp, true);

    const scanFrames = () => {
      try {
        const frames = win.document.querySelectorAll('iframe, frame');
        for (const frame of frames) {
          if (!frame.__f4LoadHooked) {
            frame.__f4LoadHooked = true;
            frame.addEventListener('load', () => {
              try {
                if (frame.contentWindow) attachWindowListeners(frame.contentWindow);
              } catch (_) {}
            });
          }
          try {
            if (frame.contentWindow) attachWindowListeners(frame.contentWindow);
          } catch (_) {}
        }
      } catch (_) {}
    };

    scanFrames();
    win.addEventListener('focusin', scanFrames, true);
    win.addEventListener('DOMContentLoaded', scanFrames, { once: true });

    try {
      const attachObserver = () => {
        if (!win.document?.documentElement) return;
        const obs = new win.MutationObserver(scanFrames);
        obs.observe(win.document.documentElement, { childList: true, subtree: true });
      };
      if (win.document?.documentElement) {
        attachObserver();
      } else {
        win.addEventListener('DOMContentLoaded', attachObserver, { once: true });
      }
    } catch (_) {}
  }

  attachWindowListeners(window);
})();
