package dev.anilbeesetti.nextplayer.feature.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import dev.anilbeesetti.nextplayer.BuildConfig
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.feature.share.engine.MxShareQueuedFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object MxShareAppSharer {

    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    suspend fun prepareOfflineApkUri(context: Context): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceApk = File(context.applicationInfo.sourceDir)
            require(sourceApk.exists()) { "Installed APK not readable" }
            val shareDir = File(
                context.cacheDir,
                "share",
            ).apply { mkdirs() }
            val destApk = File(
                shareDir,
                "MXPro-v${BuildConfig.VERSION_NAME}.apk",
            )
            if (!destApk.exists() || destApk.length() != sourceApk.length()) {
                sourceApk.inputStream().use { input ->
                    destApk.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                destApk,
            )
        }
    }

    suspend fun prepareOfflineApkQueuedFile(context: Context): Result<MxShareQueuedFile> =
        prepareOfflineApkUri(context).map { uri ->
            val fileName = "MXPro-v${BuildConfig.VERSION_NAME}.apk"
            val sourceSize = File(context.applicationInfo.sourceDir).length().coerceAtLeast(0L)
            MxShareQueuedFile(
                fileName = fileName,
                fileSizeBytes = sourceSize,
                uri = uri,
                relativePath = fileName,
                mimeType = APK_MIME_TYPE,
            )
        }

    fun launchSystemShareForFiles(
        context: Context,
        uris: List<Uri>,
        mimeType: String = "*/*",
        chooserTitle: String = context.getString(R.string.mx_share_quick_share),
    ) {
        if (uris.isEmpty()) return
        val shareIntent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(
                    Intent.EXTRA_STREAM,
                    uris.first(),
                )
                clipData = ClipData.newUri(
                    context.contentResolver,
                    "shared_media",
                    uris.first(),
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val clip = ClipData.newUri(
                context.contentResolver,
                "shared_media",
                uris.first(),
            )
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(
                    Intent.EXTRA_STREAM,
                    ArrayList(uris),
                )
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val chooser = Intent.createChooser(
            shareIntent,
            chooserTitle,
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun launchSystemShareForApk(context: Context, apkUri: Uri) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = APK_MIME_TYPE
            putExtra(
                Intent.EXTRA_STREAM,
                apkUri,
            )
            putExtra(
                Intent.EXTRA_SUBJECT,
                context.getString(R.string.app_name),
            )
            clipData = ClipData.newUri(
                context.contentResolver,
                "mxpro_apk",
                apkUri,
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(
            intent,
            context.getString(R.string.mx_share_send_app_apk_title),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun launchSystemShareForAppLink(context: Context) {
        val shareText = context.getString(
            R.string.mx_share_app_link_message,
            context.getString(R.string.mxpro_repo_url),
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_SUBJECT,
                context.getString(R.string.app_name),
            )
            putExtra(
                Intent.EXTRA_TEXT,
                shareText,
            )
        }
        val chooser = Intent.createChooser(
            intent,
            context.getString(R.string.mx_share_send_app_link),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
