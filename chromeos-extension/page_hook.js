/**
 * F4 Select All & Copy — MAIN-World Closed Shadow DOM & Rich CRM Editor Bridge
 *
 * Runs at `document_start` in the page's MAIN execution world so enterprise Web Components
 * that use `attachShadow({ mode: 'closed' })` (such as CDK CRM / Fortellis / Salesforce /
 * Kendo / Telerik / CKEditor / TinyMCE / Monaco) can still have their deepest focused text
 * control selected (`Ctrl+A`) and read (`Ctrl+C`) cleanly.
 */
(() => {
  if (window.__f4MainWorldHookInstalled) return;
  window.__f4MainWorldHookInstalled = true;

  const shadowRoots = new WeakMap();
  const origAttachShadow = Element.prototype.attachShadow;

  if (typeof origAttachShadow === 'function') {
    Element.prototype.attachShadow = function patchedAttachShadow(init) {
      const root = origAttachShadow.call(this, init);
      try {
        shadowRoots.set(this, root);
      } catch (_) {}
      return root;
    };
  }

  function getShadow(el) {
    if (!el) return null;
    return el.shadowRoot || shadowRoots.get(el) || null;
  }

  function findDeepFocused(rootDoc = document) {
    let cur = rootDoc.activeElement;
    const seen = new Set();
    while (cur && !seen.has(cur)) {
      seen.add(cur);
      const sr = getShadow(cur);
      if (sr && sr.activeElement) {
        cur = sr.activeElement;
        continue;
      }
      if ((cur.tagName === 'IFRAME' || cur.tagName === 'FRAME') && cur.contentDocument) {
        try {
          if (cur.contentDocument.activeElement) {
            cur = cur.contentDocument.activeElement;
            continue;
          }
        } catch (_) {
          // Cross-origin frame
        }
      }
      break;
    }
    return cur;
  }

  function tryMainWorldEditorSelectAll(el) {
    // 1. Monaco Editor
    try {
      if (window.monaco?.editor?.getEditors) {
        const editors = window.monaco.editor.getEditors();
        for (const ed of editors) {
          if (ed.hasTextFocus?.()) {
            const model = ed.getModel?.();
            if (model) {
              ed.setSelection(model.getFullModelRange());
              return { handled: true, text: model.getValue() };
            }
          }
        }
      }
    } catch (_) {}

    // 2. Ace Editor
    try {
      const aceHost = el?.closest?.('.ace_editor');
      if (aceHost && aceHost.env?.editor) {
        aceHost.env.editor.selectAll();
        return { handled: true, text: aceHost.env.editor.getValue() };
      }
    } catch (_) {}

    // 3. CodeMirror 5
    try {
      const cmHost = el?.closest?.('.CodeMirror');
      if (cmHost && cmHost.CodeMirror) {
        cmHost.CodeMirror.execCommand('selectAll');
        return { handled: true, text: cmHost.CodeMirror.getValue() };
      }
    } catch (_) {}

    // 4. CKEditor 4 / TinyMCE globals often used in enterprise CRMs (CDK / Elead)
    try {
      if (window.CKEDITOR?.currentInstance) {
        const inst = window.CKEDITOR.currentInstance;
        inst.execCommand?.('selectAll');
        const txt = inst.document?.getBody?.()?.getText?.() || '';
        return { handled: true, text: txt };
      }
    } catch (_) {}

    try {
      if (window.tinymce?.activeEditor && !window.tinymce.activeEditor.isHidden?.()) {
        const ed = window.tinymce.activeEditor;
        ed.execCommand?.('SelectAll');
        const txt = ed.selection?.getContent?.({ format: 'text' }) || ed.getContent?.({ format: 'text' }) || '';
        return { handled: true, text: txt };
      }
    } catch (_) {}

    // 5. Closed or open Shadow DOM <input> / <textarea> / [contenteditable]
    if (el) {
      const tag = (el.tagName || '').toUpperCase();
      if (tag === 'INPUT' || tag === 'TEXTAREA') {
        const type = (el.type || 'text').toLowerCase();
        if (type === 'password') {
          return { handled: false, isPassword: true };
        }
        el.focus?.();
        el.select?.();
        try {
          if (typeof el.setSelectionRange === 'function' && typeof el.value === 'string') {
            el.setSelectionRange(0, el.value.length);
          }
        } catch (_) {}
        return { handled: true, text: typeof el.value === 'string' ? el.value : '' };
      }

      if (el.isContentEditable) {
        el.focus?.();
        const doc = el.ownerDocument || document;
        const win = doc.defaultView || window;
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
        return { handled: true, text: sel ? sel.toString() : (el.innerText || '') };
      }
    }

    return { handled: false, text: '' };
  }

  window.addEventListener('__f4_macro_select_request__', (ev) => {
    const reqId = ev?.detail?.reqId;
    const focused = findDeepFocused(document);
    const res = tryMainWorldEditorSelectAll(focused);
    window.dispatchEvent(
      new CustomEvent('__f4_macro_select_response__', {
        detail: {
          reqId,
          handled: Boolean(res.handled),
          isPassword: Boolean(res.isPassword),
          text: typeof res.text === 'string' ? res.text : '',
          tagName: focused ? (focused.tagName || '') : ''
        }
      })
    );
  });
})();
