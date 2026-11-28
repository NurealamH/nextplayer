package dev.anilbeesetti.nextplayer.crash

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import dev.anilbeesetti.nextplayer.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

object CrashCatcher : Thread.UncaughtExceptionHandler {

    internal const val EXTRA_EXCEPTION = "exception"
    internal const val EXTRA_ERROR_SUMMARY = "error_summary"
    internal const val EXTRA_CRASH_FILE_PATH = "crash_file_path"
    private const val CRASH_PROCESS_SUFFIX = ":crash"
    private const val MAX_INTENT_REPORT_CHARS = 200_000

    private lateinit var application: Application
    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private val isHandlingCrash = AtomicBoolean(false)

    fun install(app: Application) {
        if (isCrashProcess(app)) return
        application = app
        val existing = Thread.getDefaultUncaughtExceptionHandler()
        if (existing !== this) {
            previousHandler = existing
            Thread.setDefaultUncaughtExceptionHandler(this)
        }
    }

    fun isCrashProcess(context: Context): Boolean = currentProcessName(context).endsWith(
        suffix = CRASH_PROCESS_SUFFIX,
    )

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        if (!isHandlingCrash.compareAndSet(
                false,
                true,
            )
        ) {
            previousHandler?.uncaughtException(
                thread,
                throwable,
            )
            return
        }

        val now = Date()
        val fullReport = buildCrashReport(
            context = application,
            thread = thread,
            throwable = throwable,
            timestamp = now,
        )
        val crashFile = writeCrashReportFile(
            context = application,
            report = fullReport,
            timestamp = now,
        )
        val summary = buildString {
            append(throwable::class.java.simpleName.ifBlank { throwable::class.java.name })
            val msg = throwable.message
            if (!msg.isNullOrBlank()) {
                append(": ")
                append(msg)
            }
        }

        runCatching {
            val intent = Intent(
                application,
                CrashActivity::class.java,
            ).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION,
                )
                putExtra(
                    EXTRA_EXCEPTION,
                    fullReport.take(MAX_INTENT_REPORT_CHARS),
                )
                putExtra(
                    EXTRA_ERROR_SUMMARY,
                    summary,
                )
                crashFile?.absolutePath?.let {
                    putExtra(
                        EXTRA_CRASH_FILE_PATH,
                        it,
                    )
                }
            }
            application.startActivity(intent)
        }

        Process.killProcess(Process.myPid())
        exitProcess(10)
    }

    internal fun buildCrashReport(
        context: Context,
        thread: Thread,
        throwable: Throwable,
        timestamp: Date = Date(),
    ): String {
        val displayDateFormat = SimpleDateFormat(
            "yyyy-MM-dd HH:mm:ss.SSS Z",
            Locale.US,
        )
        val stackTrace = StringWriter().also { writer ->
            PrintWriter(writer).use { printWriter ->
                throwable.printStackTrace(printWriter)
            }
        }.toString()

        return buildString {
            appendLine("=== MXPro Crash Report ===")
            appendLine("Timestamp: ${displayDateFormat.format(timestamp)}")
            appendLine("Package: ${context.packageName}")
            appendLine(
                "App Version: ${BuildConfig.VERSION_NAME} " +
                    "(${BuildConfig.VERSION_CODE}) [${BuildConfig.BUILD_TYPE}]",
            )
            appendLine(
                "Android Version: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            )
            appendLine(
                "Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.BRAND} / ${Build.DEVICE})",
            )
            appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("Thread: ${thread.name}")
            appendLine("Exception Message: ${throwable.message ?: "None"}")
            appendLine()
            appendLine("--- Stack Trace ---")
            append(stackTrace)
        }
    }

    internal fun writeCrashReportFile(
        context: Context,
        report: String,
        timestamp: Date = Date(),
    ): File? = runCatching {
        val baseDir = context.getExternalFilesDir(null) ?: context.filesDir
        val crashLogsDir = File(
            baseDir,
            "crash_logs",
        ).apply { mkdirs() }
        val fileTimestamp = SimpleDateFormat(
            "yyyyMMdd_HHmmss_SSS",
            Locale.US,
        ).format(timestamp)
        File(
            crashLogsDir,
            "crash_$fileTimestamp.txt",
        ).apply {
            writeText(report)
        }
    }.getOrNull()

    private fun currentProcessName(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return Application.getProcessName()
        }
        return runCatching {
            File("/proc/self/cmdline").readText().trim { it <= ' ' }
        }.getOrDefault(context.packageName)
    }
}
