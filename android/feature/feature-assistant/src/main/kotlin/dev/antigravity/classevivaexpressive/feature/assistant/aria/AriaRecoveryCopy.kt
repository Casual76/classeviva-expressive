package dev.antigravity.classevivaexpressive.feature.assistant.aria

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistEntry

/**
 * W5-B · Le parole del recupero quando PampAI manca, va aggiornata o va aperta (F9.11: **Aria** e'
 * l'assistente, **PampAI** solo l'app companion).
 *
 * Il messaggio dice una volta sola che cosa fare con PampAI («Per usare Aria, installa PampAI») e il
 * tasto e' il verbo breve («Installa», «Aggiorna», «Apri»): niente «PampAI» ripetuto sia nella frase
 * sia sul tasto. Se la frase non nomina PampAI (es. «Aria non è pronta: …») il tasto la nomina lui,
 * altrimenti non si capirebbe che cosa apre.
 */
internal object AriaRecoveryCopy {

  const val AppName = "PampAI"

  const val InstallNote = "Per usare Aria, installa $AppName"
  const val UpdateNote = "Per usare Aria, aggiorna $AppName"

  /** Le frasi generiche dell'engine che diventano la frase breve di W5-B. */
  private val GenericNotes = setOf("PampAI non c'è", "PampAI va aggiornata")

  /** La frase del recupero per [action], a partire da quella dell'engine ([engineNote]). */
  fun note(action: String?, engineNote: String?): String? = when (action) {
    AiAssistEntry.ActionInstall -> InstallNote
    AiAssistEntry.ActionUpdate ->
      if (engineNote.isNullOrBlank() || engineNote.trim() in GenericNotes) UpdateNote else engineNote
    else -> engineNote
  }

  /**
   * Il tasto per [action] accanto a [note]: il verbo da solo se la frase nomina gia' PampAI, altrimenti
   * «verbo + PampAI». Azioni che non riguardano PampAI (es. aggiornare quest'app) tengono [engineLabel].
   */
  fun actionLabel(action: String?, note: String?, engineLabel: String?): String? {
    val verb = when (action) {
      AiAssistEntry.ActionInstall -> "Installa"
      AiAssistEntry.ActionUpdate -> "Aggiorna"
      AiAssistEntry.ActionOpen -> "Apri"
      else -> return engineLabel
    }
    return if (note?.contains(AppName) == true) verb else "$verb $AppName"
  }

  /** Il tasto «Aggiorna» sotto una risposta fallita per una PampAI da aggiornare (l'errore la nomina gia'). */
  const val UpdateAfterError = "Aggiorna"

  /** Il titolo dell'avviso quando manca anche Pampa Store (il testo dell'engine spiega i due passi). */
  const val InstallHintTitle = "Prima serve Pampa Store"
}
