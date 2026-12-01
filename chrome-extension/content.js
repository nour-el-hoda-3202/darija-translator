// Detects text selected by the user and forwards it to the extension, so that
// the side panel can paste it automatically.
(() => {
  let last = "";
  let timer = null;

  function report() {
    const selection = window.getSelection();
    const text = selection ? selection.toString().trim() : "";
    if (text && text !== last && text.length <= 5000) {
      last = text;
      try {
        chrome.runtime.sendMessage({ type: "selection", text });
      } catch (e) {
        // Extension reloaded: this old content script is orphaned, ignore.
      }
    }
  }

  function schedule() {
    clearTimeout(timer);
    timer = setTimeout(report, 250);
  }

  document.addEventListener("mouseup", schedule);
  document.addEventListener("keyup", (e) => {
    if (e.shiftKey || e.key === "a" || e.key === "A") schedule();
  });
})();
