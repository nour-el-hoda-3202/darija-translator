# Script de la vidéo de démonstration (≈ 5 min)

> Préparation avant d'enregistrer :
> - `GEMINI_API_KEY` défini (meilleure qualité de traduction) — ou Ollama lancé.
> - Service démarré : `java -jar translator-service/target/translator-service.jar`
> - Extension chargée dans `chrome://extensions` ; Postman ouvert avec `docs/postman_collection.json`.
> - Serveur PHP : `php -S localhost:8000` dans `php-client/` ; app Expo ouverte sur le téléphone.

| Temps | À l'écran | À dire |
|---|---|---|
| 0:00 – 0:30 | README, diagramme de déploiement | « Service REST Jakarta qui traduit vers la Darija grâce à un LLM, sécurisé par Jakarta Authentication, avec 4 clients. » |
| 0:30 – 1:00 | `TranslatorResource.java` | `@Path("/translator")`, méthode métier `translate()` en POST JSON + variante GET, `SecurityContext` pour récupérer l'utilisateur. |
| 1:00 – 1:30 | `TranslationService.java`, `GeminiClient.java` | Prompt système (Darija et non arabe standard, écriture arabe/latine, exemples few-shot), nettoyage de la réponse ; interface `LlmClient` → Gemini ou Ollama. |
| 1:30 – 2:10 | `BasicAuthServerAuthModule.java`, `TranslatorServer.java` | `ServerAuthModule` : décodage Basic, `CallerPrincipalCallback`/`GroupPrincipalCallback`, 401 + `WWW-Authenticate`. Enregistrement via `AuthConfigFactory.registerServerAuthModule` + contrainte de sécurité sur `/api/translator/*`. Tomcat embarqué. |
| 2:10 – 2:40 | Terminal : `mvn package` puis `java -jar …` | 16 tests passent (serveur embarqué, auth, batch, erreurs). |
| 2:40 – 3:10 | Postman | Health public → 200 ; translate sans auth → 401 ; avec auth → 200 + JSON (traduction, modèle, durée, utilisateur). |
| 3:10 – 4:00 | Chrome | Clic sur l'icône de l'extension → toute la page est traduite en Darija (badge de progression, re-clic = original). Sélectionner un texte → clic droit « Translate to Darija » → side panel s'ouvre, texte collé et traduit. Sélectionner un autre texte → collage auto. 🔊 lecture ; 🎤 voix-à-voix ; historique ; bascule arabe/Arabizi. |
| 4:00 – 4:30 | PHP (navigateur + CLI), Python (CLI + GUI Tkinter) | Même endpoint, même authentification. |
| 4:30 – 4:50 | Téléphone (Expo Go) | Traduction, 🔊, copie, réglages serveur. |
| 4:50 – 5:00 | `LLM_PROVIDER=ollama` | Même service avec un LLM local léger ; conclusion. |
