package dev.antigravity.classevivaexpressive.core.data

import android.content.Context
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import io.mockk.every
import io.mockk.mockk
import java.io.File

internal fun testTimetableStore(directory: File): TimetableTemplateStore {
  val context = mockk<Context>()
  every { context.applicationContext } returns context
  every { context.filesDir } returns directory
  return TimetableTemplateStore(context)
}
