package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.ChatMessage
import com.example.model.IraAnimState
import com.example.ui.components.IraCharacterCanvas
import com.example.ui.components.SettingsSheet
import com.example.ui.components.YourWorldSheet
import com.example.ui.theme.DeepNavyBottom
import com.example.ui.theme.DeepObsidian
import com.example.ui.theme.IraCyan
import com.example.ui.theme.IraCyanBright
import com.example.ui.theme.IraViolet
import com.example.ui.theme.MidnightBlue
import com.example.ui.theme.NebulaSurface
import com.example.ui.theme.NebulaSurfaceElevated
import com.example.ui.theme.TextBright
import com.example.ui.theme.TextDim

@Composable
fun IraMainScreen(
    viewModel: IraViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showSettings by remember { mutableStateOf(false) }
    var showYourWorld by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var useNewAvatar by remember { mutableStateOf(true) }
    var typedInput by remember { mutableStateOf("") }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            viewModel.onMicPermissionDenied()
        } else {
            viewModel.dismissNotice()
            viewModel.onMicToggleTap()
        }
    }

    val handleMicToggle: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.onMicToggleTap()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(MidnightBlue, DeepObsidian, DeepNavyBottom)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.Center)
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Thin sci-fi glowing top status bar
            TopStatusGlowLine(animState = uiState.animState)

            // Top Utility Row: Your World + Keyboard + History
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = NebulaSurfaceElevated.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, IraCyan.copy(alpha = 0.30f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            showYourWorld = true
                            viewModel.loadYourWorldIfNeeded()
                        }
                        .testTag("your_world_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = stringResource(R.string.cd_your_world),
                            tint = IraCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(R.string.your_world_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextBright
                        )
                        Text(
                            text = "• ${uiState.memory.characterMode.shortBadge}",
                            style = MaterialTheme.typography.labelMedium,
                            color = IraViolet
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = { viewModel.toggleTypeSheet(!uiState.showTypeSheet) },
                        modifier = Modifier.testTag("type_toggle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Keyboard,
                            contentDescription = stringResource(R.string.cd_type_message),
                            tint = if (uiState.showTypeSheet) IraCyan else TextDim
                        )
                    }
                    IconButton(
                        onClick = { showHistory = true },
                        modifier = Modifier.testTag("history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = stringResource(R.string.cd_history),
                            tint = TextDim
                        )
                    }
                }
            }

            // Above the panel: pill toggle ("new" with cyan dot | "classic") + small teal gear button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AvatarStylePillToggle(
                    isNewSelected = useNewAvatar,
                    onSelectNew = { useNewAvatar = it }
                )

                IconButton(
                    onClick = { showSettings = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_button")
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF08212A),
                        border = BorderStroke(1.dp, Color(0xFF1CC5C8).copy(alpha = 0.55f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = Color(0xFF3FC1D9),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // Center Animated Smoke Woman HUD / Classic Avatar
            IraCharacterCanvas(
                animState = uiState.animState,
                voiceEnergy = uiState.voiceEnergy,
                activeOrbs = uiState.activeOrbs,
                useNewSmokeHud = useNewAvatar,
                onToggleMic = handleMicToggle,
                onPowerStop = { viewModel.stopAllVoiceActivity() },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.32f)
            )

            // Conversation Display Area
            val replyScroll = rememberScrollState()
            LaunchedEffect(uiState.iraDisplayText) {
                replyScroll.animateScrollTo(replyScroll.maxValue)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.62f)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                AnimatedVisibility(
                    visible = uiState.liveUserTranscript.isNotBlank(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Text(
                        text = uiState.liveUserTranscript,
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        color = TextDim.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(replyScroll),
                    contentAlignment = Alignment.Center
                ) {
                    val displayText = uiState.iraDisplayText
                    if (displayText.isNotBlank()) {
                        Text(
                            text = displayText,
                            style = MaterialTheme.typography.titleLarge,
                            color = TextBright,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("ira_reply_text")
                        )
                    } else if (uiState.animState == IraAnimState.THINKING) {
                        Text(
                            text = "…",
                            style = MaterialTheme.typography.headlineMedium,
                            color = IraCyan.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                AnimatedVisibility(visible = uiState.statusNotice != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = NebulaSurfaceElevated.copy(alpha = 0.90f),
                        border = BorderStroke(1.dp, IraViolet.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = uiState.statusNotice.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextBright,
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.statusNotice?.contains("अनुमति") == true) {
                                TextButton(
                                    onClick = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                ) {
                                    Text(stringResource(R.string.mic_permission_grant), color = IraCyan)
                                }
                            }
                        }
                    }
                }
            }

            // Optional compact typing bar when user toggles keyboard
            AnimatedVisibility(visible = uiState.showTypeSheet) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = typedInput,
                        onValueChange = { typedInput = it },
                        placeholder = {
                            Text(stringResource(R.string.type_hint), color = TextDim)
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = IraCyan,
                            unfocusedBorderColor = Color(0xFF283558),
                            focusedTextColor = TextBright,
                            unfocusedTextColor = TextBright,
                            cursorColor = IraCyan
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("typed_message_input")
                    )
                    IconButton(
                        onClick = {
                            val msg = typedInput.trim()
                            if (msg.isNotEmpty()) {
                                typedInput = ""
                                viewModel.sendMessageToIra(msg)
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(IraCyan)
                            .testTag("send_typed_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.cd_send_message),
                            tint = DeepObsidian
                        )
                    }
                }
            }

            // Bottom Control Dock: Status label + Hold-to-Talk Glowing Mic + Swipe-up Your World handle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, dragAmount ->
                            if (dragAmount < -18f && !showYourWorld) {
                                showYourWorld = true
                                viewModel.loadYourWorldIfNeeded()
                            }
                        }
                    }
                    .padding(bottom = 14.dp, top = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val statusLabel = when (uiState.animState) {
                    IraAnimState.IDLE -> stringResource(R.string.status_idle)
                    IraAnimState.LISTENING -> stringResource(R.string.status_listening)
                    IraAnimState.THINKING -> stringResource(R.string.status_thinking)
                    IraAnimState.SPEAKING -> stringResource(R.string.status_speaking)
                }

                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = when (uiState.animState) {
                        IraAnimState.LISTENING -> IraCyanBright
                        IraAnimState.THINKING -> IraViolet
                        IraAnimState.SPEAKING -> IraCyan
                        IraAnimState.IDLE -> TextDim
                    },
                    modifier = Modifier.testTag("ira_status_label")
                )

                TapToToggleMicButton(
                    animState = uiState.animState,
                    onToggle = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            viewModel.onMicToggleTap()
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                )

                // Subtle swipe-up cue for Your World
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            showYourWorld = true
                            viewModel.loadYourWorldIfNeeded()
                        }
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = null,
                        tint = TextDim.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Your World • आज की झलक",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextDim.copy(alpha = 0.75f)
                    )
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            memory = uiState.memory,
            onDismiss = { showSettings = false },
            onSaveName = { viewModel.saveUserName(it) },
            onSelectMode = { viewModel.setCharacterMode(it) },
            onClearMemory = {
                viewModel.clearMemory()
                showSettings = false
            }
        )
    }

    if (showYourWorld) {
        YourWorldSheet(
            yourWorldData = uiState.memory.yourWorldData,
            isLoading = uiState.yourWorldLoading,
            errorMessage = uiState.yourWorldError,
            onDismiss = { showYourWorld = false },
            onRefresh = { viewModel.loadYourWorldIfNeeded(forceRefresh = true) },
            onPickSelected = { pick ->
                showYourWorld = false
                viewModel.openYourWorldPickConversation(pick)
            },
            onAnswerOnboardingByVoice = {
                showYourWorld = false
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    viewModel.onMicToggleTap()
                }
            }
        )
    }

    if (showHistory) {
        ChatHistorySheet(
            messages = uiState.memory.chatHistory,
            onDismiss = { showHistory = false }
        )
    }
}

@Composable
private fun AvatarStylePillToggle(
    isNewSelected: Boolean,
    onSelectNew: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color(0xFF061921),
        border = BorderStroke(1.dp, Color(0xFF1CC5C8).copy(alpha = 0.40f))
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Surface(
                onClick = { onSelectNew(true) },
                shape = RoundedCornerShape(50),
                color = if (isNewSelected) Color(0xFF0E3A47) else Color.Transparent,
                modifier = Modifier.testTag("toggle_avatar_new")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isNewSelected) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF5FD3E6))
                        )
                    }
                    Text(
                        text = "new",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isNewSelected) Color(0xFFE8FDFF) else TextDim
                    )
                }
            }

            Surface(
                onClick = { onSelectNew(false) },
                shape = RoundedCornerShape(50),
                color = if (!isNewSelected) Color(0xFF0E3A47) else Color.Transparent,
                modifier = Modifier.testTag("toggle_avatar_classic")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!isNewSelected) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF5FD3E6))
                        )
                    }
                    Text(
                        text = "classic",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (!isNewSelected) Color(0xFFE8FDFF) else TextDim
                    )
                }
            }
        }
    }
}

@Composable
private fun TopStatusGlowLine(animState: IraAnimState) {
    val infinite = rememberInfiniteTransition(label = "top_glow")
    val pulse by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "top_pulse"
    )
    val alpha = when (animState) {
        IraAnimState.IDLE -> 0.25f
        IraAnimState.LISTENING -> 0.9f
        IraAnimState.THINKING -> pulse * 0.85f
        IraAnimState.SPEAKING -> 0.5f + pulse * 0.45f
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.5.dp)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        IraCyan.copy(alpha = alpha),
                        IraViolet.copy(alpha = alpha),
                        Color.Transparent
                    )
                )
            )
    )
}

@Composable
private fun TapToToggleMicButton(
    animState: IraAnimState,
    onToggle: () -> Unit
) {
    val isListening = animState == IraAnimState.LISTENING
    val infinite = rememberInfiniteTransition(label = "mic_pulse")
    val pulseScale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.26f,
        animationSpec = infiniteRepeatable(
            animation = tween(750),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mic_ring_scale"
    )

    val ringScale by animateFloatAsState(
        targetValue = if (isListening) pulseScale else 1f,
        animationSpec = tween(220),
        label = "ring_scale_smooth"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(104.dp)
    ) {
        // Outer glowing pulsing ring while listening
        Box(
            modifier = Modifier
                .size(92.dp)
                .scale(ringScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            (if (isListening) IraCyanBright else IraCyan).copy(
                                alpha = if (isListening) 0.52f else 0.16f
                            ),
                            Color.Transparent
                        )
                    )
                )
        )

        Surface(
            onClick = onToggle,
            shape = CircleShape,
            color = if (isListening) IraCyan.copy(alpha = 0.28f) else NebulaSurfaceElevated,
            border = BorderStroke(
                width = if (isListening) 2.5.dp else 1.5.dp,
                brush = Brush.linearGradient(
                    if (isListening) listOf(IraCyanBright, IraCyan)
                    else listOf(IraCyan.copy(alpha = 0.75f), IraViolet.copy(alpha = 0.65f))
                )
            ),
            modifier = Modifier
                .size(74.dp)
                .testTag("mic_toggle_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = stringResource(R.string.cd_mic_button),
                    tint = if (isListening) IraCyanBright else TextBright,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatHistorySheet(
    messages: List<ChatMessage>,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NebulaSurface,
        contentColor = TextBright,
        scrimColor = Color.Black.copy(alpha = 0.72f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "हाल की बातचीत",
                style = MaterialTheme.typography.titleLarge,
                color = TextBright
            )
            if (messages.isEmpty()) {
                Text(
                    text = "अभी कोई बातचीत सहेजी नहीं गई है। माइक टैप करके इरा से बात शुरू करें।",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextDim
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(messages) { msg ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (msg.isUser) Color(0xFF122338) else NebulaSurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (msg.isUser) IraCyan.copy(alpha = 0.28f) else IraViolet.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = if (msg.isUser) "आप" else "इरा",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (msg.isUser) IraCyan else IraViolet
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextBright
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
