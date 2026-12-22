package com.kkabi.workcam.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kkabi.workcam.R
import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.domain.CaptureSessionPolicy
import com.kkabi.workcam.domain.ExpiryPolicy
import com.kkabi.workcam.domain.FilingPolicy
import com.kkabi.workcam.domain.PhotoNaming
import com.kkabi.workcam.settings.AppSettings
import com.kkabi.workcam.ui.WorkCamViewModel
import com.kkabi.workcam.ui.components.FolderPickerDialog
import com.kkabi.workcam.ui.components.PhotoImage

/**
 * 앱 실행 즉시 보이는 카메라 화면.
 * - 촬영하면 app 내부 저장소에 바로 저장(기본 7일 임시 보관, 만료 시각 기준)
 * - 연속 촬영 가능 — 촬영 직후 하단 카드에서 즉시 삭제 / 7일 보관 / 갤러리 / 공유
 *   (2장 이상 연속 촬영하면 이번 촬영 묶음 N장을 썸네일 스트립으로 보여주고 공유·일괄 처리한다)
 * - 상단 '미분류 N장' 으로 한 화면 일괄 분류(보관함 미분류 필터 + 다중 선택)로 이동
 */
@Composable
fun CameraScreen(
    vm: WorkCamViewModel,
    sessionCaptured: List<PhotoEntity>,
    sessionCapturedIds: List<Long>,
    settings: AppSettings,
    pendingCount: Int,
    folders: List<FilingFolderEntity>,
    folderCounts: Map<Long, Int>,
    onOpenPending: () -> Unit,
    onOpenVault: () -> Unit,
    onExport: (List<Long>) -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var requestedOnce by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission && !requestedOnce) {
            requestedOnce = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (hasPermission) {
        CameraContent(
            vm = vm,
            sessionCaptured = sessionCaptured,
            sessionCapturedIds = sessionCapturedIds,
            settings = settings,
            pendingCount = pendingCount,
            folders = folders,
            folderCounts = folderCounts,
            onOpenPending = onOpenPending,
            onOpenVault = onOpenVault,
            onExport = onExport
        )
    } else {
        CameraPermissionScreen(
            onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = {
                runCatching {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")
                    )
                    context.startActivity(intent)
                }
            }
        )
    }
}

@Composable
private fun CameraPermissionScreen(
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_tab_camera),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "카메라 권한이 필요합니다",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "앱을 열면 바로 촬영할 수 있도록 카메라 권한만 사용합니다.\n촬영한 사진은 갤러리에 노출되지 않고 앱 내부에 7일간 임시 보관됩니다.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRequest) {
            Text("카메라 권한 허용")
        }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onOpenSettings) {
            Text("앱 설정 열기")
        }
    }
}

@Composable
private fun CameraContent(
    vm: WorkCamViewModel,
    sessionCaptured: List<PhotoEntity>,
    sessionCapturedIds: List<Long>,
    settings: AppSettings,
    pendingCount: Int,
    folders: List<FilingFolderEntity>,
    folderCounts: Map<Long, Int>,
    onOpenPending: () -> Unit,
    onOpenVault: () -> Unit,
    onExport: (List<Long>) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var cameraReady by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var lensFacing by rememberSaveable { mutableStateOf(CameraSelector.LENS_FACING_BACK) }
    // 카메라 오류 뒤 '다시 시도'가 같은 설정으로도 재바인딩되게 하는 시도 카운터
    var bindAttempt by remember { mutableStateOf(0) }

    DisposableEffect(lifecycleOwner, lensFacing, bindAttempt) {
        val future = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null
        var disposed = false

        val listener = Runnable {
            if (disposed) return@Runnable
            try {
                val cameraProvider = future.get()
                provider = cameraProvider
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                val selector = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                capture.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
                imageCapture = capture
                cameraReady = true
                cameraError = null
            } catch (t: Throwable) {
                cameraReady = false
                imageCapture = null
                if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                    // 전면 카메라가 없는 기기 — 후면으로 되돌린다.
                    lensFacing = CameraSelector.LENS_FACING_BACK
                } else {
                    cameraError = "카메라를 열 수 없습니다: ${t.message ?: "오류"}"
                }
            }
        }
        future.addListener(listener, executor)

        onDispose {
            disposed = true
            runCatching { provider?.unbindAll() }
            imageCapture = null
            cameraReady = false
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        if (!cameraReady) {
            if (cameraError != null) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = cameraError ?: "",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(onClick = {
                        cameraError = null
                        bindAttempt++
                    }) {
                        Text("다시 시도")
                    }
                }
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // 상단 오버레이 — 상태바 아래
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onOpenPending,
                shape = RoundedCornerShape(50),
                color = if (pendingCount > 0) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f)
                } else {
                    Color(0xB3161C24)
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.List,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (pendingCount > 0) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            Color.White
                        }
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (pendingCount > 0) "미분류 ${pendingCount}장 정리" else "업무용 촬영",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (pendingCount > 0) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            Color.White
                        }
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Surface(
                onClick = {
                    lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                        CameraSelector.LENS_FACING_FRONT
                    } else {
                        CameraSelector.LENS_FACING_BACK
                    }
                },
                shape = RoundedCornerShape(50),
                color = Color(0xB3161C24)
            ) {
                Text(
                    text = if (lensFacing == CameraSelector.LENS_FACING_BACK) "전·후면 전환" else "전면 카메라",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // 하단 오버레이 — 촬영 직후 빠른 분류 카드 + 셔터
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xB3000000))
                    )
                )
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (sessionCaptured.isNotEmpty() && settings.showQuickClassifyCard) {
                QuickCaptureCard(
                    vm = vm,
                    photos = sessionCaptured,
                    sessionIds = sessionCapturedIds,
                    folders = folders,
                    folderCounts = folderCounts,
                    onExport = onExport,
                    onDismiss = { vm.dismissQuickCard() }
                )
                Spacer(Modifier.height(12.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // 왼쪽: 보관함
                Column(
                    modifier = Modifier
                        .width(76.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = onOpenVault)
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_tab_vault),
                        contentDescription = "보관함",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("보관함", color = Color.White, style = MaterialTheme.typography.labelSmall)
                }

                // 셔터 — 연속 촬영을 위해 계속 누를 수 있다
                Box(
                    modifier = Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (cameraReady) Color.White else Color(0x66FFFFFF))
                        .clickable(
                            enabled = cameraReady,
                            role = Role.Button,
                            onClickLabel = "촬영"
                        ) { takePhoto(context, imageCapture, previewView, vm) }
                        .semantics { contentDescription = "촬영" }
                )

                // 오른쪽: 미분류 빠른 분류
                Column(
                    modifier = Modifier
                        .width(76.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = onOpenPending)
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "빠른 분류",
                            tint = if (pendingCount > 0) MaterialTheme.colorScheme.secondary else Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                        if (pendingCount > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Text(
                                    text = pendingCount.coerceAtMost(99).toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondary,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("빠른 분류", color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private fun takePhoto(
    context: android.content.Context,
    imageCapture: ImageCapture?,
    previewView: PreviewView,
    vm: WorkCamViewModel
) {
    val capture = imageCapture
    if (capture == null) {
        vm.postMessage("카메라가 아직 준비되지 않았습니다.")
        return
    }
    capture.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
    val rawFile = vm.createRawCaptureFile()
    val outputOptions = ImageCapture.OutputFileOptions.Builder(rawFile).build()
    capture.takePicture(
        outputOptions,
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                vm.onCaptureSaved(rawFile)
            }

            override fun onError(exception: ImageCaptureException) {
                vm.onCaptureError(rawFile, exception.message)
            }
        }
    )
}

@Composable
private fun QuickCaptureCard(
    vm: WorkCamViewModel,
    photos: List<PhotoEntity>,
    sessionIds: List<Long>,
    folders: List<FilingFolderEntity>,
    folderCounts: Map<Long, Int>,
    onExport: (List<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val latest = photos.lastOrNull() ?: return
    val actionsIds = sessionIds.ifEmpty { photos.map { it.id } }
    val batchLabel = CaptureSessionPolicy.batchLabel(photos.size)
    val now = System.currentTimeMillis()
    val latestExpiryLabel = latest.expiresAt?.let { PhotoNaming.formatDateTime(it) } ?: "만기 없음"
    val stripState = rememberLazyListState()
    var showFolderPicker by remember { mutableStateOf(false) }
    val folderSuggestion by vm.sessionSuggestion.collectAsStateWithLifecycle()
    val suggestionLoading by vm.sessionSuggestionLoading.collectAsStateWithLifecycle()
    // 연속 촬영으로 장수가 늘면 최신 썸네일이 보이도록 LazyRow 스트립 끝으로 스크롤한다.
    LaunchedEffect(photos.size) {
        if (photos.size >= 2) stripState.animateScrollToItem(photos.lastIndex)
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xF2161C24),
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (photos.size == 1) {
                    PhotoImage(
                        path = vm.photoStore.thumbFile(latest).absolutePath,
                        maxDimension = 240,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    if (batchLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = batchLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "최근 사진 만료 예정 $latestExpiryLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "방금 촬영",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${ExpiryPolicy.dayLabel(latest.expiresAt, now)} · " +
                                "만료 예정 $latestExpiryLabel" +
                                if (latest.quantity > 1) " · 수량 ×${latest.quantity}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = if (batchLabel != null) "촬영 묶음 닫기" else "나중에 분류",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (photos.size >= 2) {
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    state = stripState,
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(photos, key = { it.id }) { photo ->
                        Box {
                            PhotoImage(
                                path = vm.photoStore.thumbFile(photo).absolutePath,
                                maxDimension = 240,
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC000000))
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "이 사진 묶음에서 빼기"
                                    ) { vm.removeFromSession(photo.id) }
                                    .semantics { contentDescription = "이 사진 빼기" },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
            }
            // 온디바이스 OCR 자동 분류 추천 — 1장·연속 N장 모두 탭 1번으로 추천 폴더 + 제품 코드 후보와 함께 영구 파일링
            val currentSuggestion = folderSuggestion
            if (suggestionLoading || currentSuggestion != null) {
                Spacer(Modifier.height(8.dp))
                if (currentSuggestion != null) {
                    Surface(
                        onClick = { vm.fileSessionToSuggested(actionsIds, currentSuggestion, latest.productCode) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_folder),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = FilingPolicy.autoSuggestLabel(currentSuggestion.folder.name),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1
                                )
                                Text(
                                    text = FilingPolicy.autoSuggestMatchedLabel(currentSuggestion.matchedKeywords) +
                                        " · " + FilingPolicy.autoSuggestSaveHint(photos.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                QuickAction(
                    icon = { tint ->
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                    },
                    label = "즉시 삭제",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                ) { vm.deletePhotos(actionsIds) }

                QuickAction(
                    icon = { tint ->
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                    },
                    label = "7일 보관",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                ) { vm.confirmKeep(actionsIds) }

                QuickAction(
                    icon = { tint ->
                        Icon(
                            painter = painterResource(R.drawable.ic_gallery_save),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    label = "갤러리",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                ) { onExport(actionsIds) }

                QuickAction(
                    icon = { tint ->
                        Icon(
                            painter = painterResource(R.drawable.ic_folder),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    label = "폴더 저장",
                    tint = Color(0xFFC4B5FD),
                    modifier = Modifier.weight(1f)
                ) { showFolderPicker = true }

                QuickAction(
                    icon = { tint ->
                        Icon(Icons.Filled.Share, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                    },
                    label = CaptureSessionPolicy.shareLabel(photos.size),
                    tint = Color(0xFF93C5FD),
                    modifier = Modifier.weight(1f)
                ) { vm.sharePhotos(context, actionsIds) }
            }
        }
    }

    // 📁 폴더 저장 — 폴더 선택(또는 즉석 새 폴더) + 제품 코드 입력·OCR 제안
    if (showFolderPicker) {
        FolderPickerDialog(
            vm = vm,
            photoIds = actionsIds,
            folders = folders,
            folderCounts = folderCounts,
            initialCode = latest.productCode,
            onDismiss = { showFolderPicker = false },
            onPickFolder = { folder, code ->
                showFolderPicker = false
                vm.filePhotos(actionsIds, folder.id, code)
            },
            onCreateFolderAndFile = { name, code, keywords ->
                showFolderPicker = false
                vm.createFolderAndFile(name, actionsIds, code, keywords)
            }
        )
    }
}

@Composable
private fun QuickAction(
    icon: @Composable (Color) -> Unit,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        icon(tint)
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
