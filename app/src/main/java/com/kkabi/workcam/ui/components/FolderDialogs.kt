package com.kkabi.workcam.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kkabi.workcam.R
import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.domain.CompanyClassifier
import com.kkabi.workcam.domain.ContactLensCompany
import com.kkabi.workcam.domain.FilingPolicy
import com.kkabi.workcam.domain.FolderAutoClassifier
import com.kkabi.workcam.domain.LabelRecognizer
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
    title: String = FilingPolicy.pickerTitle(photoIds.size),
    moveMode: Boolean = false,
    onDismiss: () -> Unit,
    onPickFolder: (FilingFolderEntity, String?) -> Unit,
    onCreateFolderAndFile: (String, String?, String) -> Unit
) {
    var code by remember(initialCode) { mutableStateOf(initialCode.orEmpty()) }
    var creatingNew by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newKeywords by remember { mutableStateOf("") }

    val suggestions by vm.ocrSuggestions.collectAsStateWithLifecycle()
    val loading by vm.ocrLoading.collectAsStateWithLifecycle()
    val folderSuggestion by vm.ocrFolderSuggestion.collectAsStateWithLifecycle()
    val lotState by vm.ocrLotState.collectAsStateWithLifecycle()

    LaunchedEffect(photoIds) { vm.loadCodeSuggestions(photoIds) }
    DisposableEffect(Unit) { onDispose { vm.clearCodeSuggestions() } }

    val normalizedCode = ProductCodeParser.sanitizeInput(code)

    if (!creatingNew) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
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
                    val currentLotState = lotState
                    if (currentLotState != null &&
                        (currentLotState.lot != null || currentLotState.gtin != null ||
                            !currentLotState.productExpiry.isNullOrBlank())
                    ) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "LOT 기록 (자동 인식)",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.weight(1f))
                                    if (currentLotState.lotSource == LabelRecognizer.SOURCE_BARCODE) {
                                        Text(
                                            text = "✓ 바코드로 읽음",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                }
                                currentLotState.lot?.let { lot ->
                                    Text(
                                        text = "LOT $lot",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val detail = buildString {
                                    currentLotState.gtin?.let { append("GTIN $it") }
                                    currentLotState.productExpiry?.let {
                                        if (isNotEmpty()) append(" · ")
                                        append("EXP $it")
                                    }
                                }
                                if (detail.isNotEmpty()) {
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                currentLotState.productName?.takeIf { it.isNotBlank() }?.let { name ->
                                    Text(
                                        text = "제품라인 $name",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (currentLotState != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "제조 회사 (추천 · 직접 선택 가능)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        val selectedCompany = ContactLensCompany.fromStorage(currentLotState.company)
                            ?: ContactLensCompany.UNKNOWN
                        val recommendedCompany = if (currentLotState.isRecommendedCompany) selectedCompany else null
                        CompanySelectorRow(
                            selected = selectedCompany,
                            recommended = recommendedCompany,
                            onSelect = { company -> vm.selectCompany(photoIds, company.storageValue) }
                        )
                        if (currentLotState.manualCompanySelected) {
                            Text(
                                text = "직접 선택한 회사는 '직접 선택'으로 저장됩니다.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    val suggestion = folderSuggestion
                    if (!loading && suggestion != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "자동 분류 추천",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            onClick = { onPickFolder(suggestion.folder, normalizedCode) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = FilingPolicy.autoSuggestLabel(suggestion.folder.name),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = FilingPolicy.autoSuggestMatchedLabel(suggestion.matchedKeywords),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (moveMode) "이동" else "저장",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (moveMode) "이동할 폴더 · 만기 없음 (영구 보관)"
                        else "저장할 폴더 · 만기 없음 (영구 보관)",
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
                            val recommended = suggestion?.folder?.id == folder.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (recommended) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                        else Color.Transparent
                                    )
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
                                if (recommended) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Text(
                                            text = "추천",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                }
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
                                newKeywords = ""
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
        val keywordError = remember(newKeywords) { FolderAutoClassifier.validateKeywords(newKeywords) }
        val canCreate = newName.isNotBlank() && nameError == null && keywordError == null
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
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newKeywords,
                        onValueChange = {
                            if (it.length <= FolderAutoClassifier.MAX_KEYWORDS_LENGTH + 40) newKeywords = it
                        },
                        label = { Text("자동 분류 키워드 (쉼표로 구분)") },
                        placeholder = { Text("예: 테, 프레임, 브릿지, RB") },
                        isError = keywordError != null,
                        supportingText = {
                            Text(
                                text = keywordError ?: "사진에서 이 단어를 읽으면 이 폴더를 추천합니다",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        minLines = 1,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "제품 코드: ${normalizedCode ?: "없음"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val chosenCompany = ContactLensCompany.fromStorage(lotState?.company)
                        ?: ContactLensCompany.UNKNOWN
                    Text(
                        text = "제조 회사: ${chosenCompany.storageValue}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateFolderAndFile(
                            FilingPolicy.normalizeName(newName),
                            normalizedCode,
                            FolderAutoClassifier.normalizeKeywords(newKeywords)
                        )
                    },
                    enabled = canCreate
                ) { Text(FilingPolicy.newFolderSaveLabel(photoIds.size)) }
            },
            dismissButton = {
                TextButton(onClick = { creatingNew = false }) { Text("뒤로") }
            }
        )
    }
}

/** 파일링 공간에서 새 폴더 추가 / 폴더 이름·자동 분류 키워드 수정에 쓰는 입력 다이얼로그. */
@Composable
fun FolderNameDialog(
    title: String,
    initialName: String,
    initialKeywords: String = "",
    confirmLabel: String,
    otherNames: Collection<String>,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var keywords by remember(initialKeywords) { mutableStateOf(initialKeywords) }
    val nameError = remember(name, otherNames) {
        if (name.isBlank()) null else FilingPolicy.validateName(name, otherNames)
    }
    val keywordError = remember(keywords) { FolderAutoClassifier.validateKeywords(keywords) }
    val unchangedName = FilingPolicy.normalizeName(name) == FilingPolicy.normalizeName(initialName)
    val unchangedKeywords = FolderAutoClassifier.normalizeKeywords(keywords) ==
        FolderAutoClassifier.normalizeKeywords(initialKeywords)
    val isEdit = initialName.isNotEmpty()
    val canConfirm = name.isNotBlank() && nameError == null && keywordError == null &&
        !(isEdit && unchangedName && unchangedKeywords)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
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
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = keywords,
                    onValueChange = {
                        if (it.length <= FolderAutoClassifier.MAX_KEYWORDS_LENGTH + 40) keywords = it
                    },
                    label = { Text("자동 분류 키워드 (쉼표로 구분)") },
                    placeholder = { Text("예: 테, 프레임, 브릿지, RB") },
                    isError = keywordError != null,
                    supportingText = {
                        Text(
                            text = keywordError ?: (
                                "사진에서 이 단어를 읽으면 이 폴더를 추천합니다 · " +
                                    "최대 ${FolderAutoClassifier.MAX_KEYWORD_COUNT}개 / ${FolderAutoClassifier.MAX_KEYWORDS_LENGTH}자"
                            ),
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    minLines = 1,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        FilingPolicy.normalizeName(name),
                        FolderAutoClassifier.normalizeKeywords(keywords)
                    )
                },
                enabled = canConfirm
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        }
    )
}
