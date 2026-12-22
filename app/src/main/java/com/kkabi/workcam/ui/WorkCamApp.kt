package com.kkabi.workcam.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kkabi.workcam.R
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.ui.screens.CameraScreen
import com.kkabi.workcam.ui.screens.FilingScreen
import com.kkabi.workcam.ui.screens.PhotoDetailScreen
import com.kkabi.workcam.ui.screens.SettingsScreen
import com.kkabi.workcam.ui.screens.VaultFilter
import com.kkabi.workcam.ui.screens.VaultScreen
import com.kkabi.workcam.ui.screens.VaultSpace

enum class MainTab(val label: String) {
    CAMERA("촬영"),
    VAULT("보관함"),
    SETTINGS("설정")
}

@Composable
fun WorkCamApp(vm: WorkCamViewModel = viewModel()) {
    val photos by vm.photos.collectAsStateWithLifecycle()
    val filedPhotos by vm.filedPhotos.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val sessionCaptured by vm.sessionCaptured.collectAsStateWithLifecycle()
    val sessionCapturedIds by vm.sessionCapturedIds.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(MainTab.CAMERA) }
    var vaultFilter by rememberSaveable { mutableStateOf(VaultFilter.ALL) }
    var vaultSpace by rememberSaveable { mutableStateOf(VaultSpace.TEMP) }
    var detailPhotoId by rememberSaveable { mutableStateOf<Long?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(text, duration = SnackbarDuration.Short)
        vm.clearMessage()
    }

    // 보관함 화면 진입 시 만료 스캔 즉시 실행 (앱 실행 시 스캔은 ViewModel init 에서 수행)
    LaunchedEffect(tab) {
        if (tab == MainTab.VAULT) vm.runExpiryScan()
    }

    // 갤러리 저장 권한은 API 26~28 에서만 필요(WRITE_EXTERNAL_STORAGE). API 29+ 는 권한 없이 MediaStore 사용.
    val pendingExportIds = remember { mutableStateOf<List<Long>?>(null) }
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val ids = pendingExportIds.value
        pendingExportIds.value = null
        if (granted && ids != null) {
            vm.exportToGallery(ids)
        } else if (!granted) {
            vm.postMessage("갤러리 저장 권한이 거부되었습니다. Android 9 이하에서는 저장소 권한이 필요합니다.")
        }
    }
    val requestGalleryExport: (List<Long>) -> Unit = { ids ->
        if (vm.galleryExporter.hasPermission()) {
            vm.exportToGallery(ids)
        } else {
            pendingExportIds.value = ids
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    val detailPhoto = detailPhotoId?.let { id ->
        photos.firstOrNull { it.id == id } ?: filedPhotos.firstOrNull { it.id == id }
    }
    val pendingCount = photos.count { it.state == PhotoStatus.PENDING }
    val vaultCount = photos.size
    val folderCounts = folderCountsByFolder(filedPhotos)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (detailPhoto == null) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    MainTab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (item == MainTab.VAULT && vaultCount > 0) {
                                            Badge { Text(vaultCount.coerceAtMost(999).toString()) }
                                        }
                                    }
                                ) {
                                    when (item) {
                                        MainTab.CAMERA -> Icon(
                                            painter = painterResource(R.drawable.ic_tab_camera),
                                            contentDescription = null
                                        )
                                        MainTab.VAULT -> Icon(
                                            painter = painterResource(R.drawable.ic_tab_vault),
                                            contentDescription = null
                                        )
                                        MainTab.SETTINGS -> Icon(
                                            imageVector = Icons.Filled.Settings,
                                            contentDescription = null
                                        )
                                    }
                                }
                            },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                detailPhoto != null -> PhotoDetailScreen(
                    vm = vm,
                    photo = detailPhoto,
                    folders = folders,
                    folderCounts = folderCounts,
                    onClose = { detailPhotoId = null },
                    onExport = requestGalleryExport,
                    onSearchSameLot = { lot ->
                        // 같은 LOT 검색 — 검색어를 채우고 회사 필터를 전체로 초기화한 뒤 파일링 공간으로 이동한다.
                        if (vm.searchSameLot(lot)) {
                            detailPhotoId = null
                            vaultSpace = VaultSpace.FILING
                            tab = MainTab.VAULT
                        } else {
                            vm.postMessage("검색할 LOT가 없습니다.")
                        }
                    }
                )
                tab == MainTab.CAMERA -> CameraScreen(
                    vm = vm,
                    sessionCaptured = sessionCaptured,
                    sessionCapturedIds = sessionCapturedIds,
                    settings = settings,
                    pendingCount = pendingCount,
                    folders = folders,
                    folderCounts = folderCounts,
                    onOpenPending = {
                        vaultFilter = VaultFilter.PENDING
                        vaultSpace = VaultSpace.TEMP
                        tab = MainTab.VAULT
                    },
                    onOpenVault = { tab = MainTab.VAULT },
                    onExport = requestGalleryExport
                )
                tab == MainTab.VAULT -> if (vaultSpace == VaultSpace.FILING) {
                    FilingScreen(
                        vm = vm,
                        folders = folders,
                        filedPhotos = filedPhotos,
                        tempPhotos = photos,
                        folderCounts = folderCounts,
                        space = vaultSpace,
                        onSpaceChange = { vaultSpace = it },
                        onOpenDetail = { detailPhotoId = it.id },
                        onExport = requestGalleryExport
                    )
                } else {
                    VaultScreen(
                        vm = vm,
                        photos = photos,
                        folders = folders,
                        folderCounts = folderCounts,
                        filter = vaultFilter,
                        onFilterChange = { vaultFilter = it },
                        onOpenDetail = { detailPhotoId = it.id },
                        onExport = requestGalleryExport,
                        space = vaultSpace,
                        onSpaceChange = { vaultSpace = it }
                    )
                }
                else -> SettingsScreen(
                    vm = vm,
                    photos = photos,
                    filedPhotos = filedPhotos,
                    settings = settings,
                    scanning = scanning
                )
            }
        }
    }
}

private fun folderCountsByFolder(photos: List<com.kkabi.workcam.data.PhotoEntity>): Map<Long, Int> =
    photos.groupingBy { it.folderId ?: 0L }.eachCount()
