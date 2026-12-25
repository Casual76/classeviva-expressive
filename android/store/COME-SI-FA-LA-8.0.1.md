# Se la 8.0.0 ha un guaio

Dalla 8.0.0 non si torna alla 7.17.1 senza disinstallare: il database è alla versione 16, l'accesso è nella cassaforte nuova e Android rifiuta un codice più basso. Si va avanti con una 8.0.1.

Pubblicare, anche rimettere la 7.17.1 nel manifest, vuole il sì di Alessio.

## 1. Fermare chi non ha ancora aggiornato

Nel `manifest.json` di `main`, `stable` **e** `beta` tornano ai valori della 7.17.1:

| Campo | Valore |
|---|---|
| `version` | `7.17.1` |
| `releaseTag` | `stable-classeviva-expressive-v7.17.1` |
| `apkAsset` | `classeviva-expressive-7.17.1.apk` |
| `sizeBytes` | `34655197` |
| `sha256` | `3f67193d46338f51ab4de0ea6e682a50bc628c3e8fdea42d524f2cd3126a1084` |

L'APK della 7.17.1 resta nella sua release: non si cancella. Chi ha già la 8.0.0 non riceve niente e resta com'è.

## 2. La correzione

1. Ramo nuovo dal tag della 8.0.0, non dal ramo di lavoro: dentro va solo la correzione.
2. In `android/build.gradle`: `phoneVersionName = "8.0.1"`, `phoneVersionCode = AAAAMMGG01` del giorno. Se è lo stesso giorno della 8.0.0, `AAAAMMGG02`. Mai oltre `49`: da 51 comincia l'orologio.
3. Una prova che cade senza la correzione.
4. **Il database non cambia versione.** Se proprio serve, la migrazione parte da 16 e si prova con i dati scritti dalla 8.0.0.
5. Sul PC, con `gradle-slots`: le prove dei moduli toccati e di `:app`, poi `:app:assembleRelease`.

## 3. Controlli prima di pubblicare

- Certificato `825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43`, non debuggable, `zipalign -c -P 16 4`.
- Nessuno dei tre segni dell'orologio nel manifest finale.
- **Verifica sviluppatori di Google:** pacchetto `dev.antigravity.classevivaexpressive` e certificato qui sopra risultano registrati nella Android Developer Console. Google la applica in tutto il mondo durante il 2027 (il mese non è annunciato, controllato il 25/12/2026 su `developer.android.com/developer-verification`): da quel momento un'app non registrata non si installa e non si aggiorna, se non con adb o con la procedura avanzata. Conviene farlo all'inizio dell'anno. Fino alla registrazione questo punto è **aperto**.
- 8.0.1 installata sopra la 8.0.0 **e** sopra la 7.17.1, su emulatore: accesso, orari, eventi e punteggi ci sono (`store/prova-7171/COPIONE.md`).

## 4. Pubblicare

1. Release su GitHub `stable-classeviva-expressive-v8.0.1` con l'APK.
2. `manifest.json`: `stable` e `beta` alla `8.0.1`, scritta identica al `versionName`, con byte e SHA-256 dell'APK caricato, scaricato di nuovo e ricontrollato.
3. Nelle note, che cosa si è rotto e se c'è qualcosa da fare.
