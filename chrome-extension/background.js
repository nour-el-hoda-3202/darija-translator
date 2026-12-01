// Service worker of the Darija Translator extension (Manifest V3).
//
//  • Toolbar icon / Alt+Shift+D  → translate the whole current page into Darija (click again = original)
//  • Right-click on a selection  → side panel opens with the selection translated
//  • Right-click on a page       → "Translate this page" or "Open side panel"

const MENU_TRANSLATE = "darija-translate-selection";
const MENU_PAGE = "darija-translate-page";
const MENU_OPEN = "darija-open-panel";

const DEFAULTS = {
  serverUrl: "http://localhost:8080",
  username: "darija",
  password: "darija2025"
};

chrome.runtime.onInstalled.addListener(() => {
  chrome.contextMenus.create({
    id: MENU_TRANSLATE,
    title: 'Translate "%s" to Darija',
    contexts: ["selection"]
  });
  chrome.contextMenus.create({
    id: MENU_PAGE,
    title: "Translate this page to Darija",
    contexts: ["page"]
  });
  chrome.contextMenus.create({
    id: MENU_OPEN,
    title: "Open Darija Translator side panel",
    contexts: ["page", "action"]
  });
});

// The toolbar icon translates the page (the side panel stays reachable from the menus).
chrome.sidePanel
  .setPanelBehavior({ openPanelOnActionClick: false })
  .catch((err) => console.error(err));

chrome.action.onClicked.addListener((tab) => togglePageTranslation(tab));

chrome.commands.onCommand.addListener(async (command, tab) => {
  if (command === "translate-page") {
    const target = tab || (await chrome.tabs.query({ active: true, currentWindow: true }))[0];
    if (target) togglePageTranslation(target);
  }
});

chrome.contextMenus.onClicked.addListener((info, tab) => {
  if (info.menuItemId === MENU_PAGE) {
    togglePageTranslation(tab);
    return;
  }
  // sidePanel.open() must be called synchronously in the user-gesture handler.
  if (tab && tab.windowId !== undefined) {
    chrome.sidePanel.open({ windowId: tab.windowId }).catch((err) => console.error(err));
  }
  if (info.menuItemId === MENU_TRANSLATE && info.selectionText) {
    // The side panel watches this key: it pastes the text and translates it.
    chrome.storage.session.set({
      pendingRequest: { text: info.selectionText, autoTranslate: true, ts: Date.now() }
    });
  }
});

// ------------------------------------------------------------------ page translation

async function togglePageTranslation(tab) {
  if (!tab || !tab.id || !/^(https?|file):/.test(tab.url || "")) {
    flagError(tab, "Chrome does not allow extensions on this page.");
    return;
  }
  try {
    await chrome.tabs.sendMessage(tab.id, { type: "togglePage" });
  } catch (e) {
    // Tab opened before the extension was installed: inject the content script first.
    try {
      await chrome.scripting.executeScript({ target: { tabId: tab.id }, files: ["content.js"] });
      await chrome.tabs.sendMessage(tab.id, { type: "togglePage" });
    } catch (err) {
      flagError(tab, "Cannot translate this page: " + err.message);
    }
  }
}

function flagError(tab, message) {
  if (!tab || !tab.id) return;
  chrome.action.setBadgeBackgroundColor({ tabId: tab.id, color: "#b42318" });
  chrome.action.setBadgeText({ tabId: tab.id, text: "!" });
  chrome.action.setTitle({ tabId: tab.id, title: message });
}

async function getConfig() {
  const { settings, ui } = await chrome.storage.local.get(["settings", "ui"]);
  return {
    ...DEFAULTS,
    ...(settings || {}),
    script: (ui && ui.script) || "arabic",
    sourceLanguage: (ui && ui.sourceLanguage) || "auto"
  };
}

function authHeader(cfg) {
  const bytes = new TextEncoder().encode(`${cfg.username}:${cfg.password}`);
  let binary = "";
  bytes.forEach((b) => (binary += String.fromCharCode(b)));
  return "Basic " + btoa(binary);
}

async function translateBatch(texts) {
  const cfg = await getConfig();
  let response;
  try {
    response = await fetch(`${cfg.serverUrl.replace(/\/+$/, "")}/api/translator/translate-batch`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Accept": "application/json",
        "Authorization": authHeader(cfg),
        "X-Requested-With": "XMLHttpRequest"
      },
      body: JSON.stringify({ texts, sourceLanguage: cfg.sourceLanguage, script: cfg.script })
    });
  } catch {
    throw new Error(`Cannot reach ${cfg.serverUrl} — is the translation service running?`);
  }
  let data = null;
  try { data = await response.json(); } catch { /* ignore */ }
  if (response.status === 401) throw new Error("Wrong username/password (see the side panel ⚙️ settings).");
  if (!response.ok) throw new Error((data && data.message) || `HTTP ${response.status}`);
  return { translations: data.translations, script: data.script, model: data.model };
}

chrome.runtime.onMessage.addListener((message, sender, sendResponse) => {
  if (!message) return false;

  // Text selected on any page (sent by content.js) -> automatically pasted into the panel.
  if (message.type === "selection" && message.text) {
    chrome.storage.session.set({ lastSelection: { text: message.text, ts: Date.now() } });
    return false;
  }

  // "Translate this page" button of the side panel.
  if (message.type === "togglePageActive") {
    chrome.tabs.query({ active: true, lastFocusedWindow: true }).then(([tab]) => togglePageTranslation(tab));
    return false;
  }

  // A batch of page segments to translate.
  if (message.type === "translateBatch") {
    translateBatch(message.texts)
      .then((result) => sendResponse({ ok: true, ...result }))
      .catch((err) => sendResponse({ ok: false, error: err.message }));
    return true; // async response
  }

  // Page state -> toolbar badge.
  if (message.type === "pageState" && sender.tab) {
    const tabId = sender.tab.id;
    const text = { translating: "…", translated: "ON", error: "!" }[message.state] || "";
    const color = message.state === "error" ? "#b42318" : "#006233";
    chrome.action.setBadgeBackgroundColor({ tabId, color });
    chrome.action.setBadgeText({ tabId, text });
    chrome.action.setTitle({
      tabId,
      title: message.state === "translated" ? "Darija Translator — click to show the original"
           : message.state === "error" ? `Darija Translator — ${message.error || "error"}`
           : "Darija Translator — translate this page"
    });
    return false;
  }
  return false;
});
