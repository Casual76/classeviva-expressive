package dev.antigravity.classevivaexpressive.feature.lessons

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolCalendar
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDay
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Orario non annuncia una lezione quando la Home dice che non c'e' scuola. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
class LessonsClosedDaysTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private fun slot(time: String, end: String, day: Int = 5) =
    TemplateSlot(dayOfWeek = day, time = time, endTime = end, durationMinutes = 60, subject = "STORIA")

  @Test
  fun theCardFollowsTheSchoolDay() {
    var schoolDay by mutableStateOf<SchoolDay?>(SchoolDay.Regular)
    var clock by mutableStateOf(LocalTime.of(9, 20))
    val hour = listOf(slot("09:00", "10:00"))
    compose.setContent {
      ClassevivaExpressiveTheme(AppSettings()) { LiveLessonCard(blocksForToday = hour, schoolDay = schoolDay, now = { clock }) }
    }
    compose.onNodeWithText("ADESSO").assertIsDisplayed()

    schoolDay = SchoolDay.Uncertain
    compose.onNodeWithText("ADESSO · da confermare").assertIsDisplayed()
    clock = LocalTime.of(8, 50)
    compose.onNodeWithText("PROSSIMA · da confermare").assertIsDisplayed()

    // A scuola chiusa, e finche' non si sa se lo e', niente.
    for (silent in listOf(SchoolDay.Closed, null)) {
      schoolDay = silent
      compose.onNodeWithText("Storia", substring = true, ignoreCase = true).assertDoesNotExist()
    }
  }

  @Test
  fun thePageAsksTheSameCalendarAsHome() {
    val today = LocalDate.now()
    val repository = mockk<LessonsRepository>(relaxed = true)
    every { repository.observeLessons() } returns flowOf(emptyList())
    // Un'ora che copre qualunque momento in cui gira la prova.
    every { repository.observeTimetableTemplate() } returns
      flowOf(TimetableTemplate(
        slots = listOf(slot("00:00", "23:59", today.dayOfWeek.value)),
        sourceSchoolYear = SchoolYearSelectionPolicy.current(today),
      ))
    every { repository.observeSchoolCalendar() } returns flowOf(
      SchoolCalendar.of(
        emptyList(),
        listOf(AgendaItem(id = "e", title = "Scuola chiusa", subtitle = "", date = today.toString(), category = AgendaCategory.EVENT)),
      ),
    )
    val viewModel = LessonsViewModel(repository)
    compose.setContent { ClassevivaExpressiveTheme(AppSettings()) { LessonsRoute(viewModel = viewModel) } }

    compose.onNodeWithText("ADESSO", substring = true).assertDoesNotExist()
    compose.onNode(hasStateDescription("In corso")).assertDoesNotExist()
  }
}
