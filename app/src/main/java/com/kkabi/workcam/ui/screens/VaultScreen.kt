package com.kkabi.workcam.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import com.kkabi.workcam.R
import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.DeleteAllPolicy
import com.kkabi.workcam.domain.ExpiryPolicy
import com.kkabi.workcam.domain.PhotoNaming
import com.kkabi.workcam.domain.SelectionPolicy
import com.kkabi.workcam.domain.formatBytes
import com.kkabi.workcam.domain.formatRemainingShort
import com.kkabi.workcam.ui.WorkCamViewModel
import com.kkabi.workcam.ui.components.FolderPickerDialog
import com.kkabi.workcam.ui.components.PhotoImage
import com.kkabi.workcam.ui.components.ProductCodeBadge
import kotlinx.coroutines.delay

enum class VaultFilter(val label: String) {
    ALL("전체"),
    PENDING("미분류"),
    ATTENTION("만료 임박"),
    EXPIRED("만료됨")
}

/** 보관함의 두 공간 — 7일 임시 보관함과 만기 없는 파일링(폴더). */
enum class VaultSpace(val label: String) {
    TEMP("임시 보관 (7일)"),
    FILING("파일링 (폴더)")
}

/** 보관함 상단 공간 전환 탭 — 임시 보관(7일) ↔ 파일링(폴더). */
@Composable
internal fun VaultSpaceTabs(
    selected: VaultSpace,
    onSelect: (VaultSpace) -> Unit
) {
    TabRow(
        selectedTabIndex = selected.ordinal,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth()
    ) {
        VaultSpace.entries.forEach { space ->
            Tab(
                selected = space == selected,
                onClick = { onSelect(space) },
                text = {
                    Text(
                        text = space.label,
                        fontWeight = if (space == selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            )
        }
    }
}

/**
 * 7일 임시 보관함.
 * - 진입할 때마다(root) 만료 스캔을 즉시 실행
 * - 상단 만료(D-1) 배너·만료됨 배너, 카드에 상태·만료 날짜·남은 일수(D-n)
 * - 카드 탭 → 상세(공유·갤러리 저장·+7일 연장·즉시 삭제), 길게 누르기/선택 → 다중 선택 일괄 분류
 * - 헤더 `전체 삭제` → 만료·상태와 무관하게 보관함의 모든 사진을 확인 다이얼로그(`전체 삭제(N장)`) 뒤 일괄 삭제
 */
@Composable
fun VaultScreen(
    vm: WorkCamViewModel,
    photos: List<PhotoEntity>,
    folders: List<FilingFolderEntity>,
    folderCounts: Map<Long, Int>,
    filter: VaultFilter,
    onFilterChange: (VaultFilter) -> Unit,
    onOpenDetail: (PhotoEntity) -> Unit,
    onExport: (List<Long>) -> Unit,
    space: VaultSpace,
    onSpaceChange: (VaultSpace) -> Unit
) {
    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val context = LocalContext.current

    val expired = photos.filter { it.state == PhotoStatus.EXPIRED }
        .sortedBy { it.expiresAt ?: Long.MAX_VALUE }
    val expiringSoon = photos
        .filter { it.state != PhotoStatus.EXPIRED && ExpiryPolicy.isExpiringSoon(it.expiresAt, now) }
        .sortedBy { it.expiresAt ?: Long.MAX_VALUE }
    val pending = photos
        .filter { it.state == PhotoStatus.PENDING }
        .sortedByDescending { it.capturedAt }

    val visible: List<PhotoEntity> = when (filter) {
        VaultFilter.ALL -> photos.sortedWith(
            compareBy<PhotoEntity> { if (it.state == PhotoStatus.EXPIRED) 0 else 1 }
                .thenBy { it.expiresAt ?: Long.MAX_VALUE }
                .thenByDescending { it.capturedAt }
        )
        VaultFilter.PENDING -> pending
        VaultFilter.ATTENTION -> (expired + expiringSoon).distinctBy { it.id }
            .sortedBy { it.expiresAt ?: Long.MAX_VALUE }
        VaultFilter.EXPIRED -> expired
    }

    val countAll = photos.size
    val countPending = pending.size
    val countAttention = expiringSoon.size + expired.size
    val countExpired = expired.size

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirmDeleteIds by remember { mutableStateOf<List<Long>?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var fileTargetIds by remember { mutableStateOf<List<Long>?>(null) }

    // 필터·탭·사진 목록이 바뀌면 화면에 보이지 않는 선택 ID 는 남기지 않는다(현재 보이는 목록과 교집합 유지).
    LaunchedEffect(visible, selectionMode) {
        if (!selectionMode) return@LaunchedEffect
        selectedIds = SelectionPolicy.retainVisible(selectedIds, visible.map { it.id })
    }

    // 전체 삭제 확인 중 보관함이 비게 되면(자동 정리·다른 삭제) 다이얼로그를 닫는다.
    LaunchedEffect(confirmDeleteAll, countAll) {
        if (confirmDeleteAll && !DeleteAllPolicy.canDeleteAll(countAll)) {
            confirmDeleteAll = false
        }
    }

    fun exitSelection() {
        selectionMode = false
        selectedIds = emptySet()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // 헤더
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "보관함",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                val totalBytes = photos.sumOf { it.sizeBytes }
                Text(
                    text = "${photos.size}장 · ${formatBytes(totalBytes)} · 7일 임시 보관",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selectionMode) {
                TextButton(onClick = { exitSelection() }) { Text("선택 닫기") }
            } else {
                TextButton(
                    onClick = { confirmDeleteAll = true },
                    enabled = DeleteAllPolicy.canDeleteAll(countAll),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("전체 삭제")
                }
                TextButton(
                    onClick = { selectionMode = true },
                    enabled = visible.isNotEmpty()
                ) { Text("선택") }
            }
        }

        // 임시 보관(7일) ↔ 파일링(폴더) 공간 전환 탭 — 선택 중 공간을 바꾸면 다중 선택을 닫는다.
        VaultSpaceTabs(
            selected = space,
            onSelect = {
                if (selectionMode) exitSelection()
                onSpaceChange(it)
            }
        )

        // 다중 선택 헤더
        if (selectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        selectedIds = SelectionPolicy.toggleAll(selectedIds, visible.map { it.id })
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val allSelected = visible.isNotEmpty() && selectedIds.containsAll(visible.map { it.id })
                Checkbox(checked = allSelected, onCheckedChange = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (allSelected) "전체 해제" else "전체 선택",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.weight(1f))
                if (selectedIds.isNotEmpty()) {
                    Text(
                        text = "${selectedIds.size}장 선택됨",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
            }
        }

        // 상단 배너 — 만료됨 / 만료 직전(D-1)
        if (!selectionMode) {
            if (expired.isNotEmpty()) {
                val soonest = expired.minOf {
                    ExpiryPolicy.graceEndsAt(it.expiresAt ?: 0L, it.expiredAt ?: now)
                }
                VaultBanner(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    title = "만료된 사진 ${expired.size}장 — 처리 필요",
                    body = "가장 빠른 사진은 ${formatRemainingShort(soonest - now)} 후 자동 삭제됩니다. " +
                        "갤러리 저장·공유·+7일 연장 또는 즉시 삭제를 선택하세요.",
                    actionLabel = "보기",
                    onAction = { onFilterChange(VaultFilter.EXPIRED) }
                )
            }
            if (expiringSoon.isNotEmpty()) {
                VaultBanner(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    title = "만료 예정 D-1 · ${expiringSoon.size}장",
                    body = "24시간 안에 만료됩니다. 중요한 사진은 지금 갤러리 저장·공유·+7일 연장하세요.",
                    actionLabel = "확인",
                    onAction = { onFilterChange(VaultFilter.ATTENTION) }
                )
            }
        }

        // 필터 칩
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filter == VaultFilter.ALL,
                onClick = { onFilterChange(VaultFilter.ALL) },
                label = { Text("전체 $countAll") }
            )
            FilterChip(
                selected = filter == VaultFilter.PENDING,
                onClick = { onFilterChange(VaultFilter.PENDING) },
                label = { Text("미분류 $countPending") }
            )
            FilterChip(
                selected = filter == VaultFilter.ATTENTION,
                onClick = { onFilterChange(VaultFilter.ATTENTION) },
                label = { Text("만료 임박 $countAttention") }
            )
            FilterChip(
                selected = filter == VaultFilter.EXPIRED,
                onClick = { onFilterChange(VaultFilter.EXPIRED) },
                label = { Text("만료됨 $countExpired") }
            )
        }

        // 목록
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (visible.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_tab_vault),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (filter == VaultFilter.ALL) "보관함이 비어 있습니다" else "해당하는 사진이 없습니다",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "촬영한 사진은 갤러리에 노출되지 않고 여기에 7일간 임시 보관됩니다.\n중요한 사진만 골라 갤러리 저장·공유로 옮기세요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 4.dp,
                        bottom = 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visible, key = { it.id }) { photo ->
                        PhotoCard(
                            photo = photo,
                            now = now,
                            thumbPath = vm.photoStore.thumbFile(photo).absolutePath,
                            selectionMode = selectionMode,
                            selected = photo.id in selectedIds,
                            onClick = {
                                if (selectionMode) {
                                    selectedIds = if (photo.id in selectedIds) {
                                        selectedIds - photo.id
                                    } else {
                                        selectedIds + photo.id
                                    }
                                } else {
                                    onOpenDetail(photo)
                                }
                            },
                            onLongClick = {
                                selectionMode = true
                                selectedIds = selectedIds + photo.id
                            }
                        )
                    }
                }
            }
        }

        // 다중 선택 일괄 분류 바 — 화면에 보이는 목록에서 선택된 사진만 대상으로 한다.
        if (selectionMode) {
            val selectedVisibleIds = SelectionPolicy.selectedVisible(selectedIds, visible.map { it.id }).toSet()
            val selectedPhotos = visible.filter { it.id in selectedVisibleIds }
            val allPending = selectedPhotos.isNotEmpty() && selectedPhotos.all { it.state == PhotoStatus.PENDING }
            SelectionActionBar(
                enabled = selectedPhotos.isNotEmpty(),
                extendLabel = if (allPending) "7일 보관" else "+7일 연장",
                onShare = {
                    vm.sharePhotos(context, selectedPhotos.map { it.id })
                    exitSelection()
                },
                onGallery = {
                    onExport(selectedPhotos.map { it.id })
                    exitSelection()
                },
                onExtend = {
                    vm.extendOrKeep(selectedPhotos.map { it.id })
                    exitSelection()
                },
                onFileToFolder = { fileTargetIds = selectedPhotos.map { it.id } },
                onDelete = { confirmDeleteIds = selectedPhotos.map { it.id } }
            )
        }
    }

    // 삭제 확인
    val deleteTargets = confirmDeleteIds
    if (deleteTargets != null) {
        AlertDialog(
            onDismissRequest = { confirmDeleteIds = null },
            title = { Text("사진 삭제") },
            text = {
                Text(
                    "선택한 ${deleteTargets.size}장을 즉시 삭제할까요?\n" +
                        "원본·썸네일·기록이 함께 삭제되며 되돌릴 수 없습니다."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deletePhotos(deleteTargets)
                    confirmDeleteIds = null
                    exitSelection()
                }) {
                    Text("즉시 삭제", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteIds = null }) { Text("취소") }
            }
        )
    }

    // 임시보관 전체 삭제 확인 — 만료·상태와 무관하게 보관함의 모든 사진이 대상
    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text(DeleteAllPolicy.dialogTitle()) },
            text = { Text(DeleteAllPolicy.confirmMessage(countAll)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteAllPhotos()
                        confirmDeleteAll = false
                        exitSelection()
                    },
                    enabled = DeleteAllPolicy.canDeleteAll(countAll)
                ) {
                    Text(
                        text = DeleteAllPolicy.confirmLabel(countAll),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) { Text("취소") }
            }
        )
    }

    // 임시 보관함 사진을 파일링 폴더로 이동(영구 파일링 전환) — 제품 코드 입력·OCR 제안 포함
    val fileTargets = fileTargetIds
    if (fileTargets != null) {
        FolderPickerDialog(
            vm = vm,
            photoIds = fileTargets,
            folders = folders,
            folderCounts = folderCounts,
            onDismiss = { fileTargetIds = null },
            onPickFolder = { folder, code ->
                fileTargetIds = null
                vm.filePhotos(fileTargets, folder.id, code)
                exitSelection()
            },
            onCreateFolderAndFile = { name, code, keywords ->
                fileTargetIds = null
                vm.createFolderAndFile(name, fileTargets, code, keywords)
                exitSelection()
            }
        )
    }
}

@Composable
private fun VaultBanner(
    containerColor: Color,
    contentColor: Color,
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor
                )
            }
            TextButton(onClick = onAction) {
                Text(actionLabel, color = contentColor, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoCard(
    photo: PhotoEntity,
    now: Long,
    thumbPath: String,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val container = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    Surface(
        shape = shape,
        color = container,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { onClick() })
            }
            PhotoImage(
                path = thumbPath,
                maxDimension = 300,
                modifier = Modifier
                    .size(68.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(photo = photo)
                    Spacer(Modifier.width(6.dp))
                    DayChip(photo = photo, now = now)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = PhotoNaming.formatDateTime(photo.capturedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = expiryLine(photo, now),
                    style = MaterialTheme.typography.bodySmall,
                    color = when (photo.state) {
                        PhotoStatus.EXPIRED -> MaterialTheme.colorScheme.error
                        else -> if (ExpiryPolicy.isExpiringSoon(photo.expiresAt, now)) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    },
                    maxLines = 2
                )
                val productCode = photo.productCode
                if (!productCode.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    ProductCodeBadge(code = productCode)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${photo.width}×${photo.height} · ${formatBytes(photo.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun expiryLine(photo: PhotoEntity, now: Long): String {
    val expiresAt = photo.expiresAt ?: return "만기 없음 (영구 보관)"
    return when {
        photo.state == PhotoStatus.EXPIRED -> {
            val graceEnd = ExpiryPolicy.graceEndsAt(expiresAt, photo.expiredAt ?: now)
            "만료됨 · ${formatRemainingShort(graceEnd - now)} 후 자동 삭제"
        }
        ExpiryPolicy.isExpiringSoon(expiresAt, now) ->
            "만료 예정 ${PhotoNaming.formatDateTime(expiresAt)} · " +
                "${formatRemainingShort(expiresAt - now)} 남음"
        else ->
            "만료 예정 ${PhotoNaming.formatDateTime(expiresAt)} · " +
                ExpiryPolicy.dayLabel(expiresAt, now)
    }
}

@Composable
private fun StatusChip(photo: PhotoEntity) {
    val (label, container, content) = when (photo.state) {
        PhotoStatus.PENDING -> Triple(
            "미분류",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        PhotoStatus.TEMP -> Triple(
            "임시보관",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        PhotoStatus.EXPIRED -> Triple(
            "만료됨",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        PhotoStatus.FILED -> Triple(
            "파일링",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
    SmallChip(label, container, content)
}

@Composable
private fun DayChip(photo: PhotoEntity, now: Long) {
    val expiresAt = photo.expiresAt
    when {
        photo.state == PhotoStatus.EXPIRED -> {
            val graceEnd = ExpiryPolicy.graceEndsAt(expiresAt ?: now, photo.expiredAt ?: now)
            SmallChip(
                "유예 ${formatRemainingShort(graceEnd - now)}",
                MaterialTheme.colorScheme.errorContainer,
                MaterialTheme.colorScheme.onErrorContainer
            )
        }
        expiresAt == null -> SmallChip(
            "영구",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        ExpiryPolicy.isExpiringSoon(expiresAt, now) -> SmallChip(
            "만료 예정 ${ExpiryPolicy.dayLabel(expiresAt, now)}",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        else -> SmallChip(
            ExpiryPolicy.dayLabel(expiresAt, now),
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun SmallChip(label: String, container: Color, content: Color) {
    Surface(shape = RoundedCornerShape(6.dp), color = container) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SelectionActionBar(
    enabled: Boolean,
    extendLabel: String,
    onShare: () -> Unit,
    onGallery: () -> Unit,
    onExtend: () -> Unit,
    onFileToFolder: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BarAction(
                label = "공유",
                icon = { Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(22.dp)) },
                enabled = enabled,
                tint = Color(0xFF93C5FD),
                onClick = onShare,
                modifier = Modifier.weight(1f)
            )
            BarAction(
                label = "갤러리",
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_gallery_save),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                },
                enabled = enabled,
                tint = MaterialTheme.colorScheme.secondary,
                onClick = onGallery,
                modifier = Modifier.weight(1f)
            )
            BarAction(
                label = "폴더로",
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                },
                enabled = enabled,
                tint = MaterialTheme.colorScheme.tertiary,
                onClick = onFileToFolder,
                modifier = Modifier.weight(1f)
            )
            BarAction(
                label = extendLabel,
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_extend),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                },
                enabled = enabled,
                tint = MaterialTheme.colorScheme.primary,
                onClick = onExtend,
                modifier = Modifier.weight(1f)
            )
            BarAction(
                label = "삭제",
                icon = { Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(22.dp)) },
                enabled = enabled,
                tint = MaterialTheme.colorScheme.error,
                onClick = onDelete,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
internal fun BarAction(
    label: String,
    icon: @Composable () -> Unit,
    enabled: Boolean,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides if (enabled) tint else tint.copy(alpha = 0.35f)
    ) {
        Column(
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            icon()
            Spacer(Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
