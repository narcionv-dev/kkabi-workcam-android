package com.kkabi.workcam.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kkabi.workcam.R
import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.domain.FilingPolicy
import com.kkabi.workcam.domain.ProductCodeParser
import com.kkabi.workcam.ui.WorkCamViewModel

/**
 * `📁 폴더 저장` 다이얼로그 — 폴더 선택(또는 즉석 새 폴더) + 제품 코드 입력.
 * 촬영 직후 빠른 분류 카드(1장/연속 N장), 임시 보관함 다중 선택, 사진 상세에서 함께 쓴다.
 * 열면 마지막 사진을 온디바이스 OCR 로 읽어 제품 코드 후보를 제안 칩으로 띄운다.
 */
@Composable
fun FolderPickerDialog(
    vm: WorkCamViewModel,
    photoIds: List<Long>,
    folders: List<FilingFolderEntity>,
    folderCounts: Map<Long, Int>,
    initialCode: String? = null,
    onDismiss: () -> Unit,
    onPickFolder: (FilingFolderEntity, String?) -> Unit,
    onCreateFolderAndFile: (String, String?) -> Unit
) {
    var code by remember(initialCode) { mutableStateOf(initialCode.orEmpty()) }
    var creatingNew by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    val suggestions by vm.ocrSuggestions.collectAsStateWithLifecycle()
    val loading by vm.ocrLoading.collectAsStateWithLifecycle()

    LaunchedEffect(photoIds) { vm.loadCodeSuggestions(photoIds) }
    DisposableEffect(Unit) { onDispose { vm.clearCodeSuggestions() } }

    val normalizedCode = ProductCodeParser.sanitizeInput(code)

    if (!creatingNew) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(FilingPolicy.pickerTitle(photoIds.size)) },
            text = {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(max = 460.dp)
                ) {
                    ProductCodeField(
                        code = code,
                        onCodeChange = { code = it },
                        loading = loading,
                        suggestions = suggestions
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "저장할 폴더 · 만기 없음 (영구 보관)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    if (folders.isEmpty()) {
                        Text(
                            text = "폴더를 준비하는 중입니다. 새 폴더를 만들어 저장하세요.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        folders.forEach { folder ->
                            val count = folderCounts[folder.id] ?: 0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(role = Role.Button) { onPickFolder(folder, normalizedCode) }
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_folder),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = folder.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${count}장",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) {
                                newName = ""
                                creatingNew = true
                            }
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = FilingPolicy.pickerNewFolderRowLabel(),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("취소") }
            }
        )
    } else {
        val nameError = remember(newName, folders) {
            if (newName.isBlank()) null
            else FilingPolicy.validateName(newName, folders.map { it.name })
        }
        val canCreate = newName.isNotBlank() && nameError == null
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(FilingPolicy.addFolderDialogTitle()) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { if (it.length <= FilingPolicy.MAX_NAME_LENGTH + 10) newName = it },
                        label = { Text("새 폴더 이름") },
                        placeholder = { Text("예: 선글라스, 뿔테, 고객 주문") },
                        singleLine = true,
                        isError = newName.isNotBlank() && nameError != null,
                        supportingText = {
                            Text(
                                text = if (newName.isNotBlank() && nameError != null) nameError
                                else "${FilingPolicy.MAX_NAME_LENGTH}자 이하",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "제품 코드: ${normalizedCode ?: "없음"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onCreateFolderAndFile(FilingPolicy.normalizeName(newName), normalizedCode) },
                    enabled = canCreate
                ) { Text(FilingPolicy.newFolderSaveLabel(photoIds.size)) }
            },
            dismissButton = {
                TextButton(onClick = { creatingNew = false }) { Text("뒤로") }
            }
        )
    }
}

/** 파일링 공간에서 새 폴더 추가 / 폴더 이름 변경에 쓰는 이름 입력 다이얼로그. */
@Composable
fun FolderNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    otherNames: Collection<String>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    val nameError = remember(name, otherNames) {
        if (name.isBlank()) null else FilingPolicy.validateName(name, otherNames)
    }
    val unchanged = FilingPolicy.normalizeName(name) == FilingPolicy.normalizeName(initialName)
    val canConfirm = name.isNotBlank() && nameError == null && !(initialName.isNotEmpty() && unchanged)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= FilingPolicy.MAX_NAME_LENGTH + 10) name = it },
                label = { Text("폴더 이름") },
                singleLine = true,
                isError = name.isNotBlank() && nameError != null,
                supportingText = {
                    Text(
                        text = if (name.isNotBlank() && nameError != null) nameError
                        else "${FilingPolicy.MAX_NAME_LENGTH}자 이하",
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(FilingPolicy.normalizeName(name)) },
                enabled = canConfirm
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        }
    )
}
