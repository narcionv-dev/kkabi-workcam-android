package com.kkabi.workcam.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kkabi.workcam.BuildConfig
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.domain.CompressionOption
import com.kkabi.workcam.domain.formatBytes
import com.kkabi.workcam.settings.AppSettings
import com.kkabi.workcam.ui.WorkCamViewModel

@Composable
fun SettingsScreen(
    vm: WorkCamViewModel,
    photos: List<PhotoEntity>,
    filedPhotos: List<PhotoEntity>,
    settings: AppSettings,
    scanning: Boolean
) {
    val totalBytes = photos.sumOf { it.sizeBytes }
    val filedBytes = filedPhotos.sumOf { it.sizeBytes }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 24.dp)
    ) {
        Text(
            text = "설정",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(12.dp))

        SectionCard(title = "촬영 화질 (업무 메모용 압축)") {
            CompressionOption.entries.forEach { option ->
                val selected = settings.compression == option
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { vm.setCompression(option) }
                        )
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = selected, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(option.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            option.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "촬영 직후 이 설정으로 압축해 앱 내부에 저장합니다. 갤러리 저장·공유에도 압축된 파일이 쓰입니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(10.dp))
        SectionCard(title = "촬영 후 빠른 분류") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("촬영 직후 빠른 분류 카드", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "촬영하면 화면 아래에서 즉시 삭제 / 7일 보관 / 갤러리 / 폴더 저장 / 공유를 바로 고를 수 있습니다. 연속 촬영이 빠르면 꺼 두고 '빠른 분류'에서 한 번에 정리하세요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = settings.showQuickClassifyCard,
                    onCheckedChange = { vm.setShowQuickClassifyCard(it) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        SectionCard(title = "7일 자동 삭제 · 보관함") {
            Bullet("촬영 즉시 앱 내부 저장소(filesDir/workcam)에 저장되어 공용 갤러리에 노출되지 않습니다.")
            Bullet("만료 시각(촬영 시각 + 7일)이 지나면 '만료됨' 상태로 바뀌고, 24시간 유예 동안 갤러리 저장·공유·+7일 연장·즉시 삭제를 고를 수 있습니다.")
            Bullet("유예가 끝나면 원본·썸네일·DB 메타데이터를 함께 자동 삭제합니다.")
            Bullet("「파일링(폴더)」에 저장한 사진은 만기 없는 영구 보관으로, 만료 스캔·자동 삭제·임시보관 전체 삭제에서 항상 제외됩니다.")
            Bullet("WorkManager 일일 주기 정리 + 앱 실행 시·보관함 진입 시 즉시 만료 스캔(배터리 최적화로 지연돼도 누락 방지).")
            Spacer(Modifier.height(8.dp))
            Text(
                text = "현재 임시 보관 ${photos.size}장 · ${formatBytes(totalBytes)}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "파일링 ${filedPhotos.size}장 · ${formatBytes(filedBytes)} (만기 없음)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { vm.runExpiryScan(announce = true) },
                enabled = !scanning
            ) {
                if (scanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text("지금 만료 정리 실행")
            }
        }

        Spacer(Modifier.height(10.dp))
        SectionCard(title = "다른 앱으로 사진 공유") {
            Text(
                text = "촬영 직후 화면·보관함 상세·다중 선택(임시 보관함·파일링 폴더 모두)에서 '공유'를 누르면 다른 앱(카카오톡·메일 등)으로 사진을 바로 보낼 수 있습니다. " +
                    "갤러리에 저장하지 않은 7일 임시 보관 사진도 FileProvider(content://)로 안전하게 공유되며, 공유해도 앱 내부 원본은 예정대로 7일 후 만료·삭제됩니다. " +
                    "파일링 폴더 사진은 만기 없이 유지됩니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(10.dp))
        SectionCard(title = "제품 코드 (품번·모델코드)") {
            Text(
                text = "「폴더 저장」 다이얼로그나 사진 상세에서 제품 코드를 직접 입력·수정할 수 있습니다. 사진에 글자가 있으면 기기 안에서만 동작하는 온디바이스 한국어 OCR(ML Kit 한글+라틴 모델 내장, Play Services·인터넷 불필요)이 코드 후보를 읽어 제안 칩으로 보여 줍니다. " +
                    "저장된 코드는 파일링 폴더 그리드와 사진 상세에 모노스페이스 배지로 따로 보이고, 파일링 공간의 검색칸에서 코드로 바로 찾을 수 있습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(10.dp))
        SectionCard(title = "LOT · 제조사 · 제품라인 구분 (콘택트렌즈)") {
            Bullet("사진에서 온디바이스 OCR 과 오프라인 번들 바코드 스캐너(DataMatrix·EAN-13·UPC-A·Code128)로 LOT·GTIN·EXP 를 읽습니다. GS1 (01) GTIN, (17) EXP, (10) LOT 를 해석하며 바코드 LOT 가 OCR 보다 우선합니다. 원본에서 못 읽으면 고대비 → 확대 크롭 순으로 오프라인 재시도합니다.")
            Bullet("제조 회사는 ① 내장 GTIN 전체 일치(실물 사진으로 확인한 콘택트렌즈 GTIN 사전) ② OCR 브랜드·제품 라인(ACUVUE·OASYS·OASYS MAX·MOIST·VITA·TruEye·DEFINE, MYDAY·BIOFINITY·1 DAY ASPHERE/TORIC, TOTAL 30·DAILIES TOTAL 1, AIR OPTIX 등) ③ 판단 불가 시 미확인 순서로 추천하며, 박스 색상·외형·GTIN 접두사로 추측하지 않습니다.")
            Bullet("1차 회사 아래 2차 제품라인(예: CooperVision → Biofinity / MyDay / 1 day asphere, Alcon → TOTAL 30 / DAILIES TOTAL 1, Acuvue → OASYS / MOIST / VITA / TruEye / DEFINE)을 파일링 화면의 서브칩으로 원탭 필터링하고, 그리드 타일에도 짧게 표시합니다.")
            Bullet("자동 판정에는 '추천' 배지가 붙고, 폴더 저장 다이얼로그나 사진 상세에서 회사·제품라인을 직접 고를 수 있습니다(회사를 바꿀 때만 직접 선택으로 기록). Alcon WATER CLUB 스티커의 8자리 코드는 LOT 로 읽지 않습니다.")
            Bullet("검색창에서 LOT·EXP(유효기한, 하이픈 무시: 2033 / 2033-01 / 203301)·제품 코드·제품라인을 회사·제품라인 필터와 함께 찾을 수 있습니다. 같은 GTIN + 같은 LOT 를 다시 등록하면 수량이 +1 되며, LOT 가 다르면 별도 기록입니다.")
        }

        Spacer(Modifier.height(10.dp))
        SectionCard(title = "자동 폴더 분류 추천") {
            Bullet("사진에서 온디바이스 한국어 OCR 로 글자를 읽고, 각 폴더에 설정한 자동 분류 키워드와 비교해 가장 잘 맞는 폴더를 추천합니다(영문 대소문자·구두점 변형 무시, 단어/접두사/부분 일치).")
            Bullet("촬영 직후 빠른 분류 카드(1장·연속 촬영 N장), 폴더 저장·이동 다이얼로그, 사진 상세에서 📁 추천: [폴더명] 을 탭 1번으로 바로 저장·이동하고 OCR 제품 코드 후보도 함께 채웁니다.")
            Bullet("파일링(폴더) 화면의 폴더 수정에서 쉼표로 구분한 키워드를 자유롭게 추가·변경할 수 있고, 폴더를 삭제하거나 새 폴더에 키워드를 넣을 수도 있습니다.")
            Bullet("처음 설치·업데이트 때 영문 중심 안경원 실무 예시 프리셋(안경테 · 렌즈·봉투 · 영수증·서류)이 기본 폴더와 충돌 없이 추가되며, 언제든 수정·삭제할 수 있습니다.")
        }

        Spacer(Modifier.height(10.dp))
        SectionCard(title = "개인정보 · 백업") {
            Bullet("android:allowBackup=false, dataExtractionRules 로 앱 데이터를 클라우드 자동 백업·기기 이전에서 제외합니다. 삭제 대상 사진이 백업으로 되살아나지 않습니다.")
            Bullet("앱을 삭제하면 앱 내부 사진(임시 보관·파일링 모두)도 함께 사라집니다.")
            Bullet("갤러리 저장(Pictures/WorkCam)은 사용자가 '갤러리 저장'을 고른 사진만 복사되며, 이후에는 일반 갤러리 사진처럼 다뤄집니다.")
            Bullet("한국어 OCR·자동 폴더 분류는 기기 안에서만 동작하며 사진·텍스트를 외부로 보내지 않습니다.")
            Bullet("권한: 카메라(촬영), Android 9 이하 저장소(갤러리 저장 시에만)")
        }

        Spacer(Modifier.height(10.dp))
        SectionCard(title = "앱 정보") {
            Text(
                text = "업무용 사진촬영 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "kkabi-workcam-android · Kotlin · Jetpack Compose · CameraX · Room · WorkManager",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = "• ",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}
