// REST client for the Darija Translator service.

const B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

/** UTF-8 safe Base64 (does not rely on btoa, which is missing on some RN engines). */
export function base64(str) {
  const bytes = unescape(encodeURIComponent(str));
  let out = "";
  for (let i = 0; i < bytes.length; i += 3) {
    const a = bytes.charCodeAt(i);
    const b = i + 1 < bytes.length ? bytes.charCodeAt(i + 1) : NaN;
    const c = i + 2 < bytes.length ? bytes.charCodeAt(i + 2) : NaN;
    out += B64[a >> 2];
    out += B64[((a & 3) << 4) | (isNaN(b) ? 0 : b >> 4)];
    out += isNaN(b) ? "=" : B64[((b & 15) << 2) | (isNaN(c) ? 0 : c >> 6)];
    out += isNaN(c) ? "=" : B64[c & 63];
  }
  return out;
}

export async function translate({ serverUrl, username, password }, { text, sourceLanguage, script }) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 90000);
  let response;
  try {
    response = await fetch(`${serverUrl.replace(/\/+$/, "")}/api/translator/translate`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: "application/json",
        Authorization: "Basic " + base64(`${username}:${password}`),
        "X-Requested-With": "XMLHttpRequest", // no native auth popup on React Native Web

      },
      body: JSON.stringify({ text, sourceLanguage, script }),
      signal: controller.signal,
    });
  } catch (e) {
    throw new Error(
      e.name === "AbortError"
        ? "The server took too long to answer."
        : `Cannot reach ${serverUrl}. Use your computer's LAN IP (or 10.0.2.2 on the Android emulator).`
    );
  } finally {
    clearTimeout(timer);
  }

  let data = null;
  try {
    data = await response.json();
  } catch {
    // ignore non-JSON bodies
  }
  if (response.status === 401) throw new Error("Authentication failed: check username/password.");
  if (!response.ok) throw new Error((data && data.message) || `HTTP ${response.status}`);
  return data;
}
