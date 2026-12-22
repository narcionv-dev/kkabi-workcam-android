# kkabi-workcam-android MAP — 1장 구조 지도

업무용 사진촬영 앱(앱 내부 임시 보관함 → 7일 뒤 자동 삭제, 중요한 사진은 갤러리 저장·공유·**만기 없는 파일링(폴더) 공간**에 영구 보관, 제품 코드 기록·검색, **온디바이스 한국어 OCR 기반 폴더 자동 분류 추천**, **콘택트렌즈 LOT·GTIN·EXP·제조 회사 → 제품라인 2단 분류·회사/제품라인/LOT/EXP 검색·같은 GTIN+LOT 수량 합치기·오프라인 번들 바코드 다중 패스 인식·LOT 복사/같은 LOT 검색·내보내기 LOT 파일명**).
Kotlin 2.0.21 · Jetpack Compose · Material 3 · minSdk 26 / targetSdk 35 · CameraX 1.4.1 · Room 2.6.1(v4) · WorkManager 2.9.1 · ML Kit text-recognition-korean 16.0.1(한글+라틴 온디바이스 OCR) · ML Kit barcode-scanning 17.3.0(오프라인 번들 DataMatrix·EAN-13·UPC-A·Code128).
역할: `[까바]`(@narcion-spec) 구현 PR · `[까비]`(@narcionv-dev) 검수·병합·서명 CI·APK 전달(README 참고).

## 디렉토리 · 핵심 파일
```text
app/src/main/java/com/kkabi/workcam/
├─ WorkCamApplication.kt / AppGraph.kt     앱 초기화·수동 DI(DB·PhotoStore·Repository·ProductCodeOcr)
├─ MainActivity.kt                         Compose 진입점
├─ domain/                                 순수 규칙(Android 의존 없음)
│  ├─ ExpiryPolicy.kt                      7일 만료·D-n·24h 유예·자동 삭제 + 파일링(folderId!=null/만기없음) 제외 가드
│  ├─ FilingPolicy.kt                      파일링 폴더 이름 검증·기본 폴더 보호·삭제 확인 문구·안내 메시지·자동 분류 문구
│  ├─ FolderAutoClassifier.kt              순수 Kotlin 폴더 자동 분류(키워드 파싱/검증·대소문자/공백 무시 매칭·점수/매칭 수 1순위 추천)
│  ├─ FolderPresets.kt                     안경원 실무 예시 프리셋 폴더(안경테·렌즈·봉투·영수증·서류) — 영문 브랜드·품명·규격 중심 + 한국어 키워드
│  ├─ SelectionPolicy.kt                   다중 선택 유지(보이는 목록 교집합)·전체 선택/해제·보이는 선택만 동작
│  ├─ ProductCodeParser.kt                 제품 코드 후보 추출 정규식(RB5154·TF5401-F·GG0061O·49□21-145)·입력 정리·검색 일치
│  ├─ LotParser.kt                         LOT 추출((10)·LOT·LOT(10)·로트·숫자 14~20자리·영문+숫자)·줄바꿈/공백 제거·OCR 오인식 보정·부분 검색
│  ├─ FilingSearchPolicy.kt                파일링 검색 상태(검색어+회사 필터)·searchSameLot(회사 필터 전체 초기화)·visiblePhotos(검색/회사 필터 시 파일링+임시보관 통합 검색)
│  ├─ PhotoNaming.kt                       파일명·날짜·용량 표기 + exportDisplayName(LOT 있으면 `LOT_<lot>.jpg`)·sanitizeLotForFileName·uniqueFileName(`_2` 접미사)
│  ├─ GtinParser.kt / Gs1Parser.kt         GTIN-14 체크디짓·EAN-13/UPC-A 정규화, GS1 (01)/(17)/(10)·EXP yyyy-MM-dd
│  ├─ CompanyClassifier.kt                 회사 추천(GTIN 전체 정확 일치 → OCR 브랜드 → 미확인), GtinCatalog(실물 사진 GTIN 14종), 지원 7개 회사 enum
│  ├─ ProductLineNormalizer.kt             제품라인(2차) 정규화·필터 그룹(Biofinity toric/sphere→Biofinity)·회사별 제품라인 옵션
│  ├─ BarcodeSelectionPolicy.kt            다중 패스 바코드 후보 중복 제거·유용 신호 판단·대표(LOT→GTIN) 선택
│  ├─ LabelRecognizer.kt                   OCR+바코드 통합(바코드 LOT 우선)·다중 후보(candidateGtins/candidateLots)·제품 코드/LOT 분리
│  ├─ DeleteAllPolicy.kt                   임시보관 전체 삭제 대상(PENDING/TEMP/EXPIRED, 파일링 제외)·확인 문구
│  ├─ CaptureSessionPolicy.kt              연속 촬영 묶음 누적·제거·DB 필터·공유 ID·배지 문구
│  ├─ CompressionOption.kt                 해상도/화질 옵션·inSampleSize
│  ├─ PhotoNaming.kt / Formatters.kt       파일명·날짜·용량 표기
├─ data/                                   Room v4
│  ├─ PhotoEntity.kt (PENDING/TEMP/EXPIRED/FILED, expiresAt?, folderId?, productCode?, lot?, productExpiry?, gtin?, company?, quantity=1, lotSource?, companyReason?, productName?)
│  ├─ FilingFolderEntity.kt (folders: id, name, createdAt, isDefault, keywords:String="")
│  ├─ PhotoDao.kt / FilingFolderDao.kt / WorkCamDatabase.kt (Migration 1→2, 2→3, 3→4: LOT 컬럼 ALTER 추가·프리셋 시드, 새 DB onCreate 시드)
│  └─ PhotoRepository.kt                   등록·만료 스캔·파일링/폴더 CRUD·제품 코드·applyRecognition/saveLotRecord(GTIN+LOT 수량 합치기)·updateCompany/updateLotRecord
├─ ocr/                                    온디바이스 한국어 OCR(한글+라틴) + 오프라인 번들 바코드
│  ├─ ProductCodeOcr.kt                    OCR 계약(OcrTextResult: 원문 텍스트+제품 코드 후보, 테스트 대체 가능)
│  ├─ MlKitProductCodeOcr.kt               ML Kit text-recognition-korean(한글+라틴 내장)·2048px 표본·취소 후 wait(NonCancellable)·비트맵/인식기 즉시 해제·LOT 토큰 제품 코드 제외
│  ├─ BarcodeReader.kt / MlKitBarcodeReader.kt  ML Kit barcode-scanning 오프라인 번들(DataMatrix·EAN-13·UPC-A·Code128)·다중 패스(원본→고대비→중앙/상하/좌우 2배 크롭)·후보 목록·BarcodeScanner/Bitmap 해제
│  └─ TaskExtensions.kt                    Task.await()
├─ storage/                                PhotoStore(원본·썸네일·raw 캐시) · ImageCompressor(EXIF 보정)
│                                          GalleryExporter(MediaStore 29+/레거시 26~28, export(): Boolean; 레거시 중복 이름은 `_2` 접미사) · ThumbnailLoader(LruCache 12MB)
├─ share/                                  ShareIntentFactory(ACTION_SEND/SEND_MULTIPLE+ClipData) · PhotoSharing(FileProvider; LOT 내보내기 이름이면 cacheDir/workcam_share 복사·오래된 캐시 24h 정리)
├─ settings/SettingsStore.kt · work/       ExpiryCleanupWorker · ExpiryWorkScheduler
└─ ui/                                     WorkCamViewModel · WorkCamApp(MainTab CAMERA/VAULT/SETTINGS)
   ├─ components/                          PhotoImage · ProductCodeUi · LotUi(LotSummaryCard·LOT 복사/같은 LOT 검색 버튼·CompanySelectorRow·CompanyBadge·LotBadge·LotEditDialog)
   │                                       FolderDialogs(폴더 저장/이동+제품코드+회사 선택+📁 추천 행 · 폴더 이름+키워드 다이얼로그)
   ├─ screens/CameraScreen.kt              실행 즉시 카메라·연속 촬영·빠른 분류 카드(LazyRow 썸네일 스트립·📁 추천: [폴더명] 원탭 저장·공유·폴더 저장)
   ├─ screens/VaultScreen.kt               임시 보관(7일): VaultSpaceTabs·배너·필터·다중 선택(공유/갤러리/폴더로/연장/삭제)·필터/탭 변경 시 보이는 선택만 유지
   ├─ screens/FilingScreen.kt              파일링(폴더): 회사 필터 칩(회사별 개수)·**제품라인 서브칩(전체+라인별 개수)**·폴더 칩·추가/수정(키워드)·삭제·LOT/회사/제품코드/제품라인 배지 그리드·LOT/EXP/제품 코드 검색(파일링+임시보관 통합, 임시보관 배지)·회사+제품라인+검색 동시 조합·다중 선택 — 검색 상태는 vm.filingSearch
   ├─ screens/PhotoDetailScreen.kt         공유/갤러리/폴더 저장·이동/연장/삭제 + LOT 기록 카드(회사 추천/직접선택·제품·GTIN·LOT·EXP·수량·✓바코드로읽음·LOT 복사·같은 LOT 검색)+수정 다이얼로그 + 제품 코드 + 📁 자동 분류 추천
   └─ screens/SettingsScreen.kt            압축 옵션·만료 안내·파일링/제품코드/LOT·제조사/자동 분류 안내·통계
app/src/test/java/com/kkabi/workcam/        JVM 단위 테스트 23파일(194개): Expiry·FilingPolicy·ProductCodeParser·DeleteAll·CaptureSession·
                                            RepositoryDeleteAll·RepositoryFiling·FolderKeywords·FolderAutoClassifier·SelectionPolicy·FilingSearchPolicy·
                                            LotParser·GtinParser·CompanyClassifier·ProductLineNormalizer·BarcodeSelectionPolicy·LabelRecognizer·PlaceQuantity·
                                            WorkCamDatabaseMigration(sqlite-jdbc로 v2→v3·v3→v4·v1→v4 SQLite 검증)·Compression·Naming·ShareIntent·PhotoSharing (+공용 TestDoubles.kt)
```

## 주요 심볼 위치 (대략 줄)
- `ui/WorkCamViewModel.kt` — `photos`·`filedPhotos`·`folders` · `filingSearch`/`setFilingSearchQuery`/`setFilingCompanyFilter`/`searchSameLot` · `sessionCaptured` · `ocrSuggestions/ocrLoading/ocrFolderSuggestion` · `sessionSuggestion/sessionSuggestionLoading/sessionSuggestedCode` · `photoSuggestion/photoSuggestionLoading/photoSuggestedCode` · `runExpiryScan` · `onCaptureSaved` · `deleteAllPhotos` · `exportToGallery` · `sharePhotos` · `filePhotos` · `createFolderAndFile`(키워드 포함) · `updateProductCode` · `loadCodeSuggestions`/`clearCodeSuggestions` · `loadPhotoSuggestion`/`clearPhotoSuggestion` · `fileSessionToSuggested` · `addFolder/updateFolder/renameFolder/deleteFolder`
- `data/PhotoRepository.kt`(350) — `ensureDefaultFolder` · `registerCaptured` · `scanAndPurgeExpired` · `deleteAllPhotos` · `exportToGallery` · `filePhotos` · `updateProductCode` · `addFolder(name, keywords)` · `renameFolder(id, name, keywords)` · `deleteFolder`
- `domain/ExpiryPolicy.kt`(79) — `expiresAtForFiling` · `isFiled` · `isPermanent` · `isExpirySubject` · `isPurgeDue`(null 만료 시각 false) · `dayLabel`(null → "영구")
- `domain/FilingPolicy.kt` — `DEFAULT_FOLDER_NAME="기본 폴더"` · `normalizeName` · `validateName` · `canDeleteFolder` · 삭제/저장/자동 분류 문구(`autoSuggestLabel`="📁 추천: [폴더명]") · `movePickerTitle`
- `domain/FolderAutoClassifier.kt` — `parseKeywords`/`normalizeKeywords`/`validateKeywords`(키워드 20자·최대 40개·500자) · `classify(text, folders)` → `FolderSuggestion(folder, matchedKeywords, score)` · 한글 부분매칭, 영문 단어 일치→접두사 일치(4자+)→부분 일치(5자+)·구두점/공백 변형 무시(RAY-BAN=RAYBAN=ray ban, B&L=BL)·점수(키워드 길이+1 합) → 매칭 수 → 긴 키워드 순
- `domain/FolderPresets.kt` — `entries` 3개(맨 앞 렌즈·봉투: 굴절률 1.56·1.60·1.67·1.74 / 규격 SPH·CYL·AX·AXIS·ADD·PD·EP·BC·DIA·PRISM / 브랜드 ZEISS·HOYA·ESSILOR·NIKON·CHEMI·TOKAI·SEIKO·RODENSTOCK·NULUX·VARILUX·CLEARVIEW·TRANSITIONS·SENSITY·ACUVUE·ALCON·COOPER·BIOFINITY·OASYS·B&L / 렌즈·누진·변색·단초점·굴절률·콘택트·난시, 안경테: RB·TF·GG·PR·OO·OAKLEY·RAY-BAN·TOM FORD·GUCCI·LINDBERG·SILHOUETTE·TITANIUM·FRAME·MADE IN·CE·테·프레임·메탈·뿔테, 영수증·서류: TAX·VAT·INVOICE·RECEIPT·ORDER·TOTAL·CARD·영수증·거래명세서·합계·부가세·사업자), DB 마이그레이션·첫 생성 때 `isDefault=false` 로 한 번만 시드
- `domain/SelectionPolicy.kt` — `retainVisible` · `toggleAll` · `selectedVisible`
- `domain/ProductCodeParser.kt`(94) — `normalizeText` L32 · `sanitizeInput` L40 · `matches` L48 · `extractCandidates` L59
- `domain/LotParser.kt` — `normalizeText`·`sanitizeInput`(L32)·`matches`(부분 일치·`LOT=` 접두)·`extractCandidates`(라벨/숫자 14~20자리/영문+숫자·줄바꿈 제거·OCR 오인식 보정)
- `domain/GtinParser.kt` / `Gs1Parser.kt` — GTIN 정규화·체크디짓·추출 / GS1 `(01)`·`(17)`→`yyyy-MM-dd`·`(10)` LOT·괄호/원문/FNC1 파싱
- `domain/CompanyClassifier.kt` — `ContactLensCompany`(7종)·`GtinCatalog`(전체 GTIN 정확 일치 14건: Biofinity 7·Acuvue 6·MyDay 1)·`classify`(GTIN→브랜드/제품라인→미확인)·`isRecommended`(manual 제외)
- `domain/ProductLineNormalizer.kt` — `normalizeProductName`·`group`·`matchesQuery`·`optionsFor`/`groupsFor`(회사별 제품라인 — Acuvue OASYS MAX/OASYS/MOIST/VITA/TruEye/DEFINE)
- `domain/BarcodeSelectionPolicy.kt` — `parse`·`distinct`·`hasUsefulSignal`·`usefulCandidates`·`choosePrimary`
- `domain/LabelRecognizer.kt` — `recognize(ocrText, barcodeRaw, barcodeRawValues)`(바코드 LOT 우선·다중 후보)·`fromBarcode`·`productCodeCandidates`(LOT 토큰 제외)
- `data/PhotoRepository.kt` — `applyRecognition` / `saveLotRecord`(같은 GTIN+LOT 수량 +1·`lotRecordMutex`)·`filePhotosDetailed`(파일링 중복 합치기)·`updateCompany` / `updateLotRecord`·`getPhotosWithFiles`
- `ui/components/LotUi.kt` — `LotSummaryCard`(LOT 복사·같은 LOT 검색 버튼) · `CompanySelectorRow` · `CompanyBadge` · `LotBadge` · `LotEditDialog`
- `domain/PhotoNaming.kt` — `exportDisplayName(epochMs, lot)`(LOT 있으면 `LOT_<정제한 LOT>.jpg`, 없으면 `IMG_…`) · `sanitizeLotForFileName` · `uniqueFileName`
- `share/PhotoSharing.kt` — `ShareItem` · `shareDirectory`(cacheDir/workcam_share) · `prepareShareFiles` · `purgeStaleShareFiles`(24h) · `shareItems`(LOT 이름으로 공유)
- `domain/FilingSearchPolicy.kt` — `State`(query·companyFilter·productLineFilter) · `searchSameLot` · `matchesQuery`(제품코드·LOT·EXP·제품라인) · `expiryMatches` · `productLineCounts` · `visiblePhotos`(검색/필터 시 파일링+임시보관 통합)
- `ocr/MlKitBarcodeReader.kt` — `BarcodeScanning.getClient`(DataMatrix·EAN-13·UPC-A·Code128)·1패스 원본→2패스 고대비→3패스 확대 크롭(유용 신호 없을 때만)·후보 수집·`NonCancellable` 대기·`scanner.close()`/`bitmap.recycle()`
- `ui/components/LotUi.kt` — `ProductLineBadge` · `LotEditDialog`(GTIN 오류 표시·저장 차단·제품라인 칩/직접입력·회사 변경 시만 manual)
- `domain/DeleteAllPolicy.kt`(41) — `targetStatuses`(PENDING/TEMP/EXPIRED) · `targetIds`(folderId==null 만) · `confirmMessage`
- `domain/CaptureSessionPolicy.kt`(39) — `add` L14 · `remove` L18 · `retainExisting` L22 · `shareIds` L26 · `batchLabel` L30 · `clear` L34 · `shareLabel` L37
- `ui/WorkCamApp.kt` — `WorkCamApp()` · `MainTab` · `vaultSpace`(TEMP/FILING) · `folderCountsByFolder` · 상세는 temp+filed 통합 조회
- `ui/screens/CameraScreen.kt` — `QuickCaptureCard` 에 `📁 추천: [폴더명]` 원탭 버튼(연속 N장 합산 OCR) · `VaultScreen.kt`(VaultSpace/VaultSpaceTabs) · `FilingScreen.kt`(폴더 키워드 표시·수정·이동) · `PhotoDetailScreen.kt`(자동 분류 추천 카드·파일링 사진 폴더 이동) · `SettingsScreen.kt`
- `ui/components/ProductCodeUi.kt` — `ProductCodeBadge` · `ProductCodeField` · `ProductCodeEditDialog`
- `ui/components/FolderDialogs.kt` — `FolderPickerDialog`(폴더 선택/이동+제품코드+OCR 제안+자동 분류 추천 행·새 폴더 키워드) · `FolderNameDialog`(이름+쉼표 키워드)
- `data/WorkCamDatabase.kt` — `MIGRATION_1_2`(v1→v2) · `MIGRATION_2_3`(v2→v3: `folders` keywords 재생성·프리셋 시드) · `FRESH_SEED_CALLBACK`(새 DB 기본 폴더+프리셋 시드) · `seedPresetFolders`

## 버전 · 서명
- 버전 단일 기준: 루트 `version.properties` (`versionCode=8`, `versionName=0.3.0`) — `app/build.gradle.kts`가 읽음
- 서명: Gradle 프로퍼티/환경변수(`WORKCAM_KEYSTORE_*`) > `keystore.properties`(gitignore, 예시 `keystore.properties.example`) · 없으면 debug 서명 폴백
- CI 고정 키: 시크릿 `ANDROID_SIGNING_BUNDLE_BASE64`(keystore+`signing.properties` tar.gz→base64) · 지문 검증값은 `.github/workflows/build-apk.yml`의 `EXPECTED_SIGNING_SHA256`

## 빌드 · 테스트 · 배포 (한 줄)
- 단위 테스트: `./gradlew testDebugUnitTest`  (JDK 17 · Android SDK Platform 35 / Build-Tools 35.0.0; JVM 테스트 전용 `org.xerial:sqlite-jdbc:3.41.2.2` 로 Room 마이그레이션 SQLite 검증)
- 빌드: `./gradlew assembleDebug` · `./gradlew assembleRelease` → `app/build/outputs/apk/{debug,release}/`
- CI 동일 절차: `bash ci/ci.sh sdk | prepare-signing | test | build | verify` (`.github/workflows/build-apk.yml`이 main push·PR·수동 실행마다 호출, 아티팩트 `workcam-release-apk`·`workcam-debug-apk`)
- APK 전달: PR 단계에서는 만들지 않고 `main` 병합 뒤 최종본 한 번만 전달

## 주의
- 권한은 `CAMERA`(+API≤28 한정 `WRITE_EXTERNAL_STORAGE`)뿐 — 인터넷·연락처·위치·알림 추가 금지. ML Kit 한국어 OCR(`com.google.mlkit:text-recognition-korean:16.0.1`, 한글+라틴 내장 모델)이 합쳐 넣는 `INTERNET` 은 매니페스트 `tools:node="remove"` 로 제거(오프라인 동작). 기존 라틴 단독 `text-recognition` 은 에셋 중복 충돌을 피해 한국어 패키지로 대체. `lintDebug` 통과 유지.
- 내보내기(갤러리 저장·공유) 파일명은 `PhotoNaming.exportDisplayName(촬영시각, lot)` 하나로 통일한다 — LOT 가 있으면 `LOT_<lot>.jpg`, 없으면 `IMG_<촬영시각>.jpg`. 공유는 이름이 다를 때만 `cacheDir/workcam_share/` 로 복사해 FileProvider `workcam_share` 경로로 노출하며 24시간 지난 복사본은 만료 스캔(`runExpiryScan`)과 다음 공유 준비 때 정리한다.
- OCR 은 `TextRecognizer`·`Bitmap` 을 예외/취소와 무관하게 해제(`CancellationException` 시 `NonCancellable` 로 ML Kit 작업 완료를 기다린 뒤 `close()`/`recycle()`). OCR 은 제안용이라 실패해도 빈 결과만 돌려주고 수동 저장은 그대로 동작.
- 파일링 사진(`folderId != null`, `expiresAt == null`, `status=FILED`)은 만료 스캔·자동 삭제·임시보관 전체 삭제 대상이 **절대 아니다** — SQL(folderId IS NULL) + `ExpiryPolicy.isExpirySubject` 이중 가드, 단위 테스트로 검증.
- Room 스키마 변경 시 destructive migration 금지 — 파일링 사진은 만기 없는 영구 보관이므로 반드시 안전한 Migration 추가. 현재 v4(`MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`)이며 `WorkCamDatabaseMigrationTest` 가 sqlite-jdbc 로 실제 SQLite 에서 데이터 보존·컬럼 타입·기본값·프리셋 시드를 검증한다.
- LOT 와 `productCode` 는 완전히 별개다 — LOT 토큰(`L007MGZ2HM` 등)은 제품 코드 제안에서 제외한다(`LabelRecognizer.productCodeCandidates`). 회사 판정은 GTIN 전체 일치·OCR 브랜드만 사용하며 접두사·외형·색상 추측과 `기타` 자동 판정 금지. 바코드 `com.google.mlkit:barcode-scanning:17.3.0` 오프라인 번들 모델과 `INTERNET` 제거 유지.
- 7일 만료 사진이 백업으로 되살아나지 않게 `allowBackup=false`·`data_extraction_rules.xml` 유지.
- 서명 키·비밀번호는 저장소에 커밋하지 않는다(시크릿/`keystore.properties`만).
- 16KB 페이지 정렬: ML Kit 기본 라이브러리 중 32비트(armeabi-v7a·x86) `libmlkit_google_ocr_pipeline.so` 는 LOAD 정렬이 4KB(0x1000)라 `abiFilters = arm64-v8a` 단독 빌드(모든 `.so` 0x4000 정렬·APK 용량 절감). `zipalign -P 16 -c` 통과 유지.
- 앱 업데이트 호환을 위해 고정 서명 키를 바꾸지 않는다.

## 갱신 규칙
PR에서 패키지·화면·주요 심볼·빌드/CI 방식이 바뀌면, 이 `AI/MAP.md`의 해당 1줄도 함께 갱신한다.
