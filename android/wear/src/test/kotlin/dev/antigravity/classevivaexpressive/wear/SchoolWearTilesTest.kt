package dev.antigravity.classevivaexpressive.wear

import android.app.AlarmManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileService
import androidx.wear.tiles.testing.TestTileClient
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearEvents
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearUris
import dev.antigravity.classevivaexpressive.core.domain.wear.WearLessonEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchedulePayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearScope
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskKind
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTasksPayload
import dev.antigravity.fluidengine.wear.sync.FluidWearFormat
import dev.antigravity.fluidengine.wear.sync.FluidWearPaths
import dev.antigravity.fluidengine.wear.sync.FluidWearRouted
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.sync.FluidWearSync
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Le Tile di Classeviva servite davvero da `Material3TileService` (col client di prova di Tiles): prima «Tocca
 * per aggiornare», poi lo stato che il ponte ha tenuto (materia, orario, aula), «Orario da aggiornare» quando è vecchio, e il tocco
 * e il tasto «Apri» che lanciano [MainActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SchoolWearTilesTest {

  private val app = RuntimeEnvironment.getApplication()
  private val sync: FluidWearSync get() = WatchArchive.get(app).sync

  /** Il ponte è uno per processo e sopravvive fra le prove: si parte sempre senza stati. */
  @Before
  fun clearStatuses() {
    SchoolWearKeys.All.forEach { sync.statuses.remove(it) }
  }

  private fun publish(status: FluidWearStatus) {
    val routed = sync.route(FluidWearPaths.status(status.key), FluidWearFormat.encode(status))
    assertTrue("stato tenuto: $routed", routed is FluidWearRouted.StatusChanged)
  }

  private fun lessonStatus(now: Long = System.currentTimeMillis(), staleAfter: Long? = null) = FluidWearStatus(
    key = SchoolWearKeys.Lesson,
    title = "Matematica",
    value = "10:00",
    detail = "Aula 3",
    progress = 0.4f,
    updatedAtMillis = now,
    staleAfterMillis = staleAfter,
  )

  @Test
  fun `le Tile chiedono i dati una sola volta prima del primo stato`() {
    val walk = render(LessonTileService())
    render(OverviewTileService())
    assertEquals(1, sync.outbox.deliveries.value.count { it.event.type == SchoolWearEvents.RequestSync })
    assertEquals("Tocca per aggiornare", SchoolStatusTileService.WaitingDetail)
    assertFalse("—" in walk.texts)
    assertTrue("testi: ${walk.texts}", "Lezione" in walk.texts)
    assertTrue("testi: ${walk.texts}", SchoolStatusTileService.WaitingDetail in walk.texts)
    assertTrue("il tasto: ${walk.texts}", SchoolStatusTileService.OpenLabel in walk.texts)
  }

  @Test
  fun `la Tile Lezione mostra materia, orario e aula dello stato del telefono`() {
    publish(lessonStatus())
    val walk = render(LessonTileService())
    assertTrue("testi: ${walk.texts}", "Matematica" in walk.texts)
    assertTrue("testi: ${walk.texts}", "10:00" in walk.texts)
    assertTrue("testi: ${walk.texts}", "Aula 3" in walk.texts)
    assertFalse(SchoolStatusTileService.WaitingDetail in walk.texts)
  }

  @Test
  fun `uno stato scaduto dice Orario da aggiornare e non mostra il dettaglio`() {
    val now = System.currentTimeMillis()
    publish(lessonStatus(now = now - 60_000, staleAfter = now - 1_000))
    val walk = render(LessonTileService())
    assertTrue("testi: ${walk.texts}", StaleSchedule in walk.texts)
    assertFalse("Aula 3" in walk.texts)
    assertFalse("10:00" in walk.texts)
    assertFalse("—" in walk.texts)
    checkRoutes(walk, WearRoute.Schedule)
  }

  @Test
  fun `il tocco e il tasto Apri lanciano MainActivity, il tocco sulla schermata giusta`() {
    publish(lessonStatus())
    val walk = render(LessonTileService())
    checkRoutes(walk, WearRoute.Schedule)
  }

  @Test
  fun `lo stato puo' chiedere un'altra schermata con openUri`() {
    publish(lessonStatus().copy(openUri = SchoolWearUris.Grades))
    val walk = render(LessonTileService())
    checkRoutes(walk, WearRoute.Schedule, WearRoute.Grades)
  }

  @Test
  fun `la Tile Prossimo impegno passa da Compiti in attesa al prossimo compito`() {
    val waiting = render(OverviewTileService())
    assertTrue("testi: ${waiting.texts}", "Compiti" in waiting.texts)
    assertTrue("testi: ${waiting.texts}", SchoolStatusTileService.WaitingDetail in waiting.texts)
    assertTrue(waiting.launches.any { it.route == SchoolWearUris.Tasks })

    publish(
      FluidWearStatus(
        key = SchoolWearKeys.NextUp,
        title = "Verifica",
        value = "Dom.",
        detail = "Storia · cap. 4",
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
    val walk = render(OverviewTileService())
    assertTrue("testi: ${walk.texts}", "Verifica" in walk.texts && "Domani" in walk.texts && "Storia · cap. 4" in walk.texts)
    checkRoutes(walk, WearRoute.Tasks)
  }

  @Test fun datedTileAndSingleNonWakingAlarmUseTheNextBoundary() {
    val tomorrow = java.time.LocalDate.now().plusDays(1)
    val next = tomorrow.atTime(8, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    val schedule = WearSchedulePayload("Ieri", listOf(WearLessonEntry("08:00", "09:00", "Arte")), date = tomorrow.toString())
    publish(FluidWearStatus(SchoolWearKeys.TodaySchedule, "", "", SchoolWearCodec.encodeSchedule(schedule),
      updatedAtMillis = System.currentTimeMillis()))
    val tile = render(LessonTileService())
    assertTrue("Arte" in tile.texts)
    assertTrue(tile.texts.any { it.trim() == "08:00" })
    assertTrue("Domani alle" in tile.texts)
    val alarm = shadowOf(app.getSystemService(AlarmManager::class.java)!!)
    val archive = WatchArchive.get(app)
    repeat(2) { WatchSurfaces.schedule(app, archive) }
    val scheduled = alarm.scheduledAlarms.single { it.triggerAtMs == next }
    assertEquals(AlarmManager.RTC, scheduled.getType())
    assertEquals(600_000L, scheduled.windowLengthMs)
    assertTrue(scheduled.windowLengthMs != 0L)
    sync.statuses.remove(SchoolWearKeys.TodaySchedule)
    WatchSurfaces.schedule(app, archive)
    assertTrue(alarm.scheduledAlarms.none { it.triggerAtMs == next })
  }

  private fun checkRoutes(walk: Walk, edge: WearRoute, body: WearRoute = edge) {
    val main = ComponentName(app, MainActivity::class.java)
    assertTrue("lanci: ${walk.launches}", walk.launches.all { it.packageName == app.packageName && it.className == main.className })
    @Suppress("DEPRECATION")
    assertTrue("le Tile partono dal sistema", app.packageManager.getActivityInfo(main, 0).exported)
    // Gli extra di ProtoLayout, come arrivano a MainActivity. Il tasto «Apri» si riconosce dal suo id, non dagli extra.
    val (button, rest) = walk.launches.partition { it.id.endsWith("-open") }
    fun opened(launch: Launch): WearRoute {
      val intent = Intent().setComponent(main)
      launch.extras.forEach { (name, value) -> intent.putExtra(name, value) }
      return MainActivity.routeOf(intent)
    }
    assertEquals("il tasto «Apri»: ${walk.launches}", edge, opened(button.single()))
    assertEquals("il resto della Tile: ${walk.launches}", body, opened(rest.single()))
  }

  /** Le Tile disegnate prima della R39 restano sul quadrante finché il sistema non le ridisegna. */
  @Test fun `il tasto Apri delle Tile gia sul quadrante funziona anche dopo l'aggiornamento`() {
    mapOf("Schedule" to WearRoute.Schedule, "Tasks" to WearRoute.Tasks).forEach { (suffix, route) ->
      val old = ComponentName(app.packageName, MainActivity::class.java.name + suffix)
      @Suppress("DEPRECATION")
      val info = app.packageManager.getActivityInfo(old, 0)
      assertTrue(info.exported)
      assertEquals(MainActivity::class.java.name, info.targetActivity)
      assertEquals(route, MainActivity.routeOf(Intent().setComponent(old)))
    }
  }

  @Test fun statiVuotiSenzaTrattino() {
    publish(FluidWearStatus(SchoolWearKeys.OpenTasks, "", "0", SchoolWearCodec.encodeTasks(WearTasksPayload()),
      updatedAtMillis = System.currentTimeMillis()))
    val tile = render(OverviewTileService())
    assertTrue("Niente in scadenza" in tile.texts)
    assertFalse("—" in tile.texts)
    assertEquals("Classeviva Expressive", app.getString(R.string.app_name))
  }

  private fun tasksTile(task: WearTaskEntry): List<String> {
    publish(FluidWearStatus(SchoolWearKeys.OpenTasks, "", "1",
      SchoolWearCodec.encodeTasks(WearTasksPayload(listOf(task), WearScope("s", "y"))), updatedAtMillis = System.currentTimeMillis()))
    return render(OverviewTileService()).texts
  }

  @Test fun laTileCompitiDiceSeEUnaVerificaESeMancaIlTesto() {
    val task = WearTaskEntry("1", "", "Matematica", java.time.LocalDate.now().plusDays(1).toString())
    val blank = tasksTile(task)
    assertTrue("$blank", "Matematica" in blank && "Compito" in blank)
    assertFalse("$blank", blank.any { "·" in it })
    val test = tasksTile(task.copy(title = "Sistemi lineari", kind = WearTaskKind.ASSESSMENT))
    assertTrue("$test", "Matematica" in test && "Verifica: Sistemi lineari" in test)
    val said = tasksTile(task.copy(title = "Verifica sui sistemi", kind = WearTaskKind.ASSESSMENT))
    assertTrue("$said", "Verifica sui sistemi" in said)
    val homework = tasksTile(task.copy(title = "Esercizi a pagina 12"))
    assertTrue("$homework", "Esercizi a pagina 12" in homework)
  }

  @Test fun ancheSenzaDatiApriPortaAllaSezioneDellaTile() {
    checkRoutes(render(LessonTileService()), WearRoute.Schedule)
    checkRoutes(render(OverviewTileService()), WearRoute.Tasks)
    assertEquals(WearRoute.Home, MainActivity.routeOf(Intent(app, MainActivity::class.java)))
  }

  @Test fun anteprimeDistinteNelManifest() {
    @Suppress("DEPRECATION")
    fun preview(type: Class<out TileService>): Int = app.packageManager
      .getServiceInfo(ComponentName(app, type), PackageManager.GET_META_DATA)
      .metaData.getInt("androidx.wear.tiles.PREVIEW")
    val lesson = preview(LessonTileService::class.java)
    val tasks = preview(OverviewTileService::class.java)
    assertTrue(lesson != 0 && tasks != 0 && lesson != tasks)
    for (id in listOf(lesson, tasks)) {
      val preview = checkNotNull(app.getDrawable(id))
      assertEquals(preview.intrinsicHeight, preview.intrinsicWidth)
      assertTrue(preview.intrinsicWidth >= 384)
    }
  }

  @Test fun impegnoConDataLontanaMostraGiornoEMateria() {
    val date = java.time.LocalDate.now().plusDays(5)
    val task = WearTaskEntry("1", "Leggi il capitolo 4", "Italiano", date.toString())
    val payload = WearTasksPayload(listOf(task), scope = WearScope("demo", "anno"))
    publish(FluidWearStatus(SchoolWearKeys.OpenTasks, "", "", SchoolWearCodec.encodeTasks(payload),
      updatedAtMillis = System.currentTimeMillis()))
    val tile = render(OverviewTileService())
    val expected = date.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM"))
    assertTrue(tile.texts.any { it.trim() == expected })
    assertTrue("Italiano" in tile.texts)
    assertTrue(task.title in tile.texts)
    assertTrue(tile.descriptions.any { it.contains("Italiano") && it.contains(expected) && it.contains(task.title) })
    checkRoutes(tile, WearRoute.Tasks)
  }

  // --- Il servizio della Tile, chiesto come lo chiede il sistema ---

  private fun render(service: TileService): Walk {
    // Il client di prova attacca da sé il contesto al servizio: gli si passa un servizio appena costruito.
    val client = TestTileClient(service) { it.run() }
    val device = DeviceParametersBuilders.DeviceParameters.Builder()
      .setScreenWidthDp(225)
      .setScreenHeightDp(225)
      .setScreenDensity(2f)
      .setFontScale(1f)
      .setScreenShape(DeviceParametersBuilders.SCREEN_SHAPE_ROUND)
      .build()
    val request = RequestBuilders.TileRequest.Builder().setDeviceConfiguration(device).build()
    val future = client.requestTile(request)
    // La risposta passa dal filo principale (la coroutine di Material3TileService): lo si fa girare mentre si aspetta.
    val deadline = System.currentTimeMillis() + 10_000
    while (!future.isDone && System.currentTimeMillis() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
    val tile = future.get(1, TimeUnit.SECONDS)
    val root = tile.tileTimeline!!.timelineEntries.single().layout!!.root!!
    return Walk().also { it.visit(root) }
  }

  private data class Launch(val packageName: String?, val className: String?, val id: String, val extras: Map<String, String>) {
    val route get() = extras[MainActivity.ExtraRoute]
  }

  private class Walk {
    val descriptions = ArrayList<String>()
    val texts = ArrayList<String>()
    val launches = ArrayList<Launch>()

    fun visit(element: LayoutElementBuilders.LayoutElement) {
      when (element) {
        is LayoutElementBuilders.Box -> { modifiers(element.modifiers); element.contents.forEach(::visit) }
        is LayoutElementBuilders.Column -> { modifiers(element.modifiers); element.contents.forEach(::visit) }
        is LayoutElementBuilders.Row -> { modifiers(element.modifiers); element.contents.forEach(::visit) }
        is LayoutElementBuilders.Text -> element.text?.value?.let { texts += it }
        is LayoutElementBuilders.Arc -> element.contents.forEach { c ->
          if (c is LayoutElementBuilders.ArcAdapter) c.content?.let(::visit)
        }
        else -> Unit
      }
    }

    private fun modifiers(m: ModifiersBuilders.Modifiers?) {
      m?.semantics?.contentDescription?.value?.let { descriptions += it }
      val action = m?.clickable?.onClick as? ActionBuilders.LaunchAction ?: return
      val activity = action.androidActivity ?: return
      val extras = activity.keyToExtraMapping.mapValues { (it.value as ActionBuilders.AndroidStringExtra).value }
      launches += Launch(activity.packageName, activity.className, m.clickable?.id.orEmpty(), extras)
    }
  }

  @Test
  fun `le superfici da ridisegnare sono le due Tile e le due complicazioni`() {
    assertEquals(listOf(LessonTileService::class.java, OverviewTileService::class.java), WatchSurfaces.Tiles)
    assertEquals(
      listOf(LessonComplicationService::class.java, AverageComplicationService::class.java),
      WatchSurfaces.Complications,
    )
  }
}
