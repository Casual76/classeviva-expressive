package dev.antigravity.classevivaexpressive.core.data.repository

import dev.antigravity.classevivaexpressive.core.data.preview.PrivateSessionDataCleaner
import dev.antigravity.classevivaexpressive.core.data.external.ExternalDashboardInvalidator
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncCoordinator
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.datastore.SecureSessionPersistence
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.StoredCredentials
import io.mockk.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolAuthRepositoryLogoutTest {
  @Test fun logoutInvalidatesPublishedPrivateDataBeforeSlowCleanupFinishes() = runTest {
    val store = testSessionStore()
    val cleaner = mockk<PrivateSessionDataCleaner>()
    val enteredCleanup = CompletableDeferred<Unit>()
    val releaseCleanup = CompletableDeferred<Unit>()
    var publishedPrivateData = true
    val invalidator = object : ExternalDashboardInvalidator {
      override suspend fun invalidateDashboard() {
        assertNull(store.readCurrentSession())
        assertNull(store.session.value)
        assertEquals(store.accountGuard.capture().epoch, store.dataEpoch.value)
        publishedPrivateData = false
      }
    }
    coEvery { cleaner.clear(any()) } coAnswers { enteredCleanup.complete(Unit); releaseCleanup.await() }
    val repository = SchoolAuthRepository(store, mockk(relaxed = true), mockk(relaxed = true), cleaner, setOf(invalidator))
    val pending = async { repository.logout() }
    enteredCleanup.await()
    assertTrue("published full data remained visible during cleanup", !publishedPrivateData)
    assertTrue(!pending.isCompleted)
    releaseCleanup.complete(Unit)
    pending.await()
  }

  @Test fun oneFailedExternalInvalidationDoesNotSkipTheOthersOrPrivateCleanup() = runTest {
    val store = testSessionStore()
    val cleaner = mockk<PrivateSessionDataCleaner>(relaxed = true)
    var repainted = false
    val broken = object : ExternalDashboardInvalidator {
      override suspend fun invalidateDashboard() { throw IllegalStateException("surface unavailable") }
    }
    val remaining = object : ExternalDashboardInvalidator {
      override suspend fun invalidateDashboard() { repainted = true }
    }
    val repository = SchoolAuthRepository(store, mockk(relaxed = true), mockk(relaxed = true), cleaner, linkedSetOf(broken, remaining))
    repository.logout()
    assertTrue(repainted)
    coVerify(exactly = 1) { cleaner.clear("student-1") }
  }

  @Test fun cancellingCallerDoesNotInterruptAdmittedPrivateCleanup() = runTest {
    val store = testSessionStore()
    val sync = mockk<SchoolSyncCoordinator>(relaxed = true)
    val cleaner = mockk<PrivateSessionDataCleaner>()
    val entered = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val finished = CompletableDeferred<Unit>()
    coEvery { cleaner.clear("student-1") } coAnswers {
      entered.complete(Unit)
      release.await()
      finished.complete(Unit)
    }
    val repository = SchoolAuthRepository(store, sync, mockk(relaxed = true), cleaner)
    val pending = async { repository.logout() }
    entered.await()
    pending.cancel()
    assertNull(store.readCurrentSession())
    release.complete(Unit)
    pending.cancelAndJoin()
    finished.await()
    verify(exactly = 1) { sync.attachSession(null) }
    coVerify(exactly = 1) { sync.clearAccountDerivedState() }
    coVerify(exactly = 1) { cleaner.clear("student-1") }
  }

  /** Un archivio che non si apre piu', finche' non lo si butta. */
  private class BrokenArchive(var opens: Boolean = false) : SecureSessionPersistence {
    var discarded = 0
    override fun readSnapshot(): String? = if (opens) null else throw IllegalStateException("rotto")
    override fun readLegacySession(): String? = null
    override fun readLegacyCredentials(): StoredCredentials? = null
    override fun commit(snapshot: String?): Boolean = opens
    override fun lostForGood(): Boolean = true
    override fun discard(): Boolean { discarded++; opens = true; return true }
  }

  @Test fun startingOverClearsWhatThePersonWroteBecauseNobodyKnowsWhoseItIs() = runTest {
    val archive = BrokenArchive()
    val store = SessionStore(archive)
    val sync = mockk<SchoolSyncCoordinator>(relaxed = true)
    val cleaner = mockk<PrivateSessionDataCleaner>(relaxed = true)
    coEvery { sync.knownStudentIds() } returns listOf("anna", "bruno")
    val repository = SchoolAuthRepository(store, sync, mockk(relaxed = true), cleaner)

    assertEquals(true, repository.canStartOver())
    assertEquals(true, repository.startOver())
    assertEquals(false, repository.canStartOver())

    assertEquals(1, archive.discarded)
    assertNull(store.readCurrentSession())
    coVerify(exactly = 1) { sync.clearAccountDerivedState() }
    // I file, le notifiche e i promemoria di chi c'era. Mai «tutti»: varrebbe anche per chi entra dopo.
    coVerify(exactly = 1) { cleaner.clear("anna") }
    coVerify(exactly = 1) { cleaner.clear("bruno") }
    coVerify(exactly = 0) { cleaner.clear(null) }
    verify(exactly = 1) { sync.attachSession(null) }
  }

  @Test fun startingOverTouchesNothingIfTheArchiveOpensAgain() = runTest {
    val archive = BrokenArchive()
    val store = SessionStore(archive)
    archive.opens = true
    val sync = mockk<SchoolSyncCoordinator>(relaxed = true)
    val cleaner = mockk<PrivateSessionDataCleaner>(relaxed = true)

    assertEquals(false, SchoolAuthRepository(store, sync, mockk(relaxed = true), cleaner).startOver())

    assertEquals(0, archive.discarded)
    coVerify(exactly = 0) { sync.clearAccountDerivedState() }
    coVerify(exactly = 0) { cleaner.clear(any()) }
  }
}
