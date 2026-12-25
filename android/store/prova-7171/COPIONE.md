# Copione: dalla 7.17.1 di GitHub alla 8.0.0 firmata

Su un emulatore del PC, dentro la finestra data dall'engine. Mai su un dispositivo di Alessio, mai con un account vero. La 7.17.1 pubblicata non si può riempire da fuori, quindi i dati li scrive una **7.17.1 con il seme**: stesso codice, stessa firma, più un ricevitore. Poi ci si installa sopra quella vera di GitHub.

## Prima
1. **7.17.1 con il seme.** Copia pulita del tag `stable-classeviva-expressive-v7.17.1`, in una cartella a parte:
   - `Seme7171.kt.txt` diventa `android/app/src/main/kotlin/dev/antigravity/classevivaexpressive/Seme7171.kt`;
   - nel manifest di `app`, dentro `<application>`: `<receiver android:name=".Seme7171" android:exported="true" />`;
   - in `android/app/build.gradle`, fra le dipendenze: `implementation libs.room.runtime` e `implementation libs.serialization.json`;
   - `:app:assembleRelease` con `gradle-slots`, firmata Pampa. **Non esce da quella cartella e si cancella alla fine.**
2. **7.17.1 vera** da GitHub: `classeviva-expressive-7.17.1.apk`, 34.655.197 byte, SHA-256 `3f67193d46338f51ab4de0ea6e682a50bc628c3e8fdea42d524f2cd3126a1084`.
3. **8.0.0 firmata**, con la R39.4.
4. Emulatore nuovo con Play Store o Google APIs, Android 14 o più, in italiano. **Modalità aereo accesa per tutta la prova:** `adb -s <emulatore> shell cmd connectivity airplane-mode enable`.

`P=dev.antigravity.classevivaexpressive`

## Giro 1: con la password
1. Installa quella con il seme, poi `adb shell am broadcast -n $P/.Seme7171`. In logcat: `Seme7171: FATTO`.
2. `adb install -r` della 7.17.1 vera. Aprila. Fotografa: Home, Agenda (i due eventi), Orario (martedì), Voti › Fisica, Analisi studente, Impostazioni › Aspetto. Metti il widget sulla schermata iniziale. Esporta un backup.
3. Chiudi l'app. `adb install -r` della 8.0.0. **Prima di aprirla**, guarda il widget.
4. Apri e confronta:

| Che cosa | Deve esserci |
|---|---|
| Accesso | Entra subito, niente schermata d'accesso, «Alex» |
| Agenda | «Gita a Prova» fra 3 giorni alle 8:00, «Ripasso di fisica» fra 5 alle 15:30 |
| Orario | Lunedì 8:00 Arte · martedì **9:00** Fisica, Lab 1 (spostata a mano) |
| Voti › Fisica | 7,0 e 7,9, media 7,45, obiettivo 8,0 |
| Analisi studente | Punteggio 81,5. Nelle versioni dopo la 8.0.0 è 75: si calcola dai due voti, e l'81,5 resta nello storico |
| Aspetto | Scuro, arancio, vibrazioni spente |
| Widget | Sempre al suo posto, si apre |

5. Chiudi, riapri, riavvia l'emulatore, riapri: uguale.
6. Logcat: nessun `FATAL EXCEPTION`, nessun ANR.

## Giro 2: CIE scaduta
Emulatore ripulito. Come il giro 1, con `--ez cie true` nel broadcast. Deve chiedere di rinnovare l'accesso **e** mostrare gli stessi dati.

## Giro 3: interrotto a metà
Come il giro 1, ma al passo 4: `am start` e subito `am force-stop $P`, cinque volte, con pause fra 0,2 e 2 secondi. Poi apri e confronta tutto.

## Giro 4: indietro
`adb install -r` della 7.17.1 vera sopra la 8.0.0: deve rispondere `INSTALL_FAILED_VERSION_DOWNGRADE`. Riapri la 8.0.0: niente è cambiato.

## Giro 5: la prima apertura
Serve un emulatore con `adb root` (immagine Google APIs): l'APK di rilascio non è debuggable. Venti volte: `adb uninstall $P`, `adb install` della 8.0.0, `am start` della schermata principale, 5 secondi, poi si guarda.
- Compare la schermata d'accesso, e in logcat nessun `FATAL EXCEPTION`: con la DataStore di prima ne cadeva una su diciannove.
- `/data/data/$P/files/datastore/` esiste e contiene almeno un file. Se è vuota non c'è stata nessuna prima scrittura, e quell'apertura non prova niente: va scritto nella tabella.

## Alla fine
Cancella la 7.17.1 con il seme e l'emulatore. Consegna la tabella dei cinque giri con le foto prima e dopo.
