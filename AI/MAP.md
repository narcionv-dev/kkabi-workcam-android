# kkabi-workcam-android MAP — 1장 구조 지도

업무용 사진촬영 앱(앱 내부 임시 보관함 → 7일 뒤 자동 삭제, 중요한 사진은 갤러리 저장·공유·**만기 없는 파일링(폴더) 공간**에 영구 보관, 제품 코드 기록·검색).
Kotlin 2.0.21 · Jetpack Compose · Material 3 · minSdk 26 / targetSdk 35 · CameraX 1.4.1 · Room 2.6.1(v2) · WorkManager 2.9.1 · ML Kit text-recognition 16.0.1(온디바이스 OCR).
역할: `[까바]`(@narcion-spec) 구현 PR · `[까비]`(@narcionv-dev) 검수·병합·서명 CI·APK 전달(README 참고).

## 디렉토리 · 핵심 파일
```text
app/src/main/java/com/kkabi/workcam/
├─ WorkCamApplication.kt / AppGraph.kt     앱 초기화·수동 DI(DB·PhotoStore·Repository·ProductCodeOcr)
├─ MainActivity.kt                         Compose 진입점
├─ domain/                                 순수 규칙(Android 의존 없음)
│  ├─ ExpiryPolicy.kt                      7일 만료·D-n·24h 유예·자동 삭제 + 파일링(folderId!=null/만기없음) 제외 가드
│  ├─ FilingPolicy.kt                      파일링 폴더 이름 검증·기본 폴더 보호·삭제 확인 문구·안내 메시지
│  ├─ ProductCodeParser.kt                 제품 코드 후보 추출 정규식(RB5154·TF5401-F·GG0061O·49□21-145)·입력 정리·검색 일치
│  ├─ DeleteAllPolicy.kt                   임시보관 전체 삭제 대상(PENDING/TEMP/EXPIRED, 파일링 제외)·확인 문구
│  ├─ CaptureSessionPolicy.kt              연속 촬영 묶음 누적·제거·DB 필터·공유 ID·배지 문구
│  ├─ CompressionOption.kt                 해상도/화질 옵션·inSampleSize
│  ├─ PhotoNaming.kt / Formatters.kt       파일명·날짜·용량 표기
├─ data/                                   Room v2
│  ├─ PhotoEntity.kt (PENDING/TEMP/EXPIRED/FILED, expiresAt:Long?, folderId:Long?, productCode:String?)
│  ├─ FilingFolderEntity.kt (folders: id, name, createdAt, isDefault)
│  ├─ PhotoDao.kt / FilingFolderDao.kt / WorkCamDatabase.kt (Migration 1→2: 폴더 테이블·photos 재생성·기본 폴더 시드)
│  └─ PhotoRepository.kt                   등록·만료 스캔(파일링 제외)·연장·삭제·전체 삭제·갤러리·파일링/폴더 CRUD·제품 코드
├─ ocr/                                    온디바이스 제품 코드 OCR
│  ├─ ProductCodeOcr.kt                    OCR 계약(테스트 대체 가능)
│  ├─ MlKitProductCodeOcr.kt               ML Kit Text Recognition v2(라틴 내장 모델)·2048px 표본·비트맵/인식기 즉시 해제
│  └─ TaskExtensions.kt                    Task.await()
├─ storage/                                PhotoStore(원본·썸네일·raw 캐시) · ImageCompressor(EXIF 보정)
│                                          GalleryExporter(MediaStore 29+/레거시 26~28, export(): Boolean) · ThumbnailLoader(LruCache 12MB)
├─ share/                                  ShareIntentFactory(ACTION_SEND/SEND_MULTIPLE+ClipData) · PhotoSharing(FileProvider)
├─ settings/SettingsStore.kt · work/       ExpiryCleanupWorker · ExpiryWorkScheduler
└─ ui/                                     WorkCamViewModel · WorkCamApp(MainTab CAMERA/VAULT/SETTINGS)
   ├─ components/                          PhotoImage(produceState+ThumbnailLoader) · ProductCodeUi(배지·입력칸·수정 다이얼로그)
   │                                       FolderDialogs(폴더 저장 피커+제품코드/OCR 제안 · 폴더 이름 다이얼로그)
   ├─ screens/CameraScreen.kt              실행 즉시 카메라·연속 촬영·빠른 분류 카드(LazyRow 썸네일 스트립·공유·📁 폴더 저장)
   ├─ screens/VaultScreen.kt               임시 보관(7일): VaultSpaceTabs·배너·필터·다중 선택(공유/갤러리/폴더로/연장/삭제)·전체 삭제
   ├─ screens/FilingScreen.kt              파일링(폴더): 폴더 칩·추가/이름 변경/삭제·제품 코드 배지 그리드·제품 코드 검색·다중 선택
   ├─ screens/PhotoDetailScreen.kt         공유/갤러리/폴더 저장/연장/삭제 + 제품 코드 표시·수정(OCR 제안)
   └─ screens/SettingsScreen.kt            압축 옵션·만료 안내·파일링/제품코드 안내·통계
app/src/test/java/com/kkabi/workcam/        JVM 단위 테스트 11파일(78개): Expiry·FilingPolicy·ProductCodeParser·DeleteAll·CaptureSession·
                                            RepositoryDeleteAll·RepositoryFiling·Compression·Naming·ShareIntent·PhotoSharing (+공용 TestDoubles.kt)
```

## 주요 심볼 위치 (대략 줄)
- `ui/WorkCamViewModel.kt`(410) — `photos`(temp) L40 · `filedPhotos` L44 · `folders` L46 · `ocrSuggestions` L71 · `runExpiryScan` L89 · `onCaptureSaved` L116 · `deleteAllPhotos` L183 · `exportToGallery` L197 · `sharePhotos` L215 · `filePhotos` L234 · `createFolderAndFile` L252 · `updateProductCode` L274 · `loadCodeSuggestions` L289 · `addFolder/renameFolder/deleteFolder` L322/332/342
- `data/PhotoRepository.kt`(345) — `ensureDefaultFolder` L62 · `registerCaptured` L80 · `scanAndPurgeExpired` L114 · `deleteAllPhotos` L197 · `exportToGallery` L216 · `filePhotos` L252 · `updateProductCode` L284 · `addFolder/renameFolder/deleteFolder` L293/307/321
- `domain/ExpiryPolicy.kt`(79) — `expiresAtForFiling` · `isFiled` · `isPermanent` · `isExpirySubject` · `isPurgeDue`(null 만료 시각 false) · `dayLabel`(null → "영구")
- `domain/FilingPolicy.kt`(81) — `DEFAULT_FOLDER_NAME="기본 폴더"` · `normalizeName` L18 · `validateName` L21 · `canDeleteFolder` L32 · 삭제/저장 메시지
- `domain/ProductCodeParser.kt`(94) — `normalizeText` L32 · `sanitizeInput` L40 · `matches` L48 · `extractCandidates` L59
- `domain/DeleteAllPolicy.kt`(41) — `targetStatuses`(PENDING/TEMP/EXPIRED) · `targetIds`(folderId==null 만) · `confirmMessage`
- `domain/CaptureSessionPolicy.kt`(39) — `add` L14 · `remove` L18 · `retainExisting` L22 · `shareIds` L26 · `batchLabel` L30 · `clear` L34 · `shareLabel` L37
- `ui/WorkCamApp.kt`(219) — `WorkCamApp()` L52 · `MainTab` · `vaultSpace`(TEMP/FILING) · `folderCountsByFolder` · 상세는 temp+filed 통합 조회
- `ui/screens/CameraScreen.kt`(758) · `VaultScreen.kt`(821: `VaultSpace`/`VaultSpaceTabs`) · `FilingScreen.kt`(615) · `PhotoDetailScreen.kt`(464) · `SettingsScreen.kt`(235)
- `ui/components/ProductCodeUi.kt`(166) — `ProductCodeBadge` · `ProductCodeField` · `ProductCodeEditDialog`
- `ui/components/FolderDialogs.kt`(261) — `FolderPickerDialog`(폴더 선택+제품코드+OCR) · `FolderNameDialog`
- `data/WorkCamDatabase.kt` — `MIGRATION_1_2`(v1→v2, 데이터 보존·fallbackToDestructiveMigration 제거)

## 버전 · 서명
- 버전 단일 기준: 루트 `version.properties` (`versionCode=4`, `versionName=0.1.3`) — `app/build.gradle.kts`가 읽음
- 서명: Gradle 프로퍼티/환경변수(`WORKCAM_KEYSTORE_*`) > `keystore.properties`(gitignore, 예시 `keystore.properties.example`) · 없으면 debug 서명 폴백
- CI 고정 키: 시크릿 `ANDROID_SIGNING_BUNDLE_BASE64`(keystore+`signing.properties` tar.gz→base64) · 지문 검증값은 `.github/workflows/build-apk.yml`의 `EXPECTED_SIGNING_SHA256`

## 빌드 · 테스트 · 배포 (한 줄)
- 단위 테스트: `./gradlew testDebugUnitTest`  (JDK 17 · Android SDK Platform 35 / Build-Tools 35.0.0)
- 빌드: `./gradlew assembleDebug` · `./gradlew assembleRelease` → `app/build/outputs/apk/{debug,release}/`
- CI 동일 절차: `bash ci/ci.sh sdk | prepare-signing | test | build | verify` (`.github/workflows/build-apk.yml`이 main push·PR·수동 실행마다 호출, 아티팩트 `workcam-release-apk`·`workcam-debug-apk`)
- APK 전달: PR 단계에서는 만들지 않고 `main` 병합 뒤 최종본 한 번만 전달

## 주의
- 권한은 `CAMERA`(+API≤28 한정 `WRITE_EXTERNAL_STORAGE`)뿐 — 인터넷·연락처·위치·알림 추가 금지. ML Kit 가 합쳐 넣는 `INTERNET` 은 매니페스트 `tools:node="remove"` 로 제거(온디바이스 내장 모델, 오프라인 동작). `lintDebug` 통과 유지.
- 파일링 사진(`folderId != null`, `expiresAt == null`, `status=FILED`)은 만료 스캔·자동 삭제·임시보관 전체 삭제 대상이 **절대 아니다** — SQL(folderId IS NULL) + `ExpiryPolicy.isExpirySubject` 이중 가드, 단위 테스트로 검증.
- Room 스키마 변경 시 destructive migration 금지 — 파일링 사진은 만기 없는 영구 보관이므로 반드시 안전한 Migration 추가.
- 7일 만료 사진이 백업으로 되살아나지 않게 `allowBackup=false`·`data_extraction_rules.xml` 유지.
- 서명 키·비밀번호는 저장소에 커밋하지 않는다(시크릿/`keystore.properties`만).
- 16KB 페이지 정렬: ML Kit 기본 라이브러리 중 32비트(armeabi-v7a·x86) `libmlkit_google_ocr_pipeline.so` 는 LOAD 정렬이 4KB(0x1000)라 `abiFilters = arm64-v8a` 단독 빌드(모든 `.so` 0x4000 정렬·APK 용량 절감). `zipalign -P 16 -c` 통과 유지.
- 앱 업데이트 호환을 위해 고정 서명 키를 바꾸지 않는다.

## 갱신 규칙
PR에서 패키지·화면·주요 심볼·빌드/CI 방식이 바뀌면, 이 `AI/MAP.md`의 해당 1줄도 함께 갱신한다.
