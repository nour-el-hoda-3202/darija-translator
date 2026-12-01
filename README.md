# 🇲🇦 Darija Translator — LLM-powered RESTful Web Service

Mini Project 2 (Generative AI): a **Jakarta REST** web service that translates text from any language
(English, French, …) into **Moroccan Arabic (Darija)** using a Large Language Model
(**Google Gemini**, or a **lightweight local LLM via Ollama**), secured with **Jakarta Authentication**
(HTTP Basic), plus several clients:

| Component | Tech | Folder |
|---|---|---|
| REST service `TranslatorResource.translate()` | Java 17, Jakarta REST (Jersey 3.1), embedded Tomcat 10.1, Jakarta Authentication 3.0 | [`translator-service/`](translator-service) |
| Chrome extension | Manifest V3, `chrome.sidePanel`, context menu, auto-paste, TTS, voice-to-voice | [`chrome-extension/`](chrome-extension) |
| PHP client | PHP 8 + cURL (web page + CLI) | [`php-client/`](php-client) |
| Python client | Python 3 stdlib (CLI + Tkinter GUI) | [`python-client/`](python-client) |
| Mobile app | React Native (Expo SDK 58), TTS with `expo-speech` | [`mobile-app/`](mobile-app) |
| UML, Postman, demo script, blog post | PlantUML / Mermaid | [`docs/`](docs) |

![Chrome side panel](docs/screenshots/chrome-side-panel.png)

---

## 1. Architecture

### Deployment diagram

```mermaid
flowchart LR
  subgraph PC["User PC"]
    EXT["Chrome extension<br/>side panel"]
    PHP["PHP client"]
    PY["Python client"]
  end
  subgraph PHONE["Smartphone"]
    RN["React Native app"]
  end
  subgraph SRV["Application server — JVM 17"]
    subgraph TC["Embedded Tomcat 10.1"]
      SAM["Jakarta Authentication<br/>BasicAuthServerAuthModule"]
      REST["Jersey — TranslatorResource<br/>/api/translator/translate"]
    end
  end
  GEM["Google Gemini API<br/>(cloud)"]
  OLL["Ollama — local LLM<br/>(optional)"]
  EXT -- "HTTP JSON + Basic" --> SAM
  PHP -- "HTTP JSON + Basic" --> SAM
  PY -- "HTTP JSON + Basic" --> SAM
  RN -- "HTTP JSON + Basic" --> SAM
  SAM --> REST
  REST -- HTTPS --> GEM
  REST -. HTTP .-> OLL
```

### Class diagram (service)

```mermaid
classDiagram
  direction LR
  class Main { +main(args) }
  class TranslatorServer { -Tomcat tomcat +start() +stop() +port() }
  class AppConfig { +load() +get(key, def) +users() }
  class TranslatorApplication { <<ApplicationPath /api>> }
  class TranslatorResource { <<Path /translator>> +translate(TranslationRequest, SecurityContext) TranslationResponse +translate(text, source, script, SecurityContext) TranslationResponse }
  class HealthResource { <<Path /health>> +health() }
  class TranslationService { +translate(text, source, Script) String +modelName() }
  class LlmClient { <<interface>> +generate(system, prompt) String +name() String }
  class GeminiClient
  class OllamaClient
  class LlmClientFactory { +create(AppConfig) LlmClient }
  class BasicAuthServerAuthModule { +validateRequest() AuthStatus +secureResponse() +cleanSubject() }
  class ServerAuthModule { <<interface jakarta.security.auth.message>> }
  class UserStore { +validate(user, pwd) boolean +rolesOf(user) }
  class TranslationRequest { <<record>> text sourceLanguage script }
  class TranslationResponse { <<record>> sourceText translation model durationMs user }

  Main ..> AppConfig
  Main ..> LlmClientFactory
  Main --> TranslatorServer
  TranslatorServer --> TranslatorApplication
  TranslatorServer --> BasicAuthServerAuthModule : registers (AuthConfigFactory)
  TranslatorApplication --> TranslatorResource
  TranslatorApplication --> HealthResource
  TranslatorResource --> TranslationService
  TranslatorResource ..> TranslationRequest
  TranslatorResource ..> TranslationResponse
  TranslationService --> LlmClient
  LlmClient <|.. GeminiClient
  LlmClient <|.. OllamaClient
  LlmClientFactory ..> GeminiClient
  LlmClientFactory ..> OllamaClient
  ServerAuthModule <|.. BasicAuthServerAuthModule
  BasicAuthServerAuthModule --> UserStore
```

### Sequence diagram (Chrome extension → service → LLM)

```mermaid
sequenceDiagram
  actor U as User
  participant BG as background.js
  participant SP as Side panel
  participant SAM as Tomcat + ServerAuthModule
  participant R as TranslatorResource
  participant S as TranslationService
  participant L as LlmClient (Gemini/Ollama)
  U->>BG: select text, right-click "Translate to Darija"
  BG->>SP: sidePanel.open() + storage.session(pendingRequest)
  SP->>SP: auto-paste selected text
  SP->>SAM: POST /api/translator/translate (Authorization: Basic …)
  alt bad credentials
    SAM-->>SP: 401 WWW-Authenticate
  else ok
    SAM->>SAM: validateRequest → CallerPrincipalCallback
    SAM->>R: translate(request, SecurityContext)
    R->>S: translate(text, source, script)
    S->>L: generate(systemInstruction, text)
    L-->>S: raw answer
    S-->>R: cleaned Darija text
    R-->>SP: 200 JSON TranslationResponse
    SP-->>U: show + read aloud
  end
```

PlantUML sources (class, deployment, sequence, use case) are in [`docs/uml/`](docs/uml) —
render them with the PlantUML VS Code extension, <https://www.plantuml.com/plantuml>, or
`java -jar plantuml.jar -Playout=smetana -tpng docs/uml/*.puml`.

---

## 2. REST API

| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/api/health` | public | Liveness + configured model |
| `POST` | `/api/translator/translate` | **Basic** | Body `{"text": "...", "sourceLanguage": "English", "script": "arabic"\|"latin"}` |
| `GET` | `/api/translator/translate?text=...&source=...&script=...` | **Basic** | Same, handy for a browser/cURL |
| `POST` | `/api/translator/translate-batch` | **Basic** | Body `{"texts": ["...", "..."], "script": "arabic"}` (max 60 items) → `{"translations": [...]}` — used to translate whole web pages in one LLM call (JSON mode, with per-item fallback) |

Response:

```json
{
  "sourceText": "Hello my friend, how are you?",
  "translation": "السلام أ صاحبي، كيداير؟",
  "sourceLanguage": "English",
  "targetLanguage": "Moroccan Arabic (Darija)",
  "script": "arabic",
  "model": "gemini/gemini-2.5-flash",
  "durationMs": 812,
  "user": "darija"
}
```

Errors are JSON `{"status":…, "error":…, "message":…}`: `400` invalid input, `401` missing/invalid
credentials, `502` LLM provider failure.

### How security works (Jakarta Authentication)

* `BasicAuthServerAuthModule` implements `jakarta.security.auth.message.module.ServerAuthModule`
  (Servlet Container Profile). It decodes the `Authorization: Basic` header, checks the user in
  `UserStore` (SHA‑256 digests, constant-time comparison) and hands the caller principal + group to the
  container with `CallerPrincipalCallback` / `GroupPrincipalCallback`.
* `TranslatorServer` registers the module with
  `AuthConfigFactory.getFactory().registerServerAuthModule(sam, servletContext)` (Jakarta Authentication 3.0)
  and declares a security constraint: `/api/translator/*` requires role `translator-user`.
* Without valid credentials the module answers `401` + `WWW-Authenticate: Basic realm="DarijaTranslator"`.
  JavaScript clients send `X-Requested-With: XMLHttpRequest`: they still get `401` but without the challenge
  header, otherwise Chrome would show its native login popup and block the `fetch()`.
* In the resource, `SecurityContext.getUserPrincipal()` returns the authenticated user (echoed in `user`).

Default users (change them in `application.properties` or with `AUTH_USERS`):
`darija / darija2025`, `admin / admin123`.

---

## 3. Running the service

Requirements: **JDK 17+**, **Maven 3.9+**.

```bash
cd translator-service
mvn package                       # compiles + runs 16 tests (embedded server, auth, batch, errors)

# Option A — Google Gemini (free key: https://aistudio.google.com/apikey)
export GEMINI_API_KEY=your_key    # PowerShell: $env:GEMINI_API_KEY="your_key"
java -jar target/translator-service.jar

# Option B — lightweight local LLM with Ollama
ollama pull qwen2.5:3b
LLM_PROVIDER=ollama OLLAMA_MODEL=qwen2.5:3b java -jar target/translator-service.jar
```

Every key of [`application.properties`](translator-service/src/main/resources/application.properties)
can be overridden by an environment variable (`server.port` → `SERVER_PORT`, `gemini.model` → `GEMINI_MODEL`, …)
or a `-D` system property. Run from an IDE with `mvn exec:java`.

> Translation quality depends on the model: Gemini 2.5 Flash produces natural Darija; 2–3B local models
> work but are noticeably weaker. Few-shot examples in the system prompt help small models.

### Testing with cURL / Postman

```bash
curl http://localhost:8080/api/health

curl -u darija:darija2025 -H "Content-Type: application/json" \
     -d '{"text":"I want to drink a coffee","sourceLanguage":"English"}' \
     http://localhost:8080/api/translator/translate

curl -u darija:darija2025 "http://localhost:8080/api/translator/translate?text=Thank%20you&script=latin"

curl -i -d '{"text":"hi"}' -H "Content-Type: application/json" \
     http://localhost:8080/api/translator/translate          # → 401
```

Postman / Thunder Client: import [`docs/postman_collection.json`](docs/postman_collection.json).

---

## 4. Chrome extension (Manifest V3)

**Install** (once):
1. Start the service: double-click [`start-service.bat`](start-service.bat) (keep the window open).
2. Open `chrome://extensions`, enable **Developer mode** (top right), click **Load unpacked**, choose the
   `chrome-extension/` folder.
3. Click the 🧩 puzzle icon of the toolbar and **pin** *Darija Translator* so its button is always visible.

**Use**:
- **Translate the whole page**: click the extension's toolbar button (or `Alt+Shift+D`, or right-click →
  *Translate this page to Darija*). The page is translated in place, visible text first; a floating badge
  shows the progress, the toolbar icon shows `ON`. Click again (or *Original* on the badge) to restore the
  original text. Content loaded later (infinite scroll, SPA) is translated too. Code blocks, form fields and
  `translate="no"` elements are left untouched.
- **Translate a selection**: select text → right-click → **Translate "…" to Darija**: the side panel opens, the
  selection is pasted and translated immediately.
- With the side panel open (right-click → *Open Darija Translator side panel*), any text you select is
  **auto-pasted** (option ⚙️ *Translate automatically after paste*).
- Extras: 🔊 read aloud (Web Speech `speechSynthesis`), 🎤 **voice-to-voice** (speech recognition →
  translation → spoken Darija), 📋 copy, history, Arabic or Arabizi output (also used for page translation).
- ⚙️ Settings: server URL and credentials (stored in `chrome.storage.local`).

![Page translated in place](docs/screenshots/page-translated.png)

The first time you use 🎤, a tab opens to grant microphone access to the extension (a side panel cannot
show Chrome's permission prompt).

## 5. PHP client

```bash
cd php-client
php -S localhost:8000            # web UI → http://localhost:8000
php cli.php --source=French "Bonjour, ça va ?"
```
Configuration via `TRANSLATOR_URL`, `TRANSLATOR_USER`, `TRANSLATOR_PASSWORD`. Requires the `curl` extension.

On Windows: `winget install PHP.PHP.8.4`, then create `php.ini` from `php.ini-development` in the PHP folder
and uncomment `extension_dir = "ext"` and `extension=curl` (check with `php -m`).

## 6. Python client

```bash
cd python-client
python darija_client.py "Good morning, I am going to the market"
python darija_client.py --script latin "Where is the station?"
python darija_client.py -i       # interactive
python gui.py                    # Tkinter desktop app
```
No third-party dependency.

## 7. React Native mobile app (Expo)

```bash
cd mobile-app
npm install
npx expo start                   # scan the QR code with Expo Go
```
In ⚙️ set the server URL: `http://10.0.2.2:8080` on the Android emulator, or
`http://<LAN-IP-of-your-PC>:8080` on a real phone (same Wi‑Fi; allow port 8080 in the firewall).
Features: translation, Arabic/Arabizi, 🔊 read aloud (`expo-speech`), copy, history.
The project targets Expo SDK 58, the version supported by the current Expo Go app.

---

## 8. Project structure

```
darija-translator/
├── translator-service/          Maven project (REST service)
│   └── src/main/java/ma/darija/translator/
│       ├── Main.java, TranslatorServer.java   embedded Tomcat bootstrap
│       ├── config/AppConfig.java
│       ├── rest/          TranslatorApplication, TranslatorResource, HealthResource, CorsFilter, ExceptionMappers, dto/
│       ├── service/       TranslationService (prompt engineering + output cleaning)
│       ├── llm/           LlmClient, GeminiClient, OllamaClient, LlmClientFactory
│       └── security/      BasicAuthServerAuthModule (Jakarta Authentication), UserStore
├── chrome-extension/            manifest.json, background.js, content.js, sidepanel.*
├── php-client/                  index.php, cli.php, TranslatorClient.php
├── python-client/               darija_client.py, gui.py
├── mobile-app/                  App.js, src/api.js (Expo)
└── docs/                        uml/*.puml, postman_collection.json, demo-script.md, blog-post.md, screenshots/
```

## 9. Demo video & blog post

Detailed shot list: [`docs/demo-script.md`](docs/demo-script.md) · technical post draft: [`docs/blog-post.md`](docs/blog-post.md).

### Outline (≈5 min)

1. (0:00) Goal + architecture diagram.
2. (0:40) Code walkthrough: `TranslatorResource`, `TranslationService` prompt, `GeminiClient`/`OllamaClient`,
   `BasicAuthServerAuthModule` + registration in `TranslatorServer`.
3. (2:00) `mvn package` (tests) and start the jar; Postman: 401 without auth, 200 with auth.
4. (2:45) Chrome extension: right-click translation, auto-paste, read aloud, voice-to-voice.
5. (3:45) PHP, Python and mobile clients.
6. (4:30) Switch to local Ollama model; conclusion.
