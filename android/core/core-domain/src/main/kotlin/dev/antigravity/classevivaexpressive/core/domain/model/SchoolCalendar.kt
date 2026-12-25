package dev.antigravity.classevivaexpressive.core.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * Se in un giorno c'è scuola: [Regular], [Closed] o [Uncertain], quando le vacanze sono probabili ma nessuno ha scritto
 * le date. L'orario tipo in un giorno chiuso non vale, in uno incerto è «da confermare». Le lezioni vere del registro
 * valgono sempre.
 */
enum class SchoolDay { Regular, Closed, Uncertain }

/**
 * Le chiusure che si possono sapere: domeniche, luglio e agosto, festività fisse, date dei periodi e avvisi in agenda.
 * Una regola sola per telefono, widget, orologio e assistente.
 */
data class SchoolCalendar(
  private val periods: List<Period> = emptyList(),
  /** Gli eventi dell'agenda che parlano di chiusure o di rientri. */
  private val notices: List<AgendaItem> = emptyList(),
) {

  /** L'agenda conserva la data iniziale. Una sospensione isolata vale solo per quel giorno. */
  fun on(day: LocalDate, today: LocalDate): SchoolDay {
    val year = SchoolYearSelectionPolicy.current(today)
    if (day.dayOfWeek == DayOfWeek.SUNDAY || SchoolYearSelectionPolicy.current(day) != year ||
      day.monthValue in 7..8 || day.toString().takeLast(5) in FixedHolidays
    ) return SchoolDay.Closed
    val ranges = periods.mapNotNull {
      val start = it.startDate.toLocalDateOrNull() ?: return@mapNotNull null
      val end = it.endDate.toLocalDateOrNull() ?: return@mapNotNull null
      // Il registro li manda senza dire l'anno e si salvano sotto quello scelto: possono essere ancora quelli dell'anno prima.
      // Senza date, il parser mette all'inizio e alla fine il giorno in cui li ha letti: anche quelli non contano.
      if (end <= start || SchoolYearSelectionPolicy.current(end) != year) null else start..end
    }
    // Chiudono solo prima dell'inizio e dopo la fine dell'anno: con un periodo che manca o ha le date sbagliate
    // sparirebbero mesi di lezioni vere.
    val first = ranges.minOfOrNull { it.start }?.takeIf { it.monthValue in 8..10 }
    val last = ranges.maxOfOrNull { it.endInclusive }?.takeIf { it.monthValue in 6..8 }
    if ((first != null && day < first) || (last != null && day > last)) return SchoolDay.Closed

    // «Rientro dalle vacanze» è un rientro anche se contiene la parola «vacanze».
    val (returns, events) = notices.partition { ReturnToSchool.containsMatchIn(it.title) }
    val returnDates = returns.filterNot { LaterStart.containsMatchIn(it.title) }.mapNotNull { it.date.toLocalDateOrNull() }.sorted()
    val christmas = (day.monthValue == 12 && day.dayOfMonth >= 23) || (day.monthValue == 1 && day.dayOfMonth <= 6)
    var christmasEnded = false
    var unconfirmedBreak = false
    for (event in events) {
      val start = event.date.toLocalDateOrNull() ?: continue
      if (start > day || day > start.plusDays(30) || !announcesClosure(event.title)) continue
      // L'agenda è testo libero: nasconde le ore solo se il titolo dice la chiusura e nient'altro, o nei giorni di
      // Natale fra l'inizio e il rientro. Il resto è un forse: meglio una lezione in più che una in meno.
      if (day == start) {
        if (PlainClosure.matches(event.title.trim())) return SchoolDay.Closed
        unconfirmedBreak = true
        continue
      }
      val end = closureEnd(event.title, start)
      val vacation = event.title.contains("vacanze", ignoreCase = true)
      if (!vacation && end == null) continue
      val back = returnDates.firstOrNull { it > start }?.takeIf { it <= start.plusDays(30) }
      val resume = listOfNotNull(end?.plusDays(1), back).minOrNull()
      if (resume != null) {
        if (day < resume) {
          // Un avviso può essere pubblicato prima dell'inizio delle vacanze.
          val title = event.title.trim()
          val firstDay = ChristmasStart.matchEntire(title)?.groupValues?.get(1)?.toIntOrNull()
          if (christmas && (PlainClosure.matches(title) ||
              (start.monthValue == 12 && firstDay != null && firstDay in 1..31 && day >= start.withDayOfMonth(firstDay)))) {
            return SchoolDay.Closed
          }
          unconfirmedBreak = true
        }
        // Chi torna prima di gennaio torna da una sospensione, non dalle vacanze di Natale.
        if (start.monthValue == 12 && start.dayOfMonth >= 20 && resume.monthValue != 12) christmasEnded = true
      } else if (day <= start.plusDays(14)) {
        unconfirmedBreak = true
      }
    }
    return if (unconfirmedBreak || (christmas && !christmasEnded)) SchoolDay.Uncertain else SchoolDay.Regular
  }

  companion object {
    fun of(periods: List<Period>, agenda: List<AgendaItem>): SchoolCalendar = SchoolCalendar(
      periods = periods,
      notices = agenda.filter {
        // Chi legge la copia salvata trova «Sospensione delle lezioni» ancora fra le lezioni.
        (it.category == AgendaCategory.EVENT || (it.category == AgendaCategory.LESSON && isNotice(it.title, it.subject))) &&
          (ReturnToSchool.containsMatchIn(it.title) || announcesClosure(it.title))
      },
    )

    /**
     * «Sospensione delle lezioni», «Ripresa delle lezioni»: per la parola «lezioni» l'app li salva come lezioni, ma sono
     * avvisi. Nel dubbio resta una lezione: se ha una materia, anche solo nel titolo («Storia: …»), o se il titolo parla
     * di una lezione o di un recupero.
     */
    fun isNotice(title: String, subject: String?): Boolean =
      title.contains("lezioni", ignoreCase = true) && LessonsNotice.containsMatchIn(title) &&
        (PlainClosure.matches(title.trim()) || (subject.isNullOrBlank() &&
          SubjectKeys.familyIn(title.substringBefore(':', "")) == null && !RealLesson.containsMatchIn(title)))

    private const val Teaching = """(lezioni|attivit(à|a['’]?)\s+didattic(he|a))"""
    private const val Suspension = """(sospensione\s+(delle\s+|dell['’]\s?)?$Teaching|$Teaching\s+(sono\s+)?sospes[ea])"""
    private val LessonsNotice = Regex(
      """$Suspension|\ble\s+lezioni\s+riprendono\b|\briprendono\s+le\s+lezioni\b|""" +
        """\b(ripresa|inizio|termine|fine)\s+(delle\s+)?lezioni\s*""" +
        """($|[.,:;!()\d–-]|(il|dal|dalle|alle|ore|dopo|per|anno|(lune|marte|mercole|giove|vener)d[iì]|sabato)(?!\p{L}))""",
      RegexOption.IGNORE_CASE,
    )
    private val RealLesson = Regex("""\b(video)?lezione\b|^\W*lezioni\s+(su|di)|\brecuper""", RegexOption.IGNORE_CASE)

    private val ReturnToSchool = Regex("""\b(ripresa|rientro|riprendono\s+le\s+lezioni|inizio\s+(delle\s+)?lezioni)\b""", RegexOption.IGNORE_CASE)
    // «Assemblea, inizio lezioni alle 10»: quel giorno si entra tardi, non si torna dalle vacanze.
    private val LaterStart = Regex("""\blezioni\b.*\b(alle|ore)\s+\d""", RegexOption.IGNORE_CASE)
    private val FixedHolidays = setOf("01-01", "01-06", "04-25", "05-01", "06-02", "11-01", "12-08", "12-25", "12-26")
    private val Closure = Regex("vacanze|$Suspension|scuola chiusa|festività", RegexOption.IGNORE_CASE)

    private val PlainClosure = Regex(
      """((le\s+)?$Suspension|scuola chiusa|vacanze (di (natale|pasqua|carnevale)|natalizie|pasquali))[.!]?""",
      RegexOption.IGNORE_CASE,
    )

    // «Relazione sulle vacanze», «Buone vacanze»: un docente ne parla in un giorno in cui si è in classe.
    private val HolidayMention = Regex(
      """\b(buone|prima|dopo|durante|per|sulle|nelle|delle|dalle)\s+(delle\s+|le\s+)?(vacanze|festività)""", RegexOption.IGNORE_CASE,
    )
    private val Announcement = Regex("inizio|pausa|sospensione|chiusura|chiusa", RegexOption.IGNORE_CASE)

    private fun announcesClosure(title: String): Boolean =
      Closure.containsMatchIn(if (Announcement.containsMatchIn(title)) title else title.replace(HolidayMention, " "))

    // «Vacanze di Natale dal 24/12 al 06/01»: il giorno in cui cominciano davvero.
    private val ChristmasStart = Regex(
      """vacanze (?:di natale|natalizie) dal (\d{1,2})(?:[/.-]12| dicembre) al \d{1,2}(?:[/.-]0?1| gennaio)[.!]?""",
      RegexOption.IGNORE_CASE,
    )

    // «Dal 10/12 al 14/12» oppure «dal 10 al 14 dicembre». Il giorno finale è incluso.
    private val ClosureRange = Regex(
      """\bdal\s+\d{1,2}\b.*?\bal\s+(\d{1,2})(?:[/.-](\d{1,2})|\s+(\p{L}+))\b""", RegexOption.IGNORE_CASE,
    )

    private fun closureEnd(title: String, start: LocalDate): LocalDate? {
      val (day, number, name) = ClosureRange.find(title)?.destructured ?: return null
      val month = number.toIntOrNull() ?: Month.values().firstOrNull {
        it.getDisplayName(TextStyle.FULL, Locale.ITALIAN).equals(name, ignoreCase = true)
      }?.value ?: return null
      val year = if (month < start.monthValue) start.year + 1 else start.year
      return runCatching { LocalDate.of(year, month, day.toInt()) }.getOrNull()?.takeIf { it in start..start.plusDays(30) }
    }

    private fun String.toLocalDateOrNull(): LocalDate? =
      takeIf(String::isNotBlank)?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
  }
}
