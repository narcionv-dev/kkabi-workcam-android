package com.kkabi.workcam.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.domain.ProductCodeParser
import com.kkabi.workcam.ui.WorkCamViewModel

/** 제품 코드 배지 — 사진 위/아래에 모노스페이스 코드를 따로 보여 준다. */
@Composable
fun ProductCodeBadge(
    code: String,
    modifier: Modifier = Modifier,
    containerColor: Color = Color(0xE60B1018),
    contentColor: Color = Color(0xFFA7F3D0)
) {
    Surface(shape = RoundedCornerShape(6.dp), color = containerColor, modifier = modifier) {
        Text(
            text = code,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/** 제품 코드 입력칸 + OCR 제안 칩. 폴더 저장 다이얼로그와 코드 수정 다이얼로그가 함께 쓴다. */
@Composable
internal fun ProductCodeField(
    code: String,
    onCodeChange: (String) -> Unit,
    loading: Boolean,
    suggestions: List<String>,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        OutlinedTextField(
            value = code,
            onValueChange = { raw ->
                if (raw.length <= ProductCodeParser.MAX_INPUT_LENGTH) onCodeChange(raw.uppercase())
            },
            label = { Text("제품 코드") },
            placeholder = { Text("예: RB5154, TF5401-F") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (loading || suggestions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            if (loading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "사진에서 제품 코드를 읽는 중…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = "사진에서 읽은 제안 — 누르면 입력칸에 채워집니다",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    suggestions.forEach { suggestion ->
                        FilterChip(
                            selected = suggestion == code,
                            onClick = { onCodeChange(suggestion) },
                            label = {
                                Text(
                                    text = suggestion,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "비워 두어도 저장할 수 있고, 나중에 사진 상세에서 수정할 수 있습니다.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 사진 상세에서 제품 코드를 직접 입력·수정하는 다이얼로그(OCR 제안 칩 포함). */
@Composable
fun ProductCodeEditDialog(
    vm: WorkCamViewModel,
    photo: PhotoEntity,
    onDismiss: () -> Unit
) {
    var code by remember(photo.id) { mutableStateOf(photo.productCode.orEmpty()) }
    val suggestions by vm.ocrSuggestions.collectAsStateWithLifecycle()
    val loading by vm.ocrLoading.collectAsStateWithLifecycle()

    LaunchedEffect(photo.id) { vm.loadCodeSuggestions(listOf(photo.id)) }
    DisposableEffect(Unit) { onDispose { vm.clearCodeSuggestions() } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("제품 코드 수정") },
        text = {
            ProductCodeField(
                code = code,
                onCodeChange = { code = it },
                loading = loading,
                suggestions = suggestions
            )
        },
        confirmButton = {
            TextButton(onClick = {
                vm.updateProductCode(photo.id, code)
                onDismiss()
            }) { Text("저장") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        }
    )
}
