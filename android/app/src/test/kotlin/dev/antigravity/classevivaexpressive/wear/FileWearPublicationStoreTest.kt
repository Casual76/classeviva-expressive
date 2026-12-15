package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class FileWearPublicationStoreTest {
  @Test fun reloadsCommittedKeysAndWithdrawsOnCorruption() {
    val app = RuntimeEnvironment.getApplication()
    fun store() = FileWearPublicationStore(app)
    assertEquals(WearPublication(), store().load())
    val state = WearPublication("node", "scope", 42, keys = mapOf(SchoolWearKeys.Lesson to PublishedKey("abc=", 43)))
    store().save(state)
    assertEquals(state, store().load())
    File(app.noBackupFilesDir, "school-wear.properties").writeText("since=42\npending=invalid\n")
    assertEquals(WearPublication(pendingWithdrawal = true), store().load())
    store().save(state)
    File(app.noBackupFilesDir, "school-wear.properties").writeText("broken")
    assertEquals(WearPublication(pendingWithdrawal = true), store().load())
  }
}
