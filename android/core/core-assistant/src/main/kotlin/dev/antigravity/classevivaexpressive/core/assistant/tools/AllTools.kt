package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.ToolRegistry

/** Il catalogo del registro: quarantasei strumenti piu' `registro_dati` in nove gruppi, ognuno tracciato. */
object AllTools {
  private val scopedSections = mapOf(
    "voti_elenco" to "grades",
    "voti_media" to "grades",
    "impegni" to "agenda",
    "lezioni_svolte" to "lessons",
    "comunicazioni_cerca" to "communications",
    "assenze_elenco" to "absences",
    "note_disciplinari" to "notes",
    "materiali_cerca" to "materials",
    "documenti" to "documents",
  )

  fun registry(): ToolRegistry<AssistantToolContext> = ToolRegistry(
    tools = traced(
      RegistroDatiTool(),
      // voti
      VotiElencoTool(), VotiMediaTool(), VotiAndamentoTool(), VotiServeTool(), VotiDettaglioTool(), MaterieTool(), ObiettiviTool(),
      // agenda
      ImpegniTool(), VerificheProssimeTool(), CompitiTool(), CompitoDettaglioTool(), EventiPersonaliTool(),
      // orario
      OrarioGiornoTool(), OrarioSettimanaTool(), LezioniSvolteTool(),
      // bacheca
      ComunicazioniCercaTool(), ComunicazioneTool(), AllegatoLeggiTool(), NoteDisciplinariTool(), NotaDettaglioTool(),
      // assenze
      AssenzeElencoTool(), AssenzeRiepilogoTool(),
      // statistiche
      StatisticheTool(), ProfessoreTool(), PunteggioStudenteTool(),
      // didattica
      MaterialiCercaTool(), DocumentiTool(), LibriDiTestoTool(),
      // giornata
      GiornataScuolaTool(), SettimanaScuolaTool(), MediaSimulaTool(),
      // app
      ApriTool(), ImpostazioneTool(), BachecaSegnaLetteTool(), BachecaPresaVisioneTool(), ComunicazioneAdesioneTool(), AgendaAggiungiEventoTool(), ObiettivoSalvaTool(),
      AggiornaDatiTool(), StatoSyncTool(), AnnoScolasticoTool(), VotoSegnaVistoTool(), EventoRimuoviTool(), ObiettivoRimuoviTool(), OrarioModificaTool(), FunzioniDisponibiliTool(),
    ),
    groups = RegistroToolGroup.entries,
    actionGroup = RegistroToolGroup.APP,
  )

  private fun traced(vararg tools: AiTool<AssistantToolContext>): List<AiTool<AssistantToolContext>> =
    tools.map { tool ->
      val concrete = scopedSections[tool.name]?.let { section -> ScopedSectionTool(tool, section) } ?: tool
      TracedTool(concrete)
    }
}
