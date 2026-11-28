package dev.anilbeesetti.nextplayer.feature.share.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.anilbeesetti.nextplayer.MainActivity
import dev.anilbeesetti.nextplayer.R as AppR
import dev.anilbeesetti.nextplayer.core.common.Logger
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.feature.share.engine.MxShareTransferEngine
import dev.anilbeesetti.nextplayer.feature.share.engine.MxShareTransferEvent
import dev.anilbeesetti.nextplayer.feature.share.engine.discovery.MxShareDiscoveryService
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Holds active P2P discovery & transfer engine instances across configuration changes while
 * MX Share is active, and cleanly tears down when stopped.
 */
object MxShareServiceRegistry {
    @Volatile
    private var discovery: MxShareDiscoveryService? = null

    @Volatile
    private var engine: MxShareTransferEngine? = null

    val discoveryService: MxShareDiscoveryService?
        get() = discovery

    val transferEngine: MxShareTransferEngine?
        get() = engine

    @Synchronized
    fun getOrCreate(context: Context): Pair<MxShareDiscoveryService, MxShareTransferEngine> {
        val appContext = context.applicationContext
        val ds = discovery ?: MxShareDiscoveryService(appContext).also { discovery = it }
        val te = engine ?: MxShareTransferEngine(appContext).also { engine = it }
        return Pair(
            ds,
            te,
        )
    }

    @Synchronized
    fun stopAll() {
        runCatching { discovery?.stop() }
        runCatching { engine?.stopAll() }
        discovery = null
        engine = null
    }
}

/**
 * Play-Store compliant foreground service (`foregroundServiceType="dataSync"`) running only
 * during active MX Share receive sessions or file transfers.
 */
class MxShareForegroundService : Service() {

    private val notificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var isTransferring = false
    private var isReceivingState = true
    private var currentFileName = ""
    private var currentProgressPct = 0f
    private var currentSpeedMBps = 0.0

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val (ds, te) = MxShareServiceRegistry.getOrCreate(applicationContext)
        ds.start()
        te.startServer()
        ds.localTcpPort = te.activePort

        serviceScope.launch {
            te.events.collect { event ->
                when (event) {
                    is MxShareTransferEvent.Started -> {
                        isTransferring = true
                        currentFileName = event.fileName
                        isReceivingState = event.isReceiving
                        currentProgressPct = 0f
                        currentSpeedMBps = 0.0
                        updateNotification(buildTransferNotification())
                    }

                    is MxShareTransferEvent.Completed -> {
                        if (event.isBatchSummary || !event.success) {
                            isTransferring = false
                            updateNotification(buildWaitingNotification())
                        }
                    }

                    is MxShareTransferEvent.Progress -> Unit
                }
            }
        }

        serviceScope.launch {
            var lastUpdate = 0L
            te.activeProgress.collect { progress ->
                if (progress != null) {
                    val now = System.currentTimeMillis()
                    if (now - lastUpdate >= 450L || progress.percentage >= 100f) {
                        lastUpdate = now
                        isTransferring = true
                        currentFileName = progress.fileName
                        currentProgressPct = progress.percentage
                        currentSpeedMBps = progress.speedMBps
                        isReceivingState = progress.isReceiving
                        updateNotification(buildTransferNotification())
                    }
                } else if (isTransferring) {
                    isTransferring = false
                    updateNotification(buildWaitingNotification())
                }
            }
        }

        startForegroundDataSync(buildWaitingNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_LISTENING -> {
                val (ds, te) = MxShareServiceRegistry.getOrCreate(applicationContext)
                ds.start()
                te.startServer()
                ds.localTcpPort = te.activePort
                if (!isTransferring) {
                    startForegroundDataSync(buildWaitingNotification())
                }
            }

            ACTION_CANCEL_TRANSFER -> {
                MxShareServiceRegistry.transferEngine?.cancelCurrentTransfer()
                isTransferring = false
                updateNotification(buildWaitingNotification())
            }

            ACTION_STOP_SERVICE -> {
                stopServiceGracefully()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Logger.logError(
            TAG,
            "dataSync FGS timeout reached; stopping MX Share service",
        )
        stopServiceGracefully()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        MxShareServiceRegistry.stopAll()
        super.onDestroy()
    }

    private fun stopServiceGracefully() {
        MxShareServiceRegistry.stopAll()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun startForegroundDataSync(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(
                NOTIFICATION_ID,
                notification,
            )
        }
    }

    private fun updateNotification(notification: Notification) {
        runCatching {
            notificationManager.notify(
                NOTIFICATION_ID,
                notification,
            )
        }
    }

    private fun buildWaitingNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(
                this,
                MainActivity::class.java,
            ).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(
                this,
                MxShareForegroundService::class.java,
            ).apply {
                action = ACTION_STOP_SERVICE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(
            this,
            CHANNEL_ID,
        )
            .setSmallIcon(AppR.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.mx_share_notification_ready_title))
            .setContentText(getString(R.string.mx_share_notification_ready_body))
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(
                0,
                getString(R.string.mx_share_stop_receiving),
                stopIntent,
            )
            .build()
    }

    private fun buildTransferNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(
                this,
                MainActivity::class.java,
            ).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val cancelIntent = PendingIntent.getService(
            this,
            2,
            Intent(
                this,
                MxShareForegroundService::class.java,
            ).apply {
                action = ACTION_CANCEL_TRANSFER
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val direction = if (isReceivingState) {
            getString(R.string.mx_share_receiving_label)
        } else {
            getString(R.string.mx_share_sending_label)
        }
        val speedStr = String.format(
            Locale.US,
            "%.1f MB/s",
            currentSpeedMBps,
        )
        val title = "$direction: $currentFileName"
        val body = "${currentProgressPct.toInt()}% • $speedStr"

        return NotificationCompat.Builder(
            this,
            CHANNEL_ID,
        )
            .setSmallIcon(AppR.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(body)
            .setProgress(
                100,
                currentProgressPct.toInt().coerceIn(
                    0,
                    100,
                ),
                false,
            )
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(
                0,
                getString(R.string.cancel),
                cancelIntent,
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.mx_share_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.mx_share_notification_channel_desc)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val TAG = "MxShareForegroundService"
        const val CHANNEL_ID = "mxpro_share_channel"
        const val NOTIFICATION_ID = 46554

        const val ACTION_START_LISTENING = "com.virtuallabs.mxpro.share.START_LISTENING"
        const val ACTION_CANCEL_TRANSFER = "com.virtuallabs.mxpro.share.CANCEL_TRANSFER"
        const val ACTION_STOP_SERVICE = "com.virtuallabs.mxpro.share.STOP_SERVICE"

        fun startListening(context: Context) {
            runCatching {
                val intent = Intent(
                    context,
                    MxShareForegroundService::class.java,
                ).apply {
                    action = ACTION_START_LISTENING
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(
                    context,
                    MxShareForegroundService::class.java,
                ).apply {
                    action = ACTION_STOP_SERVICE
                }
                context.startService(intent)
            }
        }
    }
}
