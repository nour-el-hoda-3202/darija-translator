// Content script of the Darija Translator extension.
//  1. Reports text selected by the user (auto-paste into the side panel).
//  2. Translates the whole page in place when the toolbar icon is clicked.
(() => {
  if (window.__darijaTranslatorLoaded) return;
  window.__darijaTranslatorLoaded = true;

  // ================================================================ selection reporting
  let lastSelection = "";
  let selTimer = null;

  function reportSelection() {
    const selection = window.getSelection();
    const text = selection ? selection.toString().trim() : "";
    if (text && text !== lastSelection && text.length <= 5000) {
      lastSelection = text;
      send({ type: "selection", text });
    }
  }
  function scheduleSelection() {
    clearTimeout(selTimer);
    selTimer = setTimeout(reportSelection, 250);
  }
  document.addEventListener("mouseup", scheduleSelection);
  document.addEventListener("keyup", (e) => {
    if (e.shiftKey || e.key === "a" || e.key === "A") scheduleSelection();
  });

  function send(message) {
    try {
      return chrome.runtime.sendMessage(message);
    } catch (e) {
      // Extension reloaded: this old content script is orphaned.
      return Promise.reject(new Error("Extension was reloaded — refresh the page."));
    }
  }

  // Only the top frame translates (iframes are usually ads/widgets).
  if (window !== window.top) return;

  // ================================================================ page translation
  const MAX_ITEMS_PER_BATCH = 40;
  const MAX_CHARS_PER_BATCH = 3000;
  const MAX_SEGMENT_CHARS = 2500;
  const MAX_CHARS_PER_PAGE = 40000;

  const SKIP_SELECTOR = [
    "script", "style", "noscript", "template", "code", "pre", "kbd", "samp", "var",
    "textarea", "input", "select", "option", "svg", "math", "canvas", "iframe",
    "[contenteditable='']", "[contenteditable='true']", "[translate='no']", ".notranslate",
    "#darija-translator-badge"
  ].join(",");

  let state = "idle";          // idle | translating | translated | error
  let generation = 0;          // incremented to cancel a running translation
  let charsSent = 0;
  let badge = null;
  let observer = null;
  let mutationTimer = null;
  const originals = new Map(); // Text node -> original value
  const dirBackup = new Map(); // Element -> previous dir attribute (or null)

  chrome.runtime.onMessage.addListener((message) => {
    if (message && message.type === "togglePage") togglePage();
  });

  function togglePage() {
    if (state === "translating" || state === "translated") restore();
    else translatePage();
  }

  function setState(next, extra = {}) {
    state = next;
    send({ type: "pageState", state: next === "idle" ? "idle" : next, ...extra }).catch(() => {});
  }

  // ---------------------------------------------------------------- collect text nodes
  function collectNodes(root) {
    const nodes = [];
    if (!root) return nodes;
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, {
      acceptNode(node) {
        const parent = node.parentElement;
        if (!parent || originals.has(node)) return NodeFilter.FILTER_REJECT;
        const text = node.nodeValue.trim();
        if (text.length < 2 || !/\p{L}/u.test(text)) return NodeFilter.FILTER_REJECT;
        if (parent.closest(SKIP_SELECTOR)) return NodeFilter.FILTER_REJECT;
        if (parent.getClientRects().length === 0) return NodeFilter.FILTER_REJECT; // hidden
        return NodeFilter.FILTER_ACCEPT;
      }
    });
    while (walker.nextNode()) nodes.push(walker.currentNode);
    return nodes;
  }

  /** Visible-on-screen text first, then the rest in document order. */
  function prioritize(nodes) {
    const h = window.innerHeight;
    const onScreen = [];
    const rest = [];
    for (const n of nodes) {
      const r = n.parentElement.getBoundingClientRect();
      (r.bottom > 0 && r.top < h ? onScreen : rest).push(n);
    }
    return onScreen.concat(rest);
  }

  /** Groups nodes by identical text (menus, buttons… are translated once). */
  function groupByText(nodes) {
    const groups = new Map();
    for (const node of nodes) {
      const key = node.nodeValue.trim().replace(/\s+/g, " ");
      if (key.length > MAX_SEGMENT_CHARS) continue;
      if (!groups.has(key)) groups.set(key, []);
      groups.get(key).push(node);
    }
    return groups;
  }

  function makeBatches(texts) {
    const batches = [];
    let current = [];
    let size = 0;
    for (const t of texts) {
      if (current.length && (current.length >= MAX_ITEMS_PER_BATCH || size + t.length > MAX_CHARS_PER_BATCH)) {
        batches.push(current);
        current = [];
        size = 0;
      }
      current.push(t);
      size += t.length;
    }
    if (current.length) batches.push(current);
    return batches;
  }

  // ---------------------------------------------------------------- translate / apply
  async function translatePage() {
    const myGen = ++generation;
    charsSent = 0;
    showBadge();
    setState("translating");
    try {
      await translateNodes(prioritize(collectNodes(document.body)), myGen);
      // Catch-up passes for content added while we were translating.
      for (let pass = 0; pass < 3 && myGen === generation; pass++) {
        const fresh = collectNodes(document.body);
        if (!fresh.length) break;
        try {
          await translateNodes(prioritize(fresh), myGen);
        } catch (err) {
          break; // the main content is translated; the observer will retry new content
        }
      }
      if (myGen !== generation) return;
      document.documentElement.setAttribute("data-darija-translated", "true");
      setState("translated");
      updateBadge();
      watchMutations();
    } catch (err) {
      if (myGen !== generation) return;
      setState("error", { error: err.message });
      updateBadge(err.message);
    }
  }

  async function translateNodes(nodes, myGen) {
    const groups = groupByText(nodes);
    let texts = [...groups.keys()];
    // Budget per page to protect the LLM quota.
    const allowed = [];
    for (const t of texts) {
      if (charsSent + t.length > MAX_CHARS_PER_PAGE) break;
      charsSent += t.length;
      allowed.push(t);
    }
    texts = allowed;
    const batches = makeBatches(texts);
    for (let i = 0; i < batches.length; i++) {
      if (myGen !== generation) return;
      updateBadge(null, i, batches.length);
      const response = await send({ type: "translateBatch", texts: batches[i] });
      if (myGen !== generation) return;
      if (!response || !response.ok) throw new Error((response && response.error) || "Translation failed");
      batches[i].forEach((text, j) => apply(groups.get(text), response.translations[j], response.script));
    }
  }

  function apply(nodes, translation, script) {
    if (!nodes || !translation) return;
    for (const node of nodes) {
      if (!node.isConnected) continue;
      const original = node.nodeValue;
      const lead = original.match(/^\s*/)[0];
      const trail = original.match(/\s*$/)[0];
      originals.set(node, original);
      node.nodeValue = lead + translation + trail;
      const parent = node.parentElement;
      if (script === "arabic" && parent && !dirBackup.has(parent)) {
        dirBackup.set(parent, parent.getAttribute("dir"));
        parent.setAttribute("dir", "auto");
      }
    }
  }

  function restore() {
    generation++;
    if (observer) observer.disconnect();
    observer = null;
    clearTimeout(mutationTimer);
    for (const [node, original] of originals) {
      if (node.isConnected) node.nodeValue = original;
    }
    for (const [el, dir] of dirBackup) {
      if (dir === null) el.removeAttribute("dir");
      else el.setAttribute("dir", dir);
    }
    originals.clear();
    dirBackup.clear();
    document.documentElement.removeAttribute("data-darija-translated");
    removeBadge();
    setState("idle");
  }

  /** Infinite scroll / single-page apps: translate content added after the first pass. */
  function watchMutations() {
    if (observer) return;
    observer = new MutationObserver((mutations) => {
      if (!mutations.some((m) => m.addedNodes.length)) return;
      clearTimeout(mutationTimer);
      mutationTimer = setTimeout(async () => {
        if (state !== "translated") return;
        const fresh = collectNodes(document.body);
        if (!fresh.length) return;
        const myGen = generation;
        try {
          await translateNodes(prioritize(fresh), myGen);
        } catch (err) {
          updateBadge(err.message);
        }
      }, 800);
    });
    observer.observe(document.body, { childList: true, subtree: true });
  }

  // ---------------------------------------------------------------- floating badge
  function showBadge() {
    if (badge) return;
    const host = document.createElement("div");
    host.id = "darija-translator-badge";
    host.style.cssText = "all:initial;position:fixed;right:16px;bottom:16px;z-index:2147483647;";
    const root = host.attachShadow({ mode: "open" });
    root.innerHTML = `
      <style>
        .b { font: 13px/1.3 system-ui, -apple-system, "Segoe UI", sans-serif; display: flex; align-items: center;
             gap: 8px; background: #1d1d1f; color: #fff; padding: 8px 10px 8px 12px; border-radius: 999px;
             box-shadow: 0 4px 16px rgba(0,0,0,.25); max-width: 360px; }
        .flag { font-weight: 700; color: #ff8a8f; }
        .msg { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
        .msg.err { color: #ffb4ab; white-space: normal; }
        button { font: inherit; cursor: pointer; border: 0; border-radius: 999px; padding: 4px 10px;
                 background: #c1272d; color: #fff; }
        button.ghost { background: transparent; color: #bbb; padding: 4px 6px; }
        button:hover { filter: brightness(1.1); }
      </style>
      <div class="b" role="status">
        <span class="flag">Darija</span>
        <span class="msg"></span>
        <button class="main"></button>
        <button class="ghost close" title="Hide">✕</button>
      </div>`;
    root.querySelector(".main").addEventListener("click", () => {
      if (state === "error") translatePage();
      else restore();
    });
    root.querySelector(".close").addEventListener("click", () => host.remove());
    (document.body || document.documentElement).appendChild(host);
    badge = root;
    updateBadge();
  }

  function updateBadge(error, done, total) {
    if (!badge) return;
    const msg = badge.querySelector(".msg");
    const main = badge.querySelector(".main");
    msg.classList.toggle("err", !!error);
    if (error) {
      msg.textContent = error;
      main.textContent = state === "translated" ? "Original" : "Retry";
    } else if (state === "translating") {
      msg.textContent = total ? `Translating… ${done}/${total}` : "Translating…";
      main.textContent = "Cancel";
    } else if (state === "translated") {
      msg.textContent = charsSent >= MAX_CHARS_PER_PAGE ? "Translated (partially, page too long)" : "Translated ✓";
      main.textContent = "Original";
    }
  }

  function removeBadge() {
    const host = document.getElementById("darija-translator-badge");
    if (host) host.remove();
    badge = null;
  }
})();
