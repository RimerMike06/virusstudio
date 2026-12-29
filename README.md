# Virus Studio Mobile 0.2

Phone-first PWA code workspace. Publish with GitHub Pages and install from Chrome on Android.

## Features
- mobile-first editor with syntax highlighting via Highlight.js CDN (Kotlin, Java, XML, JSON and more);
- multiple in-browser files, localStorage persistence, open/download files;
- AI assistant using OpenAI-compatible Chat Completions endpoint;
- AI explain, fix (with optional replace), and code-writing prompts;
- Android project template generator (Kotlin Compose or Java Activity);
- GitHub repository push through Git Data API;
- trigger remote APK build using GitHub Actions workflow dispatch;
- safe built-in command console (not an arbitrary shell);
- speech recognition commands through browser Web Speech API;
- PWA manifest/service worker for install and cached app shell.

## Deploy using only Android
1. Download/extract this project on your phone.
2. Create a GitHub repository, e.g. `virus-studio-mobile`.
3. Upload all project files, including `.github/workflows`, to the `main` branch.
4. In repository Settings → Pages, choose **GitHub Actions** as source.
5. Wait for the Deploy workflow in Actions. Open the published Pages URL in Chrome.
6. Chrome menu → Install app / Add to Home screen.

## GitHub connection
Create a fine-grained Personal Access Token for the selected repository. Grant Contents: Read and write and Actions: Read and write. If you want to push workflow files, token policy may require the Workflow permission as well. Enter token, owner, repository and branch in Settings. Token is kept in page memory only and is lost on reload. GitHub API CORS is used directly from browser.

Push sends the current in-memory workspace files to the configured branch. Cloud build triggers `.github/workflows/build-apk.yml`; APK is available in Actions run Artifacts. The generated workflow uses Gradle 8.9 and Android Gradle Plugin 8.7.3.

## AI connection
Use a provider endpoint compatible with OpenAI Chat Completions, model and API key. Browser access requires provider CORS to allow the GitHub Pages origin. If CORS is unavailable, use your own HTTPS proxy/backend. Do not expose production API keys in a public frontend. This prototype keeps the key in JavaScript memory only, but the page and extensions can access it.

## Voice
Uses Web Speech API (`SpeechRecognition` / `webkitSpeechRecognition`), usually supported in Chrome-based browsers and may require network. Supported Russian commands: “вставь …”, “сохрани файл”, “спроси ИИ …”, “объясни код”, “исправь код”, “удали всё”.

## Honest limitations
- The terminal is a safe command simulator for workspace operations, not a Linux shell and does not execute arbitrary commands.
- The editor syntax highlighting is loaded from CDN; offline fallback remains a plain text editor.
- This is not a full Android Studio replacement. APK compilation runs in GitHub Actions after files are pushed to a configured repository.
- Current GitHub push implementation commits files to the configured branch; it does not clone/pull or merge remote edits. Use a dedicated branch/repository and avoid concurrent edits.
- The generated Android project is a minimal template, not a guarantee of build success on every plugin/dependency combination. Check Actions logs if build fails.
