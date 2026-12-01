// Side panel logic: calls the secured REST endpoint and provides
// auto-paste, read aloud (TTS) and voice-to-voice translation.

const DEFAULTS = {
  serverUrl: "http://localhost:8080",
  username: "darija",
  password: "darija2025",
  autoPaste: true,
  autoTranslate: false
};

const $ = (id) => document.getElementById(id);
const els = {
  settings: $("settings"), settingsToggle: $("settingsToggle"),
  serverUrl: $("serverUrl"), username: $("username"), password: $("password"),
  autoPaste: $("autoPaste"), autoTranslate: $("autoTranslate"),
  saveSettings: $("saveSettings"), testConnection: $("testConnection"), settingsStatus: $("settingsStatus"),
  sourceLanguage: $("sourceLanguage"), script: $("script"),
  sourceText: $("sourceText"), micBtn: $("micBtn"), speechLang: $("speechLang"), clearBtn: $("clearBtn"),
  translateBtn: $("translateBtn"), output: $("output"), speakBtn: $("speakBtn"), copyBtn: $("copyBtn"),
  meta: $("meta"), status: $("status"), history: $("history")
};

let settings = { ...DEFAULTS };
let history = [];

// ---------------------------------------------------------------- settings
async function loadSettings() {
  const stored = await chrome.storage.local.get(["settings", "history", "ui"]);
  settings = { ...DEFAULTS, ...(stored.settings || {}) };
  history = stored.history || [];
  const ui = stored.ui || {};
  els.serverUrl.value = settings.serverUrl;
  els.username.value = settings.username;
  els.password.value = settings.password;
  els.autoPaste.checked = settings.autoPaste;
  els.autoTranslate.checked = settings.autoTranslate;
  if (ui.sourceLanguage) els.sourceLanguage.value = ui.sourceLanguage;
  if (ui.script) els.script.value = ui.script;
  if (ui.speechLang) els.speechLang.value = ui.speechLang;
  renderHistory();
}

async function saveSettings() {
  settings = {
    serverUrl: els.serverUrl.value.trim().replace(/\/+$/, "") || DEFAULTS.serverUrl,
    username: els.username.value.trim(),
    password: els.password.value,
    autoPaste: els.autoPaste.checked,
    autoTranslate: els.autoTranslate.checked
  };
  await chrome.storage.local.set({ settings });
  setStatus(els.settingsStatus, "Settings saved.", "ok");
}

function saveUi() {
  chrome.storage.local.set({
    ui: {
      sourceLanguage: els.sourceLanguage.value,
      script: els.script.value,
      speechLang: els.speechLang.value
    }
  });
}

// ---------------------------------------------------------------- REST call
function authHeader() {
  // btoa() only accepts Latin-1: encode as UTF-8 first.
  const bytes = new TextEncoder().encode(`${settings.username}:${settings.password}`);
  let binary = "";
  bytes.forEach((b) => (binary += String.fromCharCode(b)));
  return "Basic " + btoa(binary);
}

async function callTranslate(text) {
  const response = await fetch(`${settings.serverUrl}/api/translator/translate`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "Accept": "application/json",
      "Authorization": authHeader(),
      // Avoids Chrome's native Basic-auth popup on 401 (server skips the challenge).
      "X-Requested-With": "XMLHttpRequest"
    },
    body: JSON.stringify({
      text,
      sourceLanguage: els.sourceLanguage.value,
      script: els.script.value
    })
  });
  let data = null;
  try { data = await response.json(); } catch { /* non-JSON body */ }
  if (!response.ok) {
    if (response.status === 401) throw new Error("Authentication failed: check username/password in ⚙️ settings.");
    throw new Error((data && data.message) || `HTTP ${response.status}`);
  }
  return data;
}

async function translate({ speak = false } = {}) {
  const text = els.sourceText.value.trim();
  if (!text) {
    setStatus(els.status, "Nothing to translate.", "error");
    return;
  }
  els.translateBtn.disabled = true;
  els.translateBtn.textContent = "Translating…";
  setStatus(els.status, "");
  try {
    const data = await callTranslate(text);
    showResult(data.translation);
    els.meta.textContent = `${data.model} · ${data.durationMs} ms`;
    addToHistory(text, data.translation);
    if (speak) speakText(data.translation);
  } catch (err) {
    const msg = err instanceof TypeError
      ? `Cannot reach ${settings.serverUrl}. Is the REST service running?`
      : err.message;
    setStatus(els.status, msg, "error");
  } finally {
    els.translateBtn.disabled = false;
    els.translateBtn.textContent = "Translate to Darija";
  }
}

function showResult(text) {
  els.output.classList.toggle("placeholder", !text);
  els.output.textContent = text || "Translation will appear here.";
}

// ---------------------------------------------------------------- auto-paste
function pasteText(text, autoTranslate) {
  els.sourceText.value = text;
  if (autoTranslate) translate();
}

async function consumePending() {
  const { pendingRequest } = await chrome.storage.session.get("pendingRequest");
  if (pendingRequest && Date.now() - pendingRequest.ts < 60_000) {
    await chrome.storage.session.remove("pendingRequest");
    pasteText(pendingRequest.text, pendingRequest.autoTranslate);
  }
}

chrome.storage.onChanged.addListener((changes, area) => {
  if (area !== "session") return;
  if (changes.pendingRequest && changes.pendingRequest.newValue) {
    consumePending();
  } else if (changes.lastSelection && changes.lastSelection.newValue && settings.autoPaste) {
    pasteText(changes.lastSelection.newValue.text, settings.autoTranslate);
  }
});

// ---------------------------------------------------------------- text-to-speech
function pickVoice(lang) {
  const voices = speechSynthesis.getVoices();
  return voices.find((v) => v.lang === lang)
    || voices.find((v) => v.lang.startsWith(lang.split("-")[0]))
    || null;
}

function speakText(text) {
  if (!text) return;
  speechSynthesis.cancel();
  const utter = new SpeechSynthesisUtterance(text);
  // Darija voices are rare: prefer ar-MA, then any Arabic voice; Arabizi reads better in French.
  const lang = els.script.value === "latin" ? "fr-FR" : "ar-MA";
  const voice = pickVoice(lang);
  utter.lang = voice ? voice.lang : lang;
  if (voice) utter.voice = voice;
  utter.rate = 0.95;
  speechSynthesis.speak(utter);
}
speechSynthesis.onvoiceschanged = () => speechSynthesis.getVoices();

// ---------------------------------------------------------------- voice-to-voice
const Recognition = self.SpeechRecognition || self.webkitSpeechRecognition;
let recognition = null;

function startVoice() {
  if (!Recognition) {
    setStatus(els.status, "Speech recognition is not supported in this browser.", "error");
    return;
  }
  if (recognition) { recognition.stop(); return; }
  recognition = new Recognition();
  recognition.lang = els.speechLang.value;
  recognition.interimResults = true;
  recognition.continuous = false;
  els.micBtn.classList.add("recording");
  setStatus(els.status, "Listening…");

  let finalText = "";
  recognition.onresult = (event) => {
    let interim = "";
    for (const result of event.results) {
      if (result.isFinal) finalText = result[0].transcript;
      else interim += result[0].transcript;
    }
    els.sourceText.value = finalText || interim;
  };
  recognition.onerror = (event) => {
    if (event.error === "not-allowed" || event.error === "service-not-allowed") {
      setStatus(els.status, "Microphone permission needed: a tab opened to grant it, then try again.", "error");
      chrome.tabs.create({ url: chrome.runtime.getURL("permission.html") });
    } else {
      setStatus(els.status, `Speech error: ${event.error}`, "error");
    }
  };
  recognition.onend = () => {
    els.micBtn.classList.remove("recording");
    recognition = null;
    if (finalText.trim()) {
      setStatus(els.status, "");
      translate({ speak: true }); // voice in -> Darija voice out
    }
  };
  recognition.start();
}

// ---------------------------------------------------------------- history
function addToHistory(source, translation) {
  history = [{ source, translation, ts: Date.now() }, ...history.filter((h) => h.source !== source)].slice(0, 10);
  chrome.storage.local.set({ history });
  renderHistory();
}

function renderHistory() {
  els.history.replaceChildren(...history.map((h) => {
    const li = document.createElement("li");
    li.title = "Click to reuse";
    li.textContent = h.source.length > 80 ? h.source.slice(0, 80) + "…" : h.source;
    const tr = document.createElement("span");
    tr.className = "tr";
    tr.dir = "auto";
    tr.textContent = h.translation;
    li.appendChild(tr);
    li.addEventListener("click", () => {
      els.sourceText.value = h.source;
      showResult(h.translation);
    });
    return li;
  }));
}

// ---------------------------------------------------------------- helpers & wiring
function setStatus(el, text, kind = "") {
  el.textContent = text;
  el.className = "status" + (kind ? " " + kind : "");
}

els.settingsToggle.addEventListener("click", () => (els.settings.hidden = !els.settings.hidden));
els.saveSettings.addEventListener("click", saveSettings);
els.testConnection.addEventListener("click", async () => {
  await saveSettings();
  try {
    const r = await fetch(`${settings.serverUrl}/api/health`);
    const d = await r.json();
    setStatus(els.settingsStatus, `Connected ✓ (${d.model})`, "ok");
  } catch {
    setStatus(els.settingsStatus, `Cannot reach ${settings.serverUrl}`, "error");
  }
});
els.translateBtn.addEventListener("click", () => translate());
els.sourceText.addEventListener("keydown", (e) => {
  if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) translate();
});
els.clearBtn.addEventListener("click", () => { els.sourceText.value = ""; showResult(""); els.meta.textContent = ""; });
els.speakBtn.addEventListener("click", () => {
  if (!els.output.classList.contains("placeholder")) speakText(els.output.textContent);
});
els.copyBtn.addEventListener("click", async () => {
  if (els.output.classList.contains("placeholder")) return;
  await navigator.clipboard.writeText(els.output.textContent);
  setStatus(els.status, "Copied to clipboard.", "ok");
});
els.micBtn.addEventListener("click", startVoice);
document.getElementById("pageBtn").addEventListener("click", () => {
  chrome.runtime.sendMessage({ type: "togglePageActive" });
});
[els.sourceLanguage, els.script, els.speechLang].forEach((el) => el.addEventListener("change", saveUi));

showResult("");
loadSettings().then(consumePending);
