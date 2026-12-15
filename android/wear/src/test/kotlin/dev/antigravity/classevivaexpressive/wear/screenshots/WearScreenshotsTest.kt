package dev.antigravity.classevivaexpressive.wear.screenshots

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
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
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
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
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradeEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearScope
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSyncPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradesPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearLessonEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchedulePayload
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

  private data class Screen(val name: String, val route: WearRoute, val scale: Float, val ambient: Boolean)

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
    WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
    compose.setContent {
      screen?.let { scene ->
        key(scene.name) {
          CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, scene.scale),
            LocalFluidWearAmbient provides FluidAmbientState.preview(scene.ambient, scene.ambient, scene.ambient),
          ) {
            FluidWearTheme(brand = ClassevivaWearBrand) {
              WearApp(bridge, installer, scene.route, onNavigate = {})
            }
          }
        }
      }
    }

    fun shot(name: String, route: WearRoute = WearRoute.Home, scale: Float = 1f, ambient: Boolean = false, index: Int? = null) {
      compose.runOnIdle { screen = Screen(name, route, scale, ambient) }
      compose.waitForIdle()
      if (index != null) scroll(index)
      compose.mainClock.advanceTimeBy(600)
      save(name, captureWindow())
    }

    shot("primo-avvio")
    val preview = Bitmap.createBitmap(size * 2, size * 2, Bitmap.Config.ARGB_8888)
    checkNotNull(app.getDrawable(R.drawable.ic_wear_tile_preview)).apply {
      setBounds(0, 0, preview.width, preview.height)
      draw(Canvas(preview))
    }
    save("tile-anteprima", preview)
    val now = bridge.sync.now()
    val live = schoolDay(now)
    live.forEach(store::put)
    shot("home")
    shot("home-130", scale = 1.3f)
    shot("ambient", ambient = true)
    shot("orario", WearRoute.Schedule)
    shot("compiti", WearRoute.Tasks)
    shot("voti", WearRoute.Grades)
    shot("home-menu", index = 2)
    shot("home-impostazioni", index = 6)
    installer.autoUpdate = false
    shot("home-manuale", index = 6)
    installer.autoUpdate = true
    shot("orario-ora", WearRoute.Schedule, index = 3)
    shot("compiti-fatti", WearRoute.Tasks, index = 3)
    shot("voti-elenco", WearRoute.Grades, index = 3)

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
    shot("ambient-scaduto", ambient = true)
    reset()
    localTime(10)
    schoolDay(now, empty = true).forEach(store::put)
    shot("vuota")
    shot("orario-vuoto", WearRoute.Schedule)
    shot("compiti-vuoti", WearRoute.Tasks)
    shot("voti-vuoti", WearRoute.Grades)
    // Il telefono ritira tutte le chiavi al logout.
    reset()
    store.put(FluidWearStatus(SchoolWearKeys.Sync, "", "", SchoolWearCodec.encodeSync(WearSyncPayload(signedOut = true)), updatedAtMillis = now))
    shot("logout")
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

  private fun schoolDay(now: Long, empty: Boolean = false): List<FluidWearStatus> {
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
      date = date.toString(),
    )
    val tasks = if (empty) WearTasksPayload() else WearTasksPayload(
      listOf(
        WearTaskEntry("1", "Sistemi lineari, es. 14–18 a pag. 127", "Matematica", date.plusDays(1).toString(), canMarkDone = true),
        WearTaskEntry("2", "Verifica sul Risorgimento", "Storia", date.plusDays(2).toString(), WearTaskKind.ASSESSMENT),
        WearTaskEntry("3", "Uscita al museo", null, date.plusDays(3).toString(), WearTaskKind.EVENT),
        WearTaskEntry("4", "Leggere il capitolo 6", "Italiano", date.plusDays(3).toString(), done = true, canMarkDone = true),
      ),
      scope = WearScope("demo", "2026-2027"),
    )
    val grades = if (empty) WearGradesPayload() else WearGradesPayload(
      overallAverage = 7.25,
      periodLabel = "Primo quadrimestre",
      grades = listOf(
        WearGradeEntry("Italiano", "8½", 8.5, "2026-12-14", "Orale"),
        WearGradeEntry("Matematica", "5½", 5.5, "2026-12-11", "Scritto"),
        WearGradeEntry("Inglese", "7", 7.0, "2026-12-10", "Orale"),
        WearGradeEntry("Scienze naturali", "8", 8.0, "2026-12-09", "Pratico"),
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
    reset()
    localTime(11)
    schoolDay(now - 3_600_000L).forEach(store::put)
    tile("tile-scaduta", LessonTileService())
  }

  private fun tile(name: String, service: TileService) {
    val device = DeviceParametersBuilders.DeviceParameters.Builder()
      .setScreenWidthDp(size).setScreenHeightDp(size).setScreenDensity(2f).setFontScale(1f)
      .setScreenShape(DeviceParametersBuilders.SCREEN_SHAPE_ROUND)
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
    save(name, image)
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
    Canvas(round).apply { drawColor(Color.DKGRAY) }.drawCircle(px / 2f, px / 2f, px / 2f, paint)
    check((0 until px step 4).any { y ->
      (0 until px step 4).any { x -> Color.green(round.getPixel(x, y)) > 96 }
    }) { "Cattura vuota: $name" }
    val directory = File("build/outputs/wear-screens").apply { mkdirs() }
    File(directory, "$name-$size.png").outputStream().use { check(round.compress(Bitmap.CompressFormat.PNG, 100, it)) }
  }
}
