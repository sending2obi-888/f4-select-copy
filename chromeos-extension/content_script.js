/**
 * F4 Select All & Copy — Keyboard-Independent Universal Macro Script
 *
 * Works immediately regardless of which keyboard layout or input method is active
 * (US, International, UK, Spanish, Japanese, Dvorak, etc. — zero keyboard switching).
 *
 * Intercepts physical F4 (`e.code === 'F4'` or `e.key === 'F4'`) and executes:
 *   1. Action 1 (Ctrl+A / Select All in active text window)
 *   2. Configurable sequence delay (default 40ms, preserving Chrome Transient User Activation)
 *   3. Action 2 (Ctrl+C / Copy to Chromebook system clipboard)
 */
(() => {
  if (window.__f4SelectCopyInstalled) return;
  window.__f4SelectCopyInstalled = true;

  const DEFAULT_CACHE = {
    enabled: true,
    triggerCode: 'F4',
    triggerKey: 'F4',
    requireCtrl: false,
    requireAlt: false,
    requireShift: false,
    stepDelayMs: 40,
    allowInPasswordFields: false
  };

  let cachedSettings = { ...DEFAULT_CACHE };

  function syncSettings() {
    try {
      if (!chrome?.storage?.local) return;
      chrome.storage.local.get(['settings'], (res) => {
        if (chrome.runtime?.lastError) return;
        if (res?.settings) {
          cachedSettings = { ...DEFAULT_CACHE, ...res.settings };
        }
      });
    } catch (_) {
      // Ignore invalidated extension context after reload
    }
  }

  syncSettings();

  try {
    chrome?.storage?.onChanged?.addListener((changes, area) => {
      if (area === 'local' && changes.settings?.newValue) {
        cachedSettings = { ...DEFAULT_CACHE, ...changes.settings.newValue };
      }
    });
  } catch (_) {
    // Ignore
  }

  function matchesTrigger(e) {
    if (!cachedSettings.enabled) return false;
    if (e.isComposing || e.keyCode === 229 || e.key === 'Process') return false;
    if (e.repeat) return false;

    const codeMatch = Boolean(cachedSettings.triggerCode && e.code === cachedSettings.triggerCode);
    const keyMatch = Boolean(cachedSettings.triggerKey && e.key === cachedSettings.triggerKey);
    if (!codeMatch && !keyMatch) return false;

    if (Boolean(e.ctrlKey) !== Boolean(cachedSettings.requireCtrl)) return false;
    if (Boolean(e.altKey) !== Boolean(cachedSettings.requireAlt)) return false;
    if (Boolean(e.shiftKey) !== Boolean(cachedSettings.requireShift)) return false;

    return true;
  }

  function getDeepActiveElement(root = document) {
    let active = root.activeElement;
    while (active && active.shadowRoot && active.shadowRoot.activeElement) {
      active = active.shadowRoot.activeElement;
    }
    return active;
  }

  function dispatchSyntheticCtrlKey(target, letter, code, keyCode) {
    if (!target || typeof target.dispatchEvent !== 'function') return;
    const init = {
      key: letter,
      code,
      keyCode,
      which: keyCode,
      ctrlKey: true,
      bubbles: true,
      cancelable: true,
      composed: true
    };
    try {
      target.dispatchEvent(new KeyboardEvent('keydown', init));
      target.dispatchEvent(new KeyboardEvent('keyup', init));
    } catch (_) {
      // Ignore synthetic dispatch restrictions
    }
  }

  function isCanvasOrCustomShortcutEditor(el) {
    const host = location.hostname || '';
    if (host.includes('docs.google.com')) return true;
    if (!el) return false;
    const cls = String(el.className || '');
    return (
      cls.includes('docs-texteventtarget') ||
      cls.includes('monaco') ||
      cls.includes('cm-content') ||
      cls.includes('ace_text-input')
    );
  }

  function performSelectAll(el) {
    if (!el) return { selectedText: '' };

    const tag = (el.tagName || '').toUpperCase();

    // 1. Canvas / custom JS shortcut editors (Google Docs, Sheets, Monaco, Ace)
    if (isCanvasOrCustomShortcutEditor(el)) {
      dispatchSyntheticCtrlKey(el, 'a', 'KeyA', 65);
      try {
        document.execCommand('selectAll');
      } catch (_) {}
      const sel = window.getSelection();
      return { selectedText: sel ? sel.toString() : '', customEditor: true };
    }

    // 2. Standard <textarea> and text-like <input>
    if (tag === 'TEXTAREA' || tag === 'INPUT') {
      const inputType = (el.type || 'text').toLowerCase();
      if (inputType === 'password' && !cachedSettings.allowInPasswordFields) {
        return { aborted: true };
      }
      const selectableInputTypes = new Set([
        'text', 'search', 'url', 'tel', 'email', 'password', 'number'
      ]);
      if (tag === 'TEXTAREA' || selectableInputTypes.has(inputType)) {
        el.focus();
        if (typeof el.select === 'function') {
          el.select();
        }
        try {
          if (typeof el.setSelectionRange === 'function' && typeof el.value === 'string') {
            el.setSelectionRange(0, el.value.length);
          }
        } catch (_) {
          // email/number inputs do not support setSelectionRange; el.select() already selected all
        }
        return { selectedText: typeof el.value === 'string' ? el.value : '' };
      }
    }

    // 3. Rich text [contenteditable] regions (Gmail, Notion, Slack, web editors)
    if (el.isContentEditable) {
      el.focus();
      let usedExec = false;
      try {
        usedExec = document.execCommand('selectAll');
      } catch (_) {
        usedExec = false;
      }
      const selection = window.getSelection();
      if (!usedExec && selection) {
        const range = document.createRange();
        range.selectNodeContents(el);
        selection.removeAllRanges();
        selection.addRange(range);
      }
      return { selectedText: selection ? selection.toString() : '' };
    }

    // 4. General active web page window
    try {
      document.execCommand('selectAll');
      const sel = window.getSelection();
      return { selectedText: sel ? sel.toString() : '' };
    } catch (_) {
      const sel = window.getSelection();
      if (sel && document.body) {
        const range = document.createRange();
        range.selectNodeContents(document.body);
        sel.removeAllRanges();
        sel.addRange(range);
        return { selectedText: sel.toString() };
      }
    }
    return { selectedText: '' };
  }

  async function performCopy(el, fallbackText, isCustomEditor) {
    if (isCustomEditor && el) {
      dispatchSyntheticCtrlKey(el, 'c', 'KeyC', 67);
    }

    let copied = false;
    try {
      copied = document.execCommand('copy');
    } catch (_) {
      copied = false;
    }

    if (!copied && typeof fallbackText === 'string' && fallbackText.length > 0 && navigator.clipboard?.writeText) {
      try {
        await navigator.clipboard.writeText(fallbackText);
        copied = true;
      } catch (_) {
        // Ignore clipboard write rejection
      }
    }
    return copied;
  }

  window.addEventListener(
    'keydown',
    (e) => {
      // Let dashboard key-recorder capture raw keys when active
      if (document.documentElement?.dataset?.f4RecordingKey === 'true') {
        return;
      }

      if (!matchesTrigger(e)) {
        return;
      }

      e.preventDefault();
      e.stopPropagation();

      // Execute Step 1 synchronously inside user's F4 keydown gesture
      const targetEl = getDeepActiveElement(document);
      const step1 = performSelectAll(targetEl);
      if (step1?.aborted) return;

      const delay = Math.max(0, Number(cachedSettings.stepDelayMs ?? 40));

      // Execute Step 2 after configured sequence pause (within Chrome's transient user activation window)
      setTimeout(async () => {
        const latestSel =
          step1.selectedText ||
          (window.getSelection ? window.getSelection().toString() : '');
        await performCopy(targetEl, latestSel, Boolean(step1.customEditor));
        try {
          chrome.runtime.sendMessage({ type: 'RECORD_MACRO_RUN' });
        } catch (_) {
          // Ignore
        }
      }, delay);
    },
    true
  );
})();
