# Copione: fino alla 8.0.2 firmata

Su un emulatore del PC, dentro la finestra data dall'engine. Mai su un dispositivo di Alessio, mai con un account vero. La 8.0.1 non esce: si passa alla 8.0.2 dalla 7.17.1 e dalla 8.0.0.

**Ordine:** 6, poi 1, 2, 3, 4, 5, 7, poi 8 e 9 di seguito sullo stesso emulatore. Il 6 è primo perché la 8.0.0 vera e i suoi dati sono già sul disco.

La 7.17.1 pubblicata non si può riempire da fuori, quindi i dati li scrive una **7.17.1 con il seme**: stesso codice, stessa firma, più un ricevitore. Poi ci si installa sopra quella vera di GitHub.

## Prima
1. **7.17.1 con il seme.** Copia pulita del tag `stable-classeviva-expressive-v7.17.1`, in una cartella a parte:
   - `Seme7171.kt.txt` diventa `android/app/src/main/kotlin/dev/antigravity/classevivaexpressive/Seme7171.kt`;
   - nel manifest di `app`, dentro `<application>`: `<receiver android:name=".Seme7171" android:exported="true" />`;
   - in `android/app/build.gradle`, fra le dipendenze: `implementation libs.room.runtime` e `implementation libs.serialization.json`;
   - `:app:assembleRelease` con `gradle-slots`, firmata Pampa. **Non esce da quella cartella e si cancella alla fine.**
2. **7.17.1 vera** da GitHub: `classeviva-expressive-7.17.1.apk`, 34.655.197 byte, SHA-256 `3f67193d46338f51ab4de0ea6e682a50bc628c3e8fdea42d524f2cd3126a1084`.
3. **8.0.0 vera** da GitHub: 50.863.569 byte, SHA-256 `96dab67230ffdb1f53c02097e6eeeb2c86c7f192fcdf7131cb205c104e2388bd`.
4. **8.0.2 firmata**, codice `2026122602`.
5. Emulatore con immagine **Google APIs** (serve `adb root` nei giri 5, 8 e 9), Android 14 o più, in italiano. **Modalità aereo accesa per tutta la prova:** `adb -s <emulatore> shell cmd connectivity airplane-mode enable`.

`P=dev.antigravity.classevivaexpressive`

In tutti i giri, logcat: nessun `FATAL EXCEPTION`, nessun ANR.

## Giro 6: dalla 8.0.0
1. 7.17.1 con il seme (`adb shell am broadcast -n $P/.Seme7171`, in logcat `Seme7171: FATTO`), poi sopra la 8.0.0 vera. Apri. *Già fatto, se i dati sono ancora sul disco: controlla che l'app installata sia la 8.0.0.*
2. A mano: sposta un'altra ora in Orario, cambia l'obiettivo di Fisica a 8,5, aggiungi un evento, esporta un backup. Metti il widget. Fotografa Home, Agenda, Orario (martedì), Voti › Fisica, Analisi studente, Impostazioni › Aspetto.
3. Chiudi, `adb install -r` della 8.0.2. Guarda il widget **prima di aprire**, poi apri: tutto uguale, compresi l'ora spostata, l'obiettivo e l'evento. Riavvia l'emulatore e riapri.
4. In Home le ore di oggi seguono l'orario corretto a mano: se oggi non ci sono lezioni, scrivilo nella tabella.
5. Importa il backup del passo 2: nessuna domanda strana, niente raddoppiato.

Da guardare in più:
- Voti › Fisica: sotto la media si legge come nasce. Obiettivo «Tutto l'anno» distinto da quello del periodo; «Rimuovi» toglie quello mostrato.
- Senza rete, «Aggiorna» in Voti, Agenda e Bacheca: il guasto è detto, e non compare «Aggiornato adesso».
- Anno passato: aprire Voti non segna «Aggiornato adesso».
- Android 16, se c'è un'ora in corso: l'orario nelle notifiche si toglie con un gesto e quel giorno non torna.

## Giro 1: dalla 7.17.1, con la password
1. Emulatore ripulito. Installa quella con il seme, poi il broadcast.
2. `adb install -r` della 7.17.1 vera. Aprila. Fotografa le stesse pagine del giro 6, metti il widget, esporta un backup.
3. Chiudi l'app. `adb install -r` della 8.0.2. **Prima di aprirla**, guarda il widget.
4. Apri e confronta:

| Che cosa | Deve esserci |
|---|---|
| Accesso | Entra subito, niente schermata d'accesso, «Alex» |
| Agenda | «Gita a Prova» fra 3 giorni alle 8:00, «Ripasso di fisica» fra 5 alle 15:30 |
| Orario | Lunedì 8:00 Arte · martedì **9:00** Fisica, Lab 1 (spostata a mano) |
| Voti › Fisica | 7,0 e 7,9, media 7,45, obiettivo 8,0 |
| Analisi studente | Punteggio 75: si calcola dai due voti. L'81,5 della 7.17.1 resta nello storico |
| Aspetto | Scuro, arancio, vibrazioni spente |
| Widget | Sempre al suo posto, si apre |

5. Chiudi, riapri, riavvia l'emulatore, riapri: uguale.

## Giro 2: CIE scaduta
Emulatore ripulito. Come il giro 1, con `--ez cie true` nel broadcast. Deve chiedere di rinnovare l'accesso **e** mostrare gli stessi dati.

## Giro 3: interrotto a metà
Come il giro 1, ma al passo 4: `am start` e subito `am force-stop $P`, cinque volte, con pause fra 0,2 e 2 secondi. Poi apri e confronta tutto.

## Giro 4: indietro
`adb install -r` della 8.0.0 vera sopra la 8.0.2: deve rispondere `INSTALL_FAILED_VERSION_DOWNGRADE`. Riapri la 8.0.2: niente è cambiato.

## Giro 5: la prima apertura
Con `adb root`: l'APK di rilascio non è debuggable. Venti volte: `adb uninstall $P`, `adb install` della 8.0.2, `am start` della schermata principale, 5 secondi, poi si guarda.
- Compare la schermata d'accesso, e in logcat nessun `FATAL EXCEPTION`: con la DataStore di prima ne cadeva una su diciannove.
- `/data/data/$P/files/datastore/` esiste e contiene almeno un file. Se è vuota non c'è stata nessuna prima scrittura, e quell'apertura non prova niente: va scritto nella tabella.

## Giro 7: le ore scambiate
Due strade, ognuna su un emulatore ripulito: **a)** 7.17.1 → 8.0.2; **b)** 7.17.1 → 8.0.0 vera → 8.0.2.

Il seme si lancia con `--ez scambio true`: scrive mercoledì e giovedì (Fisica Aula A alle 8, Fisica Aula B alle 10, Arte Aula C alle 11, Fisica Aula D alle 12) e poi le correzioni, con la stessa funzione e le stesse chiavi della pagina Orario della 7.17.1.
- **Mercoledì, il caso che si rompeva:** Aula B 10 → 13 e poi 13 → 14; Aula A 8 → 14 e poi 14 → 9. Servono due ore della stessa materia corrette due volte ciascuna: su questa giornata, spostando in ore libere, con meno di quattro correzioni la 8.0.0 non perde niente.
- **Giovedì, il controllo:** Aula A 8 → 9, Aula B 10 → 8 (il posto appena liberato), Aula D 12 → 13. È giusto in tutte le versioni.

Senza rete. In ogni versione apri Orario, fotografa i due giorni, chiudi, riapri e confronta:

| Versione | Mercoledì | Giovedì |
|---|---|---|
| 7.17.1 vera | 11 Arte C · 12 Fisica D · 13 Fisica B · 14 Fisica A (la seconda correzione di un'ora non si vedeva: difetto suo) | 8 Fisica B · 9 Fisica A · 11 Arte C · 13 Fisica D |
| 8.0.0, strada b | 9 Fisica A · 11 Arte C · 12 Fisica D · 14 **Fisica A**: l'Aula B è sparita | uguale |
| 8.0.2, strada a | 9 Fisica A · 11 Arte C · 12 Fisica D · 14 **Fisica B** | uguale |
| 8.0.2, strada b | come la 8.0.0: **non si ripara**, ed è quello che dicono le note | uguale |

Se nella 7.17.1 mancano mercoledì o giovedì, il seme non ha preso: ci si ferma, perché il resto non proverebbe niente.

## Dati per i giri 8 e 9
Il seme non scrive assenze, circolari né materie simili. Si aggiungono con `dati-giri-8-9.sql` a una 8.0.2 già aperta almeno una volta con i dati del giro 1:

```
adb root
adb shell am force-stop $P
adb push dati-giri-8-9.sql /data/local/tmp/
adb shell "cd /data/data/$P/databases && U=\$(stat -c %u:%g classeviva_expressive_native.db) && sqlite3 classeviva_expressive_native.db < /data/local/tmp/dati-giri-8-9.sql && chown \$U classeviva_expressive_native.db* && restorecon -R . && ls -l"
```

Nessun errore di `sqlite3`, e i file restano dell'app: se diventano di `root` l'app non si apre, ed è colpa del comando. Se `sqlite3` sull'emulatore non c'è, si scaricano i file `classeviva_expressive_native.db*`, si lancia sul PC e si rimettono, togliendo `-wal` e `-shm` vecchi. I giri 8 e 9 vanno per ultimi: le sei lezioni aggiunte cambiano l'orario previsto del mercoledì.

## Giro 8: le assenze si giustificano sul sito
Schermo piccolo e caratteri al 200%: `wm size 720x1280`, `wm density 320`, `settings put system font_scale 2.0`. Alla fine `wm size reset`, `wm density reset`, `font_scale 1.0`. Senza rete il browser si apre su una pagina di errore: va bene, conta che si apra.

1. In Assenze ci sono due voci da giustificare e una giustificata. Non c'è «Giustifica» né «Giustifica tutte». In fondo si legge «Le assenze si giustificano sul sito di ClasseViva.» con «Apri il sito»: tocca, si apre il browser, torna indietro.
2. Apri l'assenza del mercoledì (sei lezioni) e scorri da «Cosa ho perso quel giorno» fino ad «Apri il sito» e «Chiudi». Quella già giustificata ha solo «Chiudi».
3. Il collegamento che usa la notifica: `am start -a android.intent.action.VIEW -d 'classevivaexpressive://open/absences?absenceId=cv802-a1' $P`. Si apre il dettaglio di quell'assenza, non un foglio da compilare. Ripeti con l'app chiusa.
4. Ripeti con TalkBack. Scorri con due dita e raggiungi ogni tasto con il fuoco, senza uscire dal foglio.

## Giro 9: materie simili, anno passato, circolari
1. **Materie simili.** «Matematica» ha 6 e 7, media 6,5; «Matematica e complementi» ha 9. Da «Andamento» ogni scheda mostra solo i suoi voti e la sua media. Da «Docenti», GALLI firma «Complementi di matematica», che nei voti non c'è: la scheda chiede quale delle due e non resta vuota.
2. **Anno passato.** Cambia anno da Impostazioni: ci sono le lezioni di Geografia in Aula 99 della settimana del 4 maggio. «Altro» e Home non dicono «prossima lezione» con quelle ore. Torna all'anno in corso: le correzioni fatte a mano ci sono ancora.
3. **Circolari.** «Prova: risposta e file» dice «La risposta e il file si mandano dal sito di ClasseViva.» con «Apri il sito», e non c'è dove scrivere né «Carica file». Il tasto apre il browser. «Prova: firma e adesione» ha ancora i tasti per firmare e aderire: **non toccarli**, basta vederli. «Prova: solo da leggere» non ha tasti in più.
4. **Aria**, solo se nell'emulatore c'è PampAI: «che anno sto guardando?» risponde senza chiedere conferma; «passa al 2025/26» la chiede. Se non c'è, scrivi «non provato».

**Qui non si può provare,** e resta alle prove automatiche: la circolare a cui si è già risposto, perché la risposta arriva dal registro.

## Alla fine
Cancella la 7.17.1 con il seme e l'emulatore. Consegna la tabella di tutti i giri con le foto prima e dopo.
