package dev.antigravity.classevivaexpressive.core.assistant.pampai

import android.content.ContentProviderClient
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Binder
import android.os.Bundle
import android.os.Process
import dev.antigravity.classevivaexpressive.core.assistant.db.AssistantConversation
import dev.antigravity.classevivaexpressive.core.assistant.db.AssistantConversationsRepository
import dev.antigravity.classevivaexpressive.core.assistant.db.AssistantMessage
import dev.antigravity.classevivaexpressive.core.assistant.db.MessageRole
import dev.antigravity.classevivaexpressive.core.assistant.db.MessageStatus
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChatImporter
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistClient
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistClientConfig
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHostProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportRole
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportThread
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportThreadResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPolicy
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProgress
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTicket
import dev.antigravity.fluidengine.ai.bridge.assist.InMemoryAiAssistConsentStore
import dev.antigravity.fluidengine.ai.bridge.assist.testing.AiAssistHostFixtures
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkConstructor
import io.mockk.unmockkStatic
import java.io.File
import java.nio.file.Files
import java.util.IdentityHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyAssistantChatMigratorTest {

  private val callerPackage = "dev.antigravity.classevivaexpressive"

  private class StatefulFakeRoom(
    conversations: List<AssistantConversation>,
    messagesByConv: Map<Long, List<AssistantMessage>>,
  ) {
    val convMap = linkedMapOf<Long, AssistantConversation>().apply {
      conversations.forEach { put(it.id, it) }
    }
    val msgMap = linkedMapOf<Long, List<AssistantMessage>>().apply {
      putAll(messagesByConv)
    }
    val deletedIds = mutableListOf<Long>()

    fun asRepository(): AssistantConversationsRepository {
      val repo = mockk<AssistantConversationsRepository>()
      coEvery { repo.listConversations(any()) } answers { convMap.values.toList() }
      coEvery { repo.listMessages(any()) } answers { msgMap[firstArg()].orEmpty() }
      coEvery { repo.delete(any()) } answers {
        val id = firstArg<Long>()
        deletedIds += id
        convMap.remove(id)
        msgMap.remove(id)
      }
      return repo
    }
  }

  private fun authRepo(
    studentId: String = "student-1",
    epochProvider: () -> Long = { 1L },
    sessionFlow: MutableStateFlow<UserSession?> = MutableStateFlow(
      UserSession("tok", studentId, "user", StudentProfile(id = studentId)),
    ),
  ): AuthRepository {
    val auth = mockk<AuthRepository>()
    every { auth.session } returns sessionFlow
    every { auth.authenticationEpoch() } answers { epochProvider() }
    return auth
  }

  private fun gatewayOf(
    onImport: suspend (List<AiAssistImportThread>) -> AiAssistImportResult,
  ): AriaBridgeGateway = object : AriaBridgeGateway {
    override suspend fun check() = AiAssistStatus(ready = true)
    override fun ask(request: AiAssistRequest): Flow<AiAssistProgress> = emptyFlow()
    override suspend fun start(request: AiAssistRequest) = AiAssistStart.Refused(AiAssistError(AiAssistError.Failed))
    override fun observe(ticket: AiAssistTicket): Flow<AiAssistProgress> = emptyFlow()
    override suspend fun cancel(ticket: AiAssistTicket) = false
    override suspend fun importChats(threads: List<AiAssistImportThread>): AiAssistImportResult = onImport(threads)
    override fun consentIntent(page: Boolean, file: Boolean): Intent? = null
    override fun openChatIntent(chatId: String): Intent? = null
    override fun installIntent(): Intent? = null
    override fun openIntent(): Intent? = null
  }

  /**
   * Collega il vero [AiAssistClient] JVM al vero [AiAssistHostProvider] + [AiAssistHost] +
   * [AiAssistPolicy.DEFAULT] + [AiAssistImportProtocol] senza saltare wire, chunking o policy.
   */
  private suspend fun withRealR35Bridge(
    fixtures: AiAssistHostFixtures,
    importerOverride: AiAssistChatImporter? = fixtures.importer,
    sameSignature: Boolean = true,
    block: suspend (AiAssistClient, AiAssistHost) -> Unit,
  ) {
    val host = AiAssistHost(
      executor = fixtures.executor,
      consents = InMemoryAiAssistConsentStore(),
      policy = AiAssistPolicy(),
    )
    val provider = object : AiAssistHostProvider() {
      override fun host(): AiAssistHost = host
      override fun chatImporter(): AiAssistChatImporter? = importerOverride
      override fun compareSignatures(callingUid: Int, ownUid: Int): Int =
        if (sameSignature) PackageManager.SIGNATURE_MATCH else PackageManager.SIGNATURE_NO_MATCH
      override fun packagesForUid(uid: Int): Array<String> = arrayOf(callerPackage)
      override fun labelOf(packageName: String): String = "ClasseViva Expressive"
    }

    val bundleStore = IdentityHashMap<Bundle, MutableMap<String, Any?>>()
    mockkConstructor(Bundle::class)
    mockkStatic(Binder::class)
    mockkStatic(Process::class)
    try {
      every { Binder.getCallingUid() } returns 10_001
      every { Process.myUid() } returns 10_002
      val keySlot = slot<String>()
      val strValSlot = slot<String?>()
      every { anyConstructed<Bundle>().putString(capture(keySlot), captureNullable(strValSlot)) } answers {
        synchronized(bundleStore) {
          bundleStore.getOrPut(self as Bundle) { hashMapOf() }[keySlot.captured] = strValSlot.captured
        }
      }
      val getKeySlot = slot<String>()
      every { anyConstructed<Bundle>().getString(capture(getKeySlot)) } answers {
        synchronized(bundleStore) {
          bundleStore[self as Bundle]?.get(getKeySlot.captured) as? String
        }
      }
      every { anyConstructed<Bundle>().getBinder(any()) } returns null
      every { anyConstructed<Bundle>().get(any()) } answers {
        val k = firstArg<String>()
        synchronized(bundleStore) { bundleStore[self as Bundle]?.get(k) }
      }

      val metaBundle = Bundle().apply { putString("dev.antigravity.fluidengine.ai.ASSIST_HOST", "5") }
      val providerInfo = ProviderInfo().apply {
        packageName = AiAssistClientConfig.PampaiPackage
        authority = "${AiAssistClientConfig.PampaiPackage}.ai.assist"
        applicationInfo = ApplicationInfo().apply { uid = 10_002 }
        metaData = metaBundle
      }
      val pm = mockk<PackageManager>()
      @Suppress("DEPRECATION")
      every { pm.getPackageInfo(AiAssistClientConfig.PampaiPackage, 0) } returns PackageInfo()
      @Suppress("DEPRECATION")
      every { pm.checkSignatures(callerPackage, AiAssistClientConfig.PampaiPackage) } returns PackageManager.SIGNATURE_MATCH
      @Suppress("DEPRECATION")
      every { pm.resolveContentProvider("${AiAssistClientConfig.PampaiPackage}.ai.assist", PackageManager.GET_META_DATA) } returns providerInfo

      val providerClient = mockk<ContentProviderClient>(relaxed = true)
      every { providerClient.call(any(), any(), any()) } answers {
        provider.call(firstArg(), secondArg(), thirdArg())
      }
      val resolver = mockk<ContentResolver>()
      every { resolver.acquireUnstableContentProviderClient("${AiAssistClientConfig.PampaiPackage}.ai.assist") } returns providerClient

      val context = mockk<Context>()
      every { context.applicationContext } returns context
      every { context.packageName } returns callerPackage
      every { context.applicationInfo } returns ApplicationInfo().apply { flags = 0 }
      every { context.packageManager } returns pm
      every { context.contentResolver } returns resolver

      val client = AiAssistClient(context, AiAssistClientConfig(devHostPackage = null, devBuild = false))
      block(client, host)
    } finally {
      unmockkConstructor(Bundle::class)
      unmockkStatic(Binder::class)
      unmockkStatic(Process::class)
    }
  }

  @Test fun realR35ClientEndToEndImportsDeletesFromRoomAndReplaysWithoutDuplication() = runTest {
    val fixtures = AiAssistHostFixtures { _, _ -> }
    val c1 = AssistantConversation(1L, "Media di matematica\n2026", 1_000L, 2_000L)
    val c2 = AssistantConversation(2L, "Verifiche settimana", 3_000L, 4_000L)
    val store = StatefulFakeRoom(
      conversations = listOf(c1, c2),
      messagesByConv = mapOf(
        1L to listOf(
          AssistantMessage(10L, 1L, MessageRole.USER, "  Che media ho in mate?  ", MessageStatus.DONE, 1_000L),
          AssistantMessage(11L, 1L, MessageRole.ASSISTANT, "Hai 7,5 di media.", MessageStatus.DONE, 2_000L),
        ),
        2L to listOf(
          AssistantMessage(20L, 2L, MessageRole.USER, "Ho verifiche?", MessageStatus.DONE, 3_000L),
          AssistantMessage(21L, 2L, MessageRole.ASSISTANT, "Storia giovedì.", MessageStatus.DONE, 4_000L),
        ),
      ),
    )

    withRealR35Bridge(fixtures) { client, _ ->
      val migrator = LegacyAssistantChatMigrator(store.asRepository(), AndroidAriaBridgeGateway(client), authRepo("student-1"))

      val first = migrator.migrateForStudent("student-1")
      assertTrue(first.allTransferred)
      assertEquals(2, first.importedCount)
      assertEquals(0, first.alreadyImportedCount)
      assertEquals(2, first.deletedLocallyCount)
      assertEquals(0, first.remainingCount)
      assertTrue(store.convMap.isEmpty())
      assertEquals(listOf(1L, 2L), store.deletedIds)

      val saved1 = fixtures.importer.get(callerPackage, LegacyAssistantChatMigrator.externalIdFor("student-1", 1L))
      assertNotNull(saved1)
      assertEquals("Media di matematica 2026", saved1!!.title)
      // Preserva gli spazi originali nel testo valido (nessun trim distruttivo).
      assertEquals("  Che media ho in mate?  ", saved1.turns[0].text)
      assertEquals(AiAssistImportRole.User, saved1.turns[0].role)
      assertEquals(AiAssistImportRole.Assistant, saved1.turns[1].role)

      // Con Room effettivamente svuotato, un secondo avvio trova 0 chat e non invia nulla.
      val second = migrator.migrateForStudent("student-1")
      assertTrue(second.allTransferred)
      assertEquals(0, second.totalFound)

      // Anche se una conversazione sopravvivesse (crash prima della delete locale), il replay
      // via protocollo R35 conferma con AlreadyImported e la pulisce senza duplicare turni.
      store.convMap[1L] = c1
      store.msgMap[1L] = listOf(
        AssistantMessage(10L, 1L, MessageRole.USER, "  Che media ho in mate?  ", MessageStatus.DONE, 1_000L),
        AssistantMessage(11L, 1L, MessageRole.ASSISTANT, "Hai 7,5 di media.", MessageStatus.DONE, 2_000L),
      )
      val replay = migrator.migrateForStudent("student-1")
      assertTrue(replay.allTransferred)
      assertEquals(0, replay.importedCount)
      assertEquals(1, replay.alreadyImportedCount)
      assertEquals(1, replay.deletedLocallyCount)
      assertTrue(store.convMap.isEmpty())
      assertEquals(2, fixtures.importer.get(callerPackage, saved1.externalId)!!.turns.size)
    }
  }

  @Test fun threadWith4097TurnsIsNeverTruncatedSentOrDeleted() = runTest {
    val cLarge = AssistantConversation(99L, "Lunghissima", 10L, 5_000L)
    val cSmall = AssistantConversation(100L, "Normale", 10L, 20L)
    val turns4097 = (1..4097).map { i ->
      AssistantMessage(i.toLong(), 99L, if (i % 2 == 1) MessageRole.USER else MessageRole.ASSISTANT, "T$i", MessageStatus.DONE, i.toLong())
    }
    val store = StatefulFakeRoom(
      conversations = listOf(cLarge, cSmall),
      messagesByConv = mapOf(
        99L to turns4097,
        100L to listOf(AssistantMessage(5000L, 100L, MessageRole.USER, "Ciao", MessageStatus.DONE, 20L)),
      ),
    )

    val sentExternalIds = mutableListOf<String>()
    val gateway = gatewayOf { threads ->
      sentExternalIds += threads.map { it.externalId }
      AiAssistImportResult(threads.map { AiAssistImportThreadResult(it.externalId, AiAssistImportStatus.Imported) })
    }

    val builtLarge = LegacyAssistantChatMigrator.buildImportThread("s1", cLarge, turns4097)
    assertTrue(builtLarge is LegacyThreadBuildResult.TooLarge)

    val summary = LegacyAssistantChatMigrator(store.asRepository(), gateway, authRepo("s1")).migrateForStudent("s1")
    assertFalse(summary.allTransferred)
    assertEquals(1, summary.oversizedCount)
    assertEquals(1, summary.importedCount)
    assertEquals(1, summary.deletedLocallyCount)
    assertEquals(1, summary.remainingCount)
    assertEquals(AiAssistError.TooLarge, summary.firstThreadError?.code)
    assertEquals(listOf(LegacyAssistantChatMigrator.externalIdFor("s1", 100L)), sentExternalIds)
    // La chat da 4.097 turni resta intatta in Room!
    assertTrue(store.convMap.containsKey(99L))
    assertFalse(store.convMap.containsKey(100L))
  }

  @Test fun sessionChangeBeforeTransferOrBeforeLocalDeleteAbortsSafely() = runTest {
    val c1 = AssistantConversation(1L, "Chat A", 10L, 20L)
    val store = StatefulFakeRoom(
      conversations = listOf(c1),
      messagesByConv = mapOf(
        1L to listOf(AssistantMessage(10L, 1L, MessageRole.USER, "Ciao", MessageStatus.DONE, 10L)),
      ),
    )
    val sessionFlow = MutableStateFlow<UserSession?>(
      UserSession("tok", "student-A", "userA", StudentProfile(id = "student-A")),
    )
    var currentEpoch = 1L
    val auth = authRepo("student-A", epochProvider = { currentEpoch }, sessionFlow = sessionFlow)

    // Caso 1: cambio sessione PRIMA di chiamare importChats -> nessuna chiamata al ponte, nessuna delete.
    var importCalls = 0
    val gateway1 = gatewayOf { threads ->
      importCalls++
      AiAssistImportResult(threads.map { AiAssistImportThreadResult(it.externalId, AiAssistImportStatus.Imported) })
    }
    currentEpoch = 2L
    val abortedBefore = LegacyAssistantChatMigrator(store.asRepository(), gateway1, auth)
      .migrateForStudent("student-A", expectedAuthEpoch = 1L)
    assertTrue(abortedBefore.abortedBySessionChange)
    assertEquals(0, importCalls)
    assertTrue(store.convMap.containsKey(1L))

    // Caso 2: cambio sessione MENTRE importChats e' in volo -> nessuna delete locale della vecchia sessione.
    val gateway2 = gatewayOf { threads ->
      currentEpoch = 3L
      sessionFlow.value = UserSession("tok2", "student-B", "userB", StudentProfile(id = "student-B"))
      AiAssistImportResult(threads.map { AiAssistImportThreadResult(it.externalId, AiAssistImportStatus.Imported) })
    }
    val abortedAfter = LegacyAssistantChatMigrator(store.asRepository(), gateway2, auth)
      .migrateForStudent("student-A", expectedAuthEpoch = 2L)
    assertTrue(abortedAfter.abortedBySessionChange)
    assertEquals(0, abortedAfter.deletedLocallyCount)
    assertTrue(store.convMap.containsKey(1L))
  }

  @Test fun perThreadErrorsAndEmptyConversationsAreReportedDistinctly() = runTest {
    val cEmpty = AssistantConversation(1L, "Vuota", 10L, 20L)
    val cDenied = AssistantConversation(2L, "Negata", 30L, 40L)
    val cOk = AssistantConversation(3L, "Ok", 50L, 60L)
    val store = StatefulFakeRoom(
      conversations = listOf(cEmpty, cDenied, cOk),
      messagesByConv = mapOf(
        1L to listOf(AssistantMessage(10L, 1L, MessageRole.ASSISTANT, "   \u0000  ", MessageStatus.FAILED, 10L)),
        2L to listOf(AssistantMessage(20L, 2L, MessageRole.USER, "Domanda 2", MessageStatus.DONE, 30L)),
        3L to listOf(AssistantMessage(30L, 3L, MessageRole.USER, "Domanda 3", MessageStatus.DONE, 50L)),
      ),
    )

    val gateway = gatewayOf { threads ->
      AiAssistImportResult(
        threads.map { thread ->
          if (thread.externalId.endsWith(":2")) {
            AiAssistImportThreadResult(thread.externalId, AiAssistImportStatus.Rejected, AiAssistError(AiAssistError.NotAuthorized))
          } else {
            AiAssistImportThreadResult(thread.externalId, AiAssistImportStatus.Imported)
          }
        },
      )
    }

    val summary = LegacyAssistantChatMigrator(store.asRepository(), gateway, authRepo("s1")).migrateForStudent("s1")
    assertFalse(summary.allTransferred)
    assertEquals(1, summary.skippedEmptyCount)
    assertEquals(2, summary.transferableCount)
    assertEquals(1, summary.importedCount)
    assertEquals(1, summary.deletedLocallyCount)
    // remainingCount conta solo le conversazioni trasferibili non confermate (non quella vuota!).
    assertEquals(1, summary.remainingCount)
    assertEquals(AiAssistError.NotAuthorized, summary.firstThreadError?.code)
    assertTrue(store.convMap.containsKey(2L))
    assertFalse(store.convMap.containsKey(3L))
  }

  @Test fun splitPreservesExactCharactersAcrossBoundaryAndTrailingWhitespace() {
    val longText = "  " + "a".repeat(16 * 1024 - 3) + "🌿" + "fine   "
    val thread = requireNotNull(
      LegacyAssistantChatMigrator.toImportThread(
        studentId = "s1",
        conversation = AssistantConversation(9L, "  \n\t  ", 500L, 100L),
        messages = listOf(
          AssistantMessage(1L, 9L, MessageRole.USER, "Domanda", MessageStatus.DONE, 500L),
          AssistantMessage(2L, 9L, MessageRole.ASSISTANT, longText, MessageStatus.DONE, 600L),
        ),
      ),
    )
    assertEquals("Conversazione", thread.title)
    assertEquals(500L, thread.createdAtMillis)
    assertEquals(600L, thread.updatedAtMillis)
    assertEquals(3, thread.turns.size)
    assertEquals(longText, thread.turns[1].text + thread.turns[2].text)
    assertTrue(thread.turns.all { it.text.isNotBlank() && it.text.length <= 16 * 1024 })
    assertTrue(thread.turns.all { runCatching { it.text.encodeToByteArray(throwOnInvalidSequence = true) }.isSuccess })

    // Testo con coda finale di soli spazi oltre il confine 16 KB: non perde ne' taglia gli spazi.
    val trailingSpacesText = "x".repeat(16 * 1024) + "   "
    val split = LegacyAssistantChatMigrator.splitPreservingAllText(trailingSpacesText, 16 * 1024)
    assertNotNull(split)
    assertEquals(trailingSpacesText, split!!.joinToString(""))
    assertTrue(split.all { it.isNotBlank() && it.length <= 16 * 1024 })

    // Caso 16.384 lettere + 16.384 spazi + 1 lettera finale: anticipando il taglio di 1 carattere si conserva tutto!
    val interiorSpacesText = "a".repeat(16 * 1024) + " ".repeat(16 * 1024) + "b"
    val splitInterior = LegacyAssistantChatMigrator.splitPreservingAllText(interiorSpacesText, 16 * 1024)
    assertNotNull(splitInterior)
    assertEquals(interiorSpacesText, splitInterior!!.joinToString(""))
    assertTrue(splitInterior.all { it.isNotBlank() && it.length <= 16 * 1024 })

    // Caso divisibile con doppia fascia di spazi (N = 16384): a*N + " "*(N-1) + b + " "*(N-1) -> 3 blocchi (N-1, N, N).
    val n = 16 * 1024
    val doubleSlack = "a".repeat(n) + " ".repeat(n - 1) + "b" + " ".repeat(n - 1)
    val splitDoubleSlack = LegacyAssistantChatMigrator.splitPreservingAllText(doubleSlack, n)
    assertNotNull(splitDoubleSlack)
    assertEquals(3, splitDoubleSlack!!.size)
    assertEquals(listOf(n - 1, n, n), splitDoubleSlack.map { it.length })
    assertEquals(doubleSlack, splitDoubleSlack.joinToString(""))
    assertTrue(splitDoubleSlack.all { it.isNotBlank() })

    // Caso limite 2*N - 2 spazi interni divisibile vs 2*N - 1 spazi interni realmente indivisibile.
    val maxValidGap = "a".repeat(n) + " ".repeat(2 * n - 2) + "b"
    val splitMaxGap = LegacyAssistantChatMigrator.splitPreservingAllText(maxValidGap, n)
    assertNotNull(splitMaxGap)
    assertEquals(maxValidGap, splitMaxGap!!.joinToString(""))
    assertTrue(splitMaxGap.all { it.isNotBlank() && it.length <= n })

    val unsplitGap = "a".repeat(n) + " ".repeat(2 * n - 1) + "b"
    assertEquals(null, LegacyAssistantChatMigrator.splitPreservingAllText(unsplitGap, n))
  }

  @Test fun conversationContainingWhitespaceOnlyMessageIsNeverSilentlyDroppedOrDeleted() = runTest {
    val conv = AssistantConversation(55L, "Con spazi", 10L, 20L)
    val msgs = listOf(
      AssistantMessage(1L, 55L, MessageRole.USER, "Domanda", MessageStatus.DONE, 10L),
      AssistantMessage(2L, 55L, MessageRole.ASSISTANT, "   \n  ", MessageStatus.DONE, 15L),
      AssistantMessage(3L, 55L, MessageRole.ASSISTANT, "Risposta", MessageStatus.DONE, 20L),
    )
    val built = LegacyAssistantChatMigrator.buildImportThread("s1", conv, msgs)
    assertTrue(built is LegacyThreadBuildResult.TooLarge)

    val store = StatefulFakeRoom(listOf(conv), mapOf(55L to msgs))
    var importCalls = 0
    val gateway = gatewayOf {
      importCalls++
      AiAssistImportResult(emptyList())
    }
    val summary = LegacyAssistantChatMigrator(store.asRepository(), gateway, authRepo("s1")).migrateForStudent("s1")
    assertFalse(summary.allTransferred)
    assertEquals(0, importCalls)
    assertEquals(1, summary.oversizedCount)
    assertTrue(store.convMap.containsKey(55L))
  }

  @Test fun legacyByokCleanerRemovesOnlyByokArtifactsAndPreservesOtherFiles() {
    val tempRoot = Files.createTempDirectory("byok-clean-test").toFile()
    try {
      val dsDir = File(tempRoot, "datastore").apply { mkdirs() }
      val aiKeys = File(dsDir, "ai_keys.preferences_pb").apply { writeText("secret") }
      val aiSettings = File(dsDir, "ai.preferences_pb").apply { writeText("prefs") }
      val appPrefs = File(dsDir, "app_settings.preferences_pb").apply { writeText("keep-me") }
      val modelsFile = File(tempRoot, "ai/models/openrouter.json").apply {
        parentFile!!.mkdirs()
        writeText("{}")
      }

      var keystoreDeleted = 0
      LegacyByokCleaner.cleanupFiles(tempRoot) { keystoreDeleted++ }
      // Idempotente su seconda chiamata.
      LegacyByokCleaner.cleanupFiles(tempRoot) { keystoreDeleted++ }

      assertFalse(aiKeys.exists())
      assertFalse(aiSettings.exists())
      assertFalse(modelsFile.exists())
      assertFalse(File(tempRoot, "ai").exists())
      assertTrue(appPrefs.exists())
      assertEquals(2, keystoreDeleted)
    } finally {
      tempRoot.deleteRecursively()
    }
  }
}
