package com.kkabi.workcam.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kkabi.workcam.R
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.domain.CompanyClassifier
import com.kkabi.workcam.domain.ContactLensCompany
import com.kkabi.workcam.domain.GtinParser
import com.kkabi.workcam.domain.LabelRecognizer
import com.kkabi.workcam.domain.ProductLineNormalizer
import com.kkabi.workcam.ui.WorkCamViewModel

/** 회사 선택 칩 줄 — 자동 추천 회사에는 `추천` 표시를 붙인다. */
@Composable
fun CompanySelectorRow(
    selected: ContactLensCompany,
    recommended: ContactLensCompany?,
    onSelect: (ContactLensCompany) -> Unit,
    modifier: Modifier = Modifier,
    includeEtc: Boolean = true
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ContactLensCompany.entries.forEach { company ->
            if (!includeEtc && company == ContactLensCompany.ETC) return@forEach
            val isRecommended = recommended == company
            FilterChip(
                selected = selected == company,
                onClick = { onSelect(company) },
                label = {
                    Text(
                        text = if (isRecommended) "${company.filterLabel} · 추천" else company.filterLabel,
                        maxLines = 1
                    )
                }
            )
        }
    }
}

/** 회사 배지 — 사진 그리드/카드에서 `[CooperVision]` 처럼 보여 준다. */
@Composable
fun CompanyBadge(
    company: ContactLensCompany,
    modifier: Modifier = Modifier,
    containerColor: Color = Color(0xE60B1018),
    contentColor: Color = Color(0xFFFDE68A)
) {
    Surface(shape = RoundedCornerShape(6.dp), color = containerColor, modifier = modifier) {
        Text(
            text = "[${company.filterLabel}]",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

/** 제품라인 배지 — 그리드 타일에서 `Biofinity` · `OASYS MAX` 처럼 짧게 보여 준다. */
@Composable
fun ProductLineBadge(
    productLine: String,
    modifier: Modifier = Modifier,
    containerColor: Color = Color(0xE60B1018),
    contentColor: Color = Color(0xFFBAE6FD)
) {
    Surface(shape = RoundedCornerShape(6.dp), color = containerColor, modifier = modifier) {
        Text(
            text = productLine,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

/** LOT 배지 — `LOT 255055017000120929` 을 모노스페이스로 보여 준다. */
@Composable
fun LotBadge(
    lot: String,
    modifier: Modifier = Modifier,
    containerColor: Color = Color(0xF2161C24),
    contentColor: Color = Color(0xFFE0F2FE)
) {
    Surface(shape = RoundedCornerShape(6.dp), color = containerColor, modifier = modifier) {
        Text(
            text = "LOT $lot",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

/**
 * 사진 상세의 LOT 기록 카드 — 회사·제품·GTIN·LOT·EXP·수량을 일반 OCR 정보보다 크게 강조한다.
 * 바코드로 읽은 LOT 에는 `✓ 바코드로 읽음`, 자동 판정 회사에는 `추천` 배지를 붙인다.
 * LOT 가 있으면 바로 아래에 `LOT 복사` 와 `같은 LOT 검색` 버튼을 보여 주고, LOT 가 없으면 숨긴다.
 */
@Composable
fun LotSummaryCard(
    photo: PhotoEntity,
    onEdit: () -> Unit,
    onCopyLot: () -> Unit,
    onSearchSameLot: () -> Unit,
    modifier: Modifier = Modifier
) {
    val company = photo.lotCompany
    val isManualCompany = photo.companyReason == CompanyClassifier.REASON_MANUAL
    val recommended = company != ContactLensCompany.UNKNOWN && !isManualCompany
    val isBarcode = photo.lotSource == LabelRecognizer.SOURCE_BARCODE
    val hasAnyLotRecord = photo.hasLot || !photo.gtin.isNullOrBlank() ||
        !photo.productExpiry.isNullOrBlank() || company != ContactLensCompany.UNKNOWN

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "LOT 기록",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.weight(1f))
                if (isBarcode) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = "✓ 바코드로 읽음",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                TextButton(onClick = onEdit) { Text("수정") }
            }

            if (!hasAnyLotRecord) {
                Text(
                    text = "아직 LOT·제조 회사 정보가 없습니다. 수정에서 직접 입력할 수 있습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }

            // 회사 — 분류 정보로 크게 표시
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = company.storageValue,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                when {
                    recommended -> Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = "추천",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    isManualCompany && company != ContactLensCompany.UNKNOWN -> Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "직접 선택",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (recommended) {
                Text(
                    text = "GTIN·OCR 근거 기반 자동 추천입니다 · 저장 전에 직접 고칠 수 있습니다.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val productName = photo.productName
            val productLineGroup = ProductLineNormalizer.group(productName)
            if (!productName.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "제품  $productName",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (productLineGroup != null && productLineGroup != productName) {
                    Text(
                        text = "제품라인  $productLineGroup",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "LOT",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = photo.lot ?: "미인식",
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if (photo.lot != null) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val lotValue = photo.lot
            if (!lotValue.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onCopyLot,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("LOT 복사")
                    }
                    FilledTonalButton(
                        onClick = onSearchSameLot,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("같은 LOT 검색")
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1.4f)) {
                    LotFieldLabel("GTIN")
                    Text(
                        text = photo.gtin ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    LotFieldLabel("EXP")
                    Text(
                        text = photo.productExpiry ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
                Column(modifier = Modifier.weight(0.6f)) {
                    LotFieldLabel("수량")
                    Text(
                        text = "${photo.quantity}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun LotFieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/**
 * 사진 상세에서 LOT·GTIN·EXP·회사·제품라인을 직접 고치는 다이얼로그.
 * - 회사를 바꾸지 않고 저장하면 기존 `companyReason`(추천 근거)을 유지한다.
 * - GTIN 체크디짓이 틀리면 입력칸에 오류를 표시하고 저장을 막는다.
 * - 회사에 맞는 제품라인을 칩으로 바로 고르거나 직접 입력할 수 있다.
 */
@Composable
fun LotEditDialog(
    vm: WorkCamViewModel,
    photo: PhotoEntity,
    onDismiss: () -> Unit
) {
    var lot by remember(photo.id) { mutableStateOf(photo.lot.orEmpty()) }
    var gtin by remember(photo.id) { mutableStateOf(photo.gtin.orEmpty()) }
    var expiry by remember(photo.id) { mutableStateOf(photo.productExpiry.orEmpty()) }
    var company by remember(photo.id) { mutableStateOf(photo.lotCompany) }
    var productLine by remember(photo.id) {
        mutableStateOf(ProductLineNormalizer.normalizeProductName(photo.productName).orEmpty())
    }
    val previousRecommended = if (photo.companyReason == CompanyClassifier.REASON_MANUAL) {
        null
    } else {
        photo.lotCompany.takeIf { it != ContactLensCompany.UNKNOWN }
    }
    val gtinInvalid = gtin.trim().isNotEmpty() && GtinParser.normalize(gtin.trim()) == null
    val normalizedLine = ProductLineNormalizer.normalizeProductName(productLine)
    val lineOptions = ProductLineNormalizer.optionsFor(company)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("LOT 기록 수정") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(max = 460.dp)
            ) {
                OutlinedTextField(
                    value = lot,
                    onValueChange = { if (it.length <= 40) lot = it.uppercase() },
                    label = { Text("LOT") },
                    placeholder = { Text("예: 255055017000120929") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = gtin,
                    onValueChange = { if (it.length <= 20) gtin = it },
                    label = { Text("GTIN (14자리)") },
                    placeholder = { Text("예: 00190090435414") },
                    singleLine = true,
                    isError = gtinInvalid,
                    supportingText = {
                        if (gtinInvalid) {
                            Text(
                                text = "GTIN 체크디짓이 맞지 않습니다. 12~14자리 숫자를 확인해 주세요.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = expiry,
                    onValueChange = { if (it.length <= 12) expiry = it },
                    label = { Text("EXP (YYYY-MM-DD)") },
                    placeholder = { Text("예: 2033-01-31") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "제조 회사",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(4.dp))
                CompanySelectorRow(
                    selected = company,
                    recommended = previousRecommended,
                    onSelect = { newCompany ->
                        company = newCompany
                        // 회사를 바꿨을 때 이전 회사의 제품라인이 남지 않도록 정리한다.
                        if (normalizedLine != null && normalizedLine !in ProductLineNormalizer.optionsFor(newCompany)) {
                            productLine = ""
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "제품라인",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (lineOptions.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        lineOptions.forEach { option ->
                            FilterChip(
                                selected = normalizedLine == option,
                                onClick = { productLine = option },
                                label = { Text(option, maxLines = 1) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = productLine,
                    onValueChange = { if (it.length <= ProductLineNormalizer.MAX_LENGTH + 10) productLine = it },
                    label = { Text("제품라인 직접 입력") },
                    placeholder = { Text("예: Biofinity toric, OASYS MAX") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "회사를 바꿀 때만 '직접 선택'으로 기록되고, 회사를 그대로 두면 기존 추천 근거가 유지됩니다. GTIN 은 체크디짓이 맞는 값만 저장됩니다.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    vm.updateLotRecord(
                        photoId = photo.id,
                        rawLot = lot,
                        rawGtin = gtin,
                        rawExpiry = expiry,
                        rawCompany = company.storageValue,
                        rawProductName = productLine
                    )
                    onDismiss()
                },
                enabled = !gtinInvalid
            ) { Text("저장") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        }
    )
}
