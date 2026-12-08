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

/**
 * Contesti predefiniti per ogni rotta reale dell'app, con indirizzi F8.12 risolvibili e flag `untrusted`.
 *
 * W5-B · I suggerimenti sono chip **brevi** (2–4 parole, al massimo [MaxSuggestionChars] caratteri): sulla
 * striscia orizzontale di «Chiedi ad Aria» ne entrano 2–3 affiancati invece di uno solo troncato.
 */
object AriaRouteContexts {

  /** Il tetto di caratteri di un chip di suggerimento (W5-B). */
  const val MaxSuggestionChars: Int = 24

  private val HomeSuggestions = listOf("Riassumi oggi", "Prossime verifiche", "Cosa ho domani?")
  private val BoardSuggestions = listOf("Riassumi non lette", "Cosa va firmato?", "Ultime note")
  private val NotesSuggestions = listOf("Ultime note", "Note non lette", "Riassumi note")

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
        suggestions = listOf("Media materie", "Quanto per il 7?", "Trend ultimi voti"),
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
        suggestions = listOf("Effetto sulla media", "Quanto per il 7?"),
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
        suggestions = listOf("Verifiche in arrivo", "Impegni settimana", "Aggiungi evento"),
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
        suggestions = listOf("Altro quel giorno?", "Ultimi argomenti"),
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
          suggestions = if (isNotes) NotesSuggestions else BoardSuggestions,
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
        suggestions = NotesSuggestions,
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
        suggestions = listOf("Orario di domani", "Ultimi argomenti", "Cerca argomento"),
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
        suggestions = listOf("Da giustificare", "Margine limite 25%", "Riepilogo anno"),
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
        suggestions = listOf("Compiti domani", "Piano di studio", "Compiti aperti"),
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
        suggestions = listOf("Materiali recenti", "Cerca dispense", "Ultimi documenti"),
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
        suggestions = listOf("Ultimi documenti", "Libri da comprare", "Materiali recenti"),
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
        suggestions = listOf("Statistiche docenti", "Docenti più severi"),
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
        suggestions = listOf("Prossimi colloqui", "Slot disponibili"),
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
        suggestions = listOf("Andamento anno", "Dove migliorare?"),
      )

      // W5-B · Scheda Materia (Wave 4): voti, obiettivo e argomenti di una materia. Gli argomenti delle
      // lezioni e le note dei voti sono testo scritto dai docenti -> domanda marcata non fidata (F8.123).
      "subject" -> AriaPageContext(
        page = AiAssistPage(
          title = "Scheda materia",
          kind = "subject",
          address = null,
          lines = listOfNotNull(
            "Voti, media, obiettivo e argomenti recenti di una materia",
            profileLine,
          ),
        ),
        untrusted = true,
        suggestions = listOf("Preparami alla verifica", "Quanto per il target?", "Ultimi argomenti"),
      )

      // W5-B · Andamento (Wave 4): medie e tendenze calcolate dall'app, nessun testo esterno.
      "analytics" -> AriaPageContext(
        page = AiAssistPage(
          title = "Andamento",
          kind = "analytics",
          address = null,
          lines = listOfNotNull(
            "Medie e tendenze dei voti per materia nel corso dell'anno",
            profileLine,
          ),
        ),
        untrusted = false,
        suggestions = listOf("Punti di forza", "Dove migliorare?", "Andamento anno"),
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
        suggestions = HomeSuggestions,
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
        suggestions = HomeSuggestions,
      )
    }
  }
}
