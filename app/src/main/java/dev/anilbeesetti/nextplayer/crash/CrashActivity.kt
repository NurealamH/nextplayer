package dev.anilbeesetti.nextplayer.crash

import android.content.ClipData
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import dev.anilbeesetti.nextplayer.BuildConfig
import dev.anilbeesetti.nextplayer.MainActivity
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Standalone AMOLED-dark crash viewer running in the `:crash` process.
 * Intentionally avoids Koin, DataStore, and MainViewModel to stay isolated from main-process state.
 */
class CrashActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        val exceptionString = intent.getStringExtra(CrashCatcher.EXTRA_EXCEPTION).orEmpty()
        val errorSummary = intent.getStringExtra(CrashCatcher.EXTRA_ERROR_SUMMARY).orEmpty()
        val crashFilePath = intent.getStringExtra(CrashCatcher.EXTRA_CRASH_FILE_PATH)
        var logcat by mutableStateOf(value = "")

        lifecycleScope.launch { logcat = collectLogcat() }

        setContent {
            NextPlayerTheme(
                darkTheme = true,
                highContrastDarkTheme = true,
                dynamicColor = false,
            ) {
                val clipboard = LocalClipboard.current
                CrashScreen(
                    input = CrashState(
                        errorSummary = errorSummary,
                        crashFilePath = crashFilePath,
                        exceptionString = exceptionString,
                        logcat = logcat,
                    ),
                    output = CrashOutput(
                        shareLogs = {
                            lifecycleScope.launch {
                                shareLogs(
                                    deviceInfo = collectDeviceInfo(),
                                    exceptionString = exceptionString,
                                    logcat = logcat,
                                )
                            }
                        },
                        copyLogs = {
                            copyCrashReportToClipboard(
                                clipboard = clipboard.nativeClipboard,
                                report = concatLogs(
                                    deviceInfo = collectDeviceInfo(),
                                    crashLogs = exceptionString,
                                    logcat = logcat,
                                ),
                            )
                            Toast.makeText(
                                this@CrashActivity,
                                R.string.crash_screen_copied,
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        restart = {
                            val restartIntent = Intent(
                                this@CrashActivity,
                                MainActivity::class.java,
                            ).apply {
                                addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_CLEAR_TASK,
                                )
                            }
                            startActivity(restartIntent)
                            finish()
                        },
                    ),
                )
            }
        }
    }

    private suspend fun shareLogs(deviceInfo: String, exceptionString: String, logcat: String) =
        withContext(Dispatchers.IO) {
            val file = File(
                cacheDir,
                "mxpro_logs.txt",
            ).also {
                if (it.exists()) it.delete()
                it.createNewFile()
            }
            val logs = concatLogs(
                deviceInfo = deviceInfo,
                crashLogs = exceptionString,
                logcat = logcat,
            )
            file.writeText(text = logs)
            val uri = FileProvider.getUriForFile(
                this@CrashActivity,
                "$packageName.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                clipData = ClipData.newRawUri(
                    null,
                    uri,
                )
                putExtra(
                    Intent.EXTRA_STREAM,
                    uri,
                )
            }
            startActivity(
                Intent.createChooser(
                    intent,
                    getString(R.string.crash_screen_share),
                ),
            )
        }

    private fun concatLogs(deviceInfo: String, crashLogs: String? = null, logcat: String): String =
        StringBuilder().apply {
            appendLine(value = deviceInfo)
            appendLine()
            if (!crashLogs.isNullOrBlank()) {
                appendLine("-".repeat(n = 50))
                appendLine(value = "Exception:")
                appendLine(value = crashLogs)
                appendLine()
            }
            if (logcat.isNotBlank()) {
                appendLine("-".repeat(n = 50))
                appendLine(value = "Logcat:")
                appendLine(value = logcat)
            }
        }.toString()

    private suspend fun collectLogcat(): String = withContext(Dispatchers.IO) {
        runCatching {
            val process = Runtime.getRuntime().exec(
                arrayOf(
                    "logcat",
                    "-d",
                    "-t",
                    "400",
                ),
            )
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                reader.readText()
            }
        }.getOrDefault("")
    }

    private fun collectDeviceInfo(): String = """
        App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})
        Android version: ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})
        Device brand: ${Build.BRAND}
        Device manufacturer: ${Build.MANUFACTURER}
        Device model: ${Build.MODEL} (${Build.DEVICE})
    """.trimIndent()
}

private data class CrashState(
    val errorSummary: String,
    val crashFilePath: String?,
    val exceptionString: String,
    val logcat: String,
)

private data class CrashOutput(
    val shareLogs: () -> Unit,
    val copyLogs: () -> Unit,
    val restart: () -> Unit,
)

private sealed interface CrashAction {
    data object ShareLogs : CrashAction
    data object CopyLogs : CrashAction
    data object Restart : CrashAction
}

@Composable
private fun CrashScreen(input: CrashState, output: CrashOutput) {
    CrashScreenContent(state = input) { action ->
        when (action) {
            is CrashAction.ShareLogs -> output.shareLogs()
            is CrashAction.CopyLogs -> output.copyLogs()
            is CrashAction.Restart -> output.restart()
        }
    }
}

@Composable
private fun CrashScreenContent(state: CrashState, onAction: (CrashAction) -> Unit) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            val borderColor = MaterialTheme.colorScheme.outlineVariant
            Column(
                Modifier
                    .drawBehind {
                        drawLine(
                            color = borderColor,
                            start = Offset.Zero,
                            end = Offset(
                                size.width,
                                y = 0f,
                            ),
                            strokeWidth = Dp.Hairline.value,
                        )
                    }
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onAction(CrashAction.CopyLogs) },
                        modifier = Modifier.weight(weight = 1f),
                    ) {
                        Icon(
                            imageVector = NextIcons.Copy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = stringResource(R.string.crash_screen_copy))
                    }
                    FilledTonalButton(
                        onClick = { onAction(CrashAction.ShareLogs) },
                    ) {
                        Icon(
                            imageVector = NextIcons.Share,
                            contentDescription = stringResource(R.string.crash_screen_share),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                OutlinedButton(
                    onClick = { onAction(CrashAction.Restart) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary,
                    ),
                ) { Text(text = stringResource(R.string.crash_screen_restart_app)) }
            }
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .verticalScroll(state = rememberScrollState())
                .padding(paddingValues = paddingValues)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = NextIcons.BugReport,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.error,
            )
            Text(
                text = stringResource(R.string.crash_screen_title),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(
                    R.string.crash_screen_subtitle,
                    stringResource(R.string.app_name),
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.errorSummary.isNotBlank() || !state.crashFilePath.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (state.errorSummary.isNotBlank()) {
                            Text(
                                text = stringResource(R.string.crash_screen_error_summary),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = state.errorSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (!state.crashFilePath.isNullOrBlank()) {
                            Text(
                                text = stringResource(
                                    R.string.crash_screen_saved_to,
                                    state.crashFilePath,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Text(
                text = stringResource(R.string.crash_screen_logs_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            LogsSelectionContainer(logs = state.exceptionString)
            if (state.logcat.isNotBlank()) {
                Text(
                    text = stringResource(R.string.crash_screen_logcat),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                LogsSelectionContainer(logs = state.logcat)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun LogsSelectionContainer(logs: String, modifier: Modifier = Modifier) {
    SelectionContainer(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape = RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(8.dp)
            .horizontalScroll(state = rememberScrollState()),
    ) {
        Text(
            text = logs,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(4.dp),
        )
    }
}

@Preview
@Composable
private fun CrashLogsScreenPreview() {
    NextPlayerTheme(
        darkTheme = true,
        highContrastDarkTheme = true,
        dynamicColor = false,
    ) {
        CrashScreenContent(
            state = CrashState(
                errorSummary = "IllegalStateException: Sample crash",
                crashFilePath = "/storage/emulated/0/Android/data/" +
                    "com.virtuallabs.mxpro.debug/files/crash_logs/crash_20261127.txt",
                exceptionString =
                    "java.lang.IllegalStateException: Sample crash\n\tat Example.kt:10",
                logcat = "Logcat message",
            ),
            onAction = {},
        )
    }
}
