package com.example.ui.navigation

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.core.call.CallPhase
import com.example.core.network.NetworkUtils
import com.example.ui.MainViewModel
import com.example.ui.components.FingerprintBadge
import com.example.ui.components.WhatLocalLogoMark
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.CallsScreen
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.ConnectScreen
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.FilesHistoryScreen
import com.example.ui.screens.GroupCreateScreen
import com.example.ui.screens.GroupInfoScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning
import kotlinx.coroutines.launch

object Routes {
    const val CHATS = "chats"
    const val CALLS = "calls"
    const val CONTACTS = "contacts"
    const val SETTINGS = "settings"
    const val CHAT_DETAIL = "chat/{conversationId}"
    const val CONNECT = "connect/{tab}"
    const val GROUP_CREATE = "group_create"
    const val GROUP_INFO = "group_info/{conversationId}"
    const val FILES_HISTORY = "files_history"

    fun chatDetail(id: String) = "chat/${Uri.encode(id)}"
    fun connect(tab: Int = 0) = "connect/$tab"
    fun groupInfo(id: String) = "group_info/${Uri.encode(id)}"
}

private data class BottomNavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val mainTabs = listOf(
    BottomNavTab(Routes.CHATS, R.string.nav_chats, Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    BottomNavTab(Routes.CALLS, R.string.nav_calls, Icons.Rounded.Call, Icons.Outlined.Call),
    BottomNavTab(Routes.CONTACTS, R.string.nav_contacts, Icons.Rounded.People, Icons.Outlined.PeopleOutline),
    BottomNavTab(Routes.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings)
)

@Composable
fun WhatLocalAppRoot(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val pairedPeers by viewModel.pairedPeers.collectAsStateWithLifecycle()
    val discoveredPeers by viewModel.discoveredPeers.collectAsStateWithLifecycle()
    val isDiscovering by viewModel.isDiscovering.collectAsStateWithLifecycle()
    val discoveryStatus by viewModel.discoveryStatus.collectAsStateWithLifecycle()
    val connectedPeerIds by viewModel.connectedPeerIds.collectAsStateWithLifecycle()
    val serverRunning by viewModel.serverRunning.collectAsStateWithLifecycle()
    val activePort by viewModel.activePort.collectAsStateWithLifecycle()
    val localFingerprint by viewModel.localFingerprint.collectAsStateWithLifecycle()
    val localIp by viewModel.localIp.collectAsStateWithLifecycle()
    val callRecords by viewModel.callRecords.collectAsStateWithLifecycle()
    val allAttachments by viewModel.allAttachments.collectAsStateWithLifecycle()
    val storageUsage by viewModel.storageUsage.collectAsStateWithLifecycle()
    val callState by viewModel.callState.collectAsStateWithLifecycle()
    val pendingPairs by viewModel.pendingPairRequests.collectAsStateWithLifecycle()
    val pendingFiles by viewModel.pendingFileRequests.collectAsStateWithLifecycle()
    val apkWarning by viewModel.apkWarningAttachment.collectAsStateWithLifecycle()

    val totalUnread = remember(conversations) { conversations.sumOf { it.unreadCount } }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.openConversationEvent.collect { convId ->
            navController.navigate(Routes.chatDetail(convId)) {
                launchSingleTop = true
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showMainChrome = currentDestination?.route in mainTabs.map { it.route }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showMainChrome && !useNavRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        mainTabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
                                    if (tab.route == Routes.CHATS && totalUnread > 0) {
                                        BadgedBox(badge = { Badge { Text(totalUnread.coerceAtMost(99).toString()) } }) {
                                            Icon(icon, contentDescription = stringResource(tab.labelRes))
                                        }
                                    } else {
                                        Icon(icon, contentDescription = stringResource(tab.labelRes))
                                    }
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag("nav_tab_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showMainChrome && useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        header = {
                            Spacer(modifier = Modifier.height(12.dp))
                            WhatLocalLogoMark(size = 32.dp)
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    ) {
                        mainTabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = stringResource(tab.labelRes)) },
                                label = { Text(stringResource(tab.labelRes)) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.CHATS
                    ) {
                        composable(Routes.CHATS) {
                            ChatsScreen(
                                conversations = conversations,
                                pairedPeers = pairedPeers,
                                discoveredPeers = discoveredPeers,
                                connectedPeerIds = connectedPeerIds,
                                serverRunning = serverRunning,
                                activePort = activePort,
                                onOpenConversation = { id -> navController.navigate(Routes.chatDetail(id)) },
                                onOpenConnect = { tab -> navController.navigate(Routes.connect(tab)) },
                                onOpenCreateGroup = { navController.navigate(Routes.GROUP_CREATE) },
                                onTogglePin = viewModel::togglePinConversation,
                                onDeleteConversation = viewModel::deleteConversation,
                                onConnectDiscovered = viewModel::connectByDiscoveredPeer
                            )
                        }

                        composable(Routes.CALLS) {
                            CallsScreen(
                                callRecords = callRecords,
                                connectedPeerIds = connectedPeerIds,
                                onStartVoiceCall = viewModel::startVoiceCall,
                                onStartVideoCall = viewModel::startVideoCall,
                                onClearHistory = viewModel::clearCallRecords
                            )
                        }

                        composable(Routes.CONTACTS) {
                            ContactsScreen(
                                pairedPeers = pairedPeers,
                                connectedPeerIds = connectedPeerIds,
                                onStartChat = { peer ->
                                    viewModel.openConversationWithPeer(peer) { id ->
                                        navController.navigate(Routes.chatDetail(id))
                                    }
                                },
                                onStartVoiceCall = { peer -> viewModel.startVoiceCall(peer.deviceId, peer.effectiveName) },
                                onStartVideoCall = { peer -> viewModel.startVideoCall(peer.deviceId, peer.effectiveName) },
                                onRenamePeer = viewModel::renamePeer,
                                onUpdatePeerAvatar = viewModel::updatePeerAvatar,
                                onToggleBlockPeer = viewModel::toggleBlockPeer,
                                onDeletePeer = viewModel::deletePeer,
                                onOpenConnect = { navController.navigate(Routes.connect(0)) }
                            )
                        }

                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                localFingerprint = localFingerprint,
                                localIp = localIp,
                                activePort = activePort,
                                storageUsage = storageUsage,
                                onRefreshStorage = viewModel::refreshStorageUsage,
                                onUpdateDeviceName = viewModel::setDeviceName,
                                onUpdateAvatar = viewModel::setDeviceAvatar,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetAccent = viewModel::setAccentOption,
                                onSetNotifications = viewModel::setNotificationsEnabled,
                                onSetAutoDiscovery = viewModel::setAutoDiscoveryEnabled,
                                onSetVisibleOnLan = viewModel::setVisibleOnLan,
                                onSetRequireConnConfirm = viewModel::setRequireConnectionConfirmation,
                                onSetRequireFileConfirm = viewModel::setRequireFileConfirmation,
                                onOpenFilesHistory = { navController.navigate(Routes.FILES_HISTORY) },
                                onClearReceivedFiles = viewModel::clearReceivedFiles,
                                onDeleteAllConversations = viewModel::deleteAllConversations
                            )
                        }

                        composable(
                            route = Routes.CONNECT,
                            arguments = listOf(navArgument("tab") { type = NavType.IntType })
                        ) { entry ->
                            val initialTab = entry.arguments?.getInt("tab") ?: 0
                            LaunchedEffect(Unit) { viewModel.refreshNetworkInfo() }
                            ConnectScreen(
                                initialTab = initialTab,
                                settings = settings,
                                localIp = localIp,
                                activePort = activePort,
                                localFingerprint = localFingerprint,
                                discoveredPeers = discoveredPeers,
                                isDiscovering = isDiscovering,
                                discoveryStatus = discoveryStatus,
                                qrPayloadJson = viewModel.buildQrPayloadJson(),
                                onBack = { navController.popBackStack() },
                                onStartDiscovery = viewModel::startDiscovery,
                                onStopDiscovery = viewModel::stopDiscovery,
                                onConnectDiscovered = viewModel::connectByDiscoveredPeer,
                                onConnectQr = viewModel::connectByQr,
                                onRegenerateCode = viewModel::regeneratePairingCode,
                                onConnectByCode = viewModel::connectByPairingCode,
                                onConnectByIp = { ip, port -> viewModel.connectByIp(ip, port) },
                                onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                            )
                        }

                        composable(
                            route = Routes.CHAT_DETAIL,
                            arguments = listOf(navArgument("conversationId") { type = NavType.StringType })
                        ) { entry ->
                            val convId = Uri.decode(entry.arguments?.getString("conversationId").orEmpty())
                            val conversation by viewModel.observeConversation(convId).collectAsStateWithLifecycle(null)
                            val messages by viewModel.observeMessages(convId).collectAsStateWithLifecycle(emptyList())
                            val attachments by viewModel.observeConversationAttachments(convId).collectAsStateWithLifecycle(emptyList())
                            val members by viewModel.observeGroupMembers(convId).collectAsStateWithLifecycle(emptyList())

                            DisposableEffect(convId) {
                                viewModel.setActiveConversation(convId)
                                onDispose { viewModel.setActiveConversation(null) }
                            }

                            ChatDetailScreen(
                                conversation = conversation,
                                messages = messages,
                                attachments = attachments,
                                groupMembers = members,
                                connectedPeerIds = connectedPeerIds,
                                onBack = { navController.popBackStack() },
                                onSendMessage = { text, reply -> viewModel.sendTextMessage(convId, text, reply) },
                                onSendFile = { uri -> viewModel.sendFile(convId, uri) },
                                onCancelTransfer = { att -> viewModel.cancelTransfer(att, convId) },
                                onRetryTransfer = { att -> viewModel.retryTransfer(att, convId) },
                                onOpenAttachment = viewModel::openAttachment,
                                onShareAttachment = viewModel::shareAttachment,
                                onToggleReaction = { msg, emoji -> viewModel.toggleReaction(msg, emoji, convId) },
                                onDeleteMessage = { msg -> viewModel.deleteMessage(msg, convId) },
                                onStartVoiceCall = viewModel::startVoiceCall,
                                onStartVideoCall = viewModel::startVideoCall,
                                onOpenGroupInfo = { navController.navigate(Routes.groupInfo(convId)) },
                                onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                            )
                        }

                        composable(Routes.GROUP_CREATE) {
                            GroupCreateScreen(
                                pairedPeers = pairedPeers,
                                connectedPeerIds = connectedPeerIds,
                                onBack = { navController.popBackStack() },
                                onCreateGroup = { name, uri, selected ->
                                    viewModel.createGroup(name, uri, selected) { groupId ->
                                        navController.popBackStack()
                                        navController.navigate(Routes.chatDetail(groupId))
                                    }
                                }
                            )
                        }

                        composable(
                            route = Routes.GROUP_INFO,
                            arguments = listOf(navArgument("conversationId") { type = NavType.StringType })
                        ) { entry ->
                            val convId = Uri.decode(entry.arguments?.getString("conversationId").orEmpty())
                            val conversation by viewModel.observeConversation(convId).collectAsStateWithLifecycle(null)
                            val members by viewModel.observeGroupMembers(convId).collectAsStateWithLifecycle(emptyList())
                            GroupInfoScreen(
                                conversation = conversation,
                                members = members,
                                pairedPeers = pairedPeers,
                                connectedPeerIds = connectedPeerIds,
                                localDeviceId = settings.deviceId,
                                onBack = { navController.popBackStack() },
                                onAddMember = { peer -> viewModel.addMemberToGroup(convId, peer) },
                                onRemoveMember = { peerId -> viewModel.removeMemberFromGroup(convId, peerId) }
                            )
                        }

                        composable(Routes.FILES_HISTORY) {
                            FilesHistoryScreen(
                                attachments = allAttachments,
                                onBack = { navController.popBackStack() },
                                onOpenAttachment = viewModel::openAttachment,
                                onShareAttachment = viewModel::shareAttachment,
                                onDeleteAttachment = viewModel::deleteAttachment
                            )
                        }
                    }
                }
            }
        }

        // Full-screen Active / Incoming Call Overlay
        AnimatedVisibility(
            visible = callState.phase != CallPhase.IDLE,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            ActiveCallScreen(
                callState = callState,
                onAccept = viewModel::acceptCall,
                onReject = viewModel::rejectCall,
                onHangUp = viewModel::hangUpCall,
                onToggleMute = viewModel::toggleMute,
                onToggleSpeaker = viewModel::toggleSpeaker,
                onToggleCamera = viewModel::toggleCamera,
                onSwitchCamera = viewModel::switchCamera,
                onCameraFrame = viewModel::sendCameraFrame
            )
        }
    }

    // Global Incoming Pairing Approval Dialog
    pendingPairs.firstOrNull()?.let { req ->
        AlertDialog(
            onDismissRequest = { },
            shape = RoundedCornerShape(24.dp),
            icon = { Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Solicitud de conexión local") },
            text = {
                Column {
                    Text("${req.displayName} quiere emparejarse con este dispositivo desde ${req.ipAddress}.")
                    Spacer(modifier = Modifier.height(10.dp))
                    FingerprintBadge(fingerprint = req.certFingerprint)
                    if (req.codeMatched) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Código temporal verificado correctamente.", color = StatusOnline, style = MaterialTheme.typography.labelMedium)
                    } else if (req.pairingCodeUsed.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Atención: el código introducido no coincide.", color = StatusWarning, style = MaterialTheme.typography.labelMedium)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.approvePairRequest(req) }) {
                    Text("Aprobar y emparejar")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.rejectPairRequest(req) }) {
                    Text("Rechazar", color = StatusDanger)
                }
            }
        )
    }

    // Global Incoming File Approval Dialog
    pendingFiles.firstOrNull()?.let { fileReq ->
        AlertDialog(
            onDismissRequest = { },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    if (fileReq.isApk) Icons.Rounded.WarningAmber else Icons.Rounded.Security,
                    contentDescription = null,
                    tint = if (fileReq.isApk) StatusWarning else MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(if (fileReq.isApk) "Advertencia: archivo APK entrante" else "Confirmar archivo entrante") },
            text = {
                Column {
                    Text("${fileReq.senderName} quiere enviarte:")
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("${fileReq.fileName} (${NetworkUtils.formatBytes(fileReq.sizeBytes)})", style = MaterialTheme.typography.titleSmall)
                    if (fileReq.isApk) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Este archivo es un instalador APK. Si lo aceptas, solo se guardará en tu carpeta de descargas sin instalarse automáticamente.",
                            color = StatusWarning,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (fileReq.sha256.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        FingerprintBadge(fingerprint = fileReq.sha256)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.acceptFileRequest(fileReq) }) {
                    Text("Recibir")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.rejectFileRequest(fileReq) }) {
                    Text("Rechazar", color = StatusDanger)
                }
            }
        )
    }

    // APK Safety Inspection Warning Dialog
    apkWarning?.let { att ->
        AlertDialog(
            onDismissRequest = viewModel::dismissApkWarning,
            shape = RoundedCornerShape(24.dp),
            icon = { Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StatusWarning) },
            title = { Text(stringResource(R.string.apk_warning_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.apk_warning_body))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Archivo: ${att.fileName}", style = MaterialTheme.typography.titleSmall)
                    Text("Tamaño: ${NetworkUtils.formatBytes(att.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                    if (att.sha256.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        FingerprintBadge(fingerprint = att.sha256)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Ubicación: ${att.localPath}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.openApkFolderLocation(att) }) {
                    Text("Abrir ubicación")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissApkWarning) {
                    Text("Cerrar")
                }
            }
        )
    }
}
