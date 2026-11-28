package dev.anilbeesetti.nextplayer.crash

import android.content.Context
import android.content.ContextWrapper
import java.io.File
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrashCatcherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun buildCrashReportIncludesMetadataAndStackTrace() {
        val context = RuntimeEnvironment.getApplication()
        val exception = IllegalStateException("Decoder exploded")
        val thread = Thread("TestWorker")

        val report = CrashCatcher.buildCrashReport(
            context = context,
            thread = thread,
            throwable = exception,
            timestamp = Date(1_700_000_000_000L),
        )

        assertTrue(report.contains("=== MXPro Crash Report ==="))
        assertTrue(report.contains("Package: ${context.packageName}"))
        assertTrue(report.contains("Thread: TestWorker"))
        assertTrue(report.contains("Exception Message: Decoder exploded"))
        assertTrue(report.contains("IllegalStateException: Decoder exploded"))
    }

    @Test
    fun writeCrashReportFileCreatesTxtInsideCrashLogsDirectory() {
        val baseDir = tempFolder.newFolder("external_files")
        val wrappedContext: Context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getExternalFilesDir(type: String?): File = baseDir
        }
        val report = "sample crash report body"

        val createdFile = CrashCatcher.writeCrashReportFile(
            context = wrappedContext,
            report = report,
            timestamp = Date(1_700_000_000_000L),
        )

        assertNotNull(createdFile)
        val file = createdFile!!
        assertTrue(file.exists())
        assertEquals(
            "crash_logs",
            file.parentFile?.name,
        )
        assertTrue(file.name.startsWith("crash_"))
        assertTrue(file.name.endsWith(".txt"))
        assertEquals(
            report,
            file.readText(),
        )
    }
}
