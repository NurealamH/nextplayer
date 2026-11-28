package dev.anilbeesetti.nextplayer.feature.share

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.MxAmoledBlack
import dev.anilbeesetti.nextplayer.core.ui.theme.MxBlue
import dev.anilbeesetti.nextplayer.core.ui.theme.MxCardSurface
import dev.anilbeesetti.nextplayer.core.ui.theme.MxElevatedCard
import dev.anilbeesetti.nextplayer.core.ui.theme.MxMutedText
import dev.anilbeesetti.nextplayer.feature.share.engine.MxShareProgress
import dev.anilbeesetti.nextplayer.feature.share.engine.MxShareQueuedFile
import dev.anilbeesetti.nextplayer.feature.share.engine.discovery.DiscoveredPeer
import dev.anilbeesetti.nextplayer.feature.share.ui.DirectConnectDialog
import dev.anilbeesetti.nextplayer.feature.share.ui.MxShareQrCardDialog
import dev.anilbeesetti.nextplayer.feature.share.ui.MxShareQrScannerDialog
import dev.anilbeesetti.nextplayer.feature.share.ui.generateMxShareQrBitmap
import java.util.Locale

@Composable
fun MxShareScreen(viewModel: MxShareViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(key1 = state.statusMessage) {
        state.statusMessage?.let { message ->
            Toast.makeText(
                context,
                message,
                Toast.LENGTH_SHORT,
            ).show()
            viewModel.onAction(MxShareAction.ClearStatusMessage)
        }
    }

    MxShareScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )

    if (state.showMyQrDialog) {
        MxShareQrCardDialog(
            payload = state.localQrPayload,
            ipAddress = state.activeWifiIp,
            port = state.activePort,
            onDismiss = { viewModel.onAction(MxShareAction.DismissMyQrDialog) },
        )
    }

    if (state.showScannerDialog) {
        MxShareQrScannerDialog(
            onScanned = { info -> viewModel.onAction(MxShareAction.OnQrScanned(info)) },
            onInvalidQr = { viewModel.onAction(MxShareAction.OnInvalidQrScanned) },
            onDismiss = { viewModel.onAction(MxShareAction.DismissScannerDialog) },
        )
    }

    if (state.showDirectConnectDialog) {
        DirectConnectDialog(
            localIp = state.activeWifiIp,
            testStatus = state.testConnectionStatus,
            onTestConnection = { ip, port ->
                viewModel.onAction(
                    MxShareAction.TestDirectConnection(
                        ip = ip,
                        port = port,
                    ),
                )
            },
            onConnect = { ip, port, label ->
                viewModel.onAction(
                    MxShareAction.ConnectManualPeer(
                        ip = ip,
                        port = port,
                        label = label,
                    ),
                )
            },
            onDismiss = { viewModel.onAction(MxShareAction.DismissDirectConnectDialog) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MxShareScreenContent(state: MxShareUiState, onAction: (MxShareAction) -> Unit) {
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAction(MxShareAction.AddFiles(uris))
        }
    }
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        treeUri?.let { onAction(MxShareAction.AddFolder(it)) }
    }

    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(R.string.mx_share),
                fontWeight = FontWeight.Bold,
                navigationIcon = {
                    FilledTonalIconButton(onClick = { onAction(MxShareAction.NavigateUp) }) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(R.string.navigate_up),
                        )
                    }
                },
                actions = {
                    if (state.activeWifiIp.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MxElevatedCard,
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onAction(MxShareAction.RefreshNetworkInfo) },
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = 10.dp,
                                    vertical = 6.dp,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = NextIcons.Wifi,
                                    contentDescription = null,
                                    tint = MxBlue,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "${state.activeWifiIp}:${state.activePort}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                },
            )
        },
        containerColor = MxAmoledBlack,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MxAmoledBlack)
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                horizontal = 14.dp,
                vertical = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "app_share_card") {
                ShareMxProAppCard(
                    isPreparingApk = state.isPreparingApk,
                    onQueueApkForLan = { onAction(MxShareAction.QueueOfflineApkForLan) },
                    onQuickShareApk = { onAction(MxShareAction.QuickShareOfflineApk) },
                    onShareAppLink = { onAction(MxShareAction.ShareAppLink) },
                )
            }

            item(key = "mode_switcher") {
                ShareModeSwitcher(
                    selectedMode = state.shareMode,
                    onSelectMode = { onAction(MxShareAction.SelectShareMode(it)) },
                )
            }

            item(key = "active_transfer") {
                AnimatedVisibility(visible = state.activeProgress != null) {
                    state.activeProgress?.let { progress ->
                        ActiveTransferCard(
                            progress = progress,
                            onCancel = { onAction(MxShareAction.CancelActiveTransfer) },
                        )
                    }
                }
            }

            if (state.shareMode == MxShareMode.LAN_P2P) {
                item(key = "lan_sub_tabs") {
                    LanSubTabRow(
                        selectedTab = state.lanTab,
                        onSelectTab = { onAction(MxShareAction.SelectLanTab(it)) },
                    )
                }

                if (state.lanTab == MxShareLanTab.SEND) {
                    item(key = "pairing_actions") {
                        PairingActionsRow(
                            onScanQr = { onAction(MxShareAction.ShowScannerDialog) },
                            onDirectIp = { onAction(MxShareAction.ShowDirectConnectDialog) },
                            onShowMyQr = { onAction(MxShareAction.ShowMyQrDialog) },
                        )
                    }

                    item(key = "nearby_devices") {
                        NearbyDevicesCard(
                            peers = state.discoveredPeers,
                            selectedPeer = state.selectedPeer,
                            onSelectPeer = { onAction(MxShareAction.SelectPeer(it)) },
                        )
                    }

                    item(key = "queued_files") {
                        QueuedFilesCard(
                            queuedFiles = state.queuedFiles,
                            selectedPeer = state.selectedPeer,
                            isTransferring = state.activeProgress != null,
                            onAddFiles = { filePicker.launch(arrayOf("*/*")) },
                            onAddFolder = { folderPicker.launch(null) },
                            onRemoveItem = { onAction(MxShareAction.RemoveQueuedFile(it)) },
                            onClear = { onAction(MxShareAction.ClearQueue) },
                            onSend = { onAction(MxShareAction.SendQueueToSelectedPeer) },
                        )
                    }
                } else {
                    item(key = "receive_card") {
                        ReceiveReadyCard(
                            deviceName = state.localDeviceName,
                            ipAddress = state.activeWifiIp,
                            port = state.activePort,
                            qrPayload = state.localQrPayload,
                            onExpandQr = { onAction(MxShareAction.ShowMyQrDialog) },
                        )
                    }
                }
            } else {
                item(key = "system_quick_share") {
                    SystemQuickShareCard(
                        queuedFiles = state.queuedFiles,
                        onAddFiles = { filePicker.launch(arrayOf("*/*")) },
                        onRemoveItem = { onAction(MxShareAction.RemoveQueuedFile(it)) },
                        onClear = { onAction(MxShareAction.ClearQueue) },
                        onLaunchQuickShare = { onAction(MxShareAction.LaunchSystemQuickShare) },
                    )
                }
            }

            item(key = "transfer_history") {
                TransferHistoryCard(
                    history = state.transferHistory,
                    onOpenReceivedFile = { onAction(MxShareAction.OpenReceivedFile(it)) },
                )
            }
        }
    }
}

@Composable
private fun ShareMxProAppCard(
    isPreparingApk: Boolean,
    onQueueApkForLan: () -> Unit,
    onQuickShareApk: () -> Unit,
    onShareAppLink: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MxCardSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MxBlue.copy(alpha = 0.25f),
                shape = RoundedCornerShape(18.dp),
            ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MxBlue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = NextIcons.Android,
                        contentDescription = null,
                        tint = MxBlue,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.mx_share_share_app_card_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = stringResource(R.string.mx_share_share_app_card_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MxMutedText,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onQuickShareApk,
                    enabled = !isPreparingApk,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MxBlue,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(
                        horizontal = 10.dp,
                        vertical = 10.dp,
                    ),
                ) {
                    if (isPreparingApk) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    } else {
                        Icon(
                            imageVector = NextIcons.Send,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.mx_share_send_app_apk),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onQueueApkForLan,
                    enabled = !isPreparingApk,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(
                        horizontal = 10.dp,
                        vertical = 10.dp,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.mx_share_send_app_apk_lan),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                FilledTonalIconButton(onClick = onShareAppLink) {
                    Icon(
                        imageVector = NextIcons.Link,
                        contentDescription = stringResource(R.string.mx_share_send_app_link),
                        tint = MxBlue,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareModeSwitcher(selectedMode: MxShareMode, onSelectMode: (MxShareMode) -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MxCardSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ModeSegmentPill(
                label = stringResource(R.string.mx_share_mode_lan),
                icon = NextIcons.WifiTethering,
                selected = selectedMode == MxShareMode.LAN_P2P,
                onClick = { onSelectMode(MxShareMode.LAN_P2P) },
                modifier = Modifier.weight(1f),
            )
            ModeSegmentPill(
                label = stringResource(R.string.mx_share_mode_system),
                icon = NextIcons.Share,
                selected = selectedMode == MxShareMode.QUICK_SHARE,
                onClick = { onSelectMode(MxShareMode.QUICK_SHARE) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ModeSegmentPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (selected) MxBlue else Color.Transparent
    val contentColor = if (selected) Color.White else MxMutedText
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LanSubTabRow(selectedTab: MxShareLanTab, onSelectTab: (MxShareLanTab) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LanTabPill(
            label = stringResource(R.string.mx_share_tab_send),
            icon = NextIcons.Send,
            selected = selectedTab == MxShareLanTab.SEND,
            onClick = { onSelectTab(MxShareLanTab.SEND) },
            modifier = Modifier.weight(1f),
        )
        LanTabPill(
            label = stringResource(R.string.mx_share_tab_receive),
            icon = NextIcons.Download,
            selected = selectedTab == MxShareLanTab.RECEIVE,
            onClick = { onSelectTab(MxShareLanTab.RECEIVE) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LanTabPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MxElevatedCard else MxCardSurface,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = 1.dp,
                color = if (selected) MxBlue else Color.Transparent,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MxBlue else MxMutedText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) Color.White else MxMutedText,
            )
        }
    }
}

@Composable
private fun PairingActionsRow(
    onScanQr: () -> Unit,
    onDirectIp: () -> Unit,
    onShowMyQr: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PairingActionButton(
            label = stringResource(R.string.mx_share_scan_peer_qr),
            icon = NextIcons.QrScanner,
            onClick = onScanQr,
            modifier = Modifier.weight(1f),
        )
        PairingActionButton(
            label = stringResource(R.string.mx_share_connect_by_ip),
            icon = NextIcons.Network,
            onClick = onDirectIp,
            modifier = Modifier.weight(1f),
        )
        PairingActionButton(
            label = stringResource(R.string.mx_share_show_my_qr),
            icon = NextIcons.QrCode,
            onClick = onShowMyQr,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PairingActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MxCardSurface,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = 8.dp,
                vertical = 12.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MxBlue,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun NearbyDevicesCard(
    peers: List<DiscoveredPeer>,
    selectedPeer: DiscoveredPeer?,
    onSelectPeer: (DiscoveredPeer) -> Unit,
) {
    val pulseTransition = rememberInfiniteTransition(label = "radar")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseScale",
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseAlpha",
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MxCardSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier.size(26.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .scale(pulseScale)
                            .alpha(pulseAlpha)
                            .clip(CircleShape)
                            .background(MxBlue),
                    )
                    Icon(
                        imageVector = NextIcons.WifiTethering,
                        contentDescription = null,
                        tint = MxBlue,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.mx_share_nearby_devices),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = stringResource(R.string.mx_share_scanning_devices),
                        style = MaterialTheme.typography.labelSmall,
                        color = MxMutedText,
                    )
                }
            }

            if (peers.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MxElevatedCard,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.mx_share_no_devices_found),
                        style = MaterialTheme.typography.bodySmall,
                        color = MxMutedText,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    peers.forEach { peer ->
                        val isSelected = selectedPeer?.deviceId == peer.deviceId ||
                            (
                                selectedPeer?.ipAddress == peer.ipAddress &&
                                    selectedPeer.tcpPort == peer.tcpPort
                                )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) {
                                MxBlue.copy(alpha = 0.16f)
                            } else {
                                MxElevatedCard
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) MxBlue else Color.Transparent,
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable { onSelectPeer(peer) },
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = if (peer.platform.equals(
                                            "Windows",
                                            ignoreCase = true,
                                        ) || peer.platform.equals(
                                            "Linux",
                                            ignoreCase = true,
                                        ) || peer.platform.equals(
                                            "macOS",
                                            ignoreCase = true,
                                        )
                                    ) {
                                        NextIcons.Laptop
                                    } else {
                                        NextIcons.Smartphone
                                    },
                                    contentDescription = null,
                                    tint = MxBlue,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = peer.deviceName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${peer.ipAddress}:${peer.tcpPort} • " +
                                            peer.platform,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MxMutedText,
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = NextIcons.CheckBox,
                                        contentDescription = null,
                                        tint = MxBlue,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueuedFilesCard(
    queuedFiles: List<MxShareQueuedFile>,
    selectedPeer: DiscoveredPeer?,
    isTransferring: Boolean,
    onAddFiles: () -> Unit,
    onAddFolder: () -> Unit,
    onRemoveItem: (Int) -> Unit,
    onClear: () -> Unit,
    onSend: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MxCardSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.mx_share_queued_files),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                if (queuedFiles.isNotEmpty()) {
                    TextButton(onClick = onClear) {
                        Text(text = stringResource(R.string.mx_share_clear_queue))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onAddFiles,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = NextIcons.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.mx_share_add_files))
                }
                OutlinedButton(
                    onClick = onAddFolder,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = NextIcons.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.mx_share_add_folder))
                }
            }

            if (queuedFiles.isEmpty()) {
                Text(
                    text = stringResource(R.string.mx_share_empty_queue),
                    style = MaterialTheme.typography.bodySmall,
                    color = MxMutedText,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    queuedFiles.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MxElevatedCard)
                                .padding(
                                    horizontal = 12.dp,
                                    vertical = 10.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.relativePath.ifBlank { item.fileName },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = Utils.formatFileSize(item.fileSizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MxMutedText,
                                )
                            }
                            IconButton(
                                onClick = { onRemoveItem(index) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = NextIcons.Close,
                                    contentDescription = null,
                                    tint = MxMutedText,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                if (selectedPeer != null) {
                    Button(
                        onClick = onSend,
                        enabled = !isTransferring,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MxBlue,
                            contentColor = Color.White,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Icon(
                            imageVector = NextIcons.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                R.string.mx_share_send_to_peer,
                                queuedFiles.size,
                                selectedPeer.deviceName,
                            ),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.mx_share_select_peer_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MxBlue,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReceiveReadyCard(
    deviceName: String,
    ipAddress: String,
    port: Int,
    qrPayload: String,
    onExpandQr: () -> Unit,
) {
    val qrBitmap = remember(qrPayload) {
        if (qrPayload.isBlank()) null else generateMxShareQrBitmap(payload = qrPayload)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MxCardSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.mx_share_receiving_ready),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = if (ipAddress.isNotBlank()) {
                    stringResource(
                        R.string.mx_share_receiving_hint,
                        ipAddress,
                        port,
                    )
                } else {
                    stringResource(R.string.mx_share_not_connected_wifi)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MxMutedText,
            )

            if (qrBitmap != null) {
                Box(
                    modifier = Modifier
                        .size(186.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .clickable(onClick = onExpandQr)
                        .padding(10.dp),
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.mx_share_qr_title),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MxElevatedCard,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "$deviceName • ${ipAddress.ifBlank { "Offline" }}:$port",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MxBlue,
                    )
                    Text(
                        text = stringResource(R.string.mx_share_saved_location_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MxMutedText,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveTransferCard(progress: MxShareProgress, onCancel: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MxCardSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MxBlue.copy(alpha = 0.5f),
                shape = RoundedCornerShape(18.dp),
            ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val prefix = if (progress.isReceiving) {
                        stringResource(R.string.mx_share_receiving_label)
                    } else {
                        stringResource(R.string.mx_share_sending_label)
                    }
                    Text(
                        text = "$prefix (${progress.currentFileIndex}/${progress.totalFiles})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MxBlue,
                    )
                    Text(
                        text = progress.fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = NextIcons.Close,
                        contentDescription = stringResource(R.string.cancel),
                        tint = Color.White,
                    )
                }
            }

            if (progress.isPreparing) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MxBlue,
                    trackColor = MxElevatedCard,
                )
                Text(
                    text = stringResource(R.string.mx_share_preparing),
                    style = MaterialTheme.typography.labelSmall,
                    color = MxMutedText,
                )
            } else {
                LinearProgressIndicator(
                    progress = {
                        (progress.percentage / 100f).coerceIn(
                            0f,
                            1f,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = MxBlue,
                    trackColor = MxElevatedCard,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val speedStr = String.format(
                        Locale.US,
                        "%.1f MB/s",
                        progress.speedMBps,
                    )
                    Text(
                        text = "${progress.percentage.toInt()}% • $speedStr",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    if (progress.etaSeconds >= 0L) {
                        Text(
                            text = stringResource(
                                R.string.mx_share_eta_remaining,
                                formatEta(progress.etaSeconds),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MxMutedText,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemQuickShareCard(
    queuedFiles: List<MxShareQueuedFile>,
    onAddFiles: () -> Unit,
    onRemoveItem: (Int) -> Unit,
    onClear: () -> Unit,
    onLaunchQuickShare: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MxCardSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.mx_share_quick_share),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = stringResource(R.string.mx_share_quick_share_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MxMutedText,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onAddFiles,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = NextIcons.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.mx_share_add_files))
                }
                if (queuedFiles.isNotEmpty()) {
                    TextButton(onClick = onClear) {
                        Text(text = stringResource(R.string.mx_share_clear_queue))
                    }
                }
            }
            if (queuedFiles.isNotEmpty()) {
                queuedFiles.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MxElevatedCard)
                            .padding(
                                horizontal = 12.dp,
                                vertical = 10.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = item.fileName,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onRemoveItem(index) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(
                                imageVector = NextIcons.Close,
                                contentDescription = null,
                                tint = MxMutedText,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                Button(
                    onClick = onLaunchQuickShare,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MxBlue,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Icon(
                        imageVector = NextIcons.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.mx_share_quick_share_launch),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferHistoryCard(
    history: List<MxShareHistoryItem>,
    onOpenReceivedFile: (MxShareHistoryItem) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MxCardSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.mx_share_history),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            if (history.isEmpty()) {
                Text(
                    text = stringResource(R.string.mx_share_no_history),
                    style = MaterialTheme.typography.bodySmall,
                    color = MxMutedText,
                )
            } else {
                history.forEachIndexed { idx, item ->
                    if (idx > 0) {
                        HorizontalDivider(color = MxElevatedCard)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (item.success) {
                                NextIcons.CheckBox
                            } else {
                                NextIcons.ErrorOutline
                            },
                            contentDescription = null,
                            tint = if (item.success) Color(0xFF4CAF50) else Color(0xFFE53935),
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.fileName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val detailText = item.savedPath.ifBlank { item.message }
                            Text(
                                text = "${Utils.formatFileSize(item.fileSizeBytes)} • $detailText",
                                style = MaterialTheme.typography.labelSmall,
                                color = MxMutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (item.success && item.isReceiving && item.savedUri != null) {
                            TextButton(onClick = { onOpenReceivedFile(item) }) {
                                Text(text = stringResource(R.string.mx_share_open_received))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatEta(seconds: Long): String {
    if (seconds < 60L) return "${seconds}s"
    val mins = seconds / 60L
    val secs = seconds % 60L
    return String.format(
        Locale.US,
        "%dm %02ds",
        mins,
        secs,
    )
}
