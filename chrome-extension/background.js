// Service worker of the Darija Translator extension (Manifest V3).

const MENU_TRANSLATE = "darija-translate-selection";
const MENU_OPEN = "darija-open-panel";

chrome.runtime.onInstalled.addListener(() => {
  chrome.contextMenus.create({
    id: MENU_TRANSLATE,
    title: 'Translate "%s" to Darija',
    contexts: ["selection"]
  });
  chrome.contextMenus.create({
    id: MENU_OPEN,
    title: "Open Darija Translator",
    contexts: ["page", "action"]
  });
});

// Clicking the toolbar icon opens the side panel.
chrome.sidePanel
  .setPanelBehavior({ openPanelOnActionClick: true })
  .catch((err) => console.error(err));

chrome.contextMenus.onClicked.addListener((info, tab) => {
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

// Text selected on any page (sent by content.js) -> automatically pasted into the panel.
chrome.runtime.onMessage.addListener((message) => {
  if (message && message.type === "selection" && message.text) {
    chrome.storage.session.set({
      lastSelection: { text: message.text, ts: Date.now() }
    });
  }
});
