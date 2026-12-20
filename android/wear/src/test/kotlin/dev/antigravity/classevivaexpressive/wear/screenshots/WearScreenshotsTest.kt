package dev.antigravity.classevivaexpressive.wear.screenshots

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.expression.VersionBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileService
import androidx.wear.tiles.renderer.TileRenderer
import androidx.wear.tiles.testing.TestTileClient
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearDelivery
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.classevivaexpressive.core.domain.wear.WearDueCounts
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradeEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradesPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearLessonEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearNoticeboardPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchedulePayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearScope
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSyncPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskKind
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTasksPayload
import dev.antigravity.classevivaexpressive.wear.ClassevivaWearBrand
import dev.antigravity.classevivaexpressive.wear.LessonTileService
import dev.antigravity.classevivaexpressive.wear.OverviewTileService
import dev.antigravity.classevivaexpressive.wear.R
import dev.antigravity.classevivaexpressive.wear.WatchBridge
import dev.antigravity.classevivaexpressive.wear.WearApp
import dev.antigravity.classevivaexpressive.wear.WearRoute
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryPaths
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchInstallerConfig
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchSelfInstaller
import dev.antigravity.fluidengine.wear.ambient.FluidAmbientState
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import java.io.File
import java.util.SimpleTimeZone
import java.util.TimeZone
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/**
 * Fotografa WearApp e le due Tile reali con gli stessi payload del telefono, senza avviare Play
 * services, WorkManager o PackageInstaller. PNG in wear/build/outputs/wear-screens, a 2 px/dp.
 * Per rigenerarli anche a sorgenti invariate usare :wear:testDebugUnitTest -Pwear.screens=true --tests '*screenshots*' --rerun.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class WearScreenshotsTest {
  /** Le immagini di partenza rimangono in build, mai in res. Nessuna dipendenza da strumenti grafici esterni. */
  @After fun compare() {
    val before = File("build/outputs/wear-screens-prima")
    if (!before.isDirectory) return
    val after = File("build/outputs/wear-screens")
    val rows = listOf(
      "home" to "Home", "orario" to "Orario", "compiti" to "Compiti", "voti" to "Voti",
      "bacheca" to "Bacheca", "scaduto" to "Orario scaduto", "ambient" to "Ambient",
      "tile-compiti" to "Tile compiti",
    )
    val sheet = Bitmap.createBitmap(1320, 124 + rows.size * 288, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(sheet)
    canvas.drawColor(Color.rgb(37, 38, 42))
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
      typeface = Typeface.DEFAULT_BOLD
      color = Color.WHITE
      textSize = 31f
    }
    canvas.drawText("Classeviva", 26f, 64f, paint)
    paint.textSize = 23f
    for ((column, width) in listOf(192, 192, 227, 227).withIndex()) {
      val x = 196 + column * 280
      val old = column % 2 == 0
      paint.textAlign = Paint.Align.CENTER
      paint.color = if (old) Color.LTGRAY else Color.rgb(210, 159, 255)
      canvas.drawText(if (old) "Prima" else "Ora", x + 140f, 86f, paint)
      if (old) canvas.drawText("$width dp", x + 280f, 44f, paint)
      for ((index, row) in rows.withIndex()) {
        val y = 110 + index * 288
        if (column == 0) {
          paint.textAlign = Paint.Align.LEFT
          canvas.drawText(row.second, 26f, y + 149f, paint)
          paint.textAlign = Paint.Align.CENTER
        }
        if (old && row.first == "bacheca") {
          canvas.drawText("—", x + 140f, y + 149f, paint)
          continue
        }
        val file = File(if (old) before else after, "${row.first}-$width.png")
        if (!file.isFile) return
        val source = BitmapFactory.decodeFile(file.path)
        val inset = if (width == 192) 26 else 6
        canvas.save()
        canvas.clipPath(android.graphics.Path().apply {
          addCircle(x + 140f, y + 140f, 140f - inset, android.graphics.Path.Direction.CW)
        })
        canvas.drawBitmap(source, null, Rect(x + inset, y + inset, x + 280 - inset, y + 280 - inset), paint)
        canvas.restore()
        source.recycle()
      }
    }
    File(after, "confronto.png").outputStream().use { check(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
  }

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app = RuntimeEnvironment.getApplication()
  private val bridge = WatchBridge(app)
  private val store = runBlocking { bridge.load().sync.statuses }
  private val size get() = app.resources.configuration.screenWidthDp
  private val originalZone = TimeZone.getDefault()

  init {
    // Il manifest dell'APK di :wear non include l'host dei test Compose. Registralo solo nella sandbox.
    val host = ComponentName(app, ComponentActivity::class.java)
    shadowOf(app.packageManager).addActivityIfNotPresent(host).theme = R.style.Theme_ClassevivaWear
  }

  @Test
  @Config(qualifiers = "it-rIT-w192dp-h192dp-round-watch-xhdpi")
  fun round192() = captureWatch(192)

  @Test
  @Config(qualifiers = "it-rIT-w227dp-h227dp-round-watch-xhdpi")
  fun round227() = captureWatch(227)

  @Test
  @Config(qualifiers = "it-rIT-w192dp-h192dp-round-watch-xhdpi")
  fun tiles192() = captureTiles()

  @Test
  @Config(qualifiers = "it-rIT-w227dp-h227dp-round-watch-xhdpi")
  fun tiles227() = captureTiles()

  @After fun reset() {
    TimeZone.setDefault(originalZone)
    (SchoolWearKeys.All + SchoolWearKeys.Sync).forEach(store::remove)
  }

  // TimeText legge l'ora di sistema. Allinea solo l'ora locale di questa prova ai dati fittizi.
  private fun localTime(hour: Int) {
    val offset = (hour * 60 + 24) * 60_000 - (System.currentTimeMillis() % 86_400_000L).toInt()
    TimeZone.setDefault(SimpleTimeZone(offset, java.time.ZoneOffset.ofTotalSeconds(offset / 1000).id))
  }

  private data class Screen(val name: String, val route: WearRoute, val scale: Float, val ambient: Boolean, val lowBit: Boolean)

  private fun captureWatch(dp: Int) {
    check(app.resources.configuration.isScreenRound && size == dp && app.resources.displayMetrics.density == 2f)
    reset()
    localTime(10)
    val installer = WatchSelfInstaller(
      app,
      WatchInstallerConfig(WatchDeliveryPaths.under(SchoolWearDelivery.PathPrefix), SchoolWearDelivery.WatchApkMarker),
    )
    // Aspetta il ripristino iniziale. Il flusso di sola lettura non ha un produttore finto pubblico.
    runBlocking { installer.launch {}.join() }
    val updates = ReflectionHelpers.getField<MutableStateFlow<WatchInstallStatus?>>(installer, "_status")
    var screen by mutableStateOf<Screen?>(null)
    var opening by mutableStateOf(0L)
    WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
    compose.setContent {
      screen?.let { scene ->
        key(scene.name) {
          CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, scene.scale),
            LocalFluidWearAmbient provides FluidAmbientState.preview(scene.ambient, scene.ambient, scene.lowBit),
          ) {
            FluidWearTheme(brand = ClassevivaWearBrand) {
              WearApp(bridge, installer, scene.route, opening, onNavigate = {})
            }
          }
        }
      }
    }

    fun shot(name: String, route: WearRoute = WearRoute.Home, scale: Float = 1f, ambient: Boolean = false, index: Int? = null, lowBit: Boolean = false) {
      compose.runOnIdle { screen = Screen(name, route, scale, ambient, lowBit) }
      compose.waitForIdle()
      if (index != null) scroll(index)
      compose.mainClock.advanceTimeBy(600)
      save(name, captureWindow())
    }

    runBlocking { bridge.setShowGrades(true) }
    shot("primo-avvio")
    shot("primo-avvio-130", scale = 1.3f)
    fun preview(name: String, resource: Int) {
      val image = Bitmap.createBitmap(size * 2, size * 2, Bitmap.Config.ARGB_8888)
      checkNotNull(app.getDrawable(resource)).apply {
        setBounds(0, 0, image.width, image.height)
        draw(Canvas(image))
      }
      save("tile-anteprima-$name", image)
    }
    preview("lezione", R.drawable.ic_wear_lesson_preview)
    preview("compiti", R.drawable.ic_wear_tasks_preview)
    val now = bridge.sync.now()
    val live = schoolDay(now)
    live.forEach(store::put)
    shot("home")
    compose.onNode(hasText("Fino alle 11:00") and hasText("Matematica") and hasText("Aula 12")).assertIsDisplayed()
    compose.onNodeWithText("Orario").assertHeightIsAtLeast(48.dp)
    // Stessa composizione, senza ricreare l’app fra navigazione, ambient e ritorno.
    fun move(route: WearRoute, ambient: Boolean = false) {
      compose.runOnIdle { screen = screen!!.copy(route = route, ambient = ambient) }
      compose.waitForIdle()
      compose.mainClock.advanceTimeBy(600)
    }
    scroll(5)
    compose.onNodeWithText("Bacheca").assertIsDisplayed()
    move(WearRoute.Tasks)
    scroll(4)
    move(WearRoute.Tasks, ambient = true)
    move(WearRoute.Tasks)
    compose.onNodeWithText("Leggere il capitolo 6").assertIsDisplayed()
    move(WearRoute.Home)
    compose.onNodeWithText("Bacheca").assertIsDisplayed()
    save("home-ritorno", captureWindow())
    shot("home-130", scale = 1.3f)
    shot("ambient", ambient = true)
    shot("ambient-pochi-colori", ambient = true, lowBit = true, scale = 1.3f)
    shot("orario", WearRoute.Schedule)
    compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true) and hasText("Matematica")).assertIsDisplayed()
    compose.onNode(hasText("Storia dell’arte") and SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected)).assertExists()
    scroll(0)
    move(WearRoute.Schedule, ambient = true)
    move(WearRoute.Schedule)
    compose.onNodeWithText("Oggi").assertIsDisplayed()
    compose.runOnIdle { opening++ }
    compose.waitForIdle()
    compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true) and hasText("Matematica")).assertIsDisplayed()
    shot("orario-130", WearRoute.Schedule, 1.3f)
    shot("compiti", WearRoute.Tasks)
    shot("compiti-130", WearRoute.Tasks, 1.3f)
    val homework = SemanticsMatcher("Segna come fatto") {
      it.config.getOrNull(SemanticsActions.OnClick)?.label == "Segna come fatto"
    } and hasText("Domani · Matematica") and
      hasText("Sistemi lineari, es. 14–18 a pag. 127") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
    compose.onNode(homework).assertIsDisplayed().assertIsOff().assertHeightIsAtLeast(48.dp)
    shot("compiti-lungo", WearRoute.Tasks, index = 5)
    shot("compiti-lungo-130", WearRoute.Tasks, 1.3f, index = 5)
    compose.onNodeWithText("Porta in classe anche la mappa dei personaggi.", substring = true).assertExists()
    scroll(6)
    compose.mainClock.advanceTimeBy(600)
    save("compiti-fine-130", captureWindow())
    shot("bacheca", WearRoute.Noticeboard)
    compose.onNodeWithText("Rispondi sul telefono").assertIsDisplayed()
    compose.onNodeWithText("Autorizzazione per la gita a Firenze").assertIsDisplayed()
    shot("bacheca-titoli", WearRoute.Noticeboard, index = 2)
    shot("bacheca-130", WearRoute.Noticeboard, 1.3f)
    shot("voti", WearRoute.Grades)
    compose.onNodeWithText("8½").assertIsDisplayed()
    shot("voti-130", WearRoute.Grades, 1.3f)
    shot("home-menu", index = 2)
    shot("home-verifica", index = 3)
    shot("home-bacheca", index = 5)
    shot("home-assenze", index = 6)
    shot("home-aggiorna", index = 8)
    shot("home-impostazioni", index = 9)
    val updatesSwitch = hasText("Aggiornamenti automatici") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
    shot("home-automatici", index = 11)
    compose.onNode(updatesSwitch).assertIsDisplayed().assertIsOn().assertHeightIsAtLeast(48.dp).performClick()
    compose.waitForIdle()
    check(!installer.autoUpdate)
    shot("home-manuale", index = 11)
    compose.onNode(updatesSwitch).assertIsOff()
    shot("home-automatici-130", scale = 1.3f, index = 11)
    installer.autoUpdate = true
    shot("orario-ora", WearRoute.Schedule, index = 3)
    shot("compiti-fatti", WearRoute.Tasks, index = 4)
    shot("voti-elenco", WearRoute.Grades, index = 3)
    shot("voti-estesi", WearRoute.Grades, 1.3f, index = 4)
    shot("voti-decimali", WearRoute.Grades, 1.3f, index = 3)
    shot("compiti-verifica", WearRoute.Tasks, index = 2)

    // La conferma Android è esterna. Nell'app tutte le fasi sono la seconda riga della Home.
    fun update(name: String, phase: String, reason: String? = null) {
      updates.value = WatchInstallStatus(phase, 2026121551L, "8.0.1", progress = 0.62f, reason = reason)
      if (phase == WatchInstallPhase.AwaitingConfirmation) shot("aggiorna-home")
      shot("aggiorna-$name", index = 1)
    }
    update("attesa", WatchInstallPhase.Accept)
    update("ricezione", WatchInstallPhase.Receiving)
    update("installazione", WatchInstallPhase.Installing)
    update("conferma", WatchInstallPhase.AwaitingConfirmation)
    update("errore", WatchInstallPhase.Failed, "transfer-timeout")
    // Solo nel file system dell'app Robolectric. canRetry richiede un file e un codice versione.
    val ready = File(app.filesDir, "watch-delivery/ready.apk")
    ready.parentFile!!.mkdirs()
    val prefs = app.getSharedPreferences("watch_delivery_watch", Context.MODE_PRIVATE)
    check(ready.createNewFile())
    try {
      prefs.edit().putLong("ready_code", 2026121551L).apply()
      check(installer.canRetry)
      update("riprova", WatchInstallPhase.Failed, "install-aborted")
    } finally {
      ready.delete()
      prefs.edit().remove("ready_code").apply()
    }
    updates.value = null

    reset()
    localTime(11)
    schoolDay(now - 3_600_000L).forEach(store::put)
    shot("scaduto")
    compose.onNodeWithText("Riprova").assertIsDisplayed()
    compose.onNodeWithText("Fino alle 11:00").assertDoesNotExist()
    shot("orario-scaduto", WearRoute.Schedule)
    shot("scaduto-130", scale = 1.3f)
    shot("ambient-scaduto", ambient = true)
    reset()
    localTime(10)
    schoolDay(now, tomorrow = true).forEach(store::put)
    shot("home-domani")
    shot("orario-domani", WearRoute.Schedule)
    reset()
    schoolDay(now, empty = true).forEach(store::put)
    shot("vuota")
    shot("orario-vuoto", WearRoute.Schedule)
    shot("compiti-vuoti", WearRoute.Tasks)
    shot("voti-vuoti", WearRoute.Grades)
    shot("bacheca-vuota", WearRoute.Noticeboard)
    reset()
    store.put(FluidWearStatus(SchoolWearKeys.Noticeboard, "Bacheca", "1", "1 circolare", updatedAtMillis = now))
    store.put(FluidWearStatus(SchoolWearKeys.Requests, "Richieste", "0",
      SchoolWearCodec.encodeNoticeboard(WearNoticeboardPayload(unread = 1)), updatedAtMillis = now))
    shot("bacheca-lettura", WearRoute.Noticeboard)
    compose.onNodeWithText("1 circolare da leggere", substring = true).assertIsDisplayed()
    compose.onNodeWithText("Apri sul telefono", substring = true).assertIsDisplayed()
    // Il telefono ritira tutte le chiavi al logout.
    reset()
    store.put(FluidWearStatus(SchoolWearKeys.Sync, "", "", SchoolWearCodec.encodeSync(WearSyncPayload(signedOut = true)), updatedAtMillis = now))
    shot("logout")
    shot("logout-130", scale = 1.3f)
    compose.onNodeWithText("Accedi nell’app sul telefono").assertIsDisplayed()

    reset()
    localTime(10)
    live.forEach(store::put)
    shot("home-interruttore-130", scale = 1.3f, index = 9)
    val switch = hasText("Mostra i voti sull’orologio") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
    compose.onNode(switch).assertExists().assertIsDisplayed().assertIsOn().assertHeightIsAtLeast(48.dp).performClick()
    compose.waitUntil(5_000) { bridge.loaded?.showGrades?.value == false }
    shot("home-nascosti", index = 4)
    compose.onNodeWithText("Media 7,25", substring = true).assertDoesNotExist()
    shot("voti-nascosti", WearRoute.Grades)
    compose.onNodeWithText("7,25").assertDoesNotExist()
    compose.onNodeWithText("Italiano").assertDoesNotExist()
    compose.onNode(switch).assertIsOff().performClick()
    compose.waitUntil(5_000) { bridge.loaded?.showGrades?.value == true }
  }

  private fun scroll(index: Int) {
    val list = hasScrollToIndexAction()
    if (compose.onAllNodes(list).fetchSemanticsNodes().isNotEmpty()) {
      compose.onNode(list).performScrollToIndex(index)
    } else {
      // Le versioni di TransformingLazyColumn senza ScrollToIndex si scorrono col dito.
      repeat(if (index == 6) 3 else 1) {
        compose.onRoot().performTouchInput {
          swipeUp(startY = height * 0.85f, endY = height * 0.25f, durationMillis = 600)
        }
        compose.waitForIdle()
      }
    }
  }

  private var usePixelCopy = false

  private fun captureWindow(): Bitmap {
    if (!usePixelCopy) {
      try {
        return compose.onRoot().captureToImage().asAndroidBitmap()
      } catch (_: ComposeTimeoutException) {
        // Su Robolectric il callback di forceRedraw può restare in attesa sul looper del test.
        // Copia direttamente la finestra già composta, come nelle prove native dell'engine.
        usePixelCopy = true
      }
    }
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var status = PixelCopy.ERROR_UNKNOWN
    compose.runOnIdle {
      PixelCopy.request(window, bitmap, { status = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    check(status == PixelCopy.SUCCESS) { "PixelCopy: $status" }
    return bitmap
  }

  private fun schoolDay(now: Long, empty: Boolean = false, tomorrow: Boolean = false): List<FluidWearStatus> {
    val end = now + 36 * 60_000L
    val date = java.time.LocalDate.now()
    val schedule = if (empty) WearSchedulePayload("Oggi") else WearSchedulePayload(
      dayLabel = "Oggi",
      lessons = listOf(
        WearLessonEntry("08:00", "09:00", "Italiano", "Aula 12"),
        WearLessonEntry("09:00", "10:00", "Scienze naturali", "Laboratorio 2"),
        WearLessonEntry("10:00", "11:00", "Matematica", "Aula 12", live = true),
        WearLessonEntry("11:00", "12:00", "Storia dell’arte", "Aula 5"),
        WearLessonEntry("12:00", "13:00", "Inglese", "Aula 12"),
      ),
      currentLessonStartMillis = end - 3_600_000L,
      currentLessonEndMillis = end,
      date = (if (tomorrow) date.plusDays(1) else date).toString(),
    )
    val tasks = if (empty) WearTasksPayload() else WearTasksPayload(
      listOf(
        WearTaskEntry("1", "Sistemi lineari, es. 14–18 a pag. 127", "Matematica", date.plusDays(1).toString(), canMarkDone = true),
        WearTaskEntry("2", "Verifica sul Risorgimento", "Storia", date.plusDays(2).toString(), WearTaskKind.ASSESSMENT),
        WearTaskEntry("3", "Uscita al museo", null, date.plusDays(3).toString(), WearTaskKind.EVENT),
        WearTaskEntry("4", "Leggere il capitolo 6", "Italiano", date.plusDays(3).toString(), done = true, canMarkDone = true),
        WearTaskEntry("5", "Leggi le pagine 120–128 e completa gli esercizi 4, 5 e 6 sul quaderno. " +
          "Per ogni risposta riporta una frase del testo e indica la pagina. Porta in classe anche la mappa dei personaggi.",
          "Italiano", date.plusDays(4).toString(), canMarkDone = true),
      ),
      scope = WearScope("demo", "2026-2027"),
      counts = listOf(
        WearDueCounts(date.toString(), totalHomework = 2),
        WearDueCounts(date.plusDays(1).toString(), homework = 1, totalHomework = 1),
        WearDueCounts(date.plusDays(2).toString(), assessments = 1),
        WearDueCounts(date.plusDays(3).toString(), events = 1),
        WearDueCounts(date.plusDays(4).toString(), homework = 1, totalHomework = 1),
      ),
    )
    val grades = if (empty) WearGradesPayload() else WearGradesPayload(
      overallAverage = 7.25,
      periodLabel = "Primo quadrimestre",
      grades = listOf(
        WearGradeEntry("Italiano", "8½", 8.5, "2026-12-14", "Orale"),
        WearGradeEntry("Matematica", "5½", 5.5, "2026-12-11", "Scritto"),
        WearGradeEntry("Inglese", "8,25", 8.25, "2026-12-10", "Orale"),
        WearGradeEntry("Scienze naturali", "Ottimo", null, "2026-12-09", "Pratico"),
      ),
    )
    fun status(key: String, title: String, value: String, detail: String) =
      FluidWearStatus(key, title, value, detail, updatedAtMillis = now)
    val average = if (empty) "—" else "7,25"
    return listOf(
      if (empty) status(SchoolWearKeys.Lesson, "Orario", "—", "Nessuna lezione")
      else status(SchoolWearKeys.Lesson, "Matematica", "11:00", "Aula 12 · fino alle 11:00")
        .copy(progress = 0.4f, staleAfterMillis = end),
      if (empty) status(SchoolWearKeys.NextUp, "Compiti", "0", "Tutto fatto")
      else status(SchoolWearKeys.NextUp, "Compito", "Domani", "Matematica · Sistemi lineari, es. 14–18 a pag. 127"),
      status(SchoolWearKeys.Noticeboard, "Bacheca", if (empty) "0" else "1", if (empty) "Tutto letto" else "1 circolare"),
      status(SchoolWearKeys.Absences, "Assenze", if (empty) "0" else "1", ""),
      status(SchoolWearKeys.Requests, "Richieste", if (empty) "0" else "2", SchoolWearCodec.encodeNoticeboard(
        if (empty) WearNoticeboardPayload() else WearNoticeboardPayload(1, 1, 1,
          listOf("Autorizzazione per la gita a Firenze", "Assemblea di classe del 18 dicembre")),
      )),
      status(SchoolWearKeys.Average, "Media", average, if (empty) "Nessun voto" else "4 voti"),
      status(SchoolWearKeys.TodaySchedule, "Oggi", schedule.lessons.size.toString(), SchoolWearCodec.encodeSchedule(schedule))
        .copy(staleAfterMillis = end),
      status(SchoolWearKeys.OpenTasks, "Compiti", if (empty) "0" else "3", SchoolWearCodec.encodeTasks(tasks)),
      status(SchoolWearKeys.RecentGrades, "Voti", average, SchoolWearCodec.encodeGrades(grades)),
    )
  }

  private fun captureTiles() {
    // AGP può lasciare fuori dall'APK di un modulo applicazione le risorse solo test del renderer.
    // In quel caso non confondere la preview vettoriale con una Tile disegnata da ProtoLayout.
    assumeTrue("Mancano le risorse di ProtoLayout Renderer nell'APK di prova", try {
      Class.forName("androidx.wear.protolayout.renderer.R\$style")
      true
    } catch (_: ClassNotFoundException) {
      false
    })
    reset()
    localTime(10)
    tile("tile-attesa", LessonTileService())
    val now = bridge.sync.now()
    schoolDay(now).forEach(store::put)
    tile("tile-lezione", LessonTileService())
    tile("tile-compiti", OverviewTileService())
    tile("tile-compiti-130", OverviewTileService(), scale = 1.3f)
    if (size == 192) {
      tile("tile-lezione", LessonTileService(), round = false)
      tile("tile-compiti", OverviewTileService(), round = false)
    }
    reset()
    localTime(11)
    schoolDay(now - 3_600_000L).forEach(store::put)
    tile("tile-scaduta", LessonTileService())
    reset()
    localTime(10)
    schoolDay(now, empty = true).forEach(store::put)
    tile("tile-lezione-vuota", LessonTileService())
    tile("tile-compiti-vuota", OverviewTileService())
    reset()
    schoolDay(now, tomorrow = true).forEach(store::put)
    tile("tile-domani", LessonTileService())
    reset()
    store.put(FluidWearStatus(SchoolWearKeys.Sync, "", "", SchoolWearCodec.encodeSync(WearSyncPayload(signedOut = true)), updatedAtMillis = now))
    tile("tile-logout", LessonTileService())
  }

  private fun tile(name: String, service: TileService, round: Boolean = true, scale: Float = 1f) {
    val device = DeviceParametersBuilders.DeviceParameters.Builder()
      .setScreenWidthDp(size).setScreenHeightDp(size).setScreenDensity(2f).setFontScale(scale)
      .setScreenShape(if (round) DeviceParametersBuilders.SCREEN_SHAPE_ROUND else DeviceParametersBuilders.SCREEN_SHAPE_RECT)
      .setDevicePlatform(DeviceParametersBuilders.DEVICE_PLATFORM_WEAR_OS)
      .setRendererSchemaVersion(VersionBuilders.VersionInfo.Builder().setMajor(1).setMinor(500).build())
      .build()
    val request = RequestBuilders.TileRequest.Builder().setDeviceConfiguration(device).build()
    val tile = TestTileClient(service) { it.run() }.requestTile(request).awaitLayout()
    val layout = checkNotNull(tile.tileTimeline!!.timelineEntries.single().layout)
    val parent = FrameLayout(app)
    val renderer = TileRenderer(app, { it.run() }, {})
    val resources = ResourceBuilders.Resources.Builder().setVersion("1").build()
    checkNotNull(renderer.inflateAsync(layout, resources, parent).awaitLayout())
    val px = size * 2
    val spec = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)
    parent.measure(spec, spec)
    parent.layout(0, 0, px, px)
    val image = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    parent.draw(Canvas(image).apply { drawColor(Color.BLACK) })
    if (round) save(name, image)
    if (size == 192 && name in listOf("tile-lezione", "tile-compiti")) {
      val folder = if (round) "drawable-round-nodpi" else "drawable-nodpi"
      val section = if (name == "tile-lezione") "lesson" else "tasks"
      val directory = File("build/outputs/wear-previews/$folder").apply { mkdirs() }
      writePreview(image, File(directory, "ic_wear_${section}_preview.png"))
    }
  }

  /** Limita la tavolozza delle anteprime per dar modo ad AAPT di comprimerle senza ridurre la risoluzione. */
  private fun writePreview(bitmap: Bitmap, file: File) {
    val side = bitmap.width
    val pixels = IntArray(side * side)
    bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
    val colors = pixels.asIterable().groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
    val palette = colors.take(256).map { it.key }
    fun square(x: Int) = x * x
    val replacements = colors.drop(256).associate { (color, _) ->
      color to palette.minBy { other ->
        square(Color.red(color) - Color.red(other)) + square(Color.green(color) - Color.green(other)) +
          square(Color.blue(color) - Color.blue(other))
      }
    }
    for (i in pixels.indices) pixels[i] = replacements[pixels[i]] ?: pixels[i]
    bitmap.setPixels(pixels, 0, side, 0, 0, side, side)
    file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
  }

  private fun <T> Future<T>.awaitLayout(): T {
    compose.waitUntil(10_000) {
      shadowOf(Looper.getMainLooper()).idle()
      isDone
    }
    return get(1, TimeUnit.SECONDS)
  }

  private fun save(name: String, source: Bitmap) {
    val px = size * 2
    check(source.width == px && source.height == px) { "$name: ${source.width}×${source.height}, attesi $px×$px" }
    // PixelCopy restituisce il rettangolo della finestra. Solo la parte dentro la ghiera è visibile.
    val round = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    val outside = Color.rgb(37, 38, 42)
    Canvas(round).apply { drawColor(outside) }.drawCircle(px / 2f, px / 2f, px / 2f, paint)
    check(round.getPixel(0, 0) == outside && round.getPixel(px - 1, px - 1) == outside)
    check((0 until px step 4).any { y ->
      (0 until px step 4).any { x -> Color.green(round.getPixel(x, y)) > 96 }
    }) { "Cattura vuota: $name" }
    val directory = File("build/outputs/wear-screens").apply { mkdirs() }
    File(directory, "$name-$size.png").outputStream().use { check(round.compress(Bitmap.CompressFormat.PNG, 100, it)) }
  }
}
