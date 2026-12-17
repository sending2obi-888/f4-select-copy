const clipBuffer = document.getElementById('clipBuffer');

chrome.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
  if (!msg || msg.type !== 'OFFSCREEN_WRITE_CLIPBOARD') return false;

  const text = typeof msg.text === 'string' ? msg.text : '';
  let ok = false;

  try {
    clipBuffer.value = text;
    clipBuffer.focus();
    clipBuffer.select();
    clipBuffer.setSelectionRange(0, text.length);
    ok = document.execCommand('copy');
  } catch (_) {
    ok = false;
  }

  if (ok) {
    sendResponse({ ok: true });
    return false;
  }

  if (navigator.clipboard?.writeText) {
    navigator.clipboard
      .writeText(text)
      .then(() => sendResponse({ ok: true }))
      .catch((err) => sendResponse({ ok: false, error: String(err) }));
    return true;
  }

  sendResponse({ ok: false });
  return false;
});
