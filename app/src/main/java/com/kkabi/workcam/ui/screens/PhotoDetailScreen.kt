package com.kkabi.workcam.ui.screens

import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kkabi.workcam.R
import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.ExpiryPolicy
import com.kkabi.workcam.domain.FilingPolicy
import com.kkabi.workcam.domain.PhotoNaming
import com.kkabi.workcam.domain.formatBytes
import com.kkabi.workcam.domain.formatRemainingShort
import com.kkabi.workcam.ui.WorkCamViewModel
import com.kkabi.workcam.ui.components.FolderPickerDialog
import com.kkabi.workcam.ui.components.LotEditDialog
import com.kkabi.workcam.ui.components.LotSummaryCard
import com.kkabi.workcam.ui.components.PhotoImage
import com.kkabi.workcam.ui.components.ProductCodeEditDialog
import kotlinx.coroutines.delay

/** 보관함 사진 상세 — 크게 보기 + 제품 코드 + 공유 / 갤러리 저장 / 폴더 저장 / 연장 / 삭제. */
@SuppressLint("ProduceStateDoesNotAssignValue") // producer 안에서 value 를 할당한다(Compose lint 오탐)
@Composable
fun PhotoDetailScreen(
    vm: WorkCamViewModel,
    photo: PhotoEntity,
    folders: List<FilingFolderEntity>,
    folderCounts: Map<Long, Int>,
    onClose: () -> Unit,
    onExport: (List<Long>) -> Unit,
    onSearchSameLot: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var confirmDelete by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }
    var showCodeEditor by remember { mutableStateOf(false) }
    var showLotEditor by remember { mutableStateOf(false) }
    val now by produceState(initialValue = System.currentTimeMillis(), photo.id) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }

    val filed = photo.folderId != null
    val folderName = folders.firstOrNull { it.id == photo.folderId }?.name ?: "폴더"
    val productCode = photo.productCode

    val suggestion by vm.photoSuggestion.collectAsStateWithLifecycle()
    val suggestionLoading by vm.photoSuggestionLoading.collectAsStateWithLifecycle()
    val suggestedCode by vm.photoSuggestedCode.collectAsStateWithLifecycle()
    // 상세를 열면 온디바이스 OCR 로 글자를 읽어 자동 분류 추천을 계산한다(닫을 때 작업·메모리 정리).
    LaunchedEffect(photo.id) { vm.loadPhotoSuggestion(photo.id) }
    DisposableEffect(photo.id) { onDispose { vm.clearPhotoSuggestion() } }

    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "뒤로",
                    tint = Color.White
                )
            }
            Text(
                text = if (filed) "파일링 사진" else "사진",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.weight(1f))
            when {
                filed -> Text(
                    text = "만기 없음",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 12.dp)
                )
                photo.state == PhotoStatus.EXPIRED -> Text(
                    text = "만료됨",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(end = 12.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            PhotoImage(
                path = vm.photoStore.photoFile(photo).absolutePath,
                maxDimension = 1600,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                // 상태 요약
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (filed) {
                        SmallChip(
                            "파일링",
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "만기 없음 · $folderName",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        when (photo.state) {
                            PhotoStatus.PENDING -> SmallChip(
                                "미분류",
                                MaterialTheme.colorScheme.secondaryContainer,
                                MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            PhotoStatus.TEMP -> SmallChip(
                                "임시보관",
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            PhotoStatus.EXPIRED -> SmallChip(
                                "만료됨",
                                MaterialTheme.colorScheme.errorContainer,
                                MaterialTheme.colorScheme.onErrorContainer
                            )
                            PhotoStatus.FILED -> SmallChip(
                                "파일링",
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        val expiresAt = photo.expiresAt
                        val statusText = when {
                            expiresAt == null -> "만기 없음"
                            photo.state == PhotoStatus.EXPIRED -> {
                                val graceEnd = ExpiryPolicy.graceEndsAt(expiresAt, photo.expiredAt ?: now)
                                "유예 ${formatRemainingShort(graceEnd - now)} 후 자동 삭제"
                            }
                            else -> {
                                val remaining = formatRemainingShort(expiresAt - now)
                                if (ExpiryPolicy.isExpiringSoon(expiresAt, now)) {
                                    "만료 예정 D-1 · $remaining 남음"
                                } else {
                                    "${ExpiryPolicy.dayLabel(expiresAt, now)} · $remaining 남음"
                                }
                            }
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (photo.state == PhotoStatus.EXPIRED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                }

                val explain = when {
                    filed -> "만기 없는 파일링 폴더($folderName)에 저장된 사진입니다. 자동 삭제되지 않습니다."
                    photo.state == PhotoStatus.PENDING ->
                        "촬영 직후 사진입니다. 7일 임시보관으로 확정하거나 폴더 저장·갤러리 저장·공유·삭제를 고르세요."
                    photo.state == PhotoStatus.EXPIRED ->
                        "만료 시각이 지났습니다. 유예가 끝나면 원본·썸네일·기록이 함께 자동 삭제됩니다.\n폴더에 저장하면 영구 보관되며 만료 대상에서 빠집니다."
                    else -> null
                }
                if (explain != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = explain,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(10.dp))

                // LOT 기록 — 회사·제품·GTIN·LOT·EXP·수량을 일반 OCR 보다 크게 강조
                LotSummaryCard(
                    photo = photo,
                    onEdit = { showLotEditor = true },
                    onCopyLot = {
                        val lot = photo.lot
                        if (!lot.isNullOrBlank()) {
                            clipboard.setText(AnnotatedString(lot))
                            vm.postMessage("LOT 복사됨: $lot")
                        }
                    },
                    onSearchSameLot = {
                        val lot = photo.lot
                        if (!lot.isNullOrBlank()) onSearchSameLot(lot)
                    }
                )

                Spacer(Modifier.height(10.dp))

                // 제품 코드 — 모노스페이스 배지로 따로 표시 + 직접 입력/수정
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "제품 코드",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = productCode ?: "없음",
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = if (productCode != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = { showCodeEditor = true }) {
                            Text(if (productCode == null) "입력" else "수정")
                        }
                    }
                }

                // 자동 분류 추천 — 온디바이스 OCR 텍스트와 폴더 키워드 매칭
                val currentSuggestion = suggestion
                if (suggestionLoading || currentSuggestion != null) {
                    Spacer(Modifier.height(8.dp))
                    if (currentSuggestion != null) {
                        val isCurrentFolder = photo.folderId == currentSuggestion.folder.id
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "자동 분류 추천",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = FilingPolicy.autoSuggestLabel(currentSuggestion.folder.name),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = FilingPolicy.autoSuggestMatchedLabel(currentSuggestion.matchedKeywords),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isCurrentFolder) {
                                    Text(
                                        text = "현재 폴더",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                } else {
                                    TextButton(onClick = {
                                        vm.filePhotos(
                                            listOf(photo.id),
                                            currentSuggestion.folder.id,
                                            photo.productCode ?: suggestedCode
                                        )
                                    }) { Text(if (filed) "이동" else "저장") }
                                }
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "사진 글자를 읽어 폴더를 추천하는 중…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                InfoRow("촬영", PhotoNaming.formatFull(photo.capturedAt))
                InfoRow(
                    "만료 예정",
                    if (filed) {
                        "없음 · 만기 없는 영구 보관"
                    } else {
                        val expiresAt = photo.expiresAt
                        if (expiresAt == null) {
                            "없음 · 만기 없는 영구 보관"
                        } else if (photo.state == PhotoStatus.EXPIRED) {
                            "${PhotoNaming.formatDateTime(expiresAt)} · 만료됨"
                        } else {
                            "${PhotoNaming.formatDateTime(expiresAt)} · ${ExpiryPolicy.dayLabel(expiresAt, now)}"
                        }
                    }
                )
                InfoRow("크기", "${photo.width}×${photo.height} · ${formatBytes(photo.sizeBytes)}")
                InfoRow(
                    "저장 위치",
                    if (filed) "파일링 폴더 · $folderName (갤러리 비노출)"
                    else "앱 내부 임시 보관 (갤러리 비노출)"
                )

                Spacer(Modifier.height(12.dp))

                // 공유 / 갤러리 저장
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { vm.sharePhotos(context, listOf(photo.id)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("공유")
                    }
                    FilledTonalButton(
                        onClick = { onExport(listOf(photo.id)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_gallery_save),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("갤러리 저장")
                    }
                }
                Spacer(Modifier.height(8.dp))

                if (!filed) {
                    // 폴더 저장 / 7일 보관·연장
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { showFolderPicker = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_folder),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("폴더 저장")
                        }
                        FilledTonalButton(
                            onClick = {
                                if (photo.state == PhotoStatus.PENDING) {
                                    vm.confirmKeep(listOf(photo.id))
                                } else {
                                    vm.extendOrKeep(listOf(photo.id))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_extend),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (photo.state == PhotoStatus.PENDING) "7일 임시보관" else "+7일 연장")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                } else {
                    // 파일링 사진 재분류 — 다른 폴더로 이동(폴더 선택 다이얼로그에 자동 분류 추천 표시)
                    OutlinedButton(
                        onClick = { showFolderPicker = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_folder),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("폴더 이동")
                    }
                    Spacer(Modifier.height(8.dp))
                }

                OutlinedButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("즉시 삭제", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    if (showFolderPicker) {
        FolderPickerDialog(
            vm = vm,
            photoIds = listOf(photo.id),
            folders = folders,
            folderCounts = folderCounts,
            initialCode = photo.productCode,
            title = if (filed) FilingPolicy.movePickerTitle(1) else FilingPolicy.pickerTitle(1),
            moveMode = filed,
            onDismiss = { showFolderPicker = false },
            onPickFolder = { folder, code ->
                showFolderPicker = false
                vm.filePhotos(listOf(photo.id), folder.id, code)
            },
            onCreateFolderAndFile = { name, code, keywords ->
                showFolderPicker = false
                vm.createFolderAndFile(name, listOf(photo.id), code, keywords)
            }
        )
    }

    if (showCodeEditor) {
        ProductCodeEditDialog(
            vm = vm,
            photo = photo,
            onDismiss = { showCodeEditor = false }
        )
    }

    if (showLotEditor) {
        LotEditDialog(
            vm = vm,
            photo = photo,
            onDismiss = { showLotEditor = false }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("사진 삭제") },
            text = { Text("이 사진을 즉시 삭제할까요?\n원본·썸네일·기록이 함께 삭제되며 되돌릴 수 없습니다.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deletePhotos(listOf(photo.id))
                    onClose()
                }) {
                    Text("즉시 삭제", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("취소") }
            }
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(70.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
