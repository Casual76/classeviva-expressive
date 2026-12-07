# Piano di Migrazione e Rinnovamento — Classeviva Expressive su Fluid Engine 4.0 (R35)

> **Perimetro rigido:** tutto il lavoro vive **esclusivamente dentro `android/`**. Nessuna modifica a `backend/` né a file server/deploy esterni.
> **Target Engine:** Fluid Engine `4.0.0-dev` — **R35** commit `5616b73c29e1872aaee6a30436ce9ab4d1bf52db` (`origin/t3/liquid-glass-engine`).
> **Baseline App:** `7.17.1` (`versionCode 2026112103`), `minSdk 26`, `compileSdk`/`targetSdk 36`, AGP `8.13.2`, Kotlin `2.2.20`, Compose BOM `2026.03.00`, Material 3 `1.5.0-alpha16`, GPL-3.0.
> **Decisioni di prodotto approvate da Alessio (2026-12-07):** A1 Solo Aria via PampAI (ritiro BYOK + migrazione `assist_import`); A2 Visori `engine-viewer` + `engine-viewer-pdf` + `engine-viewer-office` + `engine-viewer-data` (esclusi `-ocr` e `engine-ink`); A3 Solo widget `SchoolOverviewWidget` su `engine-widget` + migrazione notifiche su `engine-notify` preservando Orario Live Now Bar; A4 Moduli ecosistema `engine-account` + `engine-account-ui`, `engine-sync` + `engine-revisions`, `engine-vault` + `engine-security`, `engine-feedback` (escluso `engine-search`); A5 Fix P2 CIE (`STORAGE_UNAVAILABLE`), rimozione clutter (`build_log*.txt`, `debug.keystore`), lingua engine bloccata in italiano (`FluidLanguage.Italian` / `FluidLabels()`), `minifyEnabled true` (R8) in `release`.

---

## 1. Sintesi dell'Audit (`android/`)

### Punti solidi da preservare (eredità 3.0.5)
- **Architettura modulare pulita:** `app` → `feature-*` (9 moduli, inclusi `feature-widgets` e `feature-assistant`) → `core-*` (7 moduli, con `core-designsystem` sottile che riesporta `api project(':engine-ui')`).
- **Navigazione e layout adattivo già moderni:** `FluidNavHost` con `navigateToPeer`, `FluidPageTransition.Expand`, back al dito, `FluidListDetailScaffold` su tablet per 7 sezioni, `fluidColumns` su Home/Voti/Assenze/Altro, scorciatoie tastiera fisica (`Ctrl+1..5`, `Ctrl+R`, `Esc`).
- **Disciplina design system già alta:** 0 `RoundedCornerShape`, 0 `Modifier.shadow`, 0 `scaleIn`/`scaleOut`, 0 `tween`/`spring` grezzi nei moduli UI, 0 `mutableStateListOf`/`mutableStateMapOf` (sicuro rispetto a F7.21), 0 vecchi deprecati 2.x (`FluidTabBar`, `FluidQuickAction`, `FluidSheet`, `FluidRouteMotionHost`).
- **Contratti PampAI già in produzione:** `RegistroToolHostProvider` (`domain = "cv"`, 46 tool in 9 gruppi) + `SourceProofRegistry` (`source_capabilities`, `source_lease`, `source_validate`, `source_read`, 28 test verdi).
- **Rete & sicurezza di base curate:** `HttpLoggingInterceptor.Level.NONE`, `allowBackup="false"`, `network_security_config.xml` limitato a `localhost`/`10.0.2.2`, `SessionStore` atomico con `AccountSessionGuard`, `LICENSE` già GPL-3.0 e `fluidLicensesSection()` presente in Impostazioni.
- **Copertura test robusta:** 125 file di test (`test` + `androidTest` + `macrobenchmark`), 160 file Kotlin `src/main`.

### Gap principali verso Fluid Engine 4.0 R35 & Debito Tecnico
| Area | Situazione iniziale | Intervento confermato |
|---|---|---|
| **Build & Engine** | `engine.properties` a `3.0.5`; `settings.gradle` senza `:engine-vault` (richiesto da `:engine-ai` in 4.0) e senza i nuovi moduli; `core-domain` a `compileSdk 35`; `work 2.9.1`, `webkit 1.11.0`; manca `android/.gitattributes`; `build_log*.txt` e `debug.keystore` tracciati; `minifyEnabled false`. | Allineamento R35 (22 moduli engine), `compileSdk 36`, `work 2.11.2`, `webkit 1.14.0`, `enableTestFixturesKotlinSupport=true`, pulizia tracking, R8 in `release` (Fase 5). |
| **Regole obbligatorie 4.0** | Mancano `window.isNavigationBarContrastEnforced = false` dopo `enableEdgeToEdge()` in 3 Activity, `Modifier.fluidChromePages()` e `FluidSweepHost` in `MainApp.kt`; fallback lingua F8.53/F8.119 su inglese. | Conformità integrale 4.0 + `LocalFluidLanguage provides FluidLanguage.Italian` / `LocalFluidLabels provides FluidLabels()` in `ClassevivaExpressiveTheme`. |
| **Icone & Toolbar 4.0** | 0 usi di `FluidIcons` vs 132 `Icons.Rounded.*`/`AutoMirrored`; 0 `FluidScreen(toolbar = {})` vs 49 `actions = {}`; 0 `FluidExpandableSearch`. | Migrazione integrale a `FluidIcons` (peso 500), toolbar dichiarative 4.0 + `FluidGlassButtonGroup`, `FluidExpandableSearch` sulle sezioni principali. |
| **Salto Estetico R35** | Nessuno dei 9 pacchetti R35 adottato; `FluidPillTabs` ovunque; manca `FluidGlassPreference` (F8.134) in `SettingsScreen`. | Adozione completa: `FluidGlassTabs`, `FluidSelect` GOOEY, `FluidCheckbox`, `FluidAlert` concentrici, `FluidTextField` goccia `×` + `FluidInputErrorPill`, `FluidDropletActionButton`, `FluidGlassBadge`, `FluidSweep` + `FluidFullScreenConfirmation`, grafici 4.0, `FluidWebContent`. |
| **PampAI / Aria** | Coesistono assistente interno BYOK e bridge `RegistroToolHostProvider`. | **Solo Aria via PampAI**: `FluidAskAria` + Perla, `ScopeFile` + `AiAssistAttachmentProvider`, `assist_import` (`F8.148`), `untrusted = true`, 5 `ToolCard` v1 (`F8.124`), `AiToolWrapper` (`F8.138`), ritiro BYOK (`AssistantForegroundService`, `pdfbox-android`, `FOREGROUND_SERVICE_DATA_SYNC`), 100% preservazione dei 46 tool `cv` + `SourceProofRegistry`. |
| **Visori Circolari/PDF** | Apertura esterna forzata `ACTION_VIEW`. | Visore in-app `FluidFileViewer` con `engine-viewer`, `engine-viewer-pdf` (PDFium isolato + `FluidPdfIsolation.isIsolatedProcess()`), `engine-viewer-office`, `engine-viewer-data` e «Chiedi ad Aria» nello slot `overlay` (`F9.17`). |
| **Widget & Notifiche** | `WidgetTheme.kt` manuale (165 righe, arancio pre-F8.40); `NotificationSupport.kt` manuale (1.330 righe). | Migrazione di `SchoolOverviewWidget` su `:engine-widget`; migrazione notifiche su `:engine-notify` (`FluidNotify`, `FluidReminders`, pagine native impostazioni/salute) **preservando Orario Live Now Bar (`ProgressStyle` Android 16)**. |
| **Ecosistema & Sicurezza** | **P2 aperto CIE** (`STORAGE_UNAVAILABLE`); `security-crypto` alpha deprecata; `BugReportScreen` manuale; nessun account/sync multi-dispositivo. | Fix P2 CIE (Fase 0); `engine-account` + `engine-account-ui` + sync aspetto Pampa Store (F8.78); `engine-sync` + `engine-revisions` (solo dati locali); `engine-vault` + `engine-security`; `engine-feedback` (no-diagnostics/no-ink). |

---

## 2. Regole di Esecuzione, Qualità e Governance

1. **Perimetro:** ogni modifica vive solo in `android/`. Mai toccare `backend/` o file esterni.
2. **Gradle & VM Cloud Linux:**
   - Ogni build/test passa sempre tramite MCP **`gradle-slots`** (`project_dir = <worktree>/android`), con `--max-workers=2`, `-Pkotlin.daemon.jvmargs=-Xmx4096m` (su moduli Compose/`engine-ui`), `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, max 1–2 lotti concorrenti.
   - `android/.gitattributes` con `gradlew text eol=lf` nel primo commit tecnico.
   - `SECRET_HITS=0` verificato su `git diff` prima di ogni commit/push; nessun segreto/keystore in git.
3. **Qualità & Review Indipendenti:**
   - **TDD rosso → verde** su logica di dominio, fix CIE P2, bridge Aria (`AiAssistHostFixtures`), migrazioni e sync.
   - **Review indipendente obbligatoria** per ogni fase sostanziale eseguita da un agente fresco di **modello diverso** dall'autore (`claudeAgent` primario `claude-opus-5-5`, `codex` `gpt-6.2-sol` `xhigh`, `antigravity` `gemini-4-neon` `xhigh`).
   - Matrice verifica UI: chiaro/scuro/AMOLED, scala testo **200%**, **RTL**, movimento ridotto, navigazione a 3 tasti, 360 dp (telefono) e tablet (two-pane / colonne).
4. **Coordinamento Ecosistema:**
   - Bug/estensioni Fluid Engine → `[Fluid engine v4](t3-thread://v2/0c1f503b-15df-4bc4-b7b1-2a6da10718fe/de03f6aa-4554-40f4-8fd1-abdcf2ed6bd5)`.
   - Allineamento Aria / `assist_import` / `ToolCard` → `[PampAI · Aria al centro col nuovo engine](t3-thread://v2/0c1f503b-15df-4bc4-b7b1-2a6da10718fe/mcp:b2baa476-2290-4273-bd30-ff7656eab772)`.
   - Collaudo reale Tab S9 (`R52X50DKRBW`) e video README → delega su PC locale (`0c1f503b-15df-4bc4-b7b1-2a6da10718fe`) con **GPT-6.2 Sol `xhigh`**, prenotando prima la finestra del Tab S9 nel thread `Fluid engine v4` e ispezionando i video con `google/gemini-4-neon` su OpenRouter.

---

## 3. Piano a Fasi Approvato

### Fase 0 — Fondamenta Engine 4.0 R35, Build Verde & Fix CIE P2
- **0.1 Allineamento Engine & Gradle:**
  - `android/settings.gradle` con tutti i 22 moduli engine approvati: `engine-foundation`, `engine-ui`, `engine-storage`, `engine-net`, `engine-config`, `engine-update`, `engine-widget`, `engine-vault`, `engine-ai`, `engine-ai-bridge`, `engine-ai-ui`, `engine-viewer`, `engine-viewer-pdf`, `engine-viewer-office`, `engine-viewer-data`, `engine-notify`, `engine-account`, `engine-account-ui`, `engine-sync`, `engine-revisions`, `engine-security`, `engine-feedback`.
  - `android/engine.properties` allineato (`engine.version=4.0.0-dev`, `engine.commit=5616b73`, `engine.channel=dev`, 22 moduli).
  - `android/.gitattributes` (`gradlew text eol=lf`), `chmod +x android/gradlew`, `android/gradle.properties` (`android.experimental.enableTestFixturesKotlinSupport=true`), `android/gradle/libs.versions.toml` (`work = "2.11.2"`, `webkit = "1.14.0"`), `android/core/core-domain/build.gradle` (`compileSdk 36`).
  - Rimozione clutter tracciato: `git rm android/build_log.txt android/build_log_utf8.txt android/app/debug.keystore` + `build_log*.txt` in `android/.gitignore`.
- **0.2 Conformità strutturale 4.0 & Lingua:**
  - `disableNavigationBarContrast()` (`isNavigationBarContrastEnforced = false` + guard view su `decorView` per rotazione, cambio tema e ridimensionamento multi-finestra Android 12+) subito dopo `enableEdgeToEdge()` in `MainActivity.kt` e `CieLoginActivity.kt`, più `isNavigationBarContrastEnforced = false` in `WidgetConfigurationActivity.kt`.
  - `Modifier.fluidChromePages()` sul contenitore pagine dentro `ProvideFluidChrome` e `FluidSweepHost` alla radice in `MainApp.kt`.
  - `LocalFluidLanguage provides FluidLanguage.Italian` in `ClassevivaExpressiveTheme` (`AppTheme.kt`) e allineamento preset `expressiveAccentPresets` a F8.91d (`Iris`).
- **0.3 Fix P2 CIE (`STORAGE_UNAVAILABLE`) con TDD rosso → verde:**
  - `SessionStore`: `storageUnavailable` atomico dentro `AuthSnapshotLease`, `retryLoad(): Boolean` non distruttivo, rifiuto fail-closed di scritture, `clear()`, `clearAndRunWithPrevious()` e CAS mentre `storageUnavailable`, overload `compareAndSetAuthSnapshotAndCapture(..., beforeCommit)` che verifica `storageUnavailable`, pulisce i dati orfani solo quando realmente `SIGNED_OUT` e commette nello stesso gate `accountGuard.mutate`.
  - `SchoolAuthRepository.restore()`: ritenta `sessionStore.retryLoad()` se `storageUnavailable`.
  - `SchoolSyncCoordinator`: fail-closed su `storageUnavailable` prima di rete/pulizia/CAS e pulizia legacy nel `beforeCommit` atomico.
  - `SchoolSyncWorker` & `MainViewModel`: su `STORAGE_UNAVAILABLE` il worker tenta `retryLoad()` e ritorna `Result.retry()`, il ViewModel non annulla la pianificazione di sync, blocca login/CIE ed espone `retryStorageRestore()` verso `StorageUnavailableScreen`.
- **Uscita Fase 0:** `:app:assembleDebug` + unit test verdi via `gradle-slots`, `SECRET_HITS=0`, review indipendente cross-model approvata, commit tecnico.

### Fase 1 — Design System Liquid Glass 4.0, `FluidIcons` & Salto Estetico R35
- **1.1 Tema, Cursore Vetro & Iconografia:** `FluidGlassPreference` (`F8.134`) in `AppSettings`/`SettingsStore`/`ClassevivaExpressiveTheme`, `fluidAppearanceSection(...)` in `SettingsScreen`, sostituzione integrale dei 132 `Icons.Rounded.*`/`AutoMirrored` con `FluidIcons` (peso 500) + `FluidIcon`, `FluidTabBadge` sulla barra a pillola.
- **1.2 Toolbar Dichiarativa 4.0 & Ricerca:** migrazione delle 20+ `FluidScreen` da `actions = {}` a `toolbar = {}` + `FluidGlassButtonGroup` (`F8.137`); aggiunta `FluidExpandableSearch` (`F8.142`) su Bacheca/Note, Didattica/Materiali, Documenti/Libri, Compiti, Voti e Docenti.
- **1.3 Salto Estetico R35 su tutte le schermate:** `FluidGlassTabs` (`F8.135`, al posto di `FluidPillTabs`), `FluidCheckbox` (`F8.135`), `FluidAlert` concentrici (`F8.136`), `FluidTextField` goccia `×` + `FluidInputErrorPill` (`F8.142`), `FluidDropletActionButton` (`F8.143`), `FluidSelect` GOOEY (`F8.145`, incluso selettore anno scolastico conforme R5), `FluidGlassBadge` (`F8.145`), `FluidSweep` + `FluidFullScreenConfirmation` (`F8.146`), grafici 4.0 (`FluidDonutChart`/`FluidBarChart`/`FluidLineChart` a 2 dita `F8.6b`) su Voti/Assenze, `FluidWebContent` (HTML sandboxato) su circolari ricche.

### Fase 2 — Solo Aria al Centro via PampAI (`engine-ai-bridge`, `engine-ai-ui`)
- **2.1 Contratto Ospite Tool & Schede Strutturate (`core-assistant`):** preservazione al 100% di `RegistroToolHostProvider` (`domain = "cv"`, 46 tool) e `SourceProofRegistry` (`source_*`, 28 test); `AiToolWrapper`/`DelegatingAiTool` (`F8.138`/`F8.123c`) su `TracedTool` e wrapper `SourceProofRegistry`; 5 schede `ToolCard` v1 (`F8.124`: `school/grade`, `school/average`, `school/agenda`, `school/timetable`, `school/notice`) con validazione.
- **2.2 Superficie Aria (`FluidAskAria` + `FluidAskAriaHome` Perla) & `ScopeFile` (`F8.122b`):** `AiAssistAttachmentProvider` (`${applicationId}.ai.attach`), rispetto rigido F9.11 («Aria» vs «PampAI»), `AiAssistPage` + `address` (`F8.122`), `untrusted = true` (`F8.123`) su circolari/materiali/PDF, allegati via `ScopeFile` + `AiAssistFileChats`.
- **2.3 Migrazione `assist_import` (`F8.148`) & Ritiro BYOK:** migratore idempotente `assistant_conversations`/`assistant_messages` → `AiAssistClient.importChats` (cancellazione locale solo di `confirmedIds`); rimozione `AssistantForegroundService`, `AssistantEngine`, `AssistantRuntime`, impostazioni BYOK, `pdfbox-android`, `FOREGROUND_SERVICE_DATA_SYNC`.
- **2.4 Test TDD:** suite completa su `feature-assistant` e `core-assistant` con `testFixtures(project(':engine-ai-bridge'))` (`AiAssistHostFixtures`).

### Fase 3 — Visore In-App Circolari, Pagelle & Didattica (`engine-viewer`, `-pdf`, `-office`, `-data`)
- `if (FluidPdfIsolation.isIsolatedProcess()) return` come prima riga di `ClassevivaExpressiveApp.onCreate()`.
- Sostituzione dell'apertura esterna forzata in `CommunicationsScreen`, `SecondaryScreens`, `PreviewFileStore` con `FluidFileViewer` (mantenendo «Apri con…» e `FluidShareSheet`) per PDF, immagini, DOCX/XLSX/PPTX, CSV, MD, HTML.
- «Chiedi ad Aria» nello slot `overlay` del visore (`F9.17` + `ScopeFile`, `untrusted = true`).
- `FluidPdfLicenses` (e licenze office/data) in `fluidLicensesSection(...)` + verifica allineamento 16 KB ELF (`allineamento-16kb.py`).

### Fase 4 — Widget Home (`engine-widget`) & Notifiche (`engine-notify`)
- **4.1 Widget:** migrazione di `SchoolOverviewWidget` su `:engine-widget` (`engineWidgetPalette` con arancio F8.40 + componenti Glance ufficiali), rimozione `WidgetTheme.kt` manuale, sincronizzazione `WidgetAppearanceWatcher`. Nessun widget aggiuntivo.
- **4.2 Notifiche:** `FluidNotify.install(...)` per i canali standard (raggruppamento + cooldown 2 min, `sensitive = true` su voti/note, riepilogo opzionale, `FluidReminders` per verifiche/compiti, pagine native `FluidNotificationSettingsPage`/`FluidUpcomingRemindersPage`/`FluidNotificationHealthPage`), **preservando intatta la Orario Live Now Bar (`NotificationCompat.ProgressStyle` Android 16)**.

### Fase 5 — Moduli d'Ecosistema & Ottimizzazione Release R8
- **5.1 Account Pampa & Sync (`engine-account`, `engine-account-ui`, `engine-sync`, `engine-revisions`):** «Account Pampa» in Impostazioni + sync aspetto condiviso Pampa Store (`F8.78`); sync cifrato multi-dispositivo dei soli dati locali (eventi personalizzati, obiettivi materia, orario personalizzato, colori materie, override categorie agenda — mai credenziali ClasseViva).
- **5.2 Cassaforte & Sicurezza (`engine-vault`, `engine-security`):** migrazione sicura e trasparente di `SessionStore` da `security-crypto` alpha a `engine-vault` (con lettura di fallback dal legacy `EncryptedSharedPreferences`) + blocco app opzionale con impronta/PIN e oscuramento app recenti.
- **5.3 Feedback Nativo (`engine-feedback`):** sostituzione del `BugReportScreen` manuale con `engine-feedback` (modalità snella senza `engine-ink`/`engine-diagnostics` + sezione diagnostica ClasseViva via `F8.94`).
- **5.4 R8 Release (`minifyEnabled true`):** attivazione R8 in `android/app/build.gradle` `release` con regole `proguard-rules.pro` complete (Hilt, Gson, Retrofit, Room, Kotlinx Serialization, PDFium JNI, Bouncy Castle) + verifica `:app:assembleRelease` e lint.

### Fase 6 — Verifica Finale, QA su Tab S9 (`R52X50DKRBW`) & Video README
- Suite unit test completa + `lintDebug`/`lintRelease` + controllo `engine-doctor` + controllo 16 KB ELF + `SECRET_HITS=0`.
- Prenotazione finestra Tab S9 nel thread `[Fluid engine v4]`, delega su PC locale (`0c1f503b-15df-4bc4-b7b1-2a6da10718fe`) con **GPT-6.2 Sol `xhigh`** per installazione APK release firmato (mai debug sopra l'app reale), verifica shader (`FluidGlass FluidPhysics`), collaudo end-to-end R35/Aria/visore/widget/200%/RTL/chiaro-scuro e acquisizione video `-fps_mode passthrough` ispezionati con `google/gemini-4-neon` su OpenRouter (+ clip README).
