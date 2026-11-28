package dev.anilbeesetti.nextplayer.feature.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import dev.anilbeesetti.nextplayer.feature.share.engine.MxShareProgress
import dev.anilbeesetti.nextplayer.feature.share.engine.MxShareQueuedFile
import dev.anilbeesetti.nextplayer.feature.share.engine.MxShareTransferEngine
import dev.anilbeesetti.nextplayer.feature.share.engine.MxShareTransferEvent
import dev.anilbeesetti.nextplayer.feature.share.engine.discovery.DiscoveredPeer
import dev.anilbeesetti.nextplayer.feature.share.engine.discovery.MxShareDiscoveryService
import dev.anilbeesetti.nextplayer.feature.share.engine.discovery.QrPeerInfo
import dev.anilbeesetti.nextplayer.feature.share.engine.protocol.DiscoveryBeaconPacket
import dev.anilbeesetti.nextplayer.feature.share.service.MxShareForegroundService
import dev.anilbeesetti.nextplayer.feature.share.service.MxShareServiceRegistry
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

enum class MxShareMode {
    LAN_P2P,
    QUICK_SHARE,
}

enum class MxShareLanTab {
    SEND,
    RECEIVE,
}

sealed interface TestConnectionStatus {
    data object Idle : TestConnectionStatus
    data object Testing : TestConnectionStatus
    data class Success(val latencyMs: Long) : TestConnectionStatus
    data class Failed(val ip: String, val port: Int) : TestConnectionStatus
}

data class MxShareHistoryItem(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val fileSizeBytes: Long,
    val success: Boolean,
    val message: String,
    val savedPath: String,
    val savedUri: Uri? = null,
    val isReceiving: Boolean,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class MxShareUiState(
    val shareMode: MxShareMode = MxShareMode.LAN_P2P,
    val lanTab: MxShareLanTab = MxShareLanTab.SEND,
    val localDeviceName: String = "MXPro Device",
    val activeWifiIp: String = "",
    val activePort: Int = DiscoveryBeaconPacket.DEFAULT_TCP_PORT,
    val localQrPayload: String = "",
    val discoveredPeers: List<DiscoveredPeer> = emptyList(),
    val selectedPeer: DiscoveredPeer? = null,
    val queuedFiles: List<MxShareQueuedFile> = emptyList(),
    val initialMimeType: String = "*/*",
    val activeProgress: MxShareProgress? = null,
    val transferHistory: List<MxShareHistoryItem> = emptyList(),
    val showMyQrDialog: Boolean = false,
    val showScannerDialog: Boolean = false,
    val showDirectConnectDialog: Boolean = false,
    val testConnectionStatus: TestConnectionStatus = TestConnectionStatus.Idle,
    val isPreparingApk: Boolean = false,
    val statusMessage: String? = null,
)

sealed interface MxShareAction {
    data object NavigateUp : MxShareAction
    data class SelectShareMode(val mode: MxShareMode) : MxShareAction
    data class SelectLanTab(val tab: MxShareLanTab) : MxShareAction
    data class SelectPeer(val peer: DiscoveredPeer) : MxShareAction
    data class AddFiles(val uris: List<Uri>) : MxShareAction
    data class AddFolder(val treeUri: Uri) : MxShareAction
    data class RemoveQueuedFile(val index: Int) : MxShareAction
    data object ClearQueue : MxShareAction
    data object SendQueueToSelectedPeer : MxShareAction
    data object CancelActiveTransfer : MxShareAction
    data object ShowMyQrDialog : MxShareAction
    data object DismissMyQrDialog : MxShareAction
    data object ShowScannerDialog : MxShareAction
    data object DismissScannerDialog : MxShareAction
    data class OnQrScanned(val info: QrPeerInfo) : MxShareAction
    data object OnInvalidQrScanned : MxShareAction
    data object ShowDirectConnectDialog : MxShareAction
    data object DismissDirectConnectDialog : MxShareAction
    data class TestDirectConnection(val ip: String, val port: Int) : MxShareAction
    data class ConnectManualPeer(val ip: String, val port: Int, val label: String) : MxShareAction
    data object QueueOfflineApkForLan : MxShareAction
    data object QuickShareOfflineApk : MxShareAction
    data object ShareAppLink : MxShareAction
    data object LaunchSystemQuickShare : MxShareAction
    data class OpenReceivedFile(val item: MxShareHistoryItem) : MxShareAction
    data object RefreshNetworkInfo : MxShareAction
    data object ClearStatusMessage : MxShareAction
}

@KoinViewModel
class MxShareViewModel(
    context: Context,
    @InjectedParam private val input: Input,
    @InjectedParam internal var output: Output,
) : MviViewModel<MxShareUiState, MxShareAction>() {

    data class Input(
        val initialUriStrings: List<String> = emptyList(),
        val initialMimeType: String = "*/*",
    )

    data class Output(val navigateUp: () -> Unit)

    private val appContext = context.applicationContext
    private val discoveryService: MxShareDiscoveryService
    private val transferEngine: MxShareTransferEngine

    private val stateInternal = MutableStateFlow(
        value = MxShareUiState(
            lanTab = if (input.initialUriStrings.isEmpty()) {
                MxShareLanTab.RECEIVE
            } else {
                MxShareLanTab.SEND
            },
            initialMimeType = input.initialMimeType,
        ),
    )
    override val state: StateFlow<MxShareUiState> = stateInternal.asStateFlow()

    init {
        val (ds, te) = MxShareServiceRegistry.getOrCreate(appContext)
        discoveryService = ds
        transferEngine = te

        ds.start()
        te.startServer()
        ds.localTcpPort = te.activePort
        MxShareForegroundService.startListening(appContext)

        refreshNetworkSnapshot()

        if (input.initialUriStrings.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                val uris = input.initialUriStrings.mapNotNull { raw ->
                    runCatching { raw.toUri() }.getOrNull()
                }
                val resolved = transferEngine.resolveQueuedFilesFromUris(uris)
                if (resolved.isNotEmpty()) {
                    stateInternal.update { current ->
                        current.copy(
                            queuedFiles = mergeUniqueQueue(
                                current.queuedFiles,
                                resolved,
                            ),
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            discoveryService.discoveredPeers.collect { peers ->
                stateInternal.update { current ->
                    val currentSelected = current.selectedPeer?.let { selected ->
                        peers.find {
                            it.deviceId == selected.deviceId ||
                                (
                                    it.ipAddress == selected.ipAddress &&
                                        it.tcpPort == selected.tcpPort
                                    )
                        }
                    } ?: peers.firstOrNull()
                    current.copy(
                        discoveredPeers = peers,
                        selectedPeer = currentSelected,
                    )
                }
            }
        }

        viewModelScope.launch {
            transferEngine.activeProgress.collect { progress ->
                stateInternal.update { it.copy(activeProgress = progress) }
            }
        }

        viewModelScope.launch {
            transferEngine.events.collect { event ->
                when (event) {
                    is MxShareTransferEvent.Completed -> {
                        if (!event.isBatchSummary) {
                            val item = MxShareHistoryItem(
                                fileName = event.fileName,
                                fileSizeBytes = event.fileSizeBytes,
                                success = event.success,
                                message = event.message,
                                savedPath = event.savedPath,
                                savedUri = event.savedUri,
                                isReceiving = event.isReceiving,
                            )
                            stateInternal.update { current ->
                                current.copy(
                                    transferHistory = (listOf(item) + current.transferHistory)
                                        .take(40),
                                )
                            }
                        }
                    }

                    is MxShareTransferEvent.Started,
                    is MxShareTransferEvent.Progress,
                    -> Unit
                }
            }
        }

        viewModelScope.launch {
            while (true) {
                delay(3000L)
                refreshNetworkSnapshot()
            }
        }
    }

    override fun onAction(action: MxShareAction) {
        when (action) {
            is MxShareAction.NavigateUp -> output.navigateUp()

            is MxShareAction.SelectShareMode -> stateInternal.update {
                it.copy(shareMode = action.mode)
            }

            is MxShareAction.SelectLanTab -> {
                refreshNetworkSnapshot()
                stateInternal.update { it.copy(lanTab = action.tab) }
            }

            is MxShareAction.SelectPeer -> stateInternal.update {
                it.copy(selectedPeer = action.peer)
            }

            is MxShareAction.AddFiles -> viewModelScope.launch(Dispatchers.IO) {
                val resolved = transferEngine.resolveQueuedFilesFromUris(action.uris)
                if (resolved.isNotEmpty()) {
                    stateInternal.update { current ->
                        current.copy(
                            queuedFiles = mergeUniqueQueue(
                                current.queuedFiles,
                                resolved,
                            ),
                            lanTab = MxShareLanTab.SEND,
                        )
                    }
                }
            }

            is MxShareAction.AddFolder -> viewModelScope.launch(Dispatchers.IO) {
                val resolved = transferEngine.resolveQueuedFilesFromFolderTree(action.treeUri)
                if (resolved.isNotEmpty()) {
                    stateInternal.update { current ->
                        current.copy(
                            queuedFiles = mergeUniqueQueue(
                                current.queuedFiles,
                                resolved,
                            ),
                            lanTab = MxShareLanTab.SEND,
                        )
                    }
                }
            }

            is MxShareAction.RemoveQueuedFile -> stateInternal.update { current ->
                if (action.index !in current.queuedFiles.indices) return@update current
                val mutable = current.queuedFiles.toMutableList()
                mutable.removeAt(action.index)
                current.copy(queuedFiles = mutable)
            }

            is MxShareAction.ClearQueue -> stateInternal.update {
                it.copy(queuedFiles = emptyList())
            }

            is MxShareAction.SendQueueToSelectedPeer -> {
                val current = stateInternal.value
                val peer = current.selectedPeer ?: return
                if (current.queuedFiles.isEmpty()) return
                MxShareForegroundService.startListening(appContext)
                transferEngine.launchTransferAsync(
                    targetIp = peer.ipAddress,
                    targetPort = peer.tcpPort,
                    items = current.queuedFiles,
                )
            }

            is MxShareAction.CancelActiveTransfer -> transferEngine.cancelCurrentTransfer()

            is MxShareAction.ShowMyQrDialog -> {
                refreshNetworkSnapshot()
                stateInternal.update { it.copy(showMyQrDialog = true) }
            }

            is MxShareAction.DismissMyQrDialog -> stateInternal.update {
                it.copy(showMyQrDialog = false)
            }

            is MxShareAction.ShowScannerDialog -> stateInternal.update {
                it.copy(showScannerDialog = true)
            }

            is MxShareAction.DismissScannerDialog -> stateInternal.update {
                it.copy(showScannerDialog = false)
            }

            is MxShareAction.OnQrScanned -> {
                val peer = discoveryService.addManualPeer(
                    ipAddress = action.info.ipAddress,
                    tcpPort = action.info.tcpPort,
                    deviceName = action.info.deviceName,
                    deviceId = action.info.deviceId,
                )
                stateInternal.update {
                    it.copy(
                        showScannerDialog = false,
                        selectedPeer = peer,
                        shareMode = MxShareMode.LAN_P2P,
                        lanTab = MxShareLanTab.SEND,
                    )
                }
            }

            is MxShareAction.OnInvalidQrScanned -> stateInternal.update {
                it.copy(statusMessage = appContext.getString(R.string.mx_share_qr_invalid))
            }

            is MxShareAction.ShowDirectConnectDialog -> stateInternal.update {
                it.copy(
                    showDirectConnectDialog = true,
                    testConnectionStatus = TestConnectionStatus.Idle,
                )
            }

            is MxShareAction.DismissDirectConnectDialog -> stateInternal.update {
                it.copy(
                    showDirectConnectDialog = false,
                    testConnectionStatus = TestConnectionStatus.Idle,
                )
            }

            is MxShareAction.TestDirectConnection -> viewModelScope.launch {
                stateInternal.update {
                    it.copy(testConnectionStatus = TestConnectionStatus.Testing)
                }
                val startMs = System.currentTimeMillis()
                val (ok, _) = transferEngine.testConnectionDetailed(
                    targetIp = action.ip,
                    targetPort = action.port,
                )
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                stateInternal.update {
                    it.copy(
                        testConnectionStatus = if (ok) {
                            TestConnectionStatus.Success(latencyMs = elapsed)
                        } else {
                            TestConnectionStatus.Failed(
                                ip = action.ip,
                                port = action.port,
                            )
                        },
                    )
                }
            }

            is MxShareAction.ConnectManualPeer -> {
                val peer = discoveryService.addManualPeer(
                    ipAddress = action.ip,
                    tcpPort = action.port,
                    deviceName = action.label.ifBlank { "MXPro (${action.ip})" },
                )
                stateInternal.update {
                    it.copy(
                        showDirectConnectDialog = false,
                        testConnectionStatus = TestConnectionStatus.Idle,
                        selectedPeer = peer,
                        shareMode = MxShareMode.LAN_P2P,
                        lanTab = MxShareLanTab.SEND,
                    )
                }
            }

            is MxShareAction.QueueOfflineApkForLan -> viewModelScope.launch {
                stateInternal.update { it.copy(isPreparingApk = true) }
                val result = MxShareAppSharer.prepareOfflineApkQueuedFile(appContext)
                result.onSuccess { apkFile ->
                    stateInternal.update { current ->
                        current.copy(
                            isPreparingApk = false,
                            queuedFiles = mergeUniqueQueue(
                                current.queuedFiles,
                                listOf(apkFile),
                            ),
                            shareMode = MxShareMode.LAN_P2P,
                            lanTab = MxShareLanTab.SEND,
                            statusMessage = appContext.getString(R.string.mx_share_apk_ready_toast),
                        )
                    }
                }.onFailure {
                    stateInternal.update {
                        it.copy(
                            isPreparingApk = false,
                            statusMessage = appContext.getString(R.string.mx_share_apk_error_toast),
                        )
                    }
                }
            }

            is MxShareAction.QuickShareOfflineApk -> viewModelScope.launch {
                stateInternal.update { it.copy(isPreparingApk = true) }
                val result = MxShareAppSharer.prepareOfflineApkUri(appContext)
                stateInternal.update { it.copy(isPreparingApk = false) }
                result.onSuccess { uri ->
                    withContext(Dispatchers.Main) {
                        MxShareAppSharer.launchSystemShareForApk(
                            context = appContext,
                            apkUri = uri,
                        )
                    }
                }.onFailure {
                    stateInternal.update {
                        it.copy(
                            statusMessage = appContext.getString(R.string.mx_share_apk_error_toast),
                        )
                    }
                }
            }

            is MxShareAction.ShareAppLink -> {
                MxShareAppSharer.launchSystemShareForAppLink(appContext)
            }

            is MxShareAction.LaunchSystemQuickShare -> {
                val uris = stateInternal.value.queuedFiles.mapNotNull { it.uri }
                if (uris.isNotEmpty()) {
                    MxShareAppSharer.launchSystemShareForFiles(
                        context = appContext,
                        uris = uris,
                        mimeType = stateInternal.value.initialMimeType,
                    )
                }
            }

            is MxShareAction.OpenReceivedFile -> {
                val uri = action.item.savedUri ?: return
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(
                        uri,
                        appContext.contentResolver.getType(uri) ?: "*/*",
                    )
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                runCatching {
                    appContext.startActivity(viewIntent)
                }.onFailure {
                    stateInternal.update {
                        it.copy(
                            statusMessage = appContext.getString(
                                R.string.mx_share_open_failed_toast,
                            ),
                        )
                    }
                }
            }

            is MxShareAction.RefreshNetworkInfo -> refreshNetworkSnapshot()

            is MxShareAction.ClearStatusMessage -> stateInternal.update {
                it.copy(statusMessage = null)
            }
        }
    }

    private fun refreshNetworkSnapshot() {
        val ip = discoveryService.activeWifiIp
        val port = transferEngine.activePort
        discoveryService.localTcpPort = port
        val payload = discoveryService.buildQrPairingPayload(
            ipAddress = ip,
            tcpPort = port,
        )
        stateInternal.update { current ->
            if (current.activeWifiIp == ip &&
                current.activePort == port &&
                current.localQrPayload == payload &&
                current.localDeviceName == discoveryService.localDeviceName
            ) {
                current
            } else {
                current.copy(
                    localDeviceName = discoveryService.localDeviceName,
                    activeWifiIp = ip,
                    activePort = port,
                    localQrPayload = payload,
                )
            }
        }
    }

    private fun mergeUniqueQueue(
        existing: List<MxShareQueuedFile>,
        incoming: List<MxShareQueuedFile>,
    ): List<MxShareQueuedFile> {
        val existingKeys = existing.mapTo(HashSet()) { "${it.uri}_${it.relativePath}" }
        val additions = incoming.filter { "${it.uri}_${it.relativePath}" !in existingKeys }
        return existing + additions
    }

    override fun onCleared() {
        if (transferEngine.activeProgress.value == null) {
            MxShareForegroundService.stop(appContext)
        }
        super.onCleared()
    }
}
