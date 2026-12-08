# AI App Builder (Part 4 in progress: logic layers delivered, screens pending)

Android app (Kotlin, Jetpack Compose, MVVM) that will let users create apps from AI prompts,
import existing Android Studio projects, analyze/modify code with Gemini, build APKs through
GitHub Actions and analyze build errors.

**Delivered so far:** Part 1 (foundation + premium UI), Part 2 (ZIP upload & project import) and
**Part 3 (Gemini integration, secure API key, AI app generator, project workspace, generation history, unit tests)**.
GitHub integration, in-app building and AI code analysis/auto-fix do not exist yet.

## Configuration

| Item | Value |
|---|---|
| Package / applicationId | `com.aiappbuilder.mobile` (unchanged) |
| minSdk / compileSdk / targetSdk | 26 / 34 / 34 |
| Java | 17 |
| Android Gradle Plugin | 8.3.2 |
| Kotlin | 1.9.22 (Compose Compiler 1.5.10) |
| Gradle | 8.4 |

## Part 1 (unchanged)

- Gradle configuration, manifest, adaptive launcher icon, dark window theme
- GitHub Actions workflow (`.github/workflows/build-apk.yml`) that builds a debug APK on every push
- `MainActivity` (edge-to-edge) and a single premium dark navy Compose theme
- Navigation (bottom bar for Home, Dashboard, Projects, Settings; sub-screens for Create/Upload)
- Screens: Home, Dashboard, Projects, Settings, Create New App (placeholder), Upload ZIP
- Reusable components: glass card, buttons, chips, icon badge, headers, adaptive grid,
  feature/settings rows, empty state, stat tile, reserved banner, top bar, animated background
- MVVM layers: `ui` (screens + ViewModels), `domain` (models), `data` (repository), `di` (manual container)

## What Part 3 adds

### 1. Gemini engine (`data/ai`)
- `GeminiClient`: REST calls to the Gemini Developer API (`https://generativelanguage.googleapis.com/v1beta`,
  `models/{model}:generateContent` and `models.list`), HTTPS only, the API key travels in the `x-goog-api-key`
  header (never in a URL).
- `UrlConnectionTransport`: coroutine based (`Dispatchers.IO`), connect timeout 15 s, read timeout 240 s for generation,
  response size cap, no redirects. **Cancelling the coroutine disconnects the socket** and aborts the request.
- Error handling: timeouts, offline / DNS / TLS failures, HTTP 400/401/403/404/429/5xx, quota errors, safety blocks,
  truncated output (`MAX_TOKENS`) and invalid / non-JSON answers are mapped to specific, retry-aware errors.
  Messages never contain the key (the key and anything shaped like `AIza...` is redacted).
- Structured output: requests use `responseMimeType: application/json` plus a `responseSchema`
  (`appName`, `notes`, `files[] {path, type, content}`), so every file has a relative path, a file type and complete content.
- Default model `gemini-3.8-flash` (checked against Google's docs while building this part; `gemini-2.5-flash` is deprecated).
  Google retires model IDs regularly, so the **model ID is editable in Settings** (with "use default").
  For `gemini-3*` / `gemini-4*` models the request sets `thinkingLevel: LOW` (output budget includes thinking tokens);
  if a model rejects it, the request is retried once without it.
- `GeminiRepository`: key validation, model setting, project generation. No fake or simulated AI answers exist anywhere.

### 2. API key management (`data/security`, Settings)
- Settings has a working "Gemini API key" section: add, verify, replace, remove, configured / verified status.
- "Verify and save" makes a **real request** (models.list) and stores the key **only if Google accepts it**.
  After a successful check it also tells you whether the selected model is available for the key.
- Storage: AES-256-GCM with a key generated inside the **Android Keystore** (`KeystoreSecretCipher`); only ciphertext is
  written to private SharedPreferences. If the Keystore key is lost the stored key is discarded (shown as "not configured").
- The key is masked on screen (`AIza••••••••abcd`), typed into a password field that is never saved in a Bundle / ViewModel,
  and there is no logging in the key code. Generated output containing the key (or anything shaped like a key) is rejected.

### 3. Create New App (`ui/screens/createapp`)
App name, description, Kotlin / Java, Jetpack Compose / XML Views (Compose is disabled for Java because it needs Kotlin),
minimum SDK (API 21-34), model / key status card, Generate button, staged progress with elapsed time, Cancel,
result card with the detected project details, and an error card with Retry / Edit prompt / Open Settings.
The AI step itself has no measurable progress (non-streaming request), so it is shown as indeterminate with a timer.

### 4. Generation pipeline and validation (`data/generation`)
`ProjectGenerator`: request check -> Gemini -> `GeneratedFileValidator` -> `ProjectWriter` into a staging folder ->
`ProjectAnalyzer` (reused from Part 2) -> atomic publish as a **new** project (fresh UUID) -> history record.
- Validator rejects: absolute paths, drive letters, `..` / `.` segments, backslashes, empty segments, control characters,
  hidden files/folders (except `.gitignore`), `local.properties`, `gradlew*`, wrapper jar, `build/` output, over-long / too deep paths,
  duplicate paths (case-insensitive), file-vs-folder conflicts, disallowed extensions (only kt, kts, java, xml, gradle, properties,
  pro, txt, md, json, toml), type that does not match the extension, empty / binary content, files > 512 KB, > 4 MB total,
  > 250 files, content that looks like an API key, Kotlin sources when Java was selected (and vice versa), and projects missing
  `settings.gradle(.kts)`, root and `app` build files, `AndroidManifest.xml` or application source.
- `ProjectWriter` re-checks every path, verifies the canonical target stays inside the project folder, never overwrites.
- The generated `applicationId` must be valid; a mismatch with the requested ID (`com.example.<appname>`) is reported as a warning.
- Nothing generated is ever executed: no shell commands, no Gradle scripts. Files are written as plain text only.
- Any failure or cancellation leaves no project and no staging files.

### 5. Generated project storage
Uses the Part 2 `ProjectStorage` / `ProjectRepository`: same layout (`projects/<uuid>/{project.json, source/}`),
`source = AI_GENERATED`, shown in Projects with an "AI generated" chip, deletable with confirmation. Imported projects are untouched.
`ProjectStorage` now also has a `File`-based constructor (tests) and `publishFromStaging`.

### 6. Project workspace (`ui/screens/workspace`)
Tap a project in Projects (or "Open project" in results / history): name, application ID, modules, compile / min / target SDK,
Kotlin and Java file counts, size, import or generation date, warnings, plus a **read-only file browser**
(`ProjectFileBrowser`: folders first, text viewer up to 256 KB / 4000 lines, binary detection, canonical-path checks, symbolic links
refused). The screen states that projects cannot be edited or built in the app yet.

### 7. Generation history (`data/history`, `ui/screens/history`)
Each attempt (success, failed, cancelled) is stored in `files/history/generations.json`: prompt, project ID, date, language,
UI framework, min SDK, status, model and (for failures) the user-facing error. No API keys. Capped at 200 records, view and clear in
"Generation history" (opened from Create New App).

### 8. Other changes
- `INTERNET` permission added (the only permission), `usesCleartextTraffic="false"`.
- Dashboard "AI engine" tile and the Home feature list reflect the real state. `StatusChip` got an `Error` tone.
- Added `GlassTextField` and `ChoiceChips` components in the existing dark navy style.

## Unit tests

`app/src/test/java/com/aiappbuilder/mobile/` (JUnit 4, kotlinx-coroutines-test, real `org.json` on the test classpath):
API response parsing, invalid JSON, HTTP / quota / timeout / network error mapping, key never in URL / body / messages,
thinking-config retry, cancellation (client and generator), file path validation, duplicate detection, limits, writer safety,
project generation end to end (temp storage), storage failure, API key manager and key validation, history repository, file browser, request rules.

Run with `./gradlew :app:testDebugUnitTest` (or the GitHub workflow "Unit tests", which is separate from "Build APK" so the APK build never depends on tests).

**Test status: the tests could NOT be run while producing this ZIP.** The build environment had no Gradle, Android SDK or network access,
so neither the app nor the tests were compiled or executed here. The code was reviewed manually only.
Please run the GitHub Actions workflows (or Android Studio) and report any compile or test errors.

## Limitations (Part 3, honest list)

- Not compiled or tested in this environment (see above). First build / test run is yours.
- No Gemini call was made against the real API here (no network, no key). The request / response formats follow Google's current
  documentation; model IDs and schema support can change, which is why the model is editable.
- Generation is a single non-streaming request: progress during the AI step is indeterminate. Very large apps may hit the
  output limit (reported as "Response too long"). There is no automatic multi-step repair or continuation.
- Generated code is validated structurally (paths, types, required files, analyzer) but **not compiled**; it may contain errors.
  Generated projects have no Gradle wrapper (binary jar can not be produced as text). Build them elsewhere, for example with the same
  GitHub Actions workflow that installs Gradle 8.4.
- The prompt asks Gemini to avoid annotation processors (kapt/ksp), Room, Hilt and other third-party libraries to keep builds simple.
- Generation runs while the Create New App screen is open; leaving the screen cancels it (recorded as "Cancelled").
- History keeps full prompts locally; deleting a project does not delete its history record.
- The workspace is read-only: no editing, no search, no syntax highlighting, no in-app building, no sharing / export of generated projects.
- AI code analysis / modification of existing projects, GitHub connection and build-error analysis are still not implemented.
- A single API key is supported; there is no rate limiting or usage tracking in the app.

## What Part 2 adds

### 1. ZIP picker (Storage Access Framework)
`UploadZipScreen` uses `ActivityResultContracts.OpenDocument` (`ACTION_OPEN_DOCUMENT`). The user grants access
to exactly the one file they pick. **No storage permission is required**, so none is declared in the manifest
(see the comment there). Added dependency: `kotlinx-coroutines-android:1.7.3` (same version lifecycle 2.7.0 already uses).

### 2. File information
After picking, the screen shows file name, size (read from the provider via `OpenableColumns`),
and the results of validation (file/folder count, extracted size, wrapper folder, structure checks).

### 3. Validation (read-only first pass, nothing is written)
Class `ZipInspector`:
- ZIP signature check (`PK\x03\x04`), so a renamed non-ZIP is rejected even if the picker allowed it
- ZIP size limit **200 MB**, extracted size limit **800 MB**, single file limit **150 MB**, max **20,000** entries
- real decompressed bytes are counted (ZIP headers are never trusted) and a compression-ratio check (> 200x) stops ZIP bombs
- every entry path is validated (see Security below)
- structure: `settings.gradle(.kts)` (at most 2 folders deep, to allow a wrapper folder), a `build.gradle(.kts)`, and a
  `src/main/AndroidManifest.xml`; `src/main/java|kotlin` missing is shown as a warning
- limits live in one place: `domain/model/ZipLimits.kt`

### 4. Safe extraction
Class `SafeZipExtractor` streams the ZIP (no temporary copy of the ZIP) into a staging folder:
- entry names re-validated in the second pass; absolute paths, drive letters (`C:`), `..`, control characters, over-long
  or too deeply nested paths abort the import (zip-slip / path traversal protection)
- the canonical target path must stay inside the destination folder
- existing files are never overwritten; duplicate entries and file-vs-folder conflicts abort the import
- no symlinks or file permissions are ever created, every entry becomes a plain file/folder
- OS metadata (`__MACOSX/`, `.DS_Store`, `Thumbs.db`) is skipped
- limits are enforced again while writing, free storage is checked before extraction
- cancellable; on failure or cancel the staging folder is deleted, so **no partial project is ever kept**

### 5. + 6. Project detection
Class `ProjectAnalyzer` (reads Gradle/manifest files as text, never executes them):
- project root = shallowest folder with `settings.gradle(.kts)` (handles ZIPs with a wrapper folder)
- modules from `include(...)` / `include '...'` in settings; type per module
  (`com.android.application`, `com.android.library`, dynamic feature, also via version-catalog aliases)
- app module (prefers the module named `app`), its `src/main/java|kotlin|res|assets|AndroidManifest.xml`, test folders
- project name: `rootProject.name`, else wrapper folder name, else ZIP file name
- package info: `applicationId`, `namespace`, manifest `package`; minSdk/targetSdk/compileSdk when written as numbers
- Kotlin/Java file counts, Compose usage, Gradle wrapper / version catalog presence
- non-fatal findings are stored as warnings and shown to the user

### 7. App-private storage layout
```
<app files dir>/projects/
├── .staging/<id>/        temporary import area (removed after every import and on next app start)
└── <id>/                 one folder per project; <id> is a random UUID (never taken from the ZIP)
    ├── project.json      detected metadata (written with org.json, atomic temp-file + rename)
    └── source/           the extracted project root (contains settings.gradle(.kts))
```
A project becomes visible only through one final atomic folder rename, so interrupted imports leave nothing behind.
`allowBackup` stays `false`, so imported sources are not uploaded to cloud backups.

### 8. Projects screen
The Projects screen now lists real imported projects (name, application ID, modules, SDK, source folders,
code stats, warnings, import date). The Dashboard project count and the Home capability list are live.
A "Delete" action (with confirmation) removes a project and its files from the device.
`FileProjectRepository` replaces the Part 1 `PlaceholderProjectRepository`; the `ProjectRepository`
interface got `reload()` and `deleteProject()`, and `AppContainer` is now initialised by the new `AiAppBuilderApp` class.

### 9. Error messages
Clear, specific messages (`data/zip/ImportErrors.kt`) for: unreadable file, empty file, not a ZIP, corrupted/truncated ZIP,
password-protected ZIP, ZIP too large, project too large, file too large, too many files, suspicious compression,
unsafe path, duplicate/conflicting entries, missing `settings.gradle(.kts)`, missing build file, no Android module,
no app module, not enough storage, storage/IO error.

### 10. Loading and progress UI
Separate states in `UploadZipViewModel`: Idle, Inspecting (progress by compressed bytes read), Ready (file info + checks),
Importing (Extracting / Analyzing / Saving with percentage and file count, Cancel), Success (detected details), Failed.

## Part 2 limitations

- Gradle scripts are parsed as text with regular expressions, not executed. Custom `projectDir` overrides in settings,
  convention plugins, `include` statements built with code, and SDK values from version catalogs / `gradle.properties` /
  `ext` blocks are not resolved; such values show as "Not detected".
- An app module must be identifiable: a module using the application plugin (or a module named `app` containing a manifest).
  Projects whose manifest is not at `src/main/AndroidManifest.xml` are rejected.
- ZIPs are read as a stream (local file headers). ZIPs that are password-protected, use unusual features
  (e.g. stored entries with data descriptors), or have non-UTF-8 file names are reported as unreadable/corrupted.
  Only `.zip` is supported (no `.rar`, `.7z`, `.tar.gz`).
- Limits (200 MB ZIP / 800 MB extracted / 20,000 files) are fixed constants, not user settings.
  Please remove `build/`, `.gradle/` and `.git/` folders before zipping.
- The import runs while the Upload ZIP screen is open. Leaving the screen cancels it and removes the temporary files.
  If the app process is killed mid-import the leftovers are deleted on the next start.
- Importing the same ZIP twice creates two separate projects (no duplicate detection).
- Imported projects can be listed, opened read-only and deleted; editing, analyzing and building them come in later parts.
- The project list is read from `project.json` files; a project folder whose metadata is missing or unreadable is not shown.

## Reserved for later parts (not implemented)

- AI analysis / modification of imported or generated projects
- In-app GitHub connection and in-app triggering of builds (the workflow exists, but the app does not use it yet)
- Build error analysis and auto-fix
- Editing project files inside the app

## Package structure

```
com.aiappbuilder.mobile
├── MainActivity.kt, AiAppBuilderApp.kt
├── di/                         AppContainer
├── util/                       Formatters
├── domain/model/               AppProject, FeatureCatalog, ZipImport, ZipLimits, GenerationModels
├── data/
│   ├── ai/                     GeminiClient, GeminiRepository, GeminiResponseParser, GeminiPrompt,
│   │                           GeminiModels, UrlConnectionTransport                          (Part 3)
│   ├── security/               ApiKeyManager, SecretCipher (Android Keystore AES-GCM)        (Part 3)
│   ├── generation/             ProjectGenerator, GeneratedFileValidator, ProjectWriter,
│   │                           GenerationErrors                                              (Part 3)
│   ├── history/                GenerationHistoryRepository                                   (Part 3)
│   ├── workspace/              ProjectFileBrowser                                            (Part 3)
│   ├── repository/             ProjectRepository, FileProjectRepository
│   ├── storage/                ProjectStorage
│   └── zip/                    ZipInspector, SafeZipExtractor, ProjectAnalyzer, ZipImportService, ...
└── ui/
    ├── theme/, navigation/, components/ (+ GlassTextField, ChoiceChips)
    └── screens/                home, dashboard, projects, settings, createapp, upload, workspace, history
```

## Building the APK with GitHub Actions

1. Upload the **contents** of the `AIAppBuilder/` folder to the **root** of your GitHub repository
   (so `.github/`, `app/`, `build.gradle.kts` sit at the top level of the repo).
2. Push. The "Build APK" workflow starts automatically (or run it from the Actions tab).
3. When it finishes, open the workflow run and download the **AIAppBuilder-debug-apk** artifact.
   It contains the debug-signed `app-debug.apk`.

The workflow installs JDK 17 and Gradle 8.4 itself, so it does not need the wrapper jar.

## Gradle Wrapper

`gradlew`, `gradlew.bat` and `gradle/wrapper/gradle-wrapper.properties` (Gradle 8.4) are included.
The binary `gradle/wrapper/gradle-wrapper.jar` is NOT included: it could not be generated offline.
Android Studio downloads Gradle 8.4 from `gradle-wrapper.properties` on sync, and the GitHub workflow
does not use the wrapper. To use `./gradlew` from a terminal, run once with any installed Gradle:
`gradle wrapper --gradle-version 8.4`.

## Security

- No API keys, tokens or keystores are in the source. `.gitignore` excludes common secret files.
- The Gemini key is stored encrypted (Android Keystore), sent only in an HTTPS header, never logged, never written to history,
  generated files or error messages.
- ZIP extraction protections are listed under "Safe extraction" above; generated-file protections under "Generation pipeline".
- Generated projects are never executed and never built inside the app.


---

# Part 4 (staged delivery)

> **Honest status.** The Part 4 *logic layers* below are written, with unit tests, but **have not been compiled or run by the
> author** (no Android SDK was available while writing). Run `./gradlew testDebugUnitTest` (or the "Unit tests" workflow) first
> and fix anything it reports. **The screens for these features are not built yet**, so none of this is reachable from the UI.

## What exists (code + tests)

| Area | Package | Notes |
|---|---|---|
| Code editor core | `data/editor` | atomic file writes, create/rename/delete, version history + restore, undo/redo buffer, search/replace (regex), line diff, syntax tokens (Kotlin, Java, XML, JSON, Gradle, Properties, Markdown), structural error check (not a compiler) |
| GitHub | `data/github` | Device Flow sign-in, repos, branches, one-commit push (unchanged files skipped), pull data, Actions dispatch / runs / jobs / logs / cancel, artifact download, workflow template for user projects |
| Gemini & repair | `data/ai`, `data/repair` | retrying JSON generation, live model list, log parser, secret redaction, repair loop with validation, approval, rollback, history |
| Project management | `data/project` | ZIP export/backup (no build output, no keystores), rename, duplicate. Restore = import the ZIP with the existing safe importer |
| Android config | `data/config` | read/edit/validate applicationId, versionName/Code, SDKs; manifest permissions; app name |
| Signing & APK | `data/release` | PKCS12 keystore create/import (never overwritten), base64 for GitHub Secret, APK metadata + signer inspection, hand-off to the system Package Installer |
| Local build | `data/build` | real device compatibility check and a real Gradle process runner |

## GitHub sign-in setup
1. GitHub > Settings > Developer settings > OAuth Apps > New. Any homepage URL and callback URL.
2. Tick **Enable Device Flow**. Copy the **Client ID** (public). Never put a client secret in the app.
3. In the app enter the Client ID, start sign-in, open github.com/login/device in the browser and enter the shown code.
Scope requested: `repo workflow`. **Device Flow instead of PKCE:** GitHub's browser (web) flow still requires the client
secret for the token exchange, so it cannot be used without shipping a secret. Logout deletes the token on the device;
GitHub cannot revoke it from here without the secret, so also remove the app at github.com/settings/applications.

## Gemini setup
Create a key in Google AI Studio and paste it in Settings. The model list is fetched from Google for your key; nothing is
assumed free or available. Quota errors are shown, not retried.

## Signing
- Create or import a keystore in the app. PKCS12 uses the same password for store and key (min. 8 characters).
- For GitHub Actions add four repository secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
  The app can show the base64 text; adding secrets through the API needs libsodium sealed boxes and is **not implemented** - paste them in GitHub's UI.
- `release-apk.yml` fails if a secret is missing or the APK is unsigned, and verifies with `apksigner`.
- Back up your keystore. If it is lost, updates of an installed app are impossible.

## Local build - limitations
Android blocks starting downloaded executables from app storage on modern versions, and the SDK's `aapt2` is built for desktop
CPUs. The compatibility check really tries to start Java and aapt2 and will usually report NOT_READY on phones; the app then
points to GitHub Actions. Do not expect on-device builds to work on a normal device.

## Workflows (`.github/workflows`)
`build-apk.yml` (debug APK), `release-apk.yml` (signed release), `unit-tests.yml`; user projects use the template in
`BuildWorkflowTemplate` (pushed to the user's repository, `workflow_dispatch`, fails when no APK exists).

## Still missing for Part 4
All Compose screens (editor, GitHub manager, build manager/logs, error center, release manager, backup, model settings),
connecting `BuildRunner` to GitHub Actions, Hindi/English strings for them, dependency security checks, lint and UI tests.

## Update: code editor screen (first visible Part 4 feature)
Open a project > tap a text file. The editor edits the real project file: syntax colours, line numbers, undo/redo,
find/replace (regex), autosave (1.5 s) + Save, structural error marks (red line numbers), previous versions with restore,
rename, delete (with confirmation), and New file / New folder in the file list. Not compiled by the author - run the workflow.
