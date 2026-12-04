package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CharacterMode
import com.example.model.IraMemorySnapshot
import com.example.ui.theme.DeepObsidian
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.IraCyan
import com.example.ui.theme.IraViolet
import com.example.ui.theme.NebulaSurface
import com.example.ui.theme.NebulaSurfaceElevated
import com.example.ui.theme.TextBright
import com.example.ui.theme.TextDim

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    memory: IraMemorySnapshot,
    onDismiss: () -> Unit,
    onSaveName: (String) -> Unit,
    onSelectMode: (CharacterMode) -> Unit,
    onClearMemory: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nameInput by remember(memory.userName) { mutableStateOf(memory.userName) }
    var showClearConfirm by remember { mutableStateOf(false) }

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
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleLarge,
                color = TextBright
            )

            // 1. User Name
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_name_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = IraCyan
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.settings_name_placeholder),
                                color = TextDim
                            )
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
                            .testTag("name_input")
                    )
                    Button(
                        onClick = { onSaveName(nameInput) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IraCyan,
                            contentColor = DeepObsidian
                        ),
                        modifier = Modifier.testTag("save_name_button")
                    ) {
                        Text(stringResource(R.string.settings_save_name))
                    }
                }
            }

            // 2. Character Mode
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_mode_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = IraViolet
                )
                CharacterMode.entries.forEach { mode ->
                    val selected = memory.characterMode == mode
                    val desc = when (mode) {
                        CharacterMode.DOST -> stringResource(R.string.mode_dost_desc)
                        CharacterMode.TEACHER -> stringResource(R.string.mode_teacher_desc)
                        CharacterMode.ASSISTANT -> stringResource(R.string.mode_assistant_desc)
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) NebulaSurfaceElevated else DeepObsidian.copy(alpha = 0.5f),
                        border = BorderStroke(
                            1.dp,
                            if (selected) IraCyan.copy(alpha = 0.65f) else Color(0xFF232E4D)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectMode(mode) }
                            .testTag("mode_${mode.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onSelectMode(mode) },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = IraCyan,
                                    unselectedColor = TextDim
                                )
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.displayTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextBright
                                )
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextDim
                                )
                            }
                        }
                    }
                }
            }

            // 3. Stored Memory Facts & Clear Memory
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_memory_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = IraCyan
                )
                if (memory.facts.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_memory_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextDim
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        memory.facts.forEach { fact ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = NebulaSurfaceElevated,
                                border = BorderStroke(1.dp, IraViolet.copy(alpha = 0.25f))
                            ) {
                                Text(
                                    text = fact,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextBright.copy(alpha = 0.90f),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    border = BorderStroke(1.dp, ErrorCoral.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorCoral),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("clear_memory_button")
                ) {
                    Text(stringResource(R.string.settings_clear_memory))
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = NebulaSurfaceElevated,
            titleContentColor = TextBright,
            textContentColor = TextDim,
            title = { Text(stringResource(R.string.settings_clear_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearMemory()
                    },
                    modifier = Modifier.testTag("confirm_clear_memory_button")
                ) {
                    Text(stringResource(R.string.settings_confirm), color = ErrorCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(R.string.settings_cancel), color = IraCyan)
                }
            }
        )
    }
}
