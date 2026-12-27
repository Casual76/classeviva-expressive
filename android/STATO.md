# Stato Migrazione Fluid Engine 4.0 (R35) — Classeviva Expressive

> Aggiornato: 2026-12-24 · Branch: `t3/fluid-engine-r35-migration` · Perimetro: solo `android/`

## Riepilogo Rapido
- **Submodule `android/engine`:** aggiornato alla R39.2 **`7ee7333c`** (tag `v4.0.0-r39.2`; prima R39.1 `034738700`, R39 `d5aacc8`, R38 `2f13ea06`, R36 `9ef28de4`, partito da R35 `5616b73c2`) — 2026-12-24
- **Piano approvato:** [`android/PIANO.md`](PIANO.md) con tutte le decisioni A1–A5 di Alessio ✅
- **Fase 0:** **COMPLETATA e APPROVATA** (`841/841` unit test verdi su 17 moduli, `:app:assembleDebug` + `:app:compileDebugAndroidTestKotlin` verdi, review Opus 5.5 + re-check/sign-off GPT-6.2 Sol `APPROVATA`, `OUTSIDE_ANDROID=0`, `SECRET_HITS=0`) ✅
- **Fase 1:** **COMPLETATA e APPROVATA** (`855/855` unit test verdi su 17 moduli, `:app:assembleDebug` + `:app:compileDebugAndroidTestKotlin` verdi, Salto Estetico R35 completo su app/core/settings + tutti i 6 moduli feature, review & sign-off indipendente Claude Opus 5.5 `APPROVATA`, `OUTSIDE_ANDROID=0`, `SECRET_HITS=0`) ✅
- **Fase 2:** **COMPLETATA e APPROVATA** (`935/935` unit test verdi su 17 moduli, `:app:assembleDebug` + `:app:compileDebugAndroidTestKotlin` verdi in `cv-f2-recheck-fixes-22`, Solo Aria via PampAI + `ScopeFile` + `assist_import` + 5 `ToolCard` v1 + `AiToolWrapper` + ritiro BYOK locale, review & sign-off indipendente GPT-6.2 Sol `APPROVATA`, `OUTSIDE_ANDROID=0`, `SECRET_HITS=0`) ✅
- **Fase 3:** **COMPLETATA e APPROVATA** (`958/958` unit test verdi su 17 moduli, `:app:assembleDebug` + `:app:compileDebugAndroidTestKotlin` verdi in `cv-f3-viewers-fixes-15`, controllo ELF 16 KB `ok` su tutte le `.so` inclusi `libpdfium.so` e `libpdfiumandroid.so`, `engine-viewer` + `engine-viewer-pdf` processo isolato + `engine-viewer-office` + `engine-viewer-data`, `SchoolFileViewerHost` + «Chiedi ad Aria» `F9.17` + estrazione testo zero-TOCTOU + PDF protetti da password + licenze PDF/Office in Impostazioni, review Claude Opus 5.5 `APPROVATA` + sign-off finale GPT-6.2 Sol Pass 7 `APPROVATA`, `OUTSIDE_ANDROID=0`, `SECRET_HITS=0`) ✅
- **Fase 4:** **COMPLETATA e APPROVATA** (`980/980` unit test verdi su 17 moduli, `:app:assembleDebug` + `:app:compileDebugAndroidTestKotlin` verdi in `cv-f4-widget-notify-14`, controllo ELF 16 KB `ok` 8/8 `.so`, `SchoolOverviewWidget` su `:engine-widget` con arancio F8.40 e layout 2 colonne/compatto, notifiche standard + promemoria verifiche/compiti + pagine native `:engine-notify` con quarantena fail-closed e preservazione byte-for-byte di Orario Live Now Bar Android 16 `ProgressStyle`, review Claude Opus 5.5 `APPROVATA` + sign-off finale GPT-6.2 Sol Pass 12 `APPROVATA`, `OUTSIDE_ANDROID=0`, `SECRET_HITS=0`) ✅
- **Fase 5:** **COMPLETATA e APPROVATA** (`952/952` unit test distinti verdi su 17 moduli — `1010` esecuzioni XML incl. `core-domain` release — di cui `19/19` in `UserLocalSyncTest`, `6/6` in `VaultSessionPersistenceTest`, `5/5` in `SharedAppearanceMappingTest`; `:app:compileDebugAndroidTestKotlin`, `:app:assembleDebug` 84M, `:app:assembleRelease` R8 `minifyEnabled true` + `shrinkResources true` 38M, `:app:lintDebug` verdi in `cv-f5-eco-r8-24`; ELF 16 KB `ok` 8/8 `.so` su debug e release; `:engine-vault` + `:engine-security` con `FluidAppLockHost` anche su `CieLoginActivity`, `:engine-account` + `:engine-account-ui` + F8.78 aspetto comune, `:engine-sync` + `:engine-revisions` sui soli 5 tipi utente locali con `GuardedSyncStore`/verifica autorevole live/HMAC-SHA256/soft-delete LWW, `:engine-feedback` lean mode; review Claude Opus 5.5 Pass 5 `APPROVATA` + sign-off finale GPT-6.2 Sol Pass 9 `APPROVATA`, `OUTSIDE_ANDROID=0`, `ENGINE_DIRTY=0`, `SECRET_HITS=0`) ✅
- **Fase 6:** **COMPLETATA e VERIFICATA SU GALAXY TAB S9 (`R52X50DKRBW`)** (`:app:lintRelease` 0 errori in `cv-f6-lint-release-1`, `engine-doctor.ps1` «Tutto a posto» su `PC_fisso`, APK release firmato `CN=Pampa` 39.448.134 B, 8/8 `.so` 16 KB `ok`, aggiornamento in-place su Tab S9 con **0 `FATAL EXCEPTION` / 0 ANR / 0 errori R8** su 274.615 righe logcat, cold start **`589 ms`**, jank moderno Voti **`~2,7%`**, pipeline `FluidGlassFrame` attiva, processo isolato `:fluid_pdf` verificato, widget `SchoolOverviewWidgetReceiver` e canali `orario_live_v2`/`fluid.*` verificati, walkthrough video `18,0 s` passthrough ~120 Hz + ispezione visiva offline di tutti i 17 PNG su Codex `gpt-6.2-sol` `xhigh` con **0 P0 / 0 P1**; risolti lato app il P2 di sovrapposizione `AskAriaWhy`/`FluidFloatingTabBar` in `MainApp.kt` e i P3 «ON»/«sync» in `SettingsScreen.kt`; `CV-01`/`CV-02`/`CV-03` e `FT-02a` font 200% già presi in carico in R36 su `[Fluid engine v4]`, post-check indipendente Tab S9 pulito) ✅
- **Wave 1–5, sync notifiche Account Pampa, app Wear OS `:wear`, R36 e 4 fix visivi Tab S9:** completati (`1.386/1.386` unit test su 18 moduli, commit `9b24940`) ✅
- **Pubblicata: `8.0.3`** (27/12/2026 alle 12:41, sì di Alessio dal riquadro: «PampAI 2.0.2, Classeviva 8.0.3, Fluid Transit 2.0.1»), telefono `versionCode 2026122603`, engine R39.4. Tag `stable-classeviva-expressive-v8.0.3` su `d42a5e40`, da cui è costruito l'APK, SHA-256 `f1110c89…`. Stabile e beta. `main` è `00725d37`: sopra c'è solo `manifest.json`. Riletta da fuori: impronta, certificato, tag e manifest tornano. L'orologio non è uscito.
- **Prima: `8.0.2`** (26/12/2026 alle 18:07, sì di Alessio «Sì, pubblicala adesso»), telefono `versionCode 2026122602`, engine R39.4. Tag `stable-classeviva-expressive-v8.0.2` su `87ad0ff8`, da cui è costruito l'APK, SHA-256 `fc46a3d5…`. Stabile e beta. `main` è `5e973e2e`: sopra c'è solo `manifest.json`. L'orologio non è uscito.
- **Prima: `8.0.0`** (25/12/2026 alle 20:22, sì di Alessio «Sì, pubblica tutto»), telefono `versionCode 2026122502`, engine **R39.4** (`8ba111a7`, tag `v4.0.0-r39.4`). Tag `stable-classeviva-expressive-v8.0.0` su `61c3269e`, APK costruito da `87f59dc2`, SHA-256 `96dab672…`. Riletta da fuori: impronta, certificato, manifest e icona tornano. `main` va avanti col commit del publisher (`3c3f4335`): `git fetch` prima di spingere, mai forzando. L'orologio non è uscito.
- **`8.0.1`: non esce, si salta** (26/12, deciso col coordinamento). La 8.0.2 la contiene tutta, nessuno l'ha installata, e può ancora mandare alla scuola una risposta o una giustificazione per la voce sbagliata. Ramo `t3/801-lavori` (poi `t3/dopo-la-800`). Alessio l'ha scelta **completa, più avanti** (25/12), con i voti blu, annullati e «non fa media» fuori dalla media; «Disconnetti» resta com'è, con i dati del registro sul telefono. Le voci «Per la 8.0.1» più sotto sono l'elenco di partenza, questo è lo stato:
  - **PR unite**, dopo quattro critici indipendenti (rapporti e correzioni in `cv-pr-cloud/801/`): #10, #12, #19, #23, #31, #32, #34, #35, #37, #38, #39, #40, #42, #45, #46, #47, #48, #49, #50, #52, #53. Dove il critico chiedeva correzioni ci sono, ognuna in un commit dopo la sua PR. Due le ho cambiate: dietro un filtro di rete il rinnovo CIE aspetta **un** minuto, non quindici, o chi esce dal Wi-Fi della scuola resterebbe fermo; il punteggio resta intero e il giudizio segue il numero che si legge.
  - **Fuori:** #51 (la conferma e l'esecuzione possono scegliere due obiettivi diversi; il difetto di partenza è corretto a parte, vedi sotto), #41 (due voti possono prendere lo stesso id e Room ne tiene uno, riprodotto), #43 (un titolo libero può chiudere una giornata vera o togliere una lezione, terza volta), #36 (abbassa `appcompat` e l'APK cresce), #54 (DataStore 1.3.0 porta coroutines 1.9: insieme all'engine), #33 (Account Pampa chiuso).
  - **Password rifiutata dal portale** (difetto già nella 7.17.1, trovato dal critico): l'app la mandava due volte a giro, e al quinto errore ClasseViva sospende l'accesso per un'ora. Ora dopo un no si aspetta sei ore o un nuovo accesso (`RefusedPasswordPauseMillis`). Vale nel processo: se Android chiude l'app si può riprovare una volta.
  - **Prima risposta non riconosciuta:** non si salva più come lista vuota; il portale che risponde male non ferma la strada REST dei Compiti; l'Agenda si chiede una volta sola.
  - **Anni passati:** Voti e Libri, che il registro non pubblica, non contano come aggiornati, né a schermo né su disco.
  - **Aria:** «dati aggiornati» solo se il registro ha risposto; con più obiettivi per una materia chiede quale togliere; accenti veri nei suoi testi.
  - **Le undici prove rosse:** due entrate nel progetto, le altre coperte o tolte con la ragione in `cv-pr-cloud/kit-migrazione/LEGGIMI.md`.
  - **Rimandata: chiave di voti, agenda e assenze con studente e anno** (migrazione 16→17). Tocca i dati di tutti per un caso mai visto; si fa insieme alla prossima modifica che cambia già il database.
  - **Codice chiuso il 25/12** a `367900a1` su `t3/dopo-la-800` (versione 8.0.1, codice 2026122601): è il commit da costruire. Critico sull'insieme e ricontrolli fatti, serie GitHub verde, prove coi dati della 7.17.1 senza rosse (su `588fbf09`), R8 e `lintVitalRelease` passati su Colab il 26/12 (APK non firmato 50.726.385 byte). Mancano build firmata, emulatore (`store/prova-7171/COPIONE.md`) e sì di Alessio. Le note sono in `store/NOTE-8.0.1.md`.
- **Che cosa c'è nella `8.0.2`**, ramo `t3/802-lavori`. Piccola, per scelta del coordinamento (26/12): solo quello che perde dati o manda alla scuola una cosa sbagliata.
  - **Alla scuola l'app non manda più risposte, file e giustificazioni.** Si completano sul sito: «Apri il sito» nella circolare, in Assenze e nel dettaglio di ogni registrazione da giustificare. Deciso il 26/12: Alessio dall'app non ha mai mandato niente («non si utilizza mai»), nessuno ha mai visto un modulo vero, e nove letture indipendenti hanno trovato ogni volta un'altra pagina plausibile in cui partiva per la voce sbagliata.
    - Nella 8.0.2 `PortalClient.justifyAbsence`, `replyNoticeboard` e `uploadNoticeboard` non aprono nemmeno la pagina; nella 8.0.3 non ci sono più. **Non si rimettono senza la pagina vera**, letta con l'accesso di Alessio e senza inviare. L'ultima versione che riconosceva il pulsante della Bacheca, con 97 pagine finte, è `288d5317`; quella che compilava i moduli `cec0e549`.
    - Firma e adesione passano dal REST e restano nell'app.
    - **Dall'app non parte nemmeno la consegna dei Compiti, e non è mai partita.** «Consegna» compare solo con un indirizzo (`HomeworkDetail.submitUrl`) che nessuna versione riempie: dalla 8.0.0 al suo posto c'è «Apri ClasseViva», nella 7.17.1 il tasto dava errore senza mandare niente. Il 26/12 ad Alessio era stato chiesto di toglierla dicendo che l'app la mandava: **la premessa era sbagliata**. Ha risposto «No, lascia com'è», e com'è vuol dire sul sito. `submitHomework` e il suo foglio restano nel codice senza che si possano raggiungere.
  - **Orario:** le correzioni restano nell'anno in cui sono fatte, il ricalcolo non cancella quelle fatte nel frattempo, l'aula resta se non si tocca, e un anno passato non passa per oggi in «Altro» e per Aria.
  - **Voti:** Matematica e «Matematica e Complementi» non si mescolano nella scheda della materia, nel ripasso e per Aria.
  - **Aria:** niente vale «tutto» per difetto; l'obiettivo dice che cosa sostituisce; `anno_in_uso` si legge senza conferma.
  - **Invii rimasti dalle versioni vecchie:** non ne riparte nessuno. La 7.17.1, la 8.0.0 e la 8.0.1 non salvano gli invii su disco: in coda resta solo il lavoro di sincronizzazione, con lo stesso nome.
    - `OldSendsStayStillTest` lo prova per il lavoro in coda e per l'aggiornamento all'apertura, col coordinatore vero e un registro finto che annota ogni richiesta REST; il portale è finto. Controprova: con due invii che partono da soli cadono le due prove giuste (run 51956862245). Un invio messo in un ViewModel o nel lancio delle notifiche **non** lo vedrebbe.
    - Il resto è letto, non provato: un lettore indipendente (Gemini Neon, 26/12, «si può firmare») ha seguito fino alla rete widget, sveglie, notifiche, collegamenti, orologio, Aria, database e stato delle schermate. PampAI non ripete da sola una firma o un'adesione: ogni chiamata vuole un sì nuovo e il client non riprova (letto nel codice dal coordinamento, non eseguito). Resta possibile che la persona dica sì due volte dopo un esito incerto, fino alla 4.1.0.
  - **Codice:** versione 8.0.2, codice 2026122602. **Il commit da costruire è `87ad0ff8`**, chiuso il 26/12, serie GitHub verde: prove di tutti i moduli, APK di prova, lint. Sopra ci sono solo prove e documenti. Le tre correzioni nate dal decimo lettore le ha rilette il coordinamento. **Firmata il 26/12:** 50.896.226 byte, SHA-256 `fc46a3d5a77658f4ef1951f305ca2a9cbf7f77d76240d8c3ff7582b721bb383b`, dall'APK senza firma costruito da GitHub con R8 e `lintVitalRelease` (run 51956471870, `55ba99be…4416`; ramo di servizio tolto). Mancano emulatore (`store/prova-7171/COPIONE.md`, giro 6 per primo) e sì di Alessio, che chiede il coordinamento dopo l'emulatore. Le note, in `store/NOTE-8.0.2.md`, comprendono la 8.0.1.
  - **Limiti noti:** se il registro mandasse, nella lettura dello studente, una riga che dice di essere di un altro studente, l'app la mostra lo stesso (come nella 8.0.1). Una circolare che chiede un file continua a chiederlo anche dopo che l'hai caricato sul sito.
- **Che cosa c'è nella `8.0.3`**, ramo `t3/803-insieme`: widget e promemoria, ripristino del backup, voti, compiti, terza caccia; E-326 quando c'è.
  - **Compiti, solo la transazione** (storico e copie insieme). Quattro critici hanno detto no a tutto il resto. Limiti noti: un compito fatto si riapre se la scuola gli cambia id; una risposta a metà può nascondere compiti fino alla lettura buona. Non si riprova senza un caso vero.
  - **Scelte di Alessio del 26/12, fatte:**
    - **Anni passati coi periodi di un altro anno:** si vede solo «Tutto l'anno». Il registro risponde solo per l'anno in corso, e fino alla 8.0.0 quella risposta finiva anche sotto l'anno passato (dalla 8.0.2 non succede più). Lo decide `ofSchoolYear` in `observePeriods()`, da cui leggono Voti, scheda della materia, calendario e Aria. Basta un periodo che cade nell'anno, o nessuna data leggibile, e i periodi restano.
    - **Widget piccolo, vuoto e con l'ultimo aggiornamento di oltre 24 ore fa:** dice «Dati non aggiornati». Più grande resta la riga di avviso sotto il titolo.
  - **Ripristino del backup:** si controlla tutto il file prima di scrivere, poi Room, impostazioni, anno e orario per ultimo; se si ferma a metà dice che cosa è entrato.
  - **Pulizia degli invii spenti:** tolti la macchina degli invii e delle verifiche di giustificazioni, risposte e file (coordinatore, portale, parser, modelli, repository, `AbsencesViewModel`/`AbsencesLogic`, `CommunicationsViewModel`/`ReplyDrafts`, `SchoolFilePicker`) e le loro prove; Compiti, firma, adesione, «Apri il sito» e pausa 429 restano invariati. Tre dettagli tornano come nella 8.0.1: aprire una circolare non aspetta la fine di una sincronizzazione, un aggiornamento a mano riuscito chiude del tutto la pausa 429, e dopo vale solo l'attesa nuova. `GatewayClient`, che nessuno chiama, è rimasto.
  - **Il commit da costruire è `d42a5e40`** (codice 2026122603), serie GitHub verde (51991886217). Sopra ci sono solo documenti. APK senza firma nel giro 51992934111, SHA-256 `cc493587…`. Due riletture indipendenti e un controllo di chiusura. Firmata, provata sull'emulatore e pubblicata.
  - **I cinque difetti visti sull'emulatore con la 8.0.2 firmata** (26/12), corretti:
    - **Da giustificare:** Home, «Altro» e widget contavano tutte le non giustificate, Assenze solo quelle col collegamento del registro (`canJustify`), che sul registro vero non arriva mai. Ora `pendingAbsences` prende le stesse di `toJustifyCount()` e «Solo portale» non c'è più. `canJustify` resta nei dati salvati e non decide niente, né a schermo né nelle notifiche. **Il calendario le ha tutte**, anche quelle da giustificare: l'elenco non le ripete, il calendario sì (difetto grave trovato dalla rilettura, nato da questa correzione).
    - **Riga stretta al 200%:** la pillola stava in `badge`, che prende la larghezza per primo. **Le pillole di stato vanno in `labels`**, che scende sotto il testo. Stessa correzione in Altro, nelle Impostazioni (funzioni del registro) e in Aria.
    - **Fogli:** `FluidGlassModalPortal` dà solo il pannello; margini e scorrimento li mette il contenuto. `FluidSheetScaffold` li ha già. Corretti l'assenza e il colore della materia (senza margini), voto, obiettivo e compito (non scorrevano). `SheetsPageTest` li apre tutti a 100% e 200% su due telefoni e misura margini, tasti raggiungibili e parole schiacciate: **un foglio nuovo va aggiunto lì**. Con `SHEET_PHOTOS` impostata salva anche le foto.
    - **Trovati con quelle foto:** prezzo del libro in una colonna di una cifra, media fuori dalla card, obiettivo, «Ultimo», peso e periodo del voto e «Annulla» tagliati o spezzati. Ora vanno a capo. La fila delle azioni di una circolare **no**: a capo, segnandola come letta, «Aggiungi all'agenda» saltava di riga (`PageActionsTest`).
    - **Restano all'engine (segnalati il 26/12 per la 4.1.0):** il `footer` non si vede nei pop-up ancorati, quindi «Chiedi ad Aria» manca in circolare, nota e voto: quando torna va provata Aria aperta sopra un pop-up. Fogli e pop-up non tolgono la barra di stato. `FluidChip` taglia senza puntini. `FluidDisclosureGroup` schiaccia il titolo al 200%. `FluidDateCapsule` ha un'altezza fissa e al 200% taglia la data (eccezione in `SheetsPageTest`, da togliere con la cura).
    - **«Aggiornato adesso» dopo un ripristino:** la copia dei voti prendeva l'ora del ripristino. Ora tiene l'ora dell'ultima lettura vera o, se non c'è, quella del file.
    - **Docenti nella scheda di una materia:** seguono il nome intero, come i voti, ma si toglie solo chi insegna un'altra materia di sicuro (`otherSubjects`). **Due nomi sono materie diverse solo se stanno tutti e due nello stesso elenco**, i voti o le materie: fra elenchi diversi il registro scrive la stessa in due modi. Nel dubbio il docente resta, come nella 8.0.2. Aperta dalla famiglia, con materie simili da scegliere, li mostra tutti.
- **Per la versione dopo** (niente di iniziato):
  - **Foglio di un voto:** «Ha abbassato la media di -0,45» ha un segno di troppo, e così «Ha alzato la media di +…» (`gradeDetailFacts`).
  - **E-413, «Riduci movimento»** (`MainApp.kt:556`, `FluidMotionPolicyProvider`): segnalato dall'engine.
  - **Aria:** `FunzioniDisponibiliTool` elenca le etichette («Disponibile, Disponibile…») invece dei nomi delle funzioni (`AppExtraTools.kt:260`).
  - **Materie di un anno passato:** aggiornando un anno passato, `SubjectsSection` salva lì quelle dell'anno in corso (`SchoolSyncCoordinator.kt:1011`): manca la guardia che hanno i voti.
  - **Codice irraggiungibile della consegna dei compiti** (`submitHomework` e il suo foglio) e `GatewayClient`: decidere se toglierli.
  - Con la **4.1.0** dell'engine: i sette difetti segnalati, e provare Aria aperta sopra un pop-up. I numeretti sulle icone in basso al 200% sono suoi (E-410): non toccarli.
- **Elenco di partenza della 8.0.2 e della 8.0.3** (la 8.0.1 è congelata):
  - **`EngineConditions.install` (E-309): in Classeviva cambia una cosa sola a schermo, la proposta di aggiornamento** (`FluidUpdatePromptSheet` in `MainApp.kt`). Con le condizioni lette, su rete a consumo, risparmio dati, batteria bassa o telefono caldo il foglio dice «conviene aspettare il Wi-Fi o un momento migliore» e il tasto diventa «Aggiorna comunque»: l'APK pesa 50 MB. Il resto non ci riguarda: nessuno stato pronto dell'engine (`FluidEmptyPreset`), nessun trasferimento, luce del vetro che segue l'inclinazione spenta. **Si mette solo se la 8.0.2 esce prima della R40**, che lo farà da sola: in `startMainProcessServices` di `ClassevivaExpressiveApp`, mai nel processo isolato dei PDF.
  - **Dal critico «persistent» sulle ultime correzioni** (`cv-pr-cloud/801/ultime-tre/RAPPORTO.md`; i due rilievi nati nella 8.0.1 sono corretti lì). Questi c'erano già, in ordine. I primi due toccano i compiti e vengono per primi; il risultato giusto è scritto qui prima di correggere, e la prova si scrive su quello:
    1. **Un compito fatto si riapre** (dalla 8.0.0). Se si spunta un compito arrivato dall'Agenda e poi la sezione Compiti lo assorbe con un altro id, la spunta resta sul vecchio e può tornare il promemoria. `applyHomeworkCompletions` deve guardare anche `linkedAgendaIds`, e fra due scelte vale la più recente. **Giusto è:** un compito spuntato resta fatto, e senza promemoria, comunque cambi il suo id fra Agenda e Compiti; torna da fare solo se lo riapre lo studente.
    2. **Una risposta parziale fa sparire compiti** (dalla 7.15.0): righe senza data, o un `[]` vero mentre l'Agenda è guasta. Validare le righe e tenere l'ultima copia di ogni fonte non verificata. **Giusto è:** una risposta incompleta del registro non toglie mai niente dal telefono, al più segna «non aggiornato»; un compito sparisce solo quando una risposta completa non lo contiene più.
    3. **Aria e gli obiettivi** (dalla 7.9.0): la conferma vale per la materia, non per l'obiettivo esatto; se nei secondi fra la conferma e l'esecuzione cambia obiettivo o studente, se ne può togliere un altro. Il ponte crea due contesti: legare l'esecuzione all'obiettivo confermato senza far ricopiare codici ad Aria.
    4. **Codice di periodo vuoto e annuale si sovrascrivono** (dalla 4.0.0), `Repositories.kt` e `UserLocalSync.kt`.
    5. **Scritture non insieme** (dalla 7.15.0): storico e copia dei Compiti in una transazione sola; l'uscita di un obiettivo verso l'account nella stessa transazione che lo cancella.
    6. **Arretrati annunciati come nuovi** (dalla 7.15.0) dopo un falso `[]` nel segno delle notifiche.
  - **Aria e «su tutto» per difetto** (segnalato dall'engine il 25/12, c'era già nella 7.17.1). Se la risposta del modello si interrompe dopo il nome dello strumento, i dettagli mancano. **Giusto è:** quello che manca non vuol mai dire «tutto»; «tutto» è una scelta scritta, e senza si chiede quale. Riletti tutti gli strumenti che agiscono:
    - `bacheca_segna_lette` senza id le segna lette tutte **sul registro**, una richiesta per circolare, senza conferma e senza ritorno. Diventano due strumenti, perché nell'engine la conferma vale per tutto lo strumento (quella che dipende dagli argomenti arriva con la R40, E-331; non si aspetta). **Il nome di oggi resta a quello per una circolare sola**, con l'id obbligatorio: se manca, chiede quale e non fa niente. Quello per tutte prende un **nome nuovo** e una conferma che dice quante sono: in PampAI uno strumento segnato come «azione fidata» parte senza chiedere, e nessuno deve ritrovarsi «tutte» già fidato;
    - `aggiorna_dati` senza sezione, **o con una sezione scritta male** (`RefreshSection.fromId`), scarica tutto. Non cambia dati, ma sono molte richieste al registro: senza sezione si chiede, e una sezione sconosciuta è un errore;
    - `obiettivo_salva` senza periodo vale per tutto l'anno e copre l'obiettivo che c'è. La conferma non lo dice: deve scrivere il periodo e l'obiettivo che sostituisce;
    - con le parole del titolo al posto dell'id si prende la circolare o l'evento più recente fra quelli che somigliano. Firma, adesione e rimozione mostrano il titolo nella conferma; `bacheca_segna_lette` no: se somigliano in più d'uno, si chiede.

    A posto: `voto_segna_visto` (vuole già `tutti=si`), `obiettivo_rimuovi`, `orario_modifica`, `agenda_aggiungi_evento`, `impostazione`, `apri`. `anno_scolastico` chiedeva conferma anche solo per sapere l'anno in uso: nella 8.0.2 cambia anno e basta, e chi vuole solo saperlo usa `anno_in_uso`, senza conferma.
  - **Un database rovinato sparisce in silenzio** (segnalato da Pampa Archive il 25/12, c'era già nella 7.17.1; viene subito dopo i due difetti sui compiti). `DatabaseModule` apre Room senza gestire `onCorruption`: quando SQLite dice che il file è rovinato, la libreria lo cancella e l'app riparte vuota. Voti, agenda e assenze si riscaricano; eventi personali, obiettivi, punteggi, categorie corrette a mano, «Fatto» dei compiti e storico no. L'orario corretto a mano sta altrove (`TimetableTemplateStore`): lì il file rovinato si conserva già, ma a schermo non lo dice nessuno. **Giusto è:**
    - **ad app aperta non si sposta e non si cancella niente:** `onCorruption` scrive solo un segno. Le connessioni vecchie di Room restano vive e metterebbero da parte il database nuovo e sano, e una rinomina fallita fa azzerare a SQLite il `-wal` (visto da Pampa Archive nella sua prima versione);
    - il file si mette da parte **prima della prima apertura nel processo**, anche se a svegliare l'app è il widget o la sincronizzazione, e solo dopo un controllo fatto su una **copia** del file con i suoi giornali, mai sull'originale: se è sano, il segno si toglie e basta;
    - si sposta insieme a `-wal` e `-shm`, che hanno le ultime scritture, e una seconda rottura non copre la prima copia. Un file a zero byte con un `-wal` pieno non è un database nuovo;
    - l'app riparte, riscarica dal registro e dice una volta che cosa manca, che il file è conservato e che si può importare un backup; lo stesso avviso vale per l'orario;
    - le cose vecchie riscaricate non arrivano come notifiche nuove;
    - la copia se ne va con gli stessi gesti che cancellano i dati dello studente, e nel registro degli errori non finisce niente di suo.

    **Si aspetta il pezzo comune dell'engine (E-326), non se ne scrive uno nostro.** Il controllo starà nell'apertura stessa del database, quindi vale anche per widget e sincronizzazione. Fra la rottura e la riapertura il pezzo comune dà lo stato e il messaggio è nostro: «chiudi e riapri». Widget e lavori in sottofondo non mostrano un vuoto che sembri vero. Si prova con un file rovinato davvero, all'apertura e a metà uso, con una rinomina che fallisce e con il file a zero byte. Recuperare le righe ancora leggibili dalla copia è un passo in più, da valutare dopo.
  - DataStore 1.3.0 insieme all'engine (E-308, #54). Chiave di voti, agenda e assenze con studente e anno, quando il database cambia per altro. #41, #43 e #51 solo se rifatte: le ragioni sono qui sopra.
- **Prima di questa:** versione **`8.0.0-beta.1`** — telefono `versionCode 2026120801`, orologio `2026120851` (NN+50). Non rilasciata, per decisione di Alessio (2026-12-09). R36 e i 4 fix visivi sono stati visti sul Tab S9; restano da vedere su dispositivo reale le rifiniture del 2026-12-09, l'app orologio con la sua consegna dal telefono e Aria dopo l'aggiornamento di PampAI, e va allineato `apps.json` di Pampa-account (`CV-01`).

- **Consegna dell'app orologio dal telefono** (2026-12-09): implementata, non rilasciata — moduli `:wear-delivery` e `:wear-delivery-phone`, pagina Impostazioni › App › Orologio; review indipendente Sonnet 5.5 e ricontrollo delle correzioni, entrambi «approvato con correzioni», correzioni fatte. Vedi la sezione «Wear OS» in fondo.
- **Collaudo Tab S9 della `8.0.0-beta.1`** (2026-12-09, 14:15–14:22): i 4 fix visivi di R36 confermati, 0 crash; dei 6 difetti minori trovati Alessio ha scelto di correggerne 4, fatti e rivisti (Sonnet 5.5, «approvato con correzioni», correzioni fatte):
  - Home in orizzontale a tre colonne: la barra delle schede si stringe alla colonna di mezzo (`FloatingTabBarWidth.kt`), la colonna corta si ferma sotto la barra in alto (`DashboardStickyColumn.kt`), TalkBack legge una colonna per volta;
  - Bacheca, Compiti, Didattica, Documenti, Docenti nel pannello: la ricerca vuota a riposo è la lente (`ListPaneSearch.kt`), niente vuoto di ~100 dp nella barra;
  - nome, iniziali e colore dello studente da una funzione sola (`StudentIdentity.kt`) in Impostazioni, «Altro», Aria, saluto della Home e conferma d'accesso.
  
  Restano com'erano, per scelta: il numero del gauge che tocca l'anello col carattere al 200% e il contrasto di alcuni colori dell'Orario. RTL non verificabile sul Tab S9 (Android 17 non lo forza). Da riguardare sul tablet: larghezza della barra, colonna che si ferma, lente, avatar.
- **Verifica dell'insieme** (2026-12-09, `cv-wear-ui-final-verify` + `cv-wear-recheck-verify`): **1.535/1.535** unit test su 20 moduli, `assembleDebug`/`assembleRelease` di `:app` e `:wear`, `lintDebug` 0 errori, `lintVitalRelease` «No issues found», 16 KB ok.

- **Dopo la prova di Alessio della beta (2026-12-14)**:
  - **Adesioni e firme in bacheca, corrette.** L'app mandava l'adesione a `noticeboard/join/…`, un indirizzo che ClasseViva non ha, e offriva solo «Aderisci». La firma (`needSign`) era trattata come presa visione: il tasto leggeva soltanto, e la scheda spariva appena la circolare era letta (aprirla la segna letta), quindi non si vedeva mai. Ora la risposta va sulla lettura dell'avviso con `{"join": true|false}` o `{"sign": true|false}`, come il client web (fonti: open-viva/endpoints, ClassevivaPCTO, BetterViva), e l'app controlla nel blocco `reply` che ClasseViva l'abbia registrata. Nel dettaglio ci sono «Aderisci» / «Non aderire» e «Firma» / «Rifiuta la firma»; data la risposta, la scheda la dice e lascia cambiarla. La risposta si salva sulla riga (Room 15, colonne `joinReply`/`signReply`, `MIGRATION_14_15`) e resta alle sincronizzazioni; badge, contatori della Home e di Aria contano solo le richieste ancora aperte. Lo scorrimento sulla riga ora dice «Firma».
  - **Colloqui tolti del tutto** (scelta di Alessio): dati, rete (portale e gateway), sincronizzazione, schermate, menu «Altro», «Prenota colloquio» in scheda materia e scheda docente, Aria, link `…/open/meetings`. La prima sincronizzazione non finisce più con l'errore «colloqui». Restano, senza effetti, le vecchie righe in cache delle sezioni `meeting_*`.
  - **Engine R38**: nessuna rottura per l'app (E-114, E-115, FW-13, P-33, P-37, P-60, E-129 controllati), nessun modulo nuovo; il `CollapseToButton` della ricerca resta finché CV-04 non si prova sul Tab S9. Segnalato all'engine che sul Galaxy A52 l'app funziona ma fa molta fatica.
  - **Verifica** (`cv-r38-full-verify`, `cv-r38-swipe-fix`): **1.533/1.533** unit test su 20 moduli, `assembleDebug`/`assembleRelease` di `:app` e `:wear`, `lintDebug` 0 errori, `lintVitalRelease` «No issues found», `zipalign -P 16` ok. `OUTSIDE_ANDROID=0`, `ENGINE_DIRTY=0`, `SECRET_HITS=0`.
  - **Revisione indipendente:** GPT-6.3 Astra si è fermato per i crediti Codex esauriti (fino al 19/12); su scelta di Alessio l'ha fatta **Gemini 4 Neon `xhigh`**: «approvato con correzioni», 6 rilievi importanti, tutti corretti. Una circolare letta (aperta, «Segna letta», «Segna tutte lette», aperta offline) non spegne più una firma o un'adesione aperta: `markRead` la lascia `PENDING` e la lettura dal server porta la risposta vera. La Home tiene nel «Da fare» le lette con una richiesta aperta. Niente più ripiego sul portale per le risposte: poteva mandare una firma al posto di un'adesione. Il «no» all'adesione vuole il `false` scritto. Le risposte si riuniscono dentro una transazione della sincronizzazione, con il filtro dell'anno anche nel giro breve, e si scrivono solo sulla riga dello studente. Il dettaglio aperto prende le risposte date altrove e aspetta la lettura vera prima di offrire i tasti. Aria usa le stesse regole e dice «firma». La migrazione 15 toglie anche le vecchie righe dei colloqui.
  - **Seconda revisione della Bacheca (19/12).** In Room 16 la chiave è studente, anno e id della circolare. La migrazione 15→16 conserva le risposte presenti. La sincronizzazione unisce lettura e risposte nella transazione e crea lo snapshot dalle righe salvate. Se una circolare sparisce dall'elenco, l'archivio conserva lo stato della risposta senza il contenuto. Un dettaglio aperto da link può salvare la risposta anche prima della prima sincronizzazione.
  - **Invii e azioni.** Il gesto «Firma» richiede una firma ancora aperta, verificata nella lettura aggiornata. Una risposta già data si modifica esplicitamente dal dettaglio. Le parole e i link non abilitano l'invio nativo. Il dettaglio conserva studente e anno, e l'indicatore di invio sopravvive alla rotazione. Home e Aria tengono conto delle richieste effettive e delle risposte locali.
  - **Verifica** (`cv-bacheca-19-final`, `cv-bacheca-19-app-rerun`): 1.743 test verdi sui 20 moduli di Classeviva dopo aver rilanciato i 208 test di `app` (al primo giro era fallito un test del proxy CIE), `:app:assembleDebug` riuscito e `:app:lintDebug` senza errori. Otto test Room su SQLite con Robolectric, compresa la migrazione da schema 15 con dati di prova preesistenti. Il task globale include anche i test interni dell'engine R38: `engine-feedback` non compila senza la diagnostica opzionale (CV-14), `engine-ui` ha esaurito la memoria in `ComposerTracesTest`. Nessun cambio del pin.
  - **Da provare su un dispositivo vero:** una circolare con adesione e una con firma (sì, no, cambio di risposta). ClasseViva restituisce `replJoin=false` anche senza risposta: non si può distinguere con certezza un rifiuto ignorato dal server da uno registrato. Nessun invio al registro reale durante i test.

- **Grande uscita (24/12).** L'engine riferisce la decisione di Alessio: Classeviva è nel primo gruppo ed esce con la **R39.4**, non con la R40. Il giorno dipende dal trailer. Da ora solo correzioni. Il primo giorno esce solo il telefono. Nessuna pubblicazione né installazione senza il sì scritto di Alessio e il VIA dell'engine.
  - **Engine R39.2** (`7ee7333c`) agganciata, nessuna modifica al codice dell'app. **Verifica** (`cv-r39-2-full-verify`): 1.758 test verdi sui 20 moduli, APK debug e release di telefono (51,2 MB) e orologio (6,1 MB), lint 0 errori, `zipalign -P 16` ok, `checkWearSyncRuntime` ok.
  - **Aggiornamento dalla 7.17.1, provato** con dati scritti dal codice vero della 7.17.1 e aperti dalla 8.0 (Robolectric, dati inventati): con password e con CIE scaduta restano accesso, sessione del portale, orario personalizzato, eventi, punteggi, obiettivi, voti visti, note lette, impostazioni e anno scelto. Lo stesso senza rete, con la sessione scaduta, dopo un rientro fallito e dopo uno riuscito. Widget, canali, lavori programmati e file hanno gli stessi nomi, anche dopo R8 (letto, non eseguito). Prove e istruzioni in `/home/builder/verifiche-private/classeviva-aggiornamento-7171/`.
  - **Prova vera sull'S25:** Alessio è passato dalla 7.17.1 alla 8.0 di prova il 12/12 con i suoi dati, e conferma (24/12) che accesso, orario personalizzato, eventi e punteggi erano al loro posto.
  - **Corretto: i backup della 7.17.1 venivano rifiutati.** Contengono sempre `MEETINGS`, tolto con i colloqui il 14/12, e una chiave sconosciuta faceva fallire tutto il file. `FeatureModesSerializer` salta le funzioni che non conosce. Provato nei due versi col codice vero delle due versioni.
  - **Corretto: tre permessi estranei** (`READ_PHONE_STATE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`), aggiunti dall'unione dei manifest per la libreria adb dell'orologio. `PhoneManifestTest` li tiene fuori, e controlla che il telefono non porti i segni dell'orologio che lo Store rifiuta.
  - **Archivio dell'accesso illeggibile.** Nella 7.17.1 un nuovo accesso cancellava orari, eventi e punteggi. Nella 8.0 non si perde niente e «Riprova» ritrova tutto se l'archivio torna leggibile. Se è perso per sempre c'è **«Ricomincia»** (scelto da Alessio il 24/12): compare dopo un «Riprova» fallito **e un riavvio del telefono** (aggiunto dopo la revisione e confermato da Alessio il 24/12: un guasto passeggero delle chiavi non deve costare un accesso buono), dice che cosa si perde e chiede conferma. Prima di cancellare riprova un'ultima volta (`SessionStore.startOver`). Mai visto su un dispositivo.
  - **Tornare indietro non si può sopra la 8.0:** la 7.17.1 si ferma sull'archivio nuovo (`A migration from 16 to 13 was required but not found`), l'accesso è nella cassaforte e Android rifiuta un codice più basso. Si torna solo disinstallando e reimportando un backup. Se qualcosa va storto, la strada è una 8.0.1.
  - **Revisione indipendente dell'aggiornamento** (Opus 5.6, agente nuovo, prove in `/home/builder/critic-cv-7171/`): **non passato**, due rilievi gravi e quattro minori. Con un dispositivo solo non si perde niente, anche col processo ucciso in ogni punto del passaggio, da Room 10–13 e per chi era uscito; nessuna notifica ripetuta.
    - **Corretti:** le adesioni già date tornavano nel «Da fare» della Home e al polso (`hasOpenRequest`; in Bacheca restano segnate, perché la risposta non si sa). Ora doppia nell'orario e telefono pieno: corretti male in `3cf97ec`, poi rifatti (sotto).
    - **Ricontrollo di `3cf97ec`** (agente nuovo, prove in `/home/builder/critic-cv-ricomincia/`): **non passato**. Tre blocchi: a telefono pieno non si entrava ancora, perché la cassaforte si ferma già creando la sua scheda; «Ricomincia» cancellava un vecchio accesso ancora leggibile; la correzione dell'orario faceva sparire lezioni (due ore spostate avanti di una).
    - **Rifatto.** *Accesso:* il vecchio archivio vale finché l'accesso scritto nella cassaforte non è stato **riletto dal disco**; da lì in poi un segno (`access-moved-to-vault`) dice che non vale più, anche se il file non si lascia togliere. «Ricomincia» pulisce file, notifiche e promemoria degli studenti conosciuti, mai di «tutti». *Orario:* le correzioni si applicano una volta sola (`overridesApplied`); quelle in fila della 7.17.1 si riuniscono leggendo i suoi dati, dal telefono e dai backup (`withPublishedMovesFolded`), mai su quelli scritti dalla 8.0. Le storie a caso del revisore sono ora prove del progetto.
    - **Terzo controllo, di `afd0268`** (prove in `/home/builder/critic-cv-terzo/`): **passa con correzioni**, una bloccante. L'assistente salvava la correzione sotto l'ora mostrata: su una lezione spostata non cambiava niente o la faceva sparire. Ora usa la stessa chiave della pagina (`overrideFingerprint`, in `core-domain`) e una chiave nuova per un'ora aggiunta dove c'era una lezione spostata (`newSlotFingerprint`). Corretti anche: due guasti insieme che nascondevano il vecchio accesso o riportavano un altro studente; «Ricomincia» che in due casi non arrivava mai; accesso di prima della 7.16 a telefono pieno; il testo della conferma, che non nominava i «Fatto» e i file scaricati.
    - **Quarto controllo, di `da228f6`** (prove in `/home/builder/critic-cv-quarto/`): **passa con correzioni**, una da fare prima dell'uscita. Un'ora aggiunta e poi spostata al posto di una lezione spariva quando quella tornava con «Ripristina». Ora alla stessa ora si nasconde solo **la stessa materia**; due materie diverse si vedono tutte e due, e toccandone una si apre quella. Corretti anche: i resti di un passaggio interrotto, che impedivano di rientrare a chi era uscito; il conto dei riavvii, che dopo «Ricomincia» non ripartiva; un blocco unico per processo mentre l'accesso cambia posto.
    - **Lasciati così, sapendolo:**
      - una lezione in più, mai una in meno: due correzioni in fila fatte con la 7.17.1 prima che l'orario fosse mai stato salvato restano due; una correzione su un'ora che il registro non ha più ricompare;
      - come nella 7.17.1, se il registro cambia materia a un'ora già corretta vale la correzione, finché non si fa «Ripristina»;
      - «Rimuovi conferma» su un'ora aggiunta dall'assistente toglie l'ora, non solo la conferma;
      - un'uscita scritta un attimo prima che l'app muoia può tornare indietro, se valeva ancora il vecchio archivio e in più la cassaforte non si apre: servono due guasti insieme;
      - con l'Account Pampa, due dispositivi scollegati che aggiungono la stessa ora ne tengono una: da vedere con la prima sincronizzazione.
  - **Tasti schiacciati a 360 dp (24/12), corretti.** Trovati disegnando le immagini del film: nella finestra di una materia «Aggiungi voto» usciva una lettera per riga, e «Salva» nella finestra dell'obiettivo una sillaba per riga. Ora il tasto principale sta da solo (`GradeSimulatorLayoutTest`). Nelle altre pagine provate a 360 dp (Agenda, Bacheca, Orario, Didattica, Docenti, Altro, Accesso) nessuna parola è spezzata.
  - **Giro completo su `f3cd64b` (24/12, `cv-completo-24-12`):** 1.820 prove su 20 moduli, 0 rosse; APK del telefono debug e release; lint 0 errori; allineamento 16 KB a posto. Da rifare con la R39.4. Mai provato su un dispositivo.
  - **Immagini del film di lancio:** `/home/builder/verifiche-private/classeviva-film/` sulla VM, con la prova per rifarle con la R39.4 in `come-si-rifanno/`.
    - **Da correggere prima che l'Account Pampa apra al pubblico:** la prima sincronizzazione semina i dati con l'ora di adesso (`UserLocalSync.seedLocalDataLocked`). Con due dispositivi, quello aggiornato per secondo riporta indietro obiettivi, colori, correzioni d'orario e categorie, senza conflitto. Serve leggere prima il relay e confrontare `updatedAtEpochMillis`; dove la data non c'è, chiedere.
    - **Deciso da Alessio (24/12): vince l'aspetto dello Store.** Con un aspetto comune scelto in Pampa Store, tema e accento scelti nella 7.17.1 non si vedono più. È voluto, resta com'è; è nelle note.
    - Nelle note: chat vecchie leggibili solo dopo il trasferimento in PampAI, promemoria la sera prima.
  - **«Imposta obiettivo» e «Orologio»** (decisi con l'engine): il primo è un tasto pieno, gli altri chip nei fogli sono dipinti (`PaintedChips`, da togliere con la R40); la voce «Orologio» è nascosta (`WatchAppDestination.InSettings`).
  - **Schermate:** `DemoReceiver` (solo build di prova) riempie l'app con una giornata inventata e blocca la rete. Il comando va dato **due volte**, a un paio di secondi: la prima blocca la rete, la seconda scrive i dati. `DemoDayTest` controlla che la Home sia piena e senza avvisi. Mai visto su un dispositivo.
  - **Prova con gli APK veri:** copione e seme in `store/prova-7171/`, da eseguire su un emulatore del PC con la R39.4. **Se qualcosa va storto:** `store/COME-SI-FA-LA-8.0.1.md`.
  - **PR dal cloud (25/12, richiesta di Alessio tramite l'engine).** Le apre lui da altre sessioni; qui si leggono, si correggono e si decide se entrano. Dopo l'aggancio della R39.4 si congela: le altre aspettano la versione successiva.
    - **#3, controlli automatici:** presa com'era, unita su GitHub. A ogni PR girano da soli le prove dei 20 moduli, le build di prova, il lint e le prove del gateway, circa 25 minuti sui computer di GitHub. Solo lettura, nessun segreto.
    - **#25 e #29, controlli:** prese com'erano. Più memoria alla build su GitHub e la copia ufficiale di Maven Central tenuta da Google, solo lì. Da adesso le prove girano anche a ogni push sul ramo della release.
    - **#4, prova del proxy CIE:** presa. Nella prima stesura accettava un errore qualsiasi come «chiuso» e passava anche con un ascolto mai chiuso; ora vale solo il rifiuto vero. Il codice del proxy va bene.
    - **#6, guide degli agenti:** presa, riscontrata sul codice. Aggiunto che la consegna dell'orologio è ferma.
    - **#5, app non ufficiale e privacy:** presa e corretta sul codice. `PRIVACY.md` diceva cose non vere sull'uscita dall'account, sui dati al polso e sulle segnalazioni. L'orologio non è nominato, perché il primo giorno non esce: quando esce, aggiungere la riga (orario, compiti, verifiche, voti, assenze, circolari in attesa).
    - **#15, «Disconnetti»:** presa al posto della mia correzione. La finestra prometteva di cancellare «i dati scaricati», già nella 7.17.1; voti, agenda, assenze, comunicazioni e obiettivi invece restano nel database, legati allo studente. Ora lo dice, e `LogoutResidueTest` controlla tabella per tabella. I voti degli anni passati non si possono riscaricare: se cancellarli lo decide Alessio.
    - **Accesso (#9, #17, #30, #44):** prese. Una risposta del registro che non si capisce lascia i dati com'erano; una password che non vale più si prova una volta sola e poi si chiede di rientrare; chi non entra legge perché. Corretto qui: col telefono pieno il rinnovo chiudeva l'app (già nella 7.17.1); una pagina web con 403 o 422 non è un rifiuto della password, un 401 lo è sempre; i messaggi valgono anche per i genitori (codice con la G, niente CIE).
    - **Dati e privacy (#13, #14, #28, #21, #22, #16):** prese. Nel backup c'è solo chi ha fatto l'accesso, e un file di un altro studente chiede prima; i colori delle materie se ne vanno con lo studente; un file delle preferenze rovinato non blocca l'avvio; cambiando telefono i dati non passano da soli. Le prove di migrazione girano a ogni controllo e ora riempiono anche voti, circolari, storia e copie locali: prima restavano verdi anche cancellando tutte le circolari.
    - **Voti (#11, #18):** prese. «8-» resta come l'ha scritto il docente; un voto senza numero conserva l'etichetta com'è arrivata, o due voti senza codice diventerebbero uno. La media è la stessa in Home, Voti, Andamento e scheda materia.
    - **Vacanze (#20):** presa e resa prudente. Chiudono un giorno solo le certezze: feste fisse, estate, inizio e fine dell'anno, un titolo come «Scuola chiusa». Il testo libero dell'agenda rende un giorno «da confermare»: com'era, un periodo mancante chiudeva da febbraio a giugno.
    - **Assenze, note e compiti (#7, #8, #26, #27):** prese. Ritardi e uscite non contano come assenze; la #7 è senza la sua parte in `backend/`. I ritardi vecchi salvati dalla 7.17.1 si correggono quando si apre Assenze.
    - **Fuori dalla 8.0.0, aperte:** **#10** voti blu e annullati (cambia l'impronta dei voti senza codice: in un caso raro cinque diventavano tre; serve una versione piccola, col peso com'è arrivato), **#19** media di Aria (dopo la #10: usa la data e non il periodo del voto), **#12** e **#45** orario corretto in Home (anche corrette perdono qualche ora prevista), **#43** frasi sulle sospensioni (poteva chiudere il 7 gennaio), **#23** giustificazioni da fare (35 file e una funzione nuova), **#33** primo collegamento dell'Account Pampa (parte chiuso al pubblico) e quelle che si dicono da unire dopo.
    - **Critico nuovo su tutto l'insieme** (Astra, 25/12, prove in `/home/builder/verifiche-private/cv-pr-cloud/TOTALE/`): **non passato** su `a32e7f7b`, dieci rilievi verificati, sette già nella 7.17.1. **Corretti sette:** a telefono pieno una password rifiutata si provava a ogni sezione (cinque errori sospendono l'account); un backup della 7.17.1 senza voti non dice di chi è e ora chiede prima; il sì vale per il file già letto, non per quello che intanto è cambiato nel cloud; un «200» che dichiara un errore non svuota più i voti; un backup con pochi voti non fa più tornare nuovi gli altri; le vacanze cominciano dal giorno scritto nel titolo; la copia dell'orario rovinato se ne va anche se «Disconnetti» è la prima cosa che la tocca. `PRIVACY.md` e le note ora dicono che nell'Account Pampa entrano anche materia, docente e aula delle ore confermate.
    - **Critico finale sulle parti cambiate dopo** (Opus 5.6, 25/12, prove in `cv-pr-cloud/FINALE/`): **si congela con correzioni**, una necessaria (l'invito all'account senza Store) e due piccole, tutte fatte. Per la 8.0.1: un secondo backup scelto mentre il primo si legge viene ignorato senza dirlo; «Segnala un problema» scrive ancora `pampa_account=`.
    - **Per la 8.0.1, in ordine:** (1) chiave di voti, agenda e assenze con studente e anno, cioè migrazione 16→17 (patch `01`): due studenti sullo stesso telefono si sovrascrivono le righe con lo stesso codice. Il registro manda sempre `evtId`, quindi non dovrebbe capitare; una migrazione su tutti gli utenti la vigilia dell'uscita costa di più. (2) **#10** in versione piccola, poi **#19** e **#51**. (3) **#23**. (4) Prima risposta non riconosciuta salvata come vuota (patch `05`). (5) **#50**, prima di febbraio: fino a fine gennaio la media del periodo e quella dell'anno coincidono. (6) **#43** con la patch `08`.
    - **Per la 8.0.1, prima di tutto:** (a) **l'orario corretto a mano più volte con la 7.17.1: corretto (25/12), da rileggere.** Nella 8.0.0 un'ora può prendere posto e aula di un'altra della stessa materia (servono di solito quattro correzioni nello stesso giorno). `withPublishedMovesFolded` ora segue un passo solo, perché la 7.17.1 continuava a mostrare la lezione alla prima ora nuova, e si ferma se la correzione ha aula e docente di un'altra lezione mostrata lì. Su 150.000 storie a caso con ore libere le lezioni sparite passano da 189 a 51 e nessuna peggiora; con ore occupate da 2.211 a 161, una peggiora. Il resto non si può distinguere dai dati. Confronto delle regole: `cv-pr-cloud/sim3.py`, questa è `R9`. **Vale per chi passa dalla 7.17.1 alla 8.0.1 e per i backup della 7.17.1. Non ripara chi ha già la 8.0.0:** il primo aggiornamento completo salva l'orario già riunito (`writeTemplate` in `SchoolSyncCoordinator`) e le correzioni di prima non ci sono più; quell'ora va ricorretta a mano. (b) **Zero prove rosse all'uscita** (chiesto dall'engine): le undici dei critici (`cv-pr-cloud/kit-migrazione`) entrano nel progetto chiedendo il comportamento giusto di oggi, o si tolgono con la ragione scritta. Le cause una per una sono in `cv-pr-cloud/DECISIONI.md`.
    - **Prova con gli APK veri, fatta (25/12):** 7.17.1 pubblicata → 8.0.0 firmata su un emulatore del PC, cinque giri e backup, 0 crash, nessun dato perso: seconda apertura e riavvio, cinque interruzioni a metà, CIE scaduta, ritorno alla 7.17.1 rifiutato, 20 prime aperture da app nuova e 27 con la prima scrittura in DataStore, backup della 7.17.1 importato riga per riga. Il seme non scrive lezioni né profilo: l'orario di base non si è visto passare, lo coprono le prove coi file della 7.17.1 e l'S25 di Alessio.
    - **Ricambio della 8.0.0** (`t3/800-ricambio`, `87f59dc2`, codice 2026122502, chiesto dall'engine): firmato (50.863.569 byte, SHA-256 `96dab672…`) e **passato sull'emulatore** il 25/12: dalla 7.17.1, sopra `aa666540` firmata, 20 prime aperture, riapertura senza rete, icona sulla schermata e all'avvio; 0 crash. Commit dell'uscita `61c3269e` (icona del catalogo a 512 px e `iconUrl`, fuori dall'APK). Dentro ci sono:
      - **«Aggiornato adesso» senza rete.** Agenda, Voti e Bacheca lo mettevano sopra dati vecchi a ogni riapertura senza rete, già nella 7.17.1: quando non arriva niente, «adesso» non è l'ultimo aggiornamento riuscito (`SyncStatusFactory.completed`). Critico (Astra, `cv-pr-cloud/RICAMBIO/`): va bene con correzioni; fatte le due che venivano dalla modifica (Assenze mostrava l'errore di un'altra pagina, un secondo avviso con altre parole).
      - **Icona.** Il tocco era spostato e tagliato dalla v5.7.13. Fondo e tocco in due strati ricavati dall'originale 1024, segno per le icone a tema collegato, `store/icon.png` a 1024 per il catalogo dello Store. Come si rifà: `verifiche-private/classeviva-icona/nuova-8.0.0/come-si-rifa/`.
    - **Per la 8.0.1, dall'emulatore:** con l'arancio come accento, «Salva» bianco su arancio in scuro ha contrasto 2,8 e «Annulla» arancio su grigio in chiaro 1,7 (foglio «Nuovo evento»).
    - **Chip di vetro nei fogli:** nella fila «Materia» di «Nuovo evento», l'unica senza `PaintedChips`, 13 aperture sull'emulatore con la R39.4 e nessun chip vuoto. L'engine però riproduce il difetto nelle sue prove: la correzione arriva da lì.
    - **Per la 8.0.1, dal critico del ricambio:** negli anni passati Voti e Libri, che il registro non pubblica, contano come aggiornati, e l'ora falsa si salva anche su disco (già nella 7.17.1). Le sezioni saltate non devono contare né come riuscite né come errori. Poi: con dati presenti e nessuna ora salvata, «Mai aggiornato» è falso (raro, archivi molto vecchi); Aria può dire «dati aggiornati» dopo un aggiornamento fallito, perché guarda solo se c'è una copia.
    - **Già corretto qui per la 8.0.1:** dodici frasi senza accento («La sessione e cambiata»…), trovate dall'operatore sull'emulatore.
    - **PR arrivate dopo il congelamento (25/12, controllo delle 18):** tutte aspettano la 8.0.1. **#53** (nuova): riscontrata sul codice, `refreshCie` prende per un rifiuto anche la pagina web di un filtro di rete e fa rifare la CIE; la password ha già la regola giusta (`PasswordLoginRejection.kt`). Quattro righe: **unita qui**. **#54** (nuova): DataStore 1.3.0. Una pagina aperta mentre si salva può restare sul valore di prima; il file è giusto. Le note di AndroidX lo confermano (corretto nella 1.3.0-alpha03), quindi vale anche per la 1.1.7 della 8.0.0, come per la 7.17.1. In conflitto con la nostra riga di versione: prendere la 1.3.0 e provarla su un telefono, perché salgono anche altre librerie. **#12, #45 e #43** sono state rifatte dopo le nostre critiche: il giudizio scritto sopra vale per le versioni vecchie, vanno rilette da capo. Aggiornate anche #42, #51 e #52. Ordini da rispettare: #12, #45; #32, #42, #52; #50, #19, #51.
    - **Restano nella 8.0.0, come nella 7.17.1:** i voti blu contano nella media; la Home può dire che non c'è niente da giustificare mentre «Altro» conta quelle da fare sul sito; le ore previste in Home non seguono l'orario corretto a mano.
  - **Da preparare:** versione 8.0.0, note (`store/NOTE-8.0.0.md`, bozza), icona (`store/icon.png`, 256 px; l'originale 1024 × 1024 è `ChatGPT Image 15 mag 2026, 18_33_43.png` alla radice), schermate con dati finti.

- **Engine R39.4 (2026-12-25, `8ba111a7`, tag `v4.0.0-r39.4`)**, adottata al posto della R39.2: è quella con cui si esce.
  - **Account Pampa chiuso.** Con l'account chiuso, o senza Pampa Store, e nessuno dentro le Impostazioni non ne parlano: via la riga in Account, la sezione «Sincronizzazione cifrata» in Dati e backup, la frase nella domanda del backup (`PampaAccount.accountVisible`, `ClosedPampaAccountTest`). Nelle note di uscita non è nominato; `PRIVACY.md` lo nomina ancora, con «solo se lo colleghi». Senza Store l'engine direbbe «visibile»: qui si nasconde lo stesso (`showAccount` in `SettingsScreen.kt`). **Quando l'account apre al pubblico quella condizione va tolta.** Con uno Store fino alla 1.9.1, che non dice se è chiuso, l'invito si vede ancora: lo Store nuovo deve uscire prima o insieme.
  - **Build.** `engine-account-ui` chiede per le sue prove `engine-account-testing`, che a sua volta vuole `engine-account-sync`: aggiunti solo in `settings.gradle`, mai in `implementation`. Errore dell'engine, segnalato e confermato.
  - **Copia di prova:** si chiama «Classeviva Expressive prova», telefono e orologio.
  - **Tastiera:** una pagina coperta perde il fuoco. Qui nessuna pagina lo chiede da sola e i campi stanno nei fogli o nella ricerca in alto, che si comporta come prima.

- **Il telefono esce senza librerie proprietarie di Google (2026-12-25).** L'engine contiene codice GPL-3.0 (LibrePods) e la 7.17.1 non ne aveva nessuna. Le quattro che erano entrate (`play-services-wearable`, `base`, `basement`, `tasks`) servivano solo a parlare con l'orologio, che il primo giorno non esce.
  - **Un interruttore solo:** `watchBridge` in `app/build.gradle`, spento; `-Porologio=true` lo riaccende per una build di prova (`BuildConfig.WATCH_BRIDGE`). Da spento mancano la libreria, il servizio in ascolto (`src/orologio/AndroidManifest.xml`), il trasporto, l'invio dell'APK e la pagina «Orologio». `:wear` non cambia. `:wear-delivery*` compilano contro la libreria senza portarla.
  - **Controllo:** `checkSenzaPlayServices` ferma la build di rilascio se una libreria di Google rientra, anche portata da un'altra. Le prove di `:app` girano senza la libreria, come sul telefono.
  - **Quando esce l'orologio:** `true` in `app/build.gradle`, poi decidere della voce nelle Impostazioni (`WatchAppDestination.InSettings`, ancora spenta) e della licenza.
  - **Due critici** (Astra, `cv-pr-cloud/OROLOGIO/` e `OROLOGIO-2/`). Nessuna strada verso le classi mancanti per chi viene dalla 7.17.1 o installa da zero. Tre difetti solo per chi aveva la beta, corretti con una prova: la pagina «Orologio» salvata faceva cadere l'app, sotto un'altra pagina tornava vuota, e il «Riprova» di una vecchia notifica cercava una classe che non c'è.
  - **Resta, solo per l'orologio di prova di Alessio:** i voti già arrivati lì non si cancellano più dal telefono. Va tolta l'app di prova dall'orologio prima di aggiornare il telefono.

- **DataStore 1.1.7 (2026-12-25, chiesta dall'engine).** Con la 1.1.1 la primissima apertura dopo l'installazione poteva cadere (trovato da PampAI, 1 volta su 19). Il numero nel catalogo basta: `dependencyInsight` su `releaseRuntimeClasspath` dice 1.1.7 anche per i pezzi chiesti da engine e widget. Porta `datastore-preferences-external-protobuf`, BSD-3-Clause: è nei crediti (`AppLicenses.kt`). La lettura cambia dalla 1.1.4: impostazioni e accesso si controllano sopra la 7.17.1 col file firmato (`store/prova-7171/COPIONE.md`).

- **Commit congelato per la 8.0.0 (2026-12-25):** l'ultimo di oggi sul ramo della release. **Verifica:** `cv-800-serie-c` su `5fb7caaf`, 1.975 prove su 20 moduli, nessuna rossa, APK di telefono (50,6 MB, erano 51,2) e orologio allineati a 16 KB; l'unico errore era del lint in una prova nuova, corretto. Sopra ci sono la pagina vuota, la DataStore e quattro accenti: la serie intera su quel commit è nei controlli di GitHub, l'APK di rilascio in `cv-finale-1`.
  - **Parole a schermo:** quattro accenti scritti con l'apostrofo («sparira'», «non e'») corretti; «Liquid Glass», il nome di Apple, stava solo in questi documenti. Per la 8.0.1: gli stessi accenti in circa cinquanta frasi di `core-assistant`, che legge solo il modello di PampAI.

- **Engine R39.1 (2026-12-21, `034738700`, tag `v4.0.0-r39.1`)**, adottata al posto della R39 e pubblicata sul ramo il 23/12 con l'ok di Alessio (`5f3d240`):
  - **Correzioni dell'engine:** ritorno del vetro sulle schede ferme dopo scorrimento pesante (`PS-04` su `FluidTabPages`/`FluidPageHost`), rimozione del modello del telefono dallo `User-Agent` verso il server Account Pampa (`E-209`) e `MG-35` (PampAI). Zero rotture API/ABI e nessuna modifica al codice dell'app.
  - **Audit trappole test R39.1:** verificato sull'intero codice — nessuna asserzione di riservatezza usa `.toString()` su `Message.Assistant`/`AiStatusStep`/`ChatDelta.Raw`, nessun mock di `AiAssistHost`, nessun `ProfileVerifier.get()`.
  - **Verifica** (`cv-r39-1-full-verify`): **1.755/1.755** unit test verdi sui 20 moduli (`0` fail/err/skip), `:app:compileDebugAndroidTestKotlin` e `:core:core-database:compileDebugAndroidTestKotlin` verdi, APK debug e release R8 riusciti per telefono (`48,8 MB`, 12/12 `.so` 16 KB) e orologio (`5,9 MB`, 2/2 `.so` 16 KB), `lintDebug` `0` errori e `lintVitalRelease` verdi su `:app` e `:wear`, `checkWearSyncRuntime` PASS. `OUTSIDE_ANDROID=0`, `ENGINE_DIRTY=0`.
  - **Vista sul Tab S9 (21/12, turno #4, build `.debug` con dati finti): superata.** Il vetro torna subito dopo uno scorrimento forte (`PS-04`), i fogli più smerigliati si leggono in chiaro e in scuro, Fisica 7,45 mostra 7,5 e il tocco sulla barra apre la materia; nessun crash. La build era fatta sul PC da `6907299`, con la R39.1 e le modifiche del telefono riportate a mano perché `5f3d240` non era ancora su origin: stesso contenuto, non lo stesso commit. Il cambio di materia con TalkBack non è stato ascoltato, solo letto dai nodi.
  - **Aperto, nell'engine (minore, previsto per la R40):** nel foglio della materia il `FluidChip` «Imposta obiettivo» è una capsula vuota, senza testo né icona, e per TalkBack non è visibile. La R39.2 non lo tocca. Da ricontrollare con la R40, prima di pubblicare l'app.
  - **Da provare ancora su dispositivi veri:** S25 e orologio. Sull'S25 c'è `72a483d`, con la R38 e senza le correzioni della Bacheca di `6907299`. **Alessio (23/12): niente APK firmato con la R39.1, la prossima prova sull'S25 si fa con la R40.**

- **Engine R39 (2026-12-20, `d5aacc8`)**, adottata (`ffe258c`), poi sostituita dalla R39.1:
  - **Telefono.** Nessuna rottura di compilazione: l'unica della R39 (`ChatDelta.Thinking` in un `when` senza `else`) qui non c'è. Due cambi di comportamento dei grafici, trovati dalla revisione e corretti. (1) Ogni grafico ora è una sola tappa di TalkBack con «Valore successivo» e «precedente»: nelle medie per materia, dove la scelta resta sempre vuota, si raggiungevano solo la prima e l'ultima. Ora il grafico è una voce che tiene a mente una materia («Matematica, media 7,5, 1 di 9»): «Materia successiva» e «precedente» la cambiano, il doppio tocco la apre. In più la barra scrive la stessa media del resto dell'app: 7,45 diventava 7,4 (`SubjectAveragesChartTest`). (2) Le parole nuove dei grafici seguivano la lingua del telefono: `LocalFluidChartLocale` è fissata sull'italiano (`ChartLanguageTest`).
  - **Orologio.** Orario usa `FluidWearList` con `rememberFluidWearListState`; l'ultima lezione arriva ancora al centro del disco. «Apri» sulle Tile porta la sezione in `FluidTileAction.deepLink`. I due `activity-alias` restano: le Tile disegnate prima dell'aggiornamento puntano ancora lì. «Aggiornamenti automatici» è un interruttore vero, anche per TalkBack, uguale a «Mostra i voti sull'orologio»; prima era una riga da toccare, col testo tagliato. `WearR39Stopgaps.kt` ora è `WearRows.kt`.
  - **Restano nostre**, perché l'aspetto già approvato da Alessio sul Watch 7 è diverso da quello dell'engine: bordi tondi, righe, tessere colorate e interruttori. `FluidWearToggleRow` è stata provata e tolta: sul disco da 192 dp spezzava «Aggiornament/i» e, col testo al 130%, «sull'orologi/o» (`PreferenceRowTest`). Segnalato all'engine.
  - **Aperto, nell'engine:** in Agenda, «Conferma» toccato mentre la rotella dell'ora gira ancora può salvare l'ora di prima. Non riprodotto, letto nel codice. La R39 lo risolve solo dentro `FluidDateTimeSheet`; chiesto uno stato pubblico per `FluidTimeWheel`.
  - **Aperti, rari, di prima della R39:** un formato futuro dei compiti che questo orologio non sa leggere annullerebbe le spunte in coda (da gestire prima di cambiare il formato); con due telefoni che pubblicano gli stessi compiti, la cancellazione di uno toglie anche quelli dell'altro; una lettura del Data Layer che si interrompe a metà può togliere stati ancora validi e annullare le spunte in coda. Una protezione per quest'ultimo caso è stata scritta e tolta: in un cambio di studente poteva lasciare insieme i dati di due studenti, che è peggio. Nell'engine: con TalkBack un grafico con un valore scelto non si può riportare a «nessuna scelta».
  - **Da guardare su un dispositivo vero**, perché la R39 ne cambia l'aspetto: menu, fogli e finestre più smerigliati, fogli quasi opachi sopra una pagina piena, testo che si adatta a quello che ha sotto. Con TalkBack: i grafici dei voti.
  - **Aspettano la R40:** CV-17, CV-20 e CV-21.
  - **Revisioni indipendenti** (GPT-6.3 Astra `high`, tre agenti nuovi): tutte «non passato». La prima: le due regressioni dei grafici, l'ultima lezione ferma in basso e gli alias tolti, tutte corrette. La seconda e la terza hanno trovato difetti nelle correzioni alle medie (troppe azioni su un nodo, poi voci non allineate alle barre) e alla lettura dal telefono. Le medie ora non dipendono dalla geometria del grafico; la lettura è tornata com'era. Quest'ultima forma ha le sue prove ma non una quarta revisione.
  - **Verifica** (`cv-r39-finale2`): 1.759 test sui 20 moduli, nessuno rosso (quelli dei moduli non toccati valgono dai giri precedenti). APK di prova del telefono e dell'orologio e release dell'orologio riusciti, 16 KB ok, lint senza errori. Le 135 schermate dell'orologio confrontate con quelle della R38, più 4 nuove: cambia «Aggiornamenti automatici»; i tasti a pillola sono un filo più bassi e in Orario, col testo al 130%, la lezione al centro è un po' più grande. Niente è stato provato su un dispositivo.

- **Tasti che nascono dal vicino (2026-12-17)** — regola di Alessio per tutte le app: un tasto nuovo, contestuale o messo in risalto **nasce da quello accanto** col morph del vetro dell'engine e ci rientra, non compare dal niente. La pagina si disegna pensando a questo.
  - **Come si fa qui.** Nella barra in alto: `FluidScreen(toolbar = …)` con `id` stabili. Nel corpo di una pagina: `MorphActionRow { if (…) Tasto(Modifier.morphId("…")) }` (`core-designsystem`). Dentro un vetro già aperto (fogli, capsule): la capsula che si allarga e si stringe, non un secondo vetro.
  - **Orario e Agenda.** `PeriodNavigator`: «Oggi» nasce dalle frecce quando si lascia la settimana di oggi e ci rientra; le frecce non si spostano mai sotto il dito, qualunque settimana si guardi (a cavallo di due mesi la data si accorcia: «30 nov – 6 dic», per intero a TalkBack). Sul calendario «Oggi» nasce dal tasto che lo apre.
  - **Bacheca.** La selezione è quella dell'engine: «Seleziona» diventa «Fine», la barra delle schede diventa la capsula «Segna lette» e poi torna. Una circolare arrivata dopo «Seleziona tutte» non si sceglie da sola. Nel dettaglio, segnata la lettura, la capsula si stringe.
  - **Dettagli** (agenda, materiali, documenti). «Condividi», «Modifica» ed «Elimina» stanno nella barra in alto, non più in fondo alla pagina. Sul tablet la «X» del pannello accanto fa parte della stessa barra: era disegnata sopra e avrebbe coperto «Condividi».
  - **Pagine che si aprono** già con i dati noti (`DashboardRepository.latestDashboard()`): niente «Ciao, Studente» e «Mai aggiornato» per un istante. Il quadro vale solo per lo studente collegato e per l'anno scelto.
  - **Lasciati com'erano:** «Azzera» nel simulatore dei voti e «Segna come fatto» nei compiti (non compaiono accanto a niente da cui nascere), i filtri del calendario (scorrono: un contenitore di vetro toglierebbe loro il menu).
  - **Chiesto all'engine, in arrivo con la R40:** la barra in `FluidContainerScaffold` (**CV-17**; per ora `DetailScreen.kt` la rifà qui, poi si toglie) e la settimana visibile in `FluidCalendarState` (**CV-18**; per ora nella striscia settimanale «Oggi» è sempre offerto).
  - **Difetti dell'engine, da non aggirare nell'app:** entrando in una pagina con la ricerca in alto (Bacheca, Voti) la riga in alto compare di colpo (**R40-M1**); un tasto che si sposta resta nitido, la sfocatura in movimento è nella R39 (**R39-AF**), da guardare sul telefono.
  - **Revisione critica di `7a89592`** (Opus 5.5, agente nuovo): non passato. Le frecce cambiavano riga con le date lunghe, e quasi nessun test cadeva togliendo un tasto da una pagina. Corretto; `PageActionsTest` e `BoardSelectionUiTest` provano le pagine vere su telefono e tablet, testo al 200%, RTL, scuro e telefono in inglese. In più «Never updated» sotto il titolo, su un telefono in inglese, ora è in italiano.
  - **Revisione critica di `bf08e7d`** (Opus 5.5, un altro agente nuovo): non passato. Dalla data della settimana era sparito l'anno, mancavano prove sul tablet e sul movimento della capsula, e in un caso raro la pagina poteva aprirsi con i voti dell'anno scolastico appena lasciato. Corretto: fuori dall'anno di oggi la data dice «17 – 23 nov ’25» (per TalkBack «17 – 23 novembre 2025»), a due cifre perché per intero mandava i tasti sotto la data anche sui telefoni comuni; il quadro si conserva solo se studente **e** anno sono ancora quelli.
  - **Revisione critica di `ae52b12`** (Opus 5.5, terzo agente nuovo): approvato con correzioni, nessuna regressione visibile nell'uso normale. Corretto dopo: il quadro conservato vale solo per il giorno che racconta (riaprendo l'app il giorno dopo si vedevano per un attimo le lezioni di ieri); un anno scolastico non più offerto vale come quello corrente; la settimana di oggi non porta mai l'anno. Aggiunte le prove che Agenda e Orario, nelle pagine vere, dicono l'anno. La build `ae52b12`, provata sull'S25, **non** ha queste correzioni.
  - **Prova di Alessio sull'S25 (17/12, `ae52b12`).** Bene Home ↔ Agenda e «Condividi» nel dettaglio dell'impegno; in Didattica «Condividi» sta ancora in fondo al foglio e va bene così; la Bacheca non si è potuta provare (nessuna circolare da leggere). **«Oggi» si staccava male** in Orario e nel calendario: la freccia si spostava durante l'animazione. Causa nostra: il contenitore del vetro era largo quanto i tasti e cresceva verso sinistra, quindi per l'engine, che calcola il viaggio dentro il contenitore, la freccia si muoveva di 86 dp. Ora il contenitore di `MorphActionRow` comincia dove comincia la riga e non si sposta (`MorphActionRowTest`, `PeriodNavigatorTest`). L'engine lo compenserà da sé con la R40 (**CV-20**); il bordo del vetro che cambia di colpo all'inizio e alla fine del viaggio è suo (**CV-21**, R40). Resta il piccolo dondolio del vicino, voluto dall'engine (circa 5 dp).
  - **Revisione critica di `728a928`** (Opus 5.5, altro agente nuovo): non passato. La freccia era ferma, ma la fila diceva in ritardo quanto posto le serviva (un fotogramma, e sotto Android 13 mai): «Oggi» poteva coprire un filtro dell'Agenda. Ora il contenitore comincia sempre dallo stesso punto e cambia misura insieme ai tasti; `MorphActionRowTest` guarda ogni fotogramma, anche in RTL, col vetro di prima e su Android 12.
  - **Revisione critica di `59fc7f4`** (Opus 5.5, altro agente nuovo): la fila dei tasti ha retto a tutto (LTR e RTL, 320 dp al 200%, tablet, Android 12), ma «Altro» non è passato: «Aggiorna» chiedeva le sezioni di Home e lasciava vecchi assenze, materiali e documenti. Corretto in `291e63f`: `DashboardRepository.refreshMoreHub` li chiede tutti in una volta sola, Home e i widget restano leggeri. Corretti anche l'indicatore che diceva «mai completata» per un fotogramma (lo stato lo tiene raccolto la shell) e la distanza dai filtri del calendario, che ora è il parametro `gap` di `MorphActionRow`. Il punteggio studente salvato si ricalcola ancora solo dalla sua pagina: ogni ricalcolo aggiunge una voce allo storico.
  - **Revisione critica di `291e63f`** (Opus 5.5, altro agente nuovo): **PASS CON CORREZIONI**, nessuna regressione; suite completa (1.704 test), `assembleDebug` e lint verdi. Corretto il 18/12 in `1c02b44`: «Altro» mostrava per un fotogramma i numeri dello studente o dell'anno di prima (già in `ae52b12`) e, tornando sulla pagina dopo 5 secondi, li faceva passare da zero; ora ogni sezione riparte dal suo ultimo valore solo se è dello stesso studente e anno, e la pagina scarta il riepilogo che non è suo (`MoreHubSummary.heldFor`). La rotella di «Aggiorna» è dello studente che l'ha chiesto. Restano: il collegamento di «Altro» in `MainApp` non ha un test che apra la shell intera (il compilatore obbliga solo a passare un valore), e la distanza della fila nel calendario è provata nel componente, non nella pagina. **Già così prima, non nostro di oggi:** per un anno passato `getDocuments()` non conosce l'anno e i documenti di adesso finiscono sotto l'anno scelto; lo fanno il cambio d'anno, la pagina Documenti e ora anche «Aggiorna» su «Altro».
  - **Revisione critica di `1c02b44`** (Opus 5.5, altro agente nuovo): **NON PASS**. La rotella di «Aggiorna» si accendeva per un fotogramma tornando su «Altro», perché era uno stato derivato rimasto fermo. E con la pagina aperta, o chiusa da meno di 5 secondi, un cambio d'anno o d'account etichettava per un istante i numeri vecchi col nome nuovo. Corretto il 18/12: la pagina riceve lo studente per cui si sta aggiornando, uno stato vero, e confronta lei. A ogni cambio di studente o di anno tutte le sezioni ripartono insieme (`flatMapLatest` sullo scope), e il quadro di Home si usa solo se `latestDashboard()` dice che è di adesso. Spegne la rotella solo l'aggiornamento più recente. I quattro test del critico sono in `MainViewModelTest`.
  - **Altro** ha gli stessi due tasti in alto delle altre schede (stato della sincronizzazione e «Aggiorna»). Era l'unica con la barra vuota: arrivando da Home «Aggiorna» svaniva e aprendo Orario o Assenze ricompariva dal niente. Ora resta al suo posto (`MoreHubToolbarTest`). Anche trascinando la pagina si aggiorna.
  - **Prova di Alessio sull'S25 (18/12, `72a483d`): superata.** Dopo il PASS della revisione indipendente e 347 test mirati verdi, installato l'APK firmato sopra `ae52b12`. Verificati l'hash del nuovo APK e la data di prima installazione invariata. Alessio ha confermato che ora funzionano bene la freccia in Orario → Lezioni svolte, «Oggi» nel calendario dell'Agenda e i tasti in alto nel passaggio Home → Altro → Agenda. Il successivo `31a34d6` aggiunge un test sulla rotella di «Aggiorna» quando la risposta è immediata e chiarisce la documentazione, senza cambiare l'app.
- **Prova di Alessio (2026-12-17):** il resto delle funzioni su telefono e tablet funziona. Non ancora provate quelle dell'Account Pampa.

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
| **Fase 1** | Design System Fluid Glass 4.0, `FluidIcons`, toolbar dichiarativa, Salto Estetico R35 | ✅ Completato | 855/855 unit test verdi, review & sign-off Claude Opus 5.5 `APPROVATA` |
| **Fase 2** | Solo Aria via PampAI (`FluidAskAria`, `ScopeFile`, `assist_import`, `ToolCard` v1, ritiro BYOK) | ✅ Completato | 935/935 unit test verdi (`cv-f2-recheck-fixes-22`), sign-off GPT-6.2 Sol `APPROVATA` |
| **Fase 3** | Visori in-app (`engine-viewer`, `-pdf`, `-office`, `-data` + «Chiedi ad Aria» `F9.17`) | ✅ Completato | 958/958 unit test verdi (`cv-f3-viewers-fixes-15`), ELF 16 KB `ok`, Opus 5.5 + GPT-6.2 Sol `APPROVATA` |
| **Fase 4** | Widget (`SchoolOverviewWidget` su `engine-widget`) & Notifiche (`engine-notify` + Orario Live) | ✅ Completato | 980/980 unit test verdi (`cv-f4-widget-notify-14`), ELF 16 KB `ok`, Opus 5.5 + GPT-6.2 Sol Pass 12 `APPROVATA` |
| **Fase 5** | Account Pampa, Sync locale, Vault/Security, Feedback nativo, R8 `minifyEnabled true` | ✅ Completato | 952/952 unit test distinti (`cv-f5-eco-r8-24`), R8 38M, ELF 16 KB `ok` debug+release, Opus 5.5 + GPT-6.2 Sol `APPROVATA` |
| **Fase 6** | QA finale, Tab S9 (`R52X50DKRBW`) su PC locale, ispezione visiva Codex `gpt-6.2-sol`, fix polish | ✅ Completato | `:app:lintRelease` 0 err, Tab S9 0 crash/ANR/R8 (`589 ms`, `:fluid_pdf` ok, `FluidGlass` ok), audit visivo 0 P0/P1 + fix P2 tab bar/Aria & P3 IT |

---

## Wear OS

### Rilascio su Pampa Store

- La versione è in `ext.phoneVersionName` e `ext.phoneVersionCode` di `android/build.gradle`. Passare `--version` con il nome della versione a `publisher.py`.
- La prima build dell’orologio con questo protocollo deve avere una versione più alta di `8.0.0-beta.1`. Telefono e orologio vanno aggiornati insieme.

### Schermate dell’orologio (2026-12-16)

La Home mostra la materia, l’aula e quando finisce la lezione o inizia la prossima. Scorrendo trovi la prima
scadenza dei compiti, la prossima verifica, le richieste in Bacheca e le assenze da giustificare.
Se i dati risalgono a ieri o prima, accanto all’ora di aggiornamento compare anche il giorno.
Se l’orario è scaduto puoi riprovare. In modalità sempre attiva restano l’ora, la lezione e un arco sottile.

Al ritorno in Home, dopo la modalità sempre attiva e se lo schermo si spegne per meno di due minuti ritrovi
la posizione della lista. Alla riapertura e al cambio di giorno Orario riparte dalla lezione in corso o, in un’ora
buca, dalla prossima. Lo fa anche se la lezione è cambiata mentre eri in un’altra sezione o in modalità sempre attiva.
Mentre leggi non si sposta. Senza schermo sempre attivo, sotto i due minuti resta dov’era.
Se il sistema chiude l’app e ci torni dalle app recenti ritrovi la stessa sezione. Dal menu delle app si apre la Home.
La Tile Compiti mostra materia, giorno e un estratto, preceduto da «Verifica» quando il testo non lo dice già.
Nella lista leggi fino a 400 caratteri per compito o verifica. Tocchi il compito per spuntarlo o annullare la spunta.
In Bacheca leggi fino a 200 caratteri per titolo. Per rispondere o giustificare un’assenza usi il telefono.
Voti e media sono verdi da 6, arancioni da 5, rossi sotto il 5 e neutri senza valore numerico.
In fondo alla Home puoi disattivare «Mostra i voti sull’orologio» per nascondere anche la media sul quadrante.
Le due Tile aprono direttamente Orario e Compiti. Per tornare alla Home scorri verso destra.

### Dati sul polso (2026-12-15)

Alla prima apertura l'orologio accoda `request_sync` sul Data Layer, indipendentemente dalla consegna dell'APK.
Lo rifà all'apertura con archivio vuoto, dati scaduti o dopo sei ore di silenzio. Anche Tile e complicazioni
avviano il primo contatto se l'archivio è vuoto. Il limite comune è una richiesta ogni 15 minuti.
Il telefono apre i flussi del registro dopo il primo contatto con l'orologio. Se il Data Layer fallisce, riprova dopo
1, 2 e 4 minuti, poi ogni ora. Un nuovo contatto o un cambio di account anticipano il tentativo.
Il telefono legge lo studente attivo e l'anno corrente anche mentre si consulta un altro anno.
Conserva l'ultimo nodo e le impronte delle chiavi già inviate. A mezzanotte cambia giorno.
Durante le lezioni non rilegge tutto ogni minuto.

Il ponte usa ancora il formato 1 di Fluid e gli indirizzi `/fluid-wear/status/…`. Le vecchie chiavi restano leggibili.
I campi aggiunti hanno valori predefiniti e si possono ignorare.

- `orario-oggi` porta la data, le ore e, se disponibile, la prossima giornata. L'orologio calcola da sé la lezione,
  l'avanzamento e «Oggi» o «Domani». Il quadrante riceve lo stato attuale e gli intervalli futuri.
  L'arco avanza al minuto sui quadranti compatibili. Gli altri mostrano il valore all'ultima richiesta.
  Anche dopo la scadenza si può toccare la complicazione per aprire Orario. La Tile resta apribile anche mentre attende l'allarme RTC,
  con finestra di dieci minuti e senza risveglio. Riavvio, cambio di ora o fuso e aggiornamento ripristinano l'allarme.
- Le date dei periodi, le festività fisse e le chiusure in agenda limitano l'orario tipo. L'agenda conserva solo
  il giorno iniziale. Le vacanze durano fino al primo rientro esplicito entro 30 giorni. Una sospensione
  vale per un solo giorno se il titolo non indica un intervallo.
  Senza date certe, dal 23 dicembre al 6 gennaio e nelle due settimane dopo un avviso di vacanze le previsioni
  dicono «Da confermare». Le lezioni del registro prevalgono sempre.
- `compiti-aperti` porta studente e anno, i conteggi per giorno, la prossima verifica e fino a 15 righe. Il totale
  in Home e il dato di oggi contano solo i compiti ancora da fare, inclusi quelli personali. Vale la categoria
  scelta in agenda. La spunta più recente resta annullabile. Solo i compiti del registro hanno una spunta
  salvabile. Le date si leggono nel fuso dell'orologio.
- `homework_done` e `homework_undone` portano studente, anno, compito e revisione. Il telefono controlla l'ambito sotto
  lo stesso blocco del cambio di account e salva ID evento e revisione insieme alla spunta in Room. Una consegna
  vecchia non annulla una scelta più recente sul telefono, con cinque secondi di tolleranza fra i due orologi.
  Il cambio di ambito blocca i reinvii locali e lascia valida una ricevuta successiva del telefono. Una spunta
  senza ambito viene rifiutata. Per spuntare occorre aggiornare entrambi i dispositivi.
- `bacheca` resta il riepilogo breve. `richieste-bacheca` distingue non lette, firme e adesioni e porta i titoli
  in attesa. `da-giustificare` conta le assenze ancora giustificabili. Si risponde dal telefono.
- La media riguarda l'anno scolastico. La preferenza locale «Mostra i voti sull'orologio» vale anche per la
  complicazione della media.
- «Aggiorna» manda le versioni presenti sul polso. Il telefono rilegge la copia locale e rimanda le chiavi cambiate
  o mancanti. La ricevuta conferma la lettura. «Dati aggiornati» richiede anche tutte le versioni indicate in
  `sincronizzazione` per quella richiesta. Una lettura scaduta non viene confermata.
- All'uscita il telefono segnala la disconnessione e ritira le chiavi scolastiche. Se il ritiro fallisce lo riprova
  anche dopo il riavvio e alla richiesta successiva. Il polso elimina i dati al ricevimento e riconcilia le chiavi
  dopo una lettura completa del Data Layer. Se i dispositivi sono separati l'uscita arriva quando si ritrovano.

Per le schermate di prova si aggiunge `-Pwear.screens=true` a `:wear:testDebugUnitTest`. Le PNG sono in
`wear/build/outputs/wear-screens`. La versione dell'orologio viene da quella del telefono, con il codice aumentato di 50.

#### Verifica dei dati sul polso

- `cv-a1-phone` e `cv-a1-release` verdi. 84 test in `:core:core-domain`, 305 in `:core:core-data`, 147 in `:app`
  e 53 in `:wear`. Entrambi gli APK release generati. Lint debug senza errori su telefono e orologio.
- `cv-a1-screens` verde con le quattro prove aggiuntive e 64 immagini a 192 e 227 dp, comprese le Tile.
- L'APK Wear di debug pesa circa 36 MB con il DEX compresso. La release non firmata per Pampa Store
  pesa circa 6,1 MB con DEX senza compressione e risorse in italiano e inglese.
- `cv-wear-rcheck-final` verde sul ricontrollo. 609 test distinti (84 dominio, 308 dati, 151 telefono e 66 orologio),
  le quattro build debug e release e lint debug con zero errori su entrambi i dispositivi. Le prove Room verificano
  il rollback, la riconsegna dopo il riavvio e la scelta più recente fra telefono e polso. Robolectric verifica
  anche la catena degli allarmi e l'avanzamento sul quadrante con il valutatore di Wear OS su API 33.
- `cv-wear-rcheck-screens2` verde con le quattro prove grafiche aggiuntive e 122 schermate controllate a 192 e 227 dp.
  Nel riepilogo Compiti la scadenza di oggi ha una riga dedicata.
- `cv-wear-ux-verified` verde con 314 test, APK debug e release Wear, release telefono e lint Wear
  con zero errori e cinque avvisi. `cv-wear-ux-visual` aggiunge quattro prove grafiche e 134 PNG a 192 e 227 dp.
- `cv-wear-opening-verify` verde dopo la regola dei due minuti: 82 test Wear con le schermate e 157 dell'app, APK release
  di telefono e orologio allineati a 16 KB, lint senza errori.
- Prima prova su dispositivi veri il 2026-12-16 con `060878f` firmata, Galaxy S25 e Galaxy Watch 7: prima installazione,
  sincronizzazione in meno di un minuto, Orario, ghiera, Voti, spunta, voti nascosti e Tile Compiti a posto, nessun crash.
  Non visti, perché servono lezioni in corso: Lezione sulla Tile e sul quadrante, modalità sempre attiva con l'arco.
- Seconda prova la stessa sera con `c2fdf50` firmata: consegne intere e «fino alle 9» a posto. Il ritorno alla Home con lo
  scorrimento ripartiva ancora dall'alto, perché la Home dietro e quella davanti erano due copie. Ora è una sola
  (`movableContentOf` in `WearApp.kt`), con il gesto vero riprodotto in `WearNavigationTest`. `cv-wear-swipe-verify` verde con 84 test.
- Terza prova il 17/12 con `47b0a984` firmata, installata alle 16:48 sopra la precedente: nessun errore nei log e il
  ritorno alla Home con lo scorrimento è a posto. Alessio: «rimane lì, correttamente».
- Con le lezioni in corso, la mattina del 17/12: Alessio ha visto gli orari della lezione corretti sull'orologio. Non ha detto
  se li ha guardati nell'app, sulla Tile o sul quadrante, né se ha visto l'arco con lo schermo sempre attivo.
- Revisione critica di `060878f..747c813` (Opus 5.5, agente nuovo): «approvato con correzioni», nessun difetto grave.
  Corretti Orario fermo sulla lezione vecchia dopo ore in modalità sempre attiva, sezione persa se il sistema chiude l'app,
  posizioni vecchie che si accumulavano, scadenze senza testo e verifiche non più distinte sulla Tile. Le regole dei due
  minuti ora hanno prove sull'attività vera (`MainActivityTest`). Due rilievi lasciati: se arriva una riga nuova in Home
  mentre sei in una sezione, al ritorno la lista è spostata di una riga (la lista ricorda l'indice e non la riga;
  `rememberFluidWearListState` di R39 salva ancora indice e scarto, quindi da sola non lo corregge: resta aperto), e i dati senza studente e anno, che solo le build di prova prima del 15/12 mandavano.
  Il ricontrollo di `f27bcf0` (secondo agente nuovo) ha trovato che Orario, aperto dopo un cambio di lezione visto dalla Home,
  perdeva la posizione al primo spegnimento dello schermo. Corretto, con prove anche su nuova apertura, mezzanotte e cambio account.
  `cv-wear-recheck-verify` verde: 106 test Wear con le schermate, APK debug e release, 16 KB ok, lint con zero errori.
- Restano da verificare su dispositivi abbinati la riconnessione dopo un'uscita e il ritardo degli allarmi
  non esatti con il quadrante in risparmio energetico.

### Consegna dell'app orologio (2026-12-09, non rilasciata)

> **15 dicembre 2026** · Installazione e aggiornamenti passano a Pampa Store. La descrizione che segue documenta
> l'implementazione precedente. Per il contratto v1 lo stesso APK dichiara `com.pampa.store.WEAR_APK = true`,
> mantiene il segno di Classeviva e richiede almeno SDK 33 (target 36). Il permesso di installazione e i componenti
> della consegna attuale restano fino al passaggio coordinato con lo Store.

L'app orologio (`:wear`) si installa e si aggiorna **dal telefono**, come in Fluidify. Niente Play Store, niente PC (lo
script `android/tools/install-wear.ps1` resta come ripiego). Nessuna release è stata fatta: `manifest-wear.json` non
esiste ancora, e l'app lo dice («Nessuna versione per l'orologio pubblicata»).

### I moduli e l'interfaccia stretta

Il codice generico sta in due moduli che non conoscono Classeviva, pronti a diventare un modulo dell'engine dopo la R37
(insieme a Fluidify). Dipendono solo da `:engine-update` (download con `AndroidAppUpdateInstaller`, permesso
`REQUEST_INSTALL_PACKAGES`), `:engine-transfer` (la coda dei download del telefono), Play services Wearable, AndroidX
(core, WorkManager) e, sul solo telefono, le librerie ADB.

| Parte | Dove | API pubblica |
|---|---|---|
| 1. **Manifest** | `:wear-delivery` · `WatchManifest.kt`, `WatchRelease.kt` | `WatchManifestSource(fetcher, url, expectedPackage, isWatchBuild).latest(channel): WatchManifestResult` (`Found` / `NotPublished` / `Malformed` / `Unreachable`); `WatchManifestParser.parse`; `EngineHttpManifestFetcher(EngineHttp)`; `WatchVersions.verdict` |
| 2. **Verifica dell'APK** | `:wear-delivery` · `WatchApkVerification.kt`, `AndroidApkInspector.kt` | `WatchApkVerifier(inspect, digest).verify(file, WatchApkExpectation): WatchApkRejection?` (l'impronta si calcola sempre dal file); `WatchApkIdentity` (`inspect`, `ownSigners`, `ownVersionCode`, `ownVersionName`), implementata da `AndroidApkInspector(context, markerKey)`; `WatchDeliveryLimits.MaxApkBytes` |
| 3. **Invio all'orologio** | `:wear-delivery-phone` · `phone/`, `adb/` | `WatchDeliveryPhone(context, WatchDeliveryPhoneConfig, WatchDeliveryNotifier, scope)`: `start()`, `refresh()`, `dispatch(node, path, bytes)`, `checkNow()`, `updateNow()`, `retry()`, `cancel()`, `setAutoUpdate()`, `state: StateFlow<WatchDeliveryState>`, `firstInstallApk()`; `WatchAdbInstaller(context, WatchAdbConfig, apk)`: `startDiscovery()`, `stopDiscovery()`, `install(address, code, connectPort)`, `reset()`, `step`, `found` |
| 4. **Installazione sull'orologio** | `:wear-delivery` · `watch/` | `WatchSelfInstaller(context, WatchInstallerConfig, WatchInstallNotifier, scope)`: `launch {}`, `handles(path)`, `onMessage`, `onChannelOpened`, `onInputClosed`, `announce()`, `confirmOrRetry()`, `resumeConfirmation()`, `selfUpdate()`, `status`; componenti `WatchInstallResultReceiver`, `WatchPackageReplacedReceiver`, `WatchUpdateActionReceiver`, `WatchInstallConfirmationActivity`, `WatchSelfUpdateWorker` |

I due moduli compilano in `explicitApi()`: quello che e' pubblico e' dichiarato tale. Le macchine a stati hanno un
costruttore interno con le porte (Data Layer, coda dei download, lavoro d'invio, identita' dell'APK, orologi, dispatcher)
per le prove Robolectric; l'app usa quello pubblico.

Cosa deve dare l'app: un prefisso del Data Layer (`WatchDeliveryPaths.under(prefix)`, anche nei filtri
`MESSAGE_RECEIVED`/`CHANNEL_EVENT` dei due manifest), la capability dichiarata dall'orologio, l'URL del manifest, il
canale, il meta-data che segna l'APK dell'orologio, l'attività da aprire dopo la prima installazione, l'`Application`
che implementa `WatchDeliveryPhoneHost` (telefono) e `WatchInstallerHost` (orologio), i componenti dell'orologio nel
suo manifest, le notifiche (`WatchDeliveryNotifier`, `WatchInstallNotifier`), le parole e la pagina.

In Classeviva: `SchoolWearDelivery` e `SchoolWearVersions` (`core-domain`), `wear/watchapp/` in `:app` (Hilt, pagina
«Orologio» nelle Impostazioni › App, notifiche, licenze), `ClassevivaWearApp`, `WatchUpdateNotifications` e
`WatchUpdateTexts` in `:wear`, e lo smistamento dei messaggi nei due servizi del Data Layer esistenti.

### Il protocollo

Sotto `/classeviva/watch-delivery` (MessageClient, JSON con valori di default: un campo nuovo non rompe chi non lo
conosce; fasi e motivi come parole):

| Indirizzo | Verso | Contenuto |
|---|---|---|
| `…/hello-request` | telefono → orologio | vuoto: «dimmi chi sei» |
| `…/hello` | orologio → telefono | `WatchHello` (versionName, versionCode, permesso d'installare, aggiornamenti automatici, SDK) |
| `…/offer` | telefono → orologio | `WatchApkOffer` (versione, versionCode, dimensione, SHA-256, chiesto a mano, note accorciate, canale) |
| `…/status` | orologio → telefono | `WatchInstallStatus` (`accept`, `decline`, `receiving`, `installing`, `awaiting-confirmation`, `installed`, `failed` + motivo) |
| `…/apk` | telefono → orologio | ChannelClient: i byte dell'APK |

La capability dell'orologio è `classeviva_expressive_wear_app` (`wear/src/main/res/values/wear.xml`); il segno
dell'APK è il meta-data `dev.antigravity.classevivaexpressive.WEAR_APK = true`.

### Il manifest `manifest-wear.json`

Accanto a `manifest.json` nella radice del ramo `main`, letto da
`https://raw.githubusercontent.com/Casual76/classeviva-expressive/main/manifest-wear.json`. Lo schema della sezione
`app` di `manifest.json`, con tre campi in più, obbligatori: `versionCode`, `sizeBytes`, `sha256`.

```json
{
  "app": {
    "packageName": "dev.antigravity.classevivaexpressive",
    "repository": { "repoOwner": "Casual76", "repoName": "classeviva-expressive" },
    "stable": {
      "version": "8.0.1",
      "versionCode": 2026121051,
      "sizeBytes": 9512345,
      "sha256": "<64 cifre esadecimali dell'APK firmato>",
      "releaseTag": "stable-v8.0.1",
      "apkAsset": "classeviva-expressive-wear-8.0.1.apk",
      "changelog": "…",
      "releaseDate": "2026-12-10"
    },
    "beta": { "…": "stessi campi" }
  }
}
```

- Il download è `https://github.com/{repoOwner}/{repoName}/releases/download/{releaseTag}/{apkAsset}`; una voce può
  dare invece `downloadUrl` (solo `https://`).
- `packageName` e' obbligatorio e deve essere quello dell'app; `sizeBytes` va da 1 byte a 100 MB
  (`WatchDeliveryLimits.MaxApkBytes`, lo stesso tetto che l'orologio applica alle offerte).
- `versionCode` deve essere di una build dell'orologio: `AAAAMMGGNN` con NN fra 51 e 99 (quella del telefono + 50).
  Un manifest che punta all'APK del telefono si ferma alla lettura.
- «Più nuovo» è sempre `versionCode` più alto. Il canale stabile legge solo `stable`; la beta prende la più nuova fra
  `beta` e `stable`. Il canale è quello del telefono (`ClassevivaUpdateChannel`, oggi sempre stabile).
- 404, documento senza `app` o senza voci: «Nessuna versione per l'orologio pubblicata» (non è un errore). JSON
  rotto, un altro pacchetto, una voce senza SHA-256/dimensione/versionCode: «L'elenco delle versioni non è valido».
- Per pubblicare: firmare l'APK dell'orologio con la stessa chiave del telefono, caricarlo sulla release, calcolare
  `sha256sum` e la dimensione in byte, aggiungere la voce. Uno script come `tools/publish-wear.py` di Fluidify non è
  stato portato (sarebbe fuori da `android/`).

### Il flusso

1. **Prima installazione** (Impostazioni › App › Orologio, sezione «Prima installazione»): sull'orologio si accende il
   debug wireless e si apre «Accoppia nuovo dispositivo». Il telefono **prima** scarica l'ultima build
   (`engine-update`) e la **verifica**: senza una build pubblicata non si spreca il codice e l'orologio non resta
   autorizzato. Poi si abbina col codice a 6 cifre (SPAKE2 + TLS 1.3 di Conscrypt) all'indirizzo scritto o a quello
   trovato con mDNS (libadb + NsdManager, col lucchetto multicast del Wi-Fi), che la pagina **propone** e la persona
   conferma; la porta di connessione si prende solo dallo stesso host. Manda l'APK a `pm install -r -g -i <pacchetto>`
   (l'app diventa la propria installatrice di riferimento; se l'orologio non accetta `-i`, installa senza e poi
   reinstalla con `-i`, come lo script), concede `appops REQUEST_INSTALL_PACKAGES allow`, apre l'app e suggerisce
   «Revoca autorizzazioni debug». L'installazione vive nell'app (singleton Hilt), non nella pagina: si puo' uscire.
   Serve anche per un orologio con la 8.0.0-beta.1, che non conosce la consegna.
2. **Aggiornamenti**: a ogni saluto dell'orologio (apertura dell'app, aggiornamento appena installato, richiesta del
   telefono) il telefono confronta il versionCode col manifest, al più ogni 6 ore. Una build più nuova si scarica con
   la coda di `engine-transfer` (quella automatica solo su una rete che non costa; «Aggiorna» su qualunque rete), si
   verifica (pacchetto, segno dell'orologio, versionCode più alto di quello installato, SHA-256, dimensione, firma
   uguale a quella del telefono) e si **offre**. Un'offerta senza risposta scade dopo 2 minuti («L'orologio non ha
   ricevuto la proposta», con «Riprova»), anche se nel frattempo il processo e' morto; download, offerta e invio si
   possono annullare. «Scarica ora» toglie l'attesa del Wi-Fi a un download automatico. Se l'orologio accetta, l'APK va sul canale in un lavoro di WorkManager
   col servizio in primo piano `dataSync`. L'orologio lo **riverifica** con la propria firma e lo installa con
   `PackageInstaller`. L'APK verificato resta sul telefono (`ready.apk`, una settimana) e sull'orologio finché
   l'installazione non riesce: «Riprova» non rimanda decine di MB.
3. **Conferma di Android**: se serve, è un `PendingIntent` per sessione, nella notifica dell'orologio e riaperto
   all'apertura dell'app (anche dopo la morte del processo).
4. **Orologio da solo**: se il telefono non si fa sentire da una settimana, ogni 3 giorni in carica e sul Wi-Fi
   l'orologio legge il manifest, scarica, verifica e installa da sé.

### Verifica (2026-12-09, via `gradle-slots`)

- Unit test tutti verdi dopo le correzioni della review: `:core:core-domain` 82, `:core:core-data` 300,
  `:feature:feature-settings` 56, `:wear-delivery` 57, `:wear-delivery-phone` 34, `:wear` 42, `:app` 143
  (`cv-wear-fix-verify`; i 25 test nuovi visti rossi prima in `cv-wear-fix-red`). Comprese le prove Robolectric delle
  due macchine a stati vere (scadenza dell'offerta anche dopo un riavvio, «Annulla», «Scarica ora», ricezione ferma,
  prima installazione nell'ordine giusto e col ripiego su `-i`).
- `:app:assembleDebug`, `:wear:assembleDebug`, `:app:assembleRelease`, `:wear:assembleRelease` verdi; `:app:lintDebug`,
  `:wear:lintDebug` 0 errori; `:app:lintVitalRelease`, `:wear:lintVitalRelease` «No issues found».
- 16 KB sulle release: `zipalign -c -P 16 -v 4` ok; segmenti LOAD a 16 KB su tutte le `.so` a 64 bit (telefono 12/12
  con Conscrypt e SPAKE2, orologio 2/2). Restano a 4 KB, come prima, le `libpdfium*.so` a 32 bit dell'engine.
- Peso delle release: telefono da 39,8 a 50,9 MB (le `.so` di Conscrypt e SPAKE2 su quattro ABI), orologio da 4,2 a
  4,4 MB.
- Ricontrollo indipendente delle correzioni (Sonnet 5.5): corretti anche i difetti nuovi che ha trovato, con test visti
  rossi prima (`cv-wear-recheck-red`) e verdi dopo (`cv-wear-recheck-verify`, `:wear-delivery-phone` 37):
  - un «accetto» dell'orologio dopo la scadenza dell'offerta (o ripetuto a ogni saluto) non fa più partire l'invio:
    vale solo per un'offerta aperta o un invio già partito; «Riprova» rifà l'offerta;
  - «Annulla» durante l'invio non lascia la pagina su «Invio» (l'avanzamento conta solo con un orologio di destinazione);
  - un download finito subito dopo «Annulla» non viene verificato né offerto (tutto sotto il lock);
  - la ricerca sulla rete riparte da zero a ogni apertura della pagina (niente porte vecchie), non riparte a ogni
    aggiornamento di stato, e se la pagina si chiude durante un'installazione si ferma a installazione finita;
  - sull'orologio un trasferimento fermo resta «transfer-timeout» (non diventa «receive») e un `incoming.apk` lasciato
    da un processo morto si cancella all'avvio.
  
  Non corretto: «Annulla» sul telefono non avvisa l'orologio, che resta su «Ricevo l'aggiornamento» finché l'offerta
  non scade (30 minuti).

### Cosa resta da provare su un orologio vero

- [ ] Prima installazione su un orologio pulito: scoperta automatica, abbinamento, installazione, `appops`, apertura.
- [ ] Prima installazione sopra la 8.0.0-beta.1 (senza capability): diventa «aggiornata», i dati restano.
- [ ] Codice sbagliato, orologio su un'altra rete, porta di connessione non annunciata: i motivi giusti.
- [ ] Firma diversa sull'orologio (es. una build di debug): `pm install` dice `INSTALL_FAILED_UPDATE_INCOMPATIBLE` →
      «disinstallala e riprova»; via Data Layer l'orologio rifiuta già alla verifica (firma diversa dalla sua).
- [ ] Aggiornamento automatico col telefono sul Wi-Fi; «Aggiorna» sui dati mobili; download ripreso dopo una caduta.
- [ ] Invio con lo schermo spento e l'app del telefono chiusa; orologio che si allontana a metà (stallo 30 s →
      «Trasferimento interrotto», «Riprova» senza riscaricare).
- [ ] Installazione senza conferma (installatrice di riferimento) e con conferma: notifica, tocco ore dopo, conferma
      annullata e ripresa.
- [ ] `MY_PACKAGE_REPLACED`: dopo l'aggiornamento il telefono passa a «Orologio aggiornato» anche se il processo che
      installava è morto.
- [ ] Aggiornamenti automatici spenti dalla Home dell'orologio: il telefono non spinge più, «Aggiorna» sì.
- [ ] Telefono spento una settimana: l'orologio si aggiorna da solo in carica sul Wi-Fi.
- [ ] 16 KB: le `.so` di Conscrypt e SPAKE2 in un'installazione su un dispositivo con pagine da 16 KB.
