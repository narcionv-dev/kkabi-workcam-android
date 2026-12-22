package com.kkabi.workcam.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.kkabi.workcam.R
import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.domain.ContactLensCompany
import com.kkabi.workcam.domain.FilingPolicy
import com.kkabi.workcam.domain.LotParser
import com.kkabi.workcam.domain.ProductCodeParser
import com.kkabi.workcam.domain.SelectionPolicy
import com.kkabi.workcam.ui.WorkCamViewModel
import com.kkabi.workcam.ui.components.CompanyBadge
import com.kkabi.workcam.ui.components.FolderNameDialog
import com.kkabi.workcam.ui.components.FolderPickerDialog
import com.kkabi.workcam.ui.components.LotBadge
import com.kkabi.workcam.ui.components.PhotoImage
import com.kkabi.workcam.ui.components.ProductCodeBadge

/**
 * 파일링(폴더별) 공간 — 만기 없는 영구 보관.
 *
 * - 폴더별 사진 모아 보기(3열 그리드) · 폴더 추가 / 이름 변경 / 삭제(소속 사진 동시 정리)
 * - 사진마다 제품 코드(품번·모델코드) 배지를 모노스페이스로 따로 표시
 * - 제품 코드 검색 필터 — 입력하면 모든 폴더에서 일치하는 사진을 바로 보여 준다
 * - 길게 누르기/선택 → 다중 선택 → 공유(FileProvider)·갤러리 내보내기(MediaStore)·삭제
 */
@Composable
fun FilingScreen(
    vm: WorkCamViewModel,
    folders: List<FilingFolderEntity>,
    filedPhotos: List<PhotoEntity>,
    folderCounts: Map<Long, Int>,
    space: VaultSpace,
    onSpaceChange: (VaultSpace) -> Unit,
    onOpenDetail: (PhotoEntity) -> Unit,
    onExport: (List<Long>) -> Unit
) {
    val context = LocalContext.current
    var selectedFolderId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedFolder = folders.firstOrNull { it.id == selectedFolderId }
        ?: folders.firstOrNull { it.isDefault }
        ?: folders.firstOrNull()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searching = searchQuery.isNotBlank()
    // 회사 필터 — null = 전체. 선택하면 모든 폴더에서 해당 회사 사진만 보여 준다.
    var companyFilterRaw by rememberSaveable { mutableStateOf<String?>(null) }
    val companyFilter = ContactLensCompany.fromStorage(companyFilterRaw)
    val companyCounts = remember(filedPhotos) {
        filedPhotos.groupingBy { it.lotCompany }.eachCount()
    }
    val companyFilterOrder = listOf(
        ContactLensCompany.ALCON,
        ContactLensCompany.ACUVUE,
        ContactLensCompany.COOPER_VISION,
        ContactLensCompany.BAUSCH_LOMB,
        ContactLensCompany.INTEROJO,
        ContactLensCompany.UNKNOWN,
        ContactLensCompany.ETC
    )

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirmDeleteIds by remember { mutableStateOf<List<Long>?>(null) }
    var moveTargetIds by remember { mutableStateOf<List<Long>?>(null) }
    var showAddFolder by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FilingFolderEntity?>(null) }
    var deleteFolderTarget by remember { mutableStateOf<FilingFolderEntity?>(null) }

    val visiblePhotos: List<PhotoEntity> = remember(filedPhotos, selectedFolder?.id, searchQuery, companyFilterRaw) {
        val activeCompany = ContactLensCompany.fromStorage(companyFilterRaw)
        val base = if (searching || activeCompany != null) {
            filedPhotos.filter { photo ->
                val companyOk = activeCompany == null || photo.lotCompany == activeCompany
                val queryOk = !searching ||
                    ProductCodeParser.matches(photo.productCode, searchQuery) ||
                    LotParser.matches(photo.lot, searchQuery)
                companyOk && queryOk
            }
        } else {
            val folderId = selectedFolder?.id
            if (folderId == null) emptyList() else filedPhotos.filter { it.folderId == folderId }
        }
        base.sortedWith(
            compareByDescending<PhotoEntity> { it.capturedAt }.thenByDescending { it.id }
        )
    }

    LaunchedEffect(visiblePhotos, selectionMode) {
        if (!selectionMode) return@LaunchedEffect
        selectedIds = SelectionPolicy.retainVisible(selectedIds, visiblePhotos.map { it.id })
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
                Text(
                    text = FilingPolicy.folderSummary(folders.size, filedPhotos.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selectionMode) {
                TextButton(onClick = { exitSelection() }) { Text("선택 닫기") }
            } else {
                TextButton(
                    onClick = { selectionMode = true },
                    enabled = visiblePhotos.isNotEmpty()
                ) { Text("선택") }
                TextButton(onClick = { showAddFolder = true }) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("새 폴더")
                }
            }
        }

        // 임시 보관(7일) ↔ 파일링(폴더) 공간 전환 탭
        VaultSpaceTabs(selected = space, onSelect = { onSpaceChange(it) })

        // LOT · 제품 코드 검색 필터
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("LOT · 제품 코드 검색 (예: 2550550, RB5154)") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "검색 지우기")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )

        // 회사별 필터 칩 — 각 회사의 저장 사진 개수 표시
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "company-all") {
                FilterChip(
                    selected = companyFilter == null,
                    onClick = {
                        companyFilterRaw = null
                        exitSelection()
                    },
                    label = { Text("전체 ${filedPhotos.size}") }
                )
            }
            items(companyFilterOrder, key = { it.name }) { company ->
                val count = companyCounts[company] ?: 0
                // 기타는 저장된 사진이 있을 때만 칩을 보여 준다.
                if (company != ContactLensCompany.ETC || count > 0) {
                    FilterChip(
                        selected = companyFilter == company,
                        onClick = {
                            companyFilterRaw = company.storageValue
                            exitSelection()
                        },
                        label = { Text("${company.filterLabel} $count") }
                    )
                }
            }
        }

        if (searching || companyFilter != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val label = buildString {
                    companyFilter?.let { append("회사: ${it.storageValue}") }
                    if (searching) {
                        if (isNotEmpty()) append(" · ")
                        append("LOT·제품 코드 '${searchQuery.trim().uppercase()}'")
                    }
                    append(" · 전체 폴더")
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${visiblePhotos.size}장",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        } else {
            // 폴더 선택 칩 — 폴더를 고르면 회사 필터는 해제한다.
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(folders, key = { it.id }) { folder ->
                    FilterChip(
                        selected = folder.id == selectedFolder?.id,
                        onClick = {
                            selectedFolderId = folder.id
                            companyFilterRaw = null
                            exitSelection()
                        },
                        label = { Text("${folder.name} ${folderCounts[folder.id] ?: 0}") },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_folder),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
            if (selectedFolder != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedFolder.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${folderCounts[selectedFolder.id] ?: 0}장 · 만기 없음",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = FilingPolicy.folderKeywordsLabel(selectedFolder.keywords),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { renameTarget = selectedFolder }) { Text("수정") }
                    if (FilingPolicy.canDeleteFolder(selectedFolder)) {
                        TextButton(
                            onClick = { deleteFolderTarget = selectedFolder },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) { Text("삭제") }
                    }
                }
            }
        }

        // 다중 선택 헤더
        if (selectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        selectedIds = SelectionPolicy.toggleAll(selectedIds, visiblePhotos.map { it.id })
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val allSelected = visiblePhotos.isNotEmpty() && selectedIds.containsAll(visiblePhotos.map { it.id })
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

        // 사진 그리드
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (visiblePhotos.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = when {
                            searching -> "일치하는 LOT·제품 코드가 없습니다"
                            companyFilter != null -> "${companyFilter.filterLabel} 사진이 없습니다"
                            else -> "이 폴더에 저장된 사진이 없습니다"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = when {
                            searching || companyFilter != null ->
                                "LOT 은 일부만 입력해도 찾을 수 있고, 회사 필터와 함께 검색할 수 있습니다.\nLOT·회사는 사진 상세에서 직접 수정할 수 있습니다."
                            else ->
                                "촬영 직후 「폴더 저장」 또는 임시 보관함에서 사진을 옮겨 보관하세요.\n폴더 사진은 만기 없이 유지됩니다."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 6.dp,
                        bottom = 16.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(visiblePhotos, key = { it.id }) { photo ->
                        FilingPhotoTile(
                            photo = photo,
                            thumbPath = vm.photoStore.thumbFile(photo).absolutePath,
                            folderName = if (searching || companyFilter != null) {
                                folders.firstOrNull { it.id == photo.folderId }?.name
                            } else {
                                null
                            },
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

        // 다중 선택 일괄 작업 바
        if (selectionMode) {
            val selectedVisibleIds = SelectionPolicy.selectedVisible(selectedIds, visiblePhotos.map { it.id }).toSet()
            val selectedPhotos = visiblePhotos.filter { it.id in selectedVisibleIds }
            FilingSelectionBar(
                enabled = selectedPhotos.isNotEmpty(),
                onShare = {
                    vm.sharePhotos(context, selectedPhotos.map { it.id })
                    exitSelection()
                },
                onGallery = {
                    onExport(selectedPhotos.map { it.id })
                    exitSelection()
                },
                onMove = { moveTargetIds = selectedPhotos.map { it.id } },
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

    // 다른 폴더로 이동(재분류) — 자동 분류 추천 포함
    val moveTargets = moveTargetIds
    if (moveTargets != null) {
        FolderPickerDialog(
            vm = vm,
            photoIds = moveTargets,
            folders = folders,
            folderCounts = folderCounts,
            title = FilingPolicy.movePickerTitle(moveTargets.size),
            moveMode = true,
            onDismiss = { moveTargetIds = null },
            onPickFolder = { folder, code ->
                moveTargetIds = null
                vm.filePhotos(moveTargets, folder.id, code)
                exitSelection()
            },
            onCreateFolderAndFile = { name, code, keywords ->
                moveTargetIds = null
                vm.createFolderAndFile(name, moveTargets, code, keywords)
                exitSelection()
            }
        )
    }

    // 새 폴더 추가 — 이름과 자동 분류 키워드 입력
    if (showAddFolder) {
        FolderNameDialog(
            title = FilingPolicy.addFolderDialogTitle(),
            initialName = "",
            initialKeywords = "",
            confirmLabel = "만들기",
            otherNames = folders.map { it.name },
            onDismiss = { showAddFolder = false },
            onConfirm = { name, keywords ->
                vm.addFolder(name, keywords)
                showAddFolder = false
            }
        )
    }

    // 폴더 이름·자동 분류 키워드 수정
    val renaming = renameTarget
    if (renaming != null) {
        FolderNameDialog(
            title = FilingPolicy.updateFolderDialogTitle(),
            initialName = renaming.name,
            initialKeywords = renaming.keywords,
            confirmLabel = "저장",
            otherNames = folders.filter { it.id != renaming.id }.map { it.name },
            onDismiss = { renameTarget = null },
            onConfirm = { name, keywords ->
                vm.updateFolder(renaming.id, name, keywords)
                renameTarget = null
            }
        )
    }

    // 폴더 삭제 확인 — 소속 사진도 함께 영구 삭제됨을 명시
    val deletingFolder = deleteFolderTarget
    if (deletingFolder != null) {
        val count = folderCounts[deletingFolder.id] ?: 0
        AlertDialog(
            onDismissRequest = { deleteFolderTarget = null },
            title = { Text(FilingPolicy.deleteFolderConfirmTitle()) },
            text = { Text(FilingPolicy.deleteFolderConfirmMessage(deletingFolder.name, count)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteFolder(deletingFolder.id)
                    deleteFolderTarget = null
                    if (selectedFolderId == deletingFolder.id) selectedFolderId = null
                    exitSelection()
                }) {
                    Text(
                        text = FilingPolicy.deleteFolderConfirmLabel(count),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteFolderTarget = null }) { Text("취소") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FilingPhotoTile(
    photo: PhotoEntity,
    thumbPath: String,
    folderName: String?,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(shape)
            .then(
                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                else Modifier
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        PhotoImage(
            path = thumbPath,
            maxDimension = 320,
            modifier = Modifier.fillMaxSize()
        )
        if (selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary else Color(0x99000000)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        val company = photo.lotCompany
        if (photo.hasLot || company != ContactLensCompany.UNKNOWN) {
            CompanyBadge(
                company = company,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            val lot = photo.lot
            if (!lot.isNullOrBlank()) {
                LotBadge(lot = lot, modifier = Modifier.fillMaxWidth(0.95f))
            }
            val code = photo.productCode
            if (!code.isNullOrBlank()) {
                ProductCodeBadge(code = code)
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (folderName != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xCC0B1018)
                ) {
                    Text(
                        text = folderName,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            if (photo.quantity > 1) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = "×${photo.quantity}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FilingSelectionBar(
    enabled: Boolean,
    onShare: () -> Unit,
    onGallery: () -> Unit,
    onMove: () -> Unit,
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
                label = "이동",
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                },
                enabled = enabled,
                tint = MaterialTheme.colorScheme.tertiary,
                onClick = onMove,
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
