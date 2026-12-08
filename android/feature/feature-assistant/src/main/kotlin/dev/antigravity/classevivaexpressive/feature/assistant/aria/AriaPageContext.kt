package dev.antigravity.classevivaexpressive.feature.assistant.aria

import androidx.compose.runtime.Immutable
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPage

/**
 * Contesto della schermata attiva passato ad Aria (F8.122 + F8.123).
 *
 * @property page la fotografia della pagina (con `address` F8.12 risolvibile o `null`) visibile
 *   anche in «Cosa vede Aria».
 * @property untrusted vero quando la pagina contiene testo esterno / scritto da scuola o docenti
 *   (circolari, note disciplinari, lezioni, didattica, documenti, compiti, dettagli con testo
 *   esterno): sul filo attiva `untrusted = true` (solo letture del registro, nessuna azione).
 * @property suggestions suggerimenti contestuali mostrati a campo vuoto prima della prima domanda.
 */
@Immutable
data class AriaPageContext(
  val page: AiAssistPage,
  val untrusted: Boolean,
  val suggestions: List<String>,
)

/** Contesti predefiniti per ogni rotta reale dell'app, con indirizzi F8.12 risolvibili e flag `untrusted`. */
object AriaRouteContexts {

  fun fromPublished(
    published: AriaPublishedPage,
    fallback: AriaPageContext,
  ): AriaPageContext = AriaPageContext(
    page = AiAssistPage(
      title = published.title.ifBlank { fallback.page.title },
      kind = published.kind.ifBlank { fallback.page.kind ?: "page" },
      address = published.address,
      lines = published.lines.filter(String::isNotBlank),
    ),
    untrusted = published.untrusted || fallback.untrusted,
    suggestions = published.suggestions.ifEmpty { fallback.suggestions },
  )

  fun forRoute(
    route: String?,
    routeTab: String? = null,
    studentName: String? = null,
    schoolClass: String? = null,
    schoolYearLabel: String? = null,
  ): AriaPageContext {
    val baseRoute = route?.substringBefore('?')?.substringBefore('/')
    val tab = routeTab?.takeIf { it.isNotBlank() }
      ?: route?.substringAfter("tab=", "")?.substringBefore('&')?.takeIf { it.isNotBlank() }
    val profileLine = listOfNotNull(
      studentName?.takeIf(String::isNotBlank),
      schoolClass?.takeIf(String::isNotBlank),
      schoolYearLabel?.takeIf(String::isNotBlank),
    ).joinToString(" · ").takeIf { it.isNotBlank() }

    return when (baseRoute) {
      "grades" -> AriaPageContext(
        page = AiAssistPage(
          title = "Voti",
          kind = "grades",
          address = "classevivaexpressive://open/grades",
          lines = listOfNotNull(
            "Sezione voti e medie per materia",
            profileLine,
          ),
        ),
        untrusted = false,
        suggestions = listOf(
          "Qual è la mia media per materia?",
          "Quale materia è migliorata di più?",
          "Che voto mi serve per arrivare a 7?",
        ),
      )

      "grade" -> AriaPageContext(
        page = AiAssistPage(
          title = "Dettaglio voto",
          kind = "grade_detail",
          address = null,
          lines = listOfNotNull(
            "Dettaglio di un singolo voto con descrizione e note del docente",
            profileLine,
          ),
        ),
        // F8.123: il dettaglio puo' esporre descrizioni/note scritte dal docente.
        untrusted = true,
        suggestions = listOf(
          "Come influisce questo voto sulla media della materia?",
          "Che voto mi serve alla prossima verifica per arrivare a 7?",
        ),
      )

      "agenda" -> AriaPageContext(
        page = AiAssistPage(
          title = "Agenda",
          kind = "agenda",
          address = "classevivaexpressive://open/agenda",
          lines = listOfNotNull(
            "Calendario scolastico con verifiche, interrogazioni, compiti ed eventi personali",
            profileLine,
          ),
        ),
        untrusted = false,
        suggestions = listOf(
          "Che verifiche ho questa settimana?",
          "Quali compiti scadono domani?",
          "Com'è la mia settimana di scuola?",
        ),
      )

      "agenda-detail" -> AriaPageContext(
        page = AiAssistPage(
          title = "Dettaglio impegno",
          kind = "agenda_detail",
          address = null,
          lines = listOfNotNull(
            "Dettaglio di un impegno o verifica in agenda",
            profileLine,
          ),
        ),
        // F8.123: gli impegni dei docenti contengono testo esterno.
        untrusted = true,
        suggestions = listOf(
          "Ho altri impegni o verifiche nello stesso giorno?",
          "Quali argomenti recenti riguardano questa materia?",
        ),
      )

      "communications" -> {
        val isNotes = tab == "notes"
        AriaPageContext(
          page = AiAssistPage(
            title = if (isNotes) "Note disciplinari" else "Bacheca e circolari",
            kind = if (isNotes) "notes" else "communications",
            address = if (isNotes) "classevivaexpressive://open/notes" else "classevivaexpressive://open/communications?tab=board",
            lines = listOfNotNull(
              if (isNotes) "Note disciplinari e annotazioni dei docenti" else "Comunicazioni e circolari pubblicate dalla scuola",
              profileLine,
            ),
          ),
          // F8.123: circolari e note portano testo scritto da terzi -> domanda marcata non fidata.
          untrusted = true,
          suggestions = if (isNotes) {
            listOf(
              "Ho note disciplinari quest'anno?",
              "Riassumi le annotazioni più recenti",
              "Ci sono note non ancora lette?",
            )
          } else {
            listOf(
              "Riassumi le ultime circolari non lette",
              "Ci sono comunicazioni che richiedono presa visione?",
              "Cerca circolari su uscite o assemblee",
            )
          },
        )
      }

      "notes" -> AriaPageContext(
        page = AiAssistPage(
          title = "Note disciplinari",
          kind = "notes",
          address = "classevivaexpressive://open/notes",
          lines = listOfNotNull(
            "Note disciplinari e annotazioni dei docenti",
            profileLine,
          ),
        ),
        untrusted = true,
        suggestions = listOf(
          "Ho note disciplinari quest'anno?",
          "Riassumi le annotazioni più recenti",
          "Ci sono note non ancora lette?",
        ),
      )

      "lessons" -> AriaPageContext(
        page = AiAssistPage(
          title = "Orario e lezioni",
          kind = "lessons",
          address = "classevivaexpressive://open/lessons",
          lines = listOfNotNull(
            "Orario giornaliero, orario settimanale e argomenti delle lezioni svolte",
            profileLine,
          ),
        ),
        // F8.123: le lezioni mostrano gli argomenti scritti dai docenti -> domanda marcata non fidata.
        untrusted = true,
        suggestions = listOf(
          "Che lezioni ho domani?",
          "Mostra l'orario settimanale",
          "Che argomenti abbiamo svolto questa settimana?",
        ),
      )

      "absences" -> AriaPageContext(
        page = AiAssistPage(
          title = "Assenze",
          kind = "absences",
          address = "classevivaexpressive://open/absences",
          lines = listOfNotNull(
            "Assenze, ritardi, uscite anticipate e stato delle giustificazioni",
            profileLine,
          ),
        ),
        untrusted = false,
        suggestions = listOf(
          "Quante assenze ho fatto quest'anno?",
          "Ho assenze da giustificare?",
          "Quanti ritardi ho accumulato?",
        ),
      )

      "homework", "homework-detail" -> AriaPageContext(
        page = AiAssistPage(
          title = if (baseRoute == "homework-detail") "Dettaglio compito" else "Compiti",
          kind = if (baseRoute == "homework-detail") "homework_detail" else "homework",
          address = if (baseRoute == "homework") "classevivaexpressive://open/homework" else null,
          lines = listOfNotNull(
            "Compiti assegnati dai docenti e scadenze",
            profileLine,
          ),
        ),
        // F8.123: testi liberi dei compiti scritti da terzi -> domanda marcata non fidata.
        untrusted = true,
        suggestions = listOf(
          "Quali compiti ho per domani?",
          "Riassumi i compiti di questa settimana",
          "Ho compiti con allegati?",
        ),
      )

      "materials", "material-detail" -> AriaPageContext(
        page = AiAssistPage(
          title = if (baseRoute == "material-detail") "Dettaglio materiale" else "Didattica",
          kind = if (baseRoute == "material-detail") "material_detail" else "materials",
          address = null,
          lines = listOfNotNull(
            "Materiali didattici, cartelle e link condivisi dai docenti",
            profileLine,
          ),
        ),
        untrusted = true,
        suggestions = listOf(
          "Quali materiali sono stati caricati di recente?",
          "Cerca appunti o dispense in didattica",
        ),
      )

      "documents", "document-detail" -> AriaPageContext(
        page = AiAssistPage(
          title = if (baseRoute == "document-detail") "Dettaglio documento" else "Documenti e libri",
          kind = if (baseRoute == "document-detail") "document_detail" else "documents",
          address = null,
          lines = listOfNotNull(
            "Pagelle, documenti della scuola e libri di testo adottati",
            profileLine,
          ),
        ),
        untrusted = true,
        suggestions = listOf(
          "Quali documenti scolastici sono disponibili?",
          "Mostra i libri di testo in elenco",
        ),
      )

      "professors", "professor-detail" -> AriaPageContext(
        page = AiAssistPage(
          title = if (baseRoute == "professor-detail") "Dettaglio docente" else "Docenti",
          kind = if (baseRoute == "professor-detail") "professor_detail" else "professors",
          address = null,
          lines = listOfNotNull(
            "Elenco dei docenti della classe, materie e statistiche",
            profileLine,
          ),
        ),
        untrusted = false,
        suggestions = listOf(
          "Chi insegna le varie materie?",
          "Quali docenti hanno messo più voti?",
        ),
      )

      "meetings" -> AriaPageContext(
        page = AiAssistPage(
          title = "Colloqui",
          kind = "meetings",
          address = "classevivaexpressive://open/meetings",
          lines = listOfNotNull(
            "Disponibilità e prenotazioni dei colloqui con i docenti",
            profileLine,
          ),
        ),
        untrusted = false,
        suggestions = listOf(
          "Com'è la mia media prima dei colloqui?",
          "In quali materie ho bisogno di recuperare?",
        ),
      )

      "studentScore" -> AriaPageContext(
        page = AiAssistPage(
          title = "Punteggio studente",
          kind = "student_score",
          address = null,
          lines = listOfNotNull(
            "Riepilogo andamento e punteggio scolastico",
            profileLine,
          ),
        ),
        untrusted = false,
        suggestions = listOf(
          "Come sta andando la mia media questo quadrimestre?",
          "In quali materie posso migliorare di più?",
        ),
      )

      "more" -> AriaPageContext(
        page = AiAssistPage(
          title = "Altro",
          kind = "more",
          address = null,
          lines = listOfNotNull(
            "Sezioni del registro: lezioni, assenze, compiti, didattica, documenti, docenti e colloqui",
            profileLine,
          ),
        ),
        untrusted = false,
        suggestions = listOf(
          "Com'è la mia giornata di scuola?",
          "Ho verifiche o compiti in arrivo?",
          "Qual è la mia media generale?",
        ),
      )

      else -> AriaPageContext(
        page = AiAssistPage(
          title = "Oggi",
          kind = "home",
          address = "classevivaexpressive://open/home",
          lines = listOfNotNull(
            "Riepilogo della giornata scolastica: lezioni, voti, agenda e bacheca",
            profileLine,
          ),
        ),
        untrusted = false,
        suggestions = listOf(
          "Com'è la mia giornata di scuola?",
          "Ho verifiche o compiti in arrivo?",
          "Qual è la mia media generale?",
        ),
      )
    }
  }
}
