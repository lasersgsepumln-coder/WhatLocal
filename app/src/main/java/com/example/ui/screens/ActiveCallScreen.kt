package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.call.ActiveCallState
import com.example.core.call.CallPhase
import com.example.core.network.NetworkUtils
import com.example.ui.components.AvatarCircle
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusOnline
import java.util.concurrent.Executors

@Composable
fun ActiveCallScreen(
    callState: ActiveCallState,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onHangUp: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    onCameraFrame: (ImageProxy) -> Unit
) {
    val context = LocalContext.current
    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasAudioPerm = result[Manifest.permission.RECORD_AUDIO] ?: hasAudioPerm
        hasCameraPerm = result[Manifest.permission.CAMERA] ?: hasCameraPerm
    }

    LaunchedEffect(callState.phase, callState.isVideo) {
        if (callState.phase == CallPhase.OUTGOING_RINGING || callState.phase == CallPhase.ACTIVE) {
            val missing = mutableListOf<String>()
            if (!hasAudioPerm) missing.add(Manifest.permission.RECORD_AUDIO)
            if (callState.isCameraEnabled && !hasCameraPerm) missing.add(Manifest.permission.CAMERA)
            if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "call_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "pulse"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1A1230), DarkBackground, Color(0xFF0A0810))
                )
            )
    ) {
        // Remote Video Frame Layer
        if (callState.phase == CallPhase.ACTIVE && callState.remoteVideoFrame != null && callState.remoteCameraEnabled) {
            Image(
                bitmap = callState.remoteVideoFrame.asImageBitmap(),
                contentDescription = "Vídeo de ${callState.peerName}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Foreground UI
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Status
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = StatusOnline,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Cifrado local TLS · Sin servidores",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }

            // Center Caller Info (hidden when full remote video is active except subtle label)
            if (callState.remoteVideoFrame == null || !callState.remoteCameraEnabled || callState.phase != CallPhase.ACTIVE) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        if (callState.phase == CallPhase.INCOMING_RINGING || callState.phase == CallPhase.OUTGOING_RINGING) {
                            Box(
                                modifier = Modifier
                                    .size(144.dp)
                                    .scale(pulse)
                                    .clip(CircleShape)
                                    .background(ElectricViolet.copy(alpha = 0.22f))
                            )
                        }
                        AvatarCircle(
                            name = callState.peerName,
                            size = 112.dp
                        )
                    }
                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = callState.peerName,
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val statusLabel = if (callState.phase == CallPhase.ACTIVE) {
                        NetworkUtils.formatDuration(callState.durationSeconds)
                    } else {
                        callState.statusText
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (callState.phase == CallPhase.ACTIVE) StatusOnline else Color.White.copy(alpha = 0.8f)
                    )
                    if (callState.remoteMuted) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Interlocutor silenciado",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(1.dp))
            }

            // Bottom Controls
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (callState.phase == CallPhase.INCOMING_RINGING) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        CallActionCircle(
                            icon = Icons.Rounded.CallEnd,
                            label = "Rechazar",
                            background = StatusDanger,
                            onClick = onReject,
                            testTag = "call_reject_button"
                        )
                        CallActionCircle(
                            icon = if (callState.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                            label = "Aceptar",
                            background = StatusOnline,
                            onClick = {
                                val missing = mutableListOf<String>()
                                if (!hasAudioPerm) missing.add(Manifest.permission.RECORD_AUDIO)
                                if (callState.isVideo && !hasCameraPerm) missing.add(Manifest.permission.CAMERA)
                                if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
                                onAccept()
                            },
                            testTag = "call_accept_button"
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = Color.Black.copy(alpha = 0.55f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CallControlButton(
                                icon = if (callState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                active = callState.isMuted,
                                contentDescription = "Silenciar",
                                onClick = onToggleMute
                            )
                            CallControlButton(
                                icon = Icons.Rounded.VolumeUp,
                                active = callState.isSpeakerOn,
                                contentDescription = "Altavoz",
                                onClick = onToggleSpeaker
                            )
                            CallControlButton(
                                icon = if (callState.isCameraEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                active = callState.isCameraEnabled,
                                contentDescription = "Cámara",
                                onClick = {
                                    if (!hasCameraPerm && !callState.isCameraEnabled) {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                                    }
                                    onToggleCamera()
                                }
                            )
                            if (callState.isCameraEnabled) {
                                CallControlButton(
                                    icon = Icons.Rounded.Cameraswitch,
                                    active = false,
                                    contentDescription = "Cambiar cámara",
                                    onClick = onSwitchCamera
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = StatusDanger,
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onHangUp)
                                    .testTag("call_hangup_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.CallEnd,
                                        contentDescription = "Finalizar llamada",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Local Camera PiP Preview (when camera enabled and permission granted)
        if (callState.phase == CallPhase.ACTIVE && callState.isCameraEnabled && hasCameraPerm) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 64.dp, end = 16.dp)
                    .width(104.dp)
                    .height(144.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(2.dp, ElectricViolet, RoundedCornerShape(16.dp))
            ) {
                LocalCallCameraPreview(
                    useFrontCamera = callState.useFrontCamera,
                    onFrame = onCameraFrame
                )
            }
        }
    }
}

@Composable
private fun LocalCallCameraPreview(
    useFrontCamera: Boolean,
    onFrame: (ImageProxy) -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val executor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx -> PreviewView(ctx) },
        update = { previewView ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                runCatching {
                    val provider = future.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { ia ->
                            ia.setAnalyzer(executor) { image -> onFrame(image) }
                        }
                    val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA
                    else CameraSelector.DEFAULT_BACK_CAMERA
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                }
            }, ContextCompat.getMainExecutor(context))
        }
    )
}

@Composable
private fun CallActionCircle(
    icon: ImageVector,
    label: String,
    background: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = CircleShape,
            color = background,
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium), color = Color.White)
    }
}

@Composable
private fun CallControlButton(
    icon: ImageVector,
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (active) ElectricViolet else Color.White.copy(alpha = 0.16f),
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, tint = Color.White)
        }
    }
}
