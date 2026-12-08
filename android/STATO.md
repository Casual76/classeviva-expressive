# Stato Migrazione Fluid Engine 4.0 (R35) — Classeviva Expressive

> Aggiornato: 2026-12-08 · Branch: `t3/fluid-engine-r35-migration` · Perimetro: solo `android/`

## Riepilogo Rapido
- **Submodule `android/engine`:** aggiornato al commit R35 **`5616b73c29e1872aaee6a30436ce9ab4d1bf52db`** (`origin/t3/liquid-glass-engine`) ✅
- **Piano approvato:** [`android/PIANO.md`](PIANO.md) con tutte le decisioni A1–A5 di Alessio ✅
- **Fase 0:** **COMPLETATA e APPROVATA** (`841/841` unit test verdi su 17 moduli, `:app:assembleDebug` + `:app:compileDebugAndroidTestKotlin` verdi, review Opus 5.5 + re-check/sign-off GPT-6.2 Sol `APPROVATA`, `OUTSIDE_ANDROID=0`, `SECRET_HITS=0`) ✅
- **Fase 1:** **COMPLETATA e APPROVATA** (`855/855` unit test verdi su 17 moduli, `:app:assembleDebug` + `:app:compileDebugAndroidTestKotlin` verdi, Salto Estetico R35 completo su app/core/settings + tutti i 6 moduli feature, review & sign-off indipendente Claude Opus 5.5 `APPROVATA`, `OUTSIDE_ANDROID=0`, `SECRET_HITS=0`) ✅
- **Fase 2:** **COMPLETATA e APPROVATA** (`935/935` unit test verdi su 17 moduli, `:app:assembleDebug` + `:app:compileDebugAndroidTestKotlin` verdi in `cv-f2-recheck-fixes-22`, Solo Aria via PampAI + `ScopeFile` + `assist_import` + 5 `ToolCard` v1 + `AiToolWrapper` + ritiro BYOK locale, review & sign-off indipendente GPT-6.2 Sol `APPROVATA`, `OUTSIDE_ANDROID=0`, `SECRET_HITS=0`) ✅
- **Fase 3:** **COMPLETATA e APPROVATA** (`958/958` unit test verdi su 17 moduli, `:app:assembleDebug` + `:app:compileDebugAndroidTestKotlin` verdi in `cv-f3-viewers-fixes-15`, controllo ELF 16 KB `ok` su tutte le `.so` inclusi `libpdfium.so` e `libpdfiumandroid.so`, `engine-viewer` + `engine-viewer-pdf` processo isolato + `engine-viewer-office` + `engine-viewer-data`, `SchoolFileViewerHost` + «Chiedi ad Aria» `F9.17` + estrazione testo zero-TOCTOU + PDF protetti da password + licenze PDF/Office in Impostazioni, review Claude Opus 5.5 `APPROVATA` + sign-off finale GPT-6.2 Sol Pass 7 `APPROVATA`, `OUTSIDE_ANDROID=0`, `SECRET_HITS=0`) ✅
- **Fase 4:** **COMPLETATA e APPROVATA** (`980/980` unit test verdi su 17 moduli, `:app:assembleDebug` + `:app:compileDebugAndroidTestKotlin` verdi in `cv-f4-widget-notify-14`, controllo ELF 16 KB `ok` 8/8 `.so`, `SchoolOverviewWidget` su `:engine-widget` con arancio F8.40 e layout 2 colonne/compatto, notifiche standard + promemoria verifiche/compiti + pagine native `:engine-notify` con quarantena fail-closed e preservazione byte-for-byte di Orario Live Now Bar Android 16 `ProgressStyle`, review Claude Opus 5.5 `APPROVATA` + sign-off finale GPT-6.2 Sol Pass 12 `APPROVATA`, `OUTSIDE_ANDROID=0`, `SECRET_HITS=0`) ✅
- **Fase 5:** **COMPLETATA e APPROVATA** (`952/952` unit test distinti verdi su 17 moduli — `1010` esecuzioni XML incl. `core-domain` release — di cui `19/19` in `UserLocalSyncTest`, `6/6` in `VaultSessionPersistenceTest`, `5/5` in `SharedAppearanceMappingTest`; `:app:compileDebugAndroidTestKotlin`, `:app:assembleDebug` 84M, `:app:assembleRelease` R8 `minifyEnabled true` + `shrinkResources true` 38M, `:app:lintDebug` verdi in `cv-f5-eco-r8-24`; ELF 16 KB `ok` 8/8 `.so` su debug e release; `:engine-vault` + `:engine-security` con `FluidAppLockHost` anche su `CieLoginActivity`, `:engine-account` + `:engine-account-ui` + F8.78 aspetto comune, `:engine-sync` + `:engine-revisions` sui soli 5 tipi utente locali con `GuardedSyncStore`/verifica autorevole live/HMAC-SHA256/soft-delete LWW, `:engine-feedback` lean mode; review Claude Opus 5.5 Pass 5 `APPROVATA` + sign-off finale GPT-6.2 Sol Pass 9 `APPROVATA`, `OUTSIDE_ANDROID=0`, `ENGINE_DIRTY=0`, `SECRET_HITS=0`) ✅
- **Stato corrente:** **Fase 6 in corso** (QA finale, `:app:lintRelease`, coordinamento su `[Fluid engine v4]`, build release firmata + verifica reale su Galaxy Tab S9 `R52X50DKRBW` via PC locale).

---

## Decisioni Confermate da Alessio (2026-12-07)
- **A1 (Assistente IA):** Solo **Aria tramite PampAI** — ritiro BYOK locale, migrazione chat Room → PampAI via `assist_import` (`F8.148`), `FluidAskAria` + Perla, `ScopeFile`, `untrusted = true`, 5 `ToolCard` v1, `AiToolWrapper`, preservazione integrale dei 46 tool `cv` e `SourceProofRegistry`.
- **A2 (Visori):** `engine-viewer` + `engine-viewer-pdf` (PDFium isolato + «Chiedi ad Aria» `F9.17`) + `engine-viewer-office` + `engine-viewer-data`. **Esclusi:** `engine-viewer-ocr`, `engine-ink`.
- **A3 (Widget & Notifiche):** migrazione del solo `SchoolOverviewWidget` su `engine-widget` (nessun widget aggiuntivo); migrazione notifiche su `engine-notify` **preservando Orario Live Now Bar (`ProgressStyle` Android 16)**.
- **A4 (Moduli opzionali):** `engine-account` + `engine-account-ui`, `engine-sync` + `engine-revisions`, `engine-vault` + `engine-security`, `engine-feedback` (modalità snella senza `engine-ink`/`engine-diagnostics`). **Escluso:** `engine-search`.
- **A5 (Hardening & Release):** fix P2 CIE (`STORAGE_UNAVAILABLE`), pulizia file tracciati (`build_log*.txt`, `debug.keystore`), lingua engine bloccata in italiano (`LocalFluidLanguage provides FluidLanguage.Italian`), `minifyEnabled true` (R8) in `release`.

---

## Avanzamento Fasi

| Fase | Descrizione | Stato | Note |
|---|---|---|---|
| **Audit & Piano** | Submodule R35, lettura docs engine, audit `android/`, `PIANO.md` & `STATO.md`, conferme A1–A5 | ✅ Completato | Tutte le scelte di prodotto bloccate |
| **Fase 0** | Fondamenta Engine 4.0 R35, build verde via `gradle-slots`, shell 4.0, fix P2 CIE | ✅ Completato | 841/841 unit test verdi, review Opus 5.5 + sign-off GPT-6.2 Sol `APPROVATA` |
| **Fase 1** | Design System Liquid Glass 4.0, `FluidIcons`, toolbar dichiarativa, Salto Estetico R35 | ✅ Completato | 855/855 unit test verdi, review & sign-off Claude Opus 5.5 `APPROVATA` |
| **Fase 2** | Solo Aria via PampAI (`FluidAskAria`, `ScopeFile`, `assist_import`, `ToolCard` v1, ritiro BYOK) | ✅ Completato | 935/935 unit test verdi (`cv-f2-recheck-fixes-22`), sign-off GPT-6.2 Sol `APPROVATA` |
| **Fase 3** | Visori in-app (`engine-viewer`, `-pdf`, `-office`, `-data` + «Chiedi ad Aria» `F9.17`) | ✅ Completato | 958/958 unit test verdi (`cv-f3-viewers-fixes-15`), ELF 16 KB `ok`, Opus 5.5 + GPT-6.2 Sol `APPROVATA` |
| **Fase 4** | Widget (`SchoolOverviewWidget` su `engine-widget`) & Notifiche (`engine-notify` + Orario Live) | ✅ Completato | 980/980 unit test verdi (`cv-f4-widget-notify-14`), ELF 16 KB `ok`, Opus 5.5 + GPT-6.2 Sol Pass 12 `APPROVATA` |
| **Fase 5** | Account Pampa, Sync locale, Vault/Security, Feedback nativo, R8 `minifyEnabled true` | ✅ Completato | 952/952 unit test distinti (`cv-f5-eco-r8-24`), R8 38M, ELF 16 KB `ok` debug+release, Opus 5.5 + GPT-6.2 Sol `APPROVATA` |
| **Fase 6** | QA finale, Tab S9 (`R52X50DKRBW`) su PC locale (GPT-6.2 Sol `xhigh`), video README | 🔄 In corso | `:app:lintRelease`, coordinamento `Fluid engine v4`, test reale Tab S9 |
