package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.YourWorldData
import com.example.model.YourWorldPick
import com.example.ui.theme.DeepObsidian
import com.example.ui.theme.IraCyan
import com.example.ui.theme.IraViolet
import com.example.ui.theme.NebulaSurface
import com.example.ui.theme.NebulaSurfaceElevated
import com.example.ui.theme.TextBright
import com.example.ui.theme.TextDim

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YourWorldSheet(
    yourWorldData: YourWorldData?,
    isLoading: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onPickSelected: (YourWorldPick) -> Unit,
    onAnswerOnboardingByVoice: () -> Unit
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(IraCyan.copy(alpha = 0.25f), IraViolet.copy(alpha = 0.25f)))
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = IraCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.your_world_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = TextBright
                        )
                        Text(
                            text = stringResource(R.string.your_world_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextDim
                        )
                    }
                }

                IconButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    modifier = Modifier.testTag("your_world_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.your_world_refresh),
                        tint = IraCyan
                    )
                }
            }

            if (isLoading) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = NebulaSurfaceElevated,
                    border = BorderStroke(1.dp, IraCyan.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = IraCyan, strokeWidth = 2.5.dp)
                        Text(
                            text = stringResource(R.string.your_world_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextDim
                        )
                    }
                }
            } else if (errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Button(
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(containerColor = IraCyan, contentColor = DeepObsidian)
                        ) {
                            Text(stringResource(R.string.your_world_refresh))
                        }
                    }
                }
            } else if (yourWorldData == null || yourWorldData.needsMoreInfo) {
                val questions = yourWorldData?.onboardingQuestions.orEmpty().ifEmpty {
                    listOf(
                        "आप अभी किस काम या पढ़ाई से जुड़े हैं?",
                        "आप किन विषयों या चीज़ों के बारे में अपडेट रहना पसंद करते हैं?",
                        "इस महीने आपका कौन-सा ख़ास लक्ष्य है जिसे आप आगे बढ़ाना चाहते हैं?"
                    )
                }
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = NebulaSurfaceElevated),
                    border = BorderStroke(1.dp, IraViolet.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.your_world_onboarding_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextBright
                        )
                        Text(
                            text = stringResource(R.string.your_world_onboarding_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextDim
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        questions.forEachIndexed { index, q ->
                            Text(
                                text = "${index + 1}. $q",
                                style = MaterialTheme.typography.bodyMedium,
                                color = IraCyan.copy(alpha = 0.92f)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = onAnswerOnboardingByVoice,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("your_world_answer_voice_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = IraCyan,
                                contentColor = DeepObsidian
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.your_world_answer_by_voice),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            } else {
                yourWorldData.picks.forEachIndexed { idx, pick ->
                    val (accent, icon) = when (idx) {
                        0 -> IraCyan to Icons.Rounded.WorkOutline
                        1 -> IraViolet to Icons.Rounded.School
                        else -> Color(0xFF38BDF8) to Icons.Rounded.Flag
                    }

                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = NebulaSurfaceElevated),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onPickSelected(pick) }
                            .testTag("your_world_pick_$idx")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = pick.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                                Text(
                                    text = pick.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextBright
                                )
                                Text(
                                    text = pick.summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextDim
                                )
                            }

                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = TextDim,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (yourWorldData.todaySummary.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = DeepObsidian.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, IraCyan.copy(alpha = 0.18f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.your_world_summary_title),
                                style = MaterialTheme.typography.labelMedium,
                                color = IraCyan
                            )
                            Text(
                                text = yourWorldData.todaySummary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextBright.copy(alpha = 0.90f)
                            )
                        }
                    }
                }
            }
        }
    }
}
