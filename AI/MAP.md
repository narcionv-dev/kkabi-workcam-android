# kkabi-workcam-android MAP — 1장 구조 지도

업무용 사진촬영 앱(앱 내부 임시 보관함 → 7일 뒤 자동 삭제, 중요한 사진만 갤러리 저장·공유).
Kotlin 2.0.21 · Jetpack Compose · Material 3 · minSdk 26 / targetSdk 35 · CameraX 1.4.1 · Room 2.6.1 · WorkManager 2.9.1.
역할: `[까바]`(@narcion-spec) 구현 PR · `[까비]`(@narcionv-dev) 검수·병합·서명 CI·APK 전달(README 참고).

## 디렉토리 · 핵심 파일
```text
app/src/main/java/com/kkabi/workcam/
├─ WorkCamApplication.kt / AppGraph.kt     앱 초기화·수동 DI(DB·PhotoStore·Repository)
├─ MainActivity.kt                         Compose 진입점
├─ domain/                                 순수 규칙(Android 의존 없음)
│  ├─ ExpiryPolicy.kt                      7일 만료·D-n·24h 유예·자동 삭제 시점
│  ├─ DeleteAllPolicy.kt                   보관함 전체 삭제 대상·확인 문구·건수
│  ├─ CaptureSessionPolicy.kt              연속 촬영 묶음 누적·제거·DB 필터·공유 ID·배지 문구
│  ├─ CompressionOption.kt                 해상도/화질 옵션·inSampleSize
│  ├─ PhotoNaming.kt / Formatters.kt       파일명·날짜·용량 표기
├─ data/                                   Room
│  ├─ PhotoEntity.kt (PENDING/TEMP/EXPIRED) / PhotoDao.kt / WorkCamDatabase.kt
│  └─ PhotoRepository.kt                   등록·만료 스캔·연장·삭제·전체 삭제·갤러리 내보내기
├─ storage/                                PhotoStore(원본·썸네일·raw 캐시) · ImageCompressor(EXIF 보정)
│                                          GalleryExporter(MediaStore 29+/레거시 26~28) · ThumbnailLoader(LruCache)
├─ share/                                  ShareIntentFactory(ACTION_SEND/SEND_MULTIPLE+ClipData) · PhotoSharing(FileProvider)
├─ settings/SettingsStore.kt · work/       ExpiryCleanupWorker · ExpiryWorkScheduler
└─ ui/                                     WorkCamViewModel · WorkCamApp(MainTab CAMERA/VAULT/SETTINGS)
   ├─ screens/CameraScreen.kt              실행 즉시 카메라·연속 촬영·빠른 분류 카드(연속 촬영 N장 썸네일 스트립·일괄 공유)
   ├─ screens/VaultScreen.kt               배너·필터·다중 선택·일괄 분류·전체 삭제
   ├─ screens/PhotoDetailScreen.kt         공유/갤러리/연장/삭제
   └─ screens/SettingsScreen.kt            압축 옵션·만료 안내·통계
app/src/test/java/com/kkabi/workcam/        JVM 단위 테스트 8파일(Expiry·DeleteAll·CaptureSession·Repository·Compression·Naming·ShareIntent·PhotoSharing)
```

## 주요 심볼 위치 (대략 줄)
- `ui/WorkCamViewModel.kt`(262) — `sessionCaptured` L39 · `sessionCapturedIds` L42 · `runExpiryScan` L65 · `onCaptureSaved` L92 · `dismissQuickCard` L111 · `removeFromSession` L117 · `confirmKeep` L126 · `extendOrKeep` L135 · `deletePhotos` L146 · `deleteAllPhotos` L158 · `exportToGallery` L172 · `sharePhotos` L187 · `addToSession` L202 · `pruneSessionAgainst` L214 · `clearSessionIfIn` L239
- `data/PhotoRepository.kt`(182) — `observePhotos` L30 · `registerCaptured` L36 · `scanAndPurgeExpired` L66 · `confirmKeep` L86 · `extendOrKeep` L103 · `deletePhotos` L127 · `deleteAllPhotos` L137 · `exportToGallery` L155 · `getFiles` L178
- `domain/ExpiryPolicy.kt`(55) — `defaultExpiresAt` L19 · `extend` L22 · `remainingDays` L32 · `isPurgeDue` L53
- `domain/DeleteAllPolicy.kt`(38) — `canDeleteAll` L19 · `targetIds` L22 · `confirmLabel` L28
- `domain/CaptureSessionPolicy.kt`(39) — `add` L14 · `remove` L18 · `retainExisting` L22 · `shareIds` L26 · `batchLabel` L30 · `clear` L34 · `shareLabel` L37
- `ui/WorkCamApp.kt`(183) — `WorkCamApp()` L49 · `MainTab` L42(기본 `CAMERA`, VAULT 진입 시 만료 스캔 L71)
- `ui/screens/CameraScreen.kt`(704) L94 · `VaultScreen.kt`(708) L80 · `PhotoDetailScreen.kt`(325) L61 · `SettingsScreen.kt`(215) L41
- `share/ShareIntentFactory.kt` — `createRequest` L49 · `buildSendIntent` L68 · `createChooserIntent` L90
- `share/PhotoSharing.kt` — `contentUri` L22 · `shareFiles` L32 · `storage/PhotoStore.kt` — `processCaptured` L11 · `purgeRawCache` L87

## 버전 · 서명
- 버전 단일 기준: 루트 `version.properties` (`versionCode=3`, `versionName=0.1.2`) — `app/build.gradle.kts`가 읽음
- 서명: Gradle 프로퍼티/환경변수(`WORKCAM_KEYSTORE_*`) > `keystore.properties`(gitignore, 예시 `keystore.properties.example`) · 없으면 debug 서명 폴백
- CI 고정 키: 시크릿 `ANDROID_SIGNING_BUNDLE_BASE64`(keystore+`signing.properties` tar.gz→base64) · 지문 검증값은 `.github/workflows/build-apk.yml`의 `EXPECTED_SIGNING_SHA256`

## 빌드 · 테스트 · 배포 (한 줄)
- 단위 테스트: `./gradlew testDebugUnitTest`  (JDK 17 · Android SDK Platform 35 / Build-Tools 35.0.0)
- 빌드: `./gradlew assembleDebug` · `./gradlew assembleRelease` → `app/build/outputs/apk/{debug,release}/`
- CI 동일 절차: `bash ci/ci.sh sdk | prepare-signing | test | build | verify` (`.github/workflows/build-apk.yml`이 main push·PR·수동 실행마다 호출, 아티팩트 `workcam-release-apk`·`workcam-debug-apk`)
- APK 전달: PR 단계에서는 만들지 않고 `main` 병합 뒤 최종본 한 번만 전달

## 주의
- 권한은 `CAMERA`(+API≤28 한정 `WRITE_EXTERNAL_STORAGE`)뿐 — 인터넷·연락처·위치·알림 추가 금지.
- 7일 만료 사진이 백업으로 되살아나지 않게 `allowBackup=false`·`data_extraction_rules.xml` 유지.
- 서명 키·비밀번호는 저장소에 커밋하지 않는다(시크릿/`keystore.properties`만).
- 앱 업데이트 호환을 위해 고정 서명 키를 바꾸지 않는다.

## 갱신 규칙
PR에서 패키지·화면·주요 심볼·빌드/CI 방식이 바뀌면, 이 `AI/MAP.md`의 해당 1줄도 함께 갱신한다.
