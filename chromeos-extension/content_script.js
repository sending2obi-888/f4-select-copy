/**
 * F4 Select All & Copy — All-Apps & Enterprise CRM Content Script (v1.2.0)
 *
 * Engineered specifically to handle complex enterprise apps & PWAs (including CDK CRM,
 * Elead CRM, Citrix Workspace Web, Google Docs, Salesforce, dynamic `about:blank` /
 * `document.write()` iframes, `<frameset>` frames, closed Shadow DOM Web Components,
 * and sandboxed iframes with strict Clipboard Permissions-Policy).
 *
 * Works regardless of which keyboard layout is active.
 */
(() => {
  if (window.__f4SelectCopyV12Installed) return;
  window.__f4SelectCopyV12Installed = true;

  const DEFAULT_CACHE = {
    enabled: true,
    triggerCode: 'F4',
    triggerKey: 'F4',
    requireCtrl: false,
    requireAlt: false,
    requireShift: false,
    stepDelayMs: 40,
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

  function resolveTargetFromEventAndDom(e, doc) {
    // 1. Check composedPath()[0] first — penetrates Shadow DOM event targets directly!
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

    // 2. Walk activeElement across open ShadowRoots and same-origin iframes/frames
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
          // Cross-origin frame holds focus -> return the IFRAME so we escalate to Native C++ Keystrokes!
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
    // Cross-origin iframe, Citrix/VDI canvas, PDF/Flash/Plugin embed, or Flutter glass pane
    if (tag === 'CANVAS' || tag === 'EMBED' || tag === 'OBJECT' || tag === 'WEBVIEW' || tag === 'FLT-GLASS-PANE') {
      return true;
    }
    if (tag === 'IFRAME' || tag === 'FRAME') {
      try {
        // If contentDocument is inaccessible, it's a cross-origin iframe holding focus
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
        doc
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
        doc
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
      try {
        chrome.runtime.sendMessage({ type: 'RECORD_MACRO_RUN', engine: 'dom-execCommand' });
      } catch (_) {}
      return true;
    }

    if (typeof text === 'string' && text.length > 0) {
      // Try async Clipboard API in current context
      if (navigator.clipboard?.writeText) {
        try {
          await navigator.clipboard.writeText(text);
          chrome.runtime.sendMessage({ type: 'RECORD_MACRO_RUN', engine: 'navigator-clipboard' });
          return true;
        } catch (_) {
          // Blocked by CRM iframe Permissions-Policy -> fall through to privileged Offscreen Document!
        }
      }

      // Privileged extension Offscreen Document write (immune to any CRM Permissions-Policy!)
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

  function triggerNativeBrowserCtrlACtrlC(delayMs) {
    try {
      chrome.runtime.sendMessage({
        type: 'EXECUTE_NATIVE_CTRL_A_CTRL_C',
        stepDelayMs: delayMs
      });
    } catch (_) {}
  }

  function onCaptureKeyDown(e) {
    if (document.documentElement?.dataset?.f4RecordingKey === 'true') {
      return;
    }

    if (!matchesTrigger(e)) {
      return;
    }

    const token = e.code || e.key || 'F4';
    const isRepeat = e.repeat || suppressedKeyUps.has(token);
    suppressedKeyUps.add(token);

    // Block CDK CRM or browser from reacting to F4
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

    // Path A: Canvas / Citrix / Google Docs / Cross-origin iframe / Forced Native Mode
    if (requiresNativeBrowserKeystrokes(targetEl)) {
      triggerNativeBrowserCtrlACtrlC(delay);
      return;
    }

    // Path B: Direct <input>, <textarea>, or [contenteditable]
    let step1 = selectAllInStandardControl(targetEl);
    if (step1?.aborted) return;

    // Path C: Closed Shadow DOM Web Component or MAIN-world CRM editor (CKEditor, TinyMCE, Monaco, Ace)
    if (!step1) {
      const mainRes = requestMainWorldSelection(ownerWin);
      if (mainRes?.isPassword && !cachedSettings.allowInPasswordFields) return;
      if (mainRes?.handled) {
        step1 = {
          handled: true,
          text: mainRes.text || '',
          doc: ownerDoc
        };
      }
    }

    // If neither standard DOM nor MAIN-world Shadow DOM found a text control (e.g. custom CRM grid,
    // VDI surface, or static text), escalate directly to Native C++ Browser Ctrl+A -> Ctrl+C!
    if (!step1 || !step1.handled) {
      triggerNativeBrowserCtrlACtrlC(delay);
      return;
    }

    setTimeout(async () => {
      const activeSel = ownerWin.getSelection ? ownerWin.getSelection().toString() : '';
      const textToCopy = step1.text || activeSel;
      const copied = await copyWithGuaranteedFallback(step1.doc, textToCopy);

      // Final safety net: if DOM + Offscreen still had nothing to copy, run Native C++ Ctrl+A -> Ctrl+C
      if (!copied) {
        triggerNativeBrowserCtrlACtrlC(delay);
      }
    }, delay);
  }

  function onCaptureKeyUp(e) {
    const token = e.code || e.key || 'F4';
    if (suppressedKeyUps.has(token) || matchesTrigger(e)) {
      suppressedKeyUps.delete(token);
      e.preventDefault();
      e.stopPropagation();
      if (typeof e.stopImmediatePropagation === 'function') {
        e.stopImmediatePropagation();
      }
    }
  }

  /**
   * Hooks a Window and recursively hooks any same-origin `<frame>` / `<iframe>` elements—
   * crucial for enterprise CRMs like CDK / Elead CRM that rewrite editor iframes via
   * `document.open(); document.write(...)` after `document_start`.
   */
  function attachWindowListeners(win) {
    if (!win || hookedWindows.has(win)) return;
    try {
      // Touch win.document to confirm same-origin access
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
