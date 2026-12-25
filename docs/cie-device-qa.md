# Collaudo CIE su Android reale

Questo collaudo richiede un dispositivo reale con CieID e un'identità collegata a un profilo studente.

## Che cosa risulta già provato

| Caso | Versione | Esito | Fonte |
|---|---|---|---|
| Compiti letti con l'accesso CIE, senza il portale | 7.17.1-beta.2 | riuscito: 25 compiti letti | `docs/releases/7.17.1-beta.2.md` |
| Portale riaperto da solo quando la sua sessione scade, con controllo dell'identità | 7.17.1-beta.2 | riuscito, meno di un secondo | `docs/releases/7.17.1-beta.2.md` |
| Aggiornamento dalla 7.17.1 alla 8.0 di prova con dati veri | 8.0.0-beta.1 | accesso, orario, eventi e punteggi al loro posto | `android/STATO.md`, 24/12/2026 |

Modello del telefono e versione di CieID non sono stati annotati.

**Da rifare con la build definitiva della 8.0.0:** tutto l'elenco qui sotto. Restano senza una prova scritta il rinnovo dopo la scadenza vera, le interruzioni e l'isolamento tra account.

Non raccogliere PIN, password, cookie o token nei report. L'autenticazione viene completata personalmente dal titolare nelle schermate del fornitore dell'identità e in CieID.

## Percorso principale

1. Installare l'APK debug verificato e aprire «Entra con la CIE» accanto alle credenziali.
2. Completare la scelta della scuola e l'autenticazione. Verificare passaggio a CieID e ritorno alla stessa pagina nell'app.
3. Verificare il profilo studente, il caricamento dei dati REST e almeno una funzione del portale. Non assumere che il successo REST dimostri la validità dei cookie del portale.
4. Chiudere e riaprire l'app: account e dati devono restare disponibili.
5. Alla scadenza reale della sessione REST, avviare un aggiornamento. Il rinnovo deve completarsi senza una nuova autenticazione CIE. Un rinnovo di prova anticipato non sostituisce questa verifica.

## Interruzioni e isolamento

- Ruotare lo schermo e passare in background durante il login; la pagina deve restare utilizzabile.
- Terminare il processo durante il login e riaprire: il tentativo precedente non deve essere riutilizzato.
- Annullare, riaprire e verificare che non rimanga materiale del tentativo annullato.
- Provare CieID assente: l'app deve offrire un messaggio e un'azione esplicita per installarla.
- Interrompere la rete durante sincronizzazione/rinnovo: i dati offline devono restare visibili.
- Verificare scadenza del solo portale: le funzioni REST devono continuare e i dati già salvati non devono sparire.
- Eseguire logout da A e accesso a B mentre una sincronizzazione è in corso: nessun risultato, file, notifica o lavoro successivo deve appartenere ad A.
- Durante una riautenticazione, selezionare un'identità diversa: non deve sostituire l'account corrente.
- Verificare nelle Informazioni il credito «Leone» e la frase con «[omissis]».

## Evidenze da conservare

Registrare soltanto versione app/engine, modello e versione Android, versione CieID, caso eseguito, risultato e orario. Eventuali schermate devono escludere documenti, credenziali, token e dati scolastici personali. Distinguere sempre il risultato del dispositivo dalle prove automatiche.
