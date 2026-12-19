# 📷 kkabi-workcam-android (업무용 사진촬영어플)

업무 촬영으로 기본 갤러리가 지저분해지는 것을 막는 **앱 내부 임시 보관함 중심 카메라** Android 앱 (Kotlin + Jetpack Compose + Material 3).

- **안건 (노션)**: [업무용 사진촬영어플](https://app.notion.com/p/43b000b883c88030a481efe740cafed9)
- **핵심**: 촬영 즉시 앱 내부 저장 → 7일 뒤 자동 삭제 → 중요한 사진만 갤러리 저장·다른 앱 공유
- **기술**: Kotlin 2.0.21 · Jetpack Compose · Material 3 · minSdk 26 / targetSdk 35 · CameraX 1.4.1(`ImageCapture`) · Room 2.6.1 · WorkManager 2.9.1

## 역할 분담

| 누가 | 무엇을 |
| --- | --- |
| **`[까바]`** (`@narcion-spec`) | 구현 PR — 프로젝트 골격·CameraX 촬영·보관함·자동 삭제·내보내기·다른 앱 공유 |
| **`[까비]`** (`@narcionv-dev`) | 검수·병합·서명 CI·APK 전달 — 최소 권한, RAM 누수, `apkanalyzer`·16KB 정렬 검수, 고정 서명 키 CI, 릴리스 APK 전달 |

- `main` 병합 뒤 **최종본 한 번만** APK를 전달한다(PR 단계에서는 APK를 만들지 않는다).
- 작업 전 `git pull`, 같은 파일 동시 수정 금지.

## 변경 이력

- **0.1.2** (`versionCode 3`) — **연속 촬영 묶음 공유**: 촬영 직후 빠른 분류 카드가 이번 촬영 묶음(방금 연속 촬영한 사진들)을 누적해 **`연속 촬영 N장`** 배지 + 가로 스크롤 썸네일 스트립(개별 `×`로 묶음에서 빼기)으로 보여주고, **`공유(N장)`** 을 누르면 `ACTION_SEND_MULTIPLE` 로 **N장 한꺼번에** 외부 앱 공유 시트가 뜬다. `7일 보관`·`갤러리`·`즉시 삭제` 도 묶음 전체에 일괄 동작하며, 카드 우상단 `×`로 묶음을 비우고 새 묶음을 시작한다. 보관함에서 삭제·이동되어 사라진 사진은 묶음에서 자동 제외.
- **0.1.1** (`versionCode 2`) — 보관함 `전체 삭제`(만료·상태 무관, 확인 다이얼로그 `전체 삭제(N장)`), 공유 읽기 권한 범위 축소(chooser + `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION` 만 사용, 사전 `grantUriPermission` 제거), 문서·테스트 정리.
- **0.1.0** (`versionCode 1`) — 1차 구현(카메라·7일 임시보관·갤러리 저장·다른 앱 공유).

## 구현된 기능

### 1. 실행 즉시 카메라 · 연속 촬영 · 빠른 분류

- 앱 실행 즉시 **촬영 탭**으로 진입(CameraX `Preview` + `ImageCapture`, 전·후면 전환). 첫 실행 시 `CAMERA` 권한만 요청.
- 셔터를 여러 번 눌러 **연속 촬영** — 촬영한 사진은 곧바로 압축되어 앱 내부 보관함에 `PENDING(미분류)` 상태로 저장된다.
- **촬영 직후 하단 빠른 분류 카드**: `즉시 삭제` / `7일 보관` / `갤러리` / `공유`. (설정에서 카드를 끄고 연속 촬영 후 한꺼번에 정리할 수도 있다.)
  - **연속 촬영 묶음**: 셔터를 여러 번 눌러 찍으면 이번 촬영 묶음이 촬영 순서대로 누적된다. 1장일 때는 기존과 같은 미리보기, 2장 이상이면 **`연속 촬영 N장`** 배지 + 가로 스크롤 썸네일 스트립(썸네일 우상단 `×`로 그 사진만 묶음에서 빼기)을 보여준다.
  - **`공유(N장)`** → 이번 묶음 N장을 `ACTION_SEND_MULTIPLE` 로 한꺼번에 다른 앱(카카오톡 등)에 공유. `7일 보관`·`갤러리`·`즉시 삭제` 도 묶음 전체 N장에 일괄 적용한다.
  - 카드 우상단 `×`로 묶음을 비우면 다음 촬영부터 새 묶음으로 시작한다. 묶음 안 사진이 삭제·보관·갤러리 저장으로 정리되거나 보관함에서 사라지면 해당 ID 는 묶음에서 자동으로 빠진다.
- **한 화면 일괄 분류**: 상단 `미분류 N장 정리` → 보관함 `미분류` 필터에서 카드를 길게 누르거나 `선택` 으로 다중 선택 → `공유` / `갤러리` / `7일 보관·+7일 연장` / `삭제`.
- **보관함 전체 삭제**: 보관함 헤더의 `전체 삭제` → 확인 다이얼로그(`임시보관 전체 삭제`, 버튼 `전체 삭제(N장)`, `취소`) → 만료 시각·상태(`미분류`/`임시보관`/`만료됨`)와 상관없이 보관함의 모든 사진을 한 번에 삭제한다. 원본 파일·썸네일 파일·메모리 캐시·Room DB 행을 함께 정리하며, 보관함이 비어 있으면(0장) 버튼이 비활성화된다. 갤러리로 저장해 이미 보관함에서 빠진 사진은 대상이 아니고 그대로 남는다.

### 2. 저장 분리 · 압축 · 백업 제외

- 촬영 원본은 CameraX `OutputFileOptions` 로 `cacheDir/workcam_raw` 에 받은 뒤 즉시 `filesDir/workcam/` 로 압축 저장 — **공용 갤러리(미디어 스캐너)에 노출되지 않는다.**
- 보관함 썸네일은 `filesDir/workcam_thumbs/`, 메타데이터(촬영·만료 시각·상태·해상도·용량)는 Room DB(`workcam.db`).
- **적정 해상도 압축 옵션**(설정 탭):
  - 업무용 1600px (권장) — 최대 1600px · 품질 82%
  - 용량 절약 1080px — 최대 1080px · 품질 75%
  - 원본 해상도 — 해상도 유지 · 품질 95%
  - EXIF 회전을 픽셀에 반영해 저장하므로 모든 방향에서 올바르게 표시된다.
- `android:allowBackup="false"`, `android:fullBackupContent="false"`, `dataExtractionRules`(cloud-backup·device-transfer 모두 root/file/database/sharedpref/external 제외)로 **삭제 대상 사진이 클라우드 백업으로 되살아나지 않는다.**

### 3. 갤러리 내보내기 (`갤러리 저장`)

- `중요(갤러리 저장)` 를 고른 사진만 `MediaStore` 로 공용 갤러리 `Pictures/WorkCam` 에 복사한다.
- **Android 10(API 29)+**: `IS_PENDING` + `RELATIVE_PATH` 사용, 저장소 권한 **불필요**.
- **Android 8~9(API 26~28)**: `WRITE_EXTERNAL_STORAGE`(`maxSdkVersion="28"`)를 저장 시점에 조건부 요청, `Pictures/WorkCam` 에 쓴 뒤 미디어 스캔.
- 갤러리 복사가 성공하면 앱 내부 임시본(원본·썸네일·DB 행)은 정리되어 보관함이 7일 임시 사진만 남긴다.

### 4. 다른 앱으로 사진 공유 (`공유`)

- **촬영 직후 빠른 분류 카드 · 보관함 사진 상세 · 보관함 다중 선택** 어디서나 `공유` 버튼 제공. 연속 촬영 직후 카드의 `공유(N장)` 은 이번 촬영 묶음 전체를 한꺼번에 공유한다.
- `AndroidManifest.xml` 에 `androidx.core.content.FileProvider` 등록:
  - `authorities="${applicationId}.fileprovider"`, `exported="false"`, `grantUriPermissions="true"`
  - `res/xml/file_paths.xml` 은 `filesDir/workcam/`(`files-path`) **하나만** 노출(썸네일·DB·캐시는 노출하지 않음).
- `FileProvider.getUriForFile()` 로 `content://` URI 를 만들어:
  - 1장 → `Intent.ACTION_SEND` (`image/jpeg`), `EXTRA_STREAM = Uri`
  - 여러 장 → `Intent.ACTION_SEND_MULTIPLE` (`image/jpeg`), `EXTRA_STREAM = ArrayList<Uri>`
  - `Intent.FLAG_GRANT_READ_URI_PERMISSION` + `ClipData`(모든 URI) 설정 후 `Intent.createChooser` 실행.
- **권한 범위 축소**: `queryIntentActivities` + `grantUriPermission` 으로 모든 공유 대상 앱에 미리 권한을 뿌리지 않는다. `ShareIntentFactory` 가 만든 **chooser + `ClipData` + `Intent.FLAG_GRANT_READ_URI_PERMISSION`** 만으로, 시스템 공유 시트에서 사용자가 실제로 고른 앱에만 임시 읽기 권한이 간다.
- 갤러리에 저장하지 않은 **7일 임시 보관 사진도 카카오톡·메일 등 다른 앱으로 바로 공유**된다. 공유는 파일을 복사하지 않고 URI 읽기 권한만 임시로 주므로, 앱 내부 원본은 예정대로 7일 후 만료·자동 삭제된다.
- 순수 생성 로직은 `ShareIntentFactory`(`ShareRequest`)로 분리해 단위 테스트(`ShareIntentFactoryTest`)로 검증하고, 존재하는 파일만 고르는 `PhotoSharing.shareableFiles` 는 `PhotoSharingTest` 로 검증한다.

### 5. 7일 만료 관리 (만료 시각 기준)

- 만료 시각 `expiresAt = 촬영 시각 + 7일`.
- **즉시 스캔**: 앱 실행 시(`WorkCamViewModel.init`), 보관함 화면 진입 시(`WorkCamApp`), 설정의 `지금 만료 정리 실행`.
- **일일 주기 정리**: `WorkManager` `PeriodicWorkRequestBuilder<ExpiryCleanupWorker>(1, TimeUnit.DAYS)` — 기기 꺼짐·배터리 최적화로 지연될 수 있어 앱 실행·보관함 진입 스캔이 실제 보장 장치다.
- **만료 처리 흐름**(`ExpiryPolicy`):
  1. 만료 시각이 지나면 `PENDING/TEMP` → `EXPIRED('만료됨')` 로 전환하고 `expiredAt` 기록. 바로 지우지 않고 보관함 상단 **만료 배너**와 `만료됨` 필터에 띄운다.
  2. **24시간 유예** 동안 `갤러리 저장` / `공유` / `+7일 연장` / `즉시 삭제` 중 선택 가능.
  3. 유예가 끝나면 **원본 파일 · 썸네일 파일 · 메모리 캐시 · Room DB 행**을 함께 삭제한다(`PhotoStore.deleteFiles` + `PhotoDao.deleteById`, 앱 시작 시 `workcam_raw` 캐시도 정리).
- **보관함 카드**: 상태 칩(`미분류`/`임시보관`/`만료됨`), 남은 일수(`D-6`, `D-1`…), `만료 예정 2026-12-27 (일) 14:32 · D-6`, 유예 남은 시간, 해상도·용량 표시.
- **상단 배너**: `만료 예정 D-1 · N장`(남은 시간 24시간 이하), `만료된 사진 N장 — 처리 필요`(가장 빠른 자동 삭제까지 남은 시간).
- **+7일 연장**: 남은 사진은 기존 만료일 + 7일, 이미 만료된 사진은 지금부터 + 7일(임시보관 복귀).

### 6. 권한

- `CAMERA` — 촬영(첫 화면에서 요청).
- `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`) — Android 9 이하에서 갤러리 저장 시에만 조건부 요청.
- WorkManager 라이브러리가 합쳐 넣는 `WAKE_LOCK`·`RECEIVE_BOOT_COMPLETED`·`ACCESS_NETWORK_STATE` 는 주기 정리 초기화·재예약에 필요해 유지하고, 쓰지 않는 `FOREGROUND_SERVICE` 는 매니페스트에서 `tools:node="remove"` 로 걷어냈다.
- 그 외 권한 없음(인터넷·연락처·위치·알림 없음). 공유는 `FileProvider` 읽기 권한 부여만 사용.

## 프로젝트 구조

```
app/src/main/java/com/kkabi/workcam/
├─ WorkCamApplication.kt / AppGraph.kt   # 앱 초기화, WorkManager 등록, 수동 DI
├─ MainActivity.kt                       # Compose 진입점
├─ domain/                               # 순수 계산(Android 의존 없음)
│  ├─ ExpiryPolicy.kt                    # 7일 만료·D-n·유예 24시간 규칙
│  ├─ DeleteAllPolicy.kt                 # 보관함 전체 삭제 규칙(대상 상태·확인 문구·건수)
│  ├─ CaptureSessionPolicy.kt            # 연속 촬영 묶음 누적·제거·DB 필터·공유 ID·배지 문구
│  ├─ CompressionOption.kt               # 해상도·화질 옵션, 축소 크기·inSampleSize
│  ├─ PhotoNaming.kt / Formatters.kt     # 파일 이름·날짜·용량 표기
├─ data/                                 # Room
│  ├─ PhotoEntity.kt (PENDING/TEMP/EXPIRED)
│  ├─ PhotoDao.kt / WorkCamDatabase.kt
│  └─ PhotoRepository.kt                 # 등록·만료 스캔·연장·삭제·전체 삭제·갤러리 내보내기
├─ storage/
│  ├─ PhotoStore.kt                      # filesDir/workcam, 썸네일, raw 캐시 (`PhotoFiles` 계약)
│  ├─ ImageCompressor.kt                 # EXIF 회전 보정 + 압축 + 썸네일
│  ├─ GalleryExporter.kt                 # MediaStore(29+) / 레거시(26~28) (`GalleryExport` 계약)
│  └─ ThumbnailLoader.kt                 # 축소 디코딩 + LruCache
├─ share/
│  ├─ ShareIntentFactory.kt              # ACTION_SEND / SEND_MULTIPLE + ClipData + 플래그
│  └─ PhotoSharing.kt                    # FileProvider content:// URI + Chooser 실행
├─ settings/SettingsStore.kt
├─ work/                                 # ExpiryCleanupWorker, ExpiryWorkScheduler
└─ ui/                                   # WorkCamViewModel, WorkCamApp, theme, components, screens
   ├─ screens/CameraScreen.kt            # 실행 즉시 카메라·연속 촬영·빠른 분류 카드
   ├─ screens/VaultScreen.kt             # 보관함·배너·필터·다중 선택 일괄 분류·전체 삭제
   ├─ screens/PhotoDetailScreen.kt       # 상세: 공유/갤러리/연장/삭제
   └─ screens/SettingsScreen.kt          # 압축 옵션·만료 안내·통계
```

## 빌드 · 테스트

```bash
# 요구: JDK 17, Android SDK Platform 35 / Build-Tools 35.0.0
# local.properties 예: sdk.dir=/path/to/android-sdk

./gradlew assembleDebug          # 디버그 APK
./gradlew testDebugUnitTest      # JVM 단위 테스트
./gradlew assembleRelease        # release APK (keystore.properties 있으면 고정 서명, 없으면 debug 서명 폴백)
```

단위 테스트(`app/src/test/...`):

- `ExpiryPolicyTest` — 7일 만료·D-n 올림·D-1 판정·+7일 연장·24시간 유예 후 자동 삭제 시점
- `DeleteAllPolicyTest` — 전체 삭제 대상이 모든 상태(`PENDING`/`TEMP`/`EXPIRED`)·만료 시각과 무관함, 0장 비활성, 건수 명시 확인 문구
- `CaptureSessionPolicyTest` — 연속 촬영 묶음 누적(중복 방지·촬영 순서)·일부/전체 정리 시 제거·보관함 DB 에서 사라진 ID 자동 필터링·카드 닫기 초기화·2장 이상 `ACTION_SEND_MULTIPLE` 다중 공유 ID 전달·배지/버튼 문구
- `PhotoRepositoryDeleteAllTest` — 가짜 DAO·파일 저장소로 전체 삭제 시 DB 행·원본·썸네일 동시 정리, 빈 보관함·부분 삭제 후 전체 삭제·DB 에 없는 파일 보존 검증
- `CompressionOptionTest` — 해상도 축소 비율·확대 금지·`inSampleSize`·기본값·용량 표기
- `PhotoNamingTest` — 파일 이름/갤러리 표시 이름/날짜 형식
- `ShareIntentFactoryTest` — 1장 `ACTION_SEND` / 여러 장 `ACTION_SEND_MULTIPLE`, `image/jpeg`, 읽기 권한 플래그, chooser+`ClipData` 권한 범위, URI 정리·빈 목록 거부
- `PhotoSharingTest` — 존재하는 공유 파일만 선별(`shareableFiles`), chooser+`ClipData` 권한 범위 정책

### Release 서명 (`keystore.properties`)

`keystore.properties.example` 을 복사해 프로젝트 루트(`keystore.properties`) 또는 `keystore/keystore.properties` 에 둔다(둘 다 `.gitignore`).

```properties
storeFile=keystore/workcam-release.jks
storePassword=...
keyAlias=workcam
keyPassword=...
```

- 우선순위: Gradle 프로퍼티(`-PworkcamStoreFile` 등) > 환경변수(`WORKCAM_KEYSTORE_PATH` 등) > `keystore.properties`.
- 키스토어 파일이 없거나 값이 비면 release 는 debug 서명으로 폴백해 로컬 빌드가 깨지지 않게 한다(로그 경고 출력). CI 에서는 고정 키를 넣어 서명한다.
- 버전은 루트 `version.properties`(`versionCode`, `versionName`)가 단일 기준이다(현재 `versionCode=3`, `versionName=0.1.2`).

### CI (GitHub Actions · 고정 서명)

- `.github/workflows/build-apk.yml` 이 `main` 푸시·PR·수동 실행마다 `ci/ci.sh` 의 단계(`sdk` → `prepare-signing` → `test` → `build` → `verify`)를 실행한다.
- 서명 키는 저장소 시크릿 `ANDROID_SIGNING_BUNDLE_BASE64`(keystore + `signing.properties` tar.gz → base64)로 복원하며, 키·비밀번호는 저장소에 커밋하지 않는다. 시크릿이 없으면 debug 키로 폴백한다.
- `verify` 단계에서 release APK 의 서명 인증서 SHA-256 이 `EXPECTED_SIGNING_SHA256` 과 일치하는지 확인하고, `workcam-release-apk`(릴리스 APK)·`workcam-debug-apk`(디버그 APK) 아티팩트를 올린다.
- 로컬에서 같은 절차로 검증할 때: `WORKCAM_KEYSTORE_PATH=<jks> WORKCAM_KEY_ALIAS=workcam WORKCAM_KEYSTORE_PASSWORD=... bash ci/ci.sh build <jks>` 후 `EXPECTED_SIGNING_SHA256=<지문> bash ci/ci.sh verify <jks>`.

## 알려진 제한 · 다음 단계

- 이번 PR 은 1차 구현(0.1.0)·0.1.1 이후 0.1.2 변경(연속 촬영 묶음 공유 — 빠른 분류 카드에서 N장 한꺼번에 공유)이며 실기기 카메라·갤러리·공유 시트 동작 확인은 `[까비]` 검수·병합 후 APK 로 진행한다.
- `[까비]` 검수·병합·서명 CI·APK 전달 → 실기기 확인 결과를 노션 안건에 `[이름]`으로 공유.
