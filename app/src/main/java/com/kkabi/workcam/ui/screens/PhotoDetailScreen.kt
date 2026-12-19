package com.kkabi.workcam.ui.screens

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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kkabi.workcam.R
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.ExpiryPolicy
import com.kkabi.workcam.domain.PhotoNaming
import com.kkabi.workcam.domain.formatBytes
import com.kkabi.workcam.domain.formatRemainingShort
import com.kkabi.workcam.ui.WorkCamViewModel
import com.kkabi.workcam.ui.components.PhotoImage
import kotlinx.coroutines.delay

/** 보관함 사진 상세 — 크게 보기 + 공유 / 갤러리 저장 / +7일 연장(또는 7일 보관) / 즉시 삭제. */
@Composable
fun PhotoDetailScreen(
    vm: WorkCamViewModel,
    photo: PhotoEntity,
    onClose: () -> Unit,
    onExport: (List<Long>) -> Unit
) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    val now by produceState(initialValue = System.currentTimeMillis(), photo.id) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }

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
                text = "사진",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.weight(1f))
            if (photo.state == PhotoStatus.EXPIRED) {
                Text(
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
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when (photo.state) {
                            PhotoStatus.EXPIRED -> {
                                val graceEnd = ExpiryPolicy.graceEndsAt(photo.expiresAt, photo.expiredAt ?: now)
                                "유예 ${formatRemainingShort(graceEnd - now)} 후 자동 삭제"
                            }
                            else -> {
                                val remaining = formatRemainingShort(photo.expiresAt - now)
                                if (ExpiryPolicy.isExpiringSoon(photo.expiresAt, now)) {
                                    "만료 예정 D-1 · $remaining 남음"
                                } else {
                                    "${ExpiryPolicy.dayLabel(photo.expiresAt, now)} · $remaining 남음"
                                }
                            }
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (photo.state == PhotoStatus.EXPIRED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }

                if (photo.state == PhotoStatus.PENDING) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "촬영 직후 사진입니다. 7일 임시보관으로 확정하거나 갤러리 저장·공유·삭제를 고르세요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (photo.state == PhotoStatus.EXPIRED) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "만료 시각이 지났습니다. 유예가 끝나면 원본·썸네일·기록이 함께 자동 삭제됩니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(10.dp))
                InfoRow("촬영", PhotoNaming.formatFull(photo.capturedAt))
                InfoRow(
                    "만료 예정",
                    if (photo.state == PhotoStatus.EXPIRED) {
                        "${PhotoNaming.formatDateTime(photo.expiresAt)} · 만료됨"
                    } else {
                        "${PhotoNaming.formatDateTime(photo.expiresAt)} · ${ExpiryPolicy.dayLabel(photo.expiresAt, now)}"
                    }
                )
                InfoRow("크기", "${photo.width}×${photo.height} · ${formatBytes(photo.sizeBytes)}")
                InfoRow("저장 위치", "앱 내부 임시 보관 (갤러리 비노출)")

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

                // 7일 보관/연장 / 즉시 삭제
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.weight(1f)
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
                }
                Spacer(Modifier.height(6.dp))
            }
        }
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
