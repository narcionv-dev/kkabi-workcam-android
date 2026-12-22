# 📷 kkabi-workcam-android (업무용 사진촬영어플)

업무 촬영으로 기본 갤러리가 지저분해지는 것을 막는 **앱 내부 임시 보관함 중심 카메라** Android 앱 (Kotlin + Jetpack Compose + Material 3).

- **안건 (노션)**: [업무용 사진촬영어플](https://app.notion.com/p/43b000b883c88030a481efe740cafed9)
- **핵심**: 촬영 즉시 앱 내부 저장 → 7일 뒤 자동 삭제 → 중요한 사진만 갤러리 저장·다른 앱 공유·**만기 없는 파일링(폴더)에 영구 보관** + 제품 코드(품번·모델코드) 기록·검색 + **콘택트렌즈 LOT·GTIN·EXP·제조 회사 → 제품라인 2단 분류·회사/제품라인/LOT/EXP 동시 검색·같은 GTIN+LOT 수량 합산·LOT 복사·같은 LOT 검색·내보내기 LOT 파일명·오프라인 다중 패스 스캔**
- **기술**: Kotlin 2.0.21 · Jetpack Compose · Material 3 · minSdk 26 / targetSdk 35 · CameraX 1.4.1(`ImageCapture`) · Room 2.6.1(v4) · WorkManager 2.9.1 · ML Kit `text-recognition-korean` 16.0.1(온디바이스 한글+라틴 OCR) · ML Kit `barcode-scanning` 17.3.0(오프라인 번들 바코드 모델)

## 역할 분담

| 누가 | 무엇을 |
| --- | --- |
| **`[까바]`** (`@narcion-spec`) | 구현 PR — 프로젝트 골격·CameraX 촬영·보관함·자동 삭제·내보내기·다른 앱 공유 |
| **`[까비]`** (`@narcionv-dev`) | 검수·병합·서명 CI·APK 전달 — 최소 권한, RAM 누수, `apkanalyzer`·16KB 정렬 검수, 고정 서명 키 CI, 릴리스 APK 전달 |

- `main` 병합 뒤 **최종본 한 번만** APK를 전달한다(PR 단계에서는 APK를 만들지 않는다).
- 작업 전 `git pull`, 같은 파일 동시 수정 금지.

## 변경 이력

- **0.3.0** (`versionCode 8`) — **실물 콘택트렌즈 견본 사진 기반 GTIN 사전 확장 · 2단 분류(회사 → 제품라인) · EXP 검색 · 오프라인 다중 패스 스캔**:
  - **실물 사진 검증 GTIN 사전 확장(`GtinCatalog`)**: 2026-12-22 실물 견본 사진에서 체크디짓까지 확인한 **Biofinity 7종**(`00195071443709`·`00195071436930`·`00195071436466`·`00195071457256`·`00195071469532`·`00195071462977` = Biofinity toric, `00195071352964` = Biofinity sphere)과 **Acuvue 5종**(`00733905562730`·`00733905562723` = OASYS, `00733905819810`·`00888290550951`·`00888290550937` = Acuvue)을 추가했다. `0088829…` 처럼 `(8014)733905…` 가 찍혀도 접두사가 `0073390` 이 아닌 Acuvue 제품이 있다는 실물 증거를 반영하되 **GTIN 접두사 추정 금지** 원칙은 그대로다(전체 14자리 정확 일치만 사용).
  - **OCR 브랜드/제품라인 정규화(`CompanyClassifier`·`ProductLineNormalizer`)**: `Biofinity toric`/`Biofinity sphere`, `MyDay`, `1 day asphere`/`1 day toric`, `TOTAL 30`, `DAILIES TOTAL 1`, `AIR OPTIX`, `PRECISION 7`/`1`, Acuvue `OASYS MAX`·`OASYS`·`MOIST`·`VITA`·`TruEye`·`DEFINE`, Alcon `WATER CLUB`(회사만 Alcon, 제품라인 없음) 키워드를 추가하고 `Biofinity® (6) toric` 같은 포장 수량 표기도 매칭한다.
  - **2단 분류(1차 회사 → 2차 제품라인)**: Room v4 스키마 변경 없이 기존 `photos.productName` 을 `ProductLineNormalizer` 로 정규화해 재활용한다. `FilingScreen` 에서 회사 칩을 고르면 바로 아래 **제품라인 서브칩**(전체 + 저장된 제품라인별 개수, 예: Biofinity toric/sphere → `Biofinity`)이 펼쳐져 원탭 필터링되고 검색어(LOT·EXP·제품코드·제품라인)와 동시 조합된다. 그리드 타일에 제품라인 배지를 추가하고, `LotEditDialog` 에서 회사에 맞는 제품라인을 칩으로 고르거나 직접 입력할 수 있다(회사를 바꿀 때만 `직접 선택`으로 기록).
  - **EXP(유효기한) 검색(`FilingSearchPolicy`)**: 검색창이 `productExpiry` 도 대상으로 삼아 하이픈·점·슬래시를 무시한 부분 일치를 지원한다(`2033`, `2033-01`, `203301`, `2032-09-30`, `20320930`). 회사 필터 + 제품라인 서브칩 + 검색어 동시 조합 가능, 유효기한이 없는 사진은 안전하게 불일치 처리한다. `Gs1Parser.extractExpiryFromText` 는 `EXP (17): 2030-04-30` 처럼 콜론·`yyyy-MM-dd` 인쇄도 해석하고 `Locale.ROOT` 로 숫자 형식을 고정한다.
  - **오프라인 다중 패스 스캔(`MlKitBarcodeReader`·`BarcodeSelectionPolicy`)**: 1패스(원본)에서 GTIN·LOT 신호를 못 읽었을 때만 2패스(고대비/그레이스케일) → 3패스(중앙·상하·좌우 분할 2배 확대 크롭)를 순서대로 재시도한다. 모든 패스의 바코드 후보를 모아 대표 1건(LOT → GTIN 우선)을 고르고 후보 목록을 남기며, `Bitmap`/`BarcodeScanner` 는 취소·예외와 무관하게 `NonCancellable` 대기 뒤 `recycle()`/`close()` 한다.
  - **한 컷에 여러 박스(2~5박스) 감지 안내**: `RecognizedLabel` 이 감지된 모든 `candidateGtins`·`candidateLots` 를 남기고 대표 1건을 저장한다. 한 컷에서 서로 다른 GTIN·LOT 후보가 2건 이상이면 `한 컷에서 GTIN·LOT 후보 N건을 감지했습니다 · 대표 1건만 기록` 스낵바로 알린다(사진 1장 유지 + 다중 후보 안내).
  - **알콘 `WATER CLUB` 스티커 코드 보호(`LotParser`)**: 8자리 홀로그램 스티커 코드(`A3Y2B5X5`·`A1I9H9R8`·`A2O7O4S4`·`A2V2E8Z6`)는 `WATER CLUB`/`By Alcon` 문맥에서 가려 LOT 후보에서 제외한다. `(01)` GTIN(콜론 포함)·`(11)`/`(17)` 날짜·`(8014)` 사내 코드도 LOT 후보에서 제외해 Acuvue 실물 LOT(`B01BCF4J6R`, `S878130102000002S9`, `334983510100000999`, `V00ZWSB0F1`, `V00ZWSC02G`, `V00ZWSC030`)만 정확히 읽는다.
  - **v0.2.0 비차단 참고 정리**: `Gs1Parser` `Locale.ROOT`, `LotEditDialog` 회사 미변경 시 `companyReason` 유지·체크디짓 오류 GTIN 오류 표시/저장 차단·잘못된 GTIN 으로 기존 값 삭제 금지.
  - **검증**: 단위 테스트 23파일 194개(`ProductLineNormalizerTest`·`BarcodeSelectionPolicyTest` 신규, `CompanyClassifierTest`·`GtinParserTest`·`LotParserTest`·`LabelRecognizerTest`·`FilingSearchPolicyTest`·`PlaceQuantityTest` 확장) 통과, `lintDebug` 0 errors, `assembleDebug` 성공·`INTERNET` 없음·`zipalign -c -P 16` 통과. `versionCode=8`, `versionName=0.3.0`. Room 스키마(v4)·`productCode` 변경 없음, `CAMERA` 외 새 위험 권한 0건.
- **0.2.1** (`versionCode 7`) — **LOT 복사 · 같은 LOT 검색 · 내보내기 파일명에 LOT**:
  - **LOT 복사**: 사진 상세 `LOT 기록` 카드의 LOT 값 아래에 **`LOT 복사`** 버튼을 추가했다. 탭하면 클립보드에 LOT 문자열을 복사하고 `LOT 복사됨: <lot>` 스낵바로 알린다. LOT 가 없으면 두 버튼을 숨긴다.
  - **같은 LOT 검색**: 같은 카드의 **`같은 LOT 검색`** 버튼을 탭하면 파일링(폴더) 화면으로 이동하면서 검색어에 해당 LOT 이 자동 입력되고 회사 필터는 `전체`로 초기화된다. 검색어·회사 필터가 걸린 동안에는 파일링 폴더뿐 아니라 **임시 보관(미분류·7일 보관) 사진까지** 함께 뒤져 다른 회사·미확인 분류나 임시 보관함에 있는 동일 LOT 도 빠짐없이 보여 준다(임시 보관 사진은 `임시보관` 배지). 필터가 없으면 기존처럼 선택한 폴더의 파일링 사진만 보인다. 검색 상태는 `WorkCamViewModel.filingSearch` 로 두어 상세를 오가도 유지되고, 규칙은 순수 Kotlin `FilingSearchPolicy` 로 분리했다.
  - **내보내기 파일명에 LOT**: 갤러리 저장(`MediaStore`·레거시)과 다른 앱 공유(`FileProvider`) 모두 LOT 가 있으면 **`LOT_<정제한 LOT>.jpg`**(예: `LOT_499938200010220175.jpg`, `LOT_L007MGZ2HM.jpg`) 이름을 쓴다. 공백·줄바꿈·금지 문자(`/ \ : * ? " < > |`) 등 영문·숫자가 아닌 문자는 제거하고 영문은 대문자, 최대 32자(`PhotoNaming.sanitizeLotForFileName`). LOT 가 없으면 기존 `IMG_<촬영시각>.jpg` 그대로다. 같은 이름이 겹치면 `_2`, `_3` … 접미사를 붙이고(`PhotoNaming.uniqueFileName` — 레거시 갤러리 저장·공유 캐시; MediaStore 는 자체 번호 처리), 공유는 이름이 다를 때만 `cacheDir/workcam_share/` 에 복사해 공유한다(`file_paths.xml` 에 `cache-path workcam_share` 추가). 오래된 공유 복사본은 24시간이 지나면 만료 스캔·다음 공유 때 정리한다.
  - **검증**: 단위 테스트 21파일 153개(`FilingSearchPolicyTest` 신규, `PhotoNamingTest`·`PhotoSharingTest`·`PhotoRepositoryFilingTest` 확장) 통과, `lintDebug` 0 errors, `assembleDebug` 성공. `versionCode=7`, `versionName=0.2.1`. 권한·Room 스키마(v4)·`productCode` 변경 없음.
- **0.2.0** (`versionCode 6`) — **콘택트렌즈 LOT 기록 · 제조 회사 구분 · GTIN/EXP · 오프라인 바코드 · 수량 관리**:
  - **LOT 데이터 구조(Room v3→v4 `Migration(3, 4)`)**: `photos` 테이블에 `lot`, `productExpiry`, `gtin`, `company`, `quantity`(기본 1), `lotSource`, `companyReason`, `productName` 컬럼을 `ALTER TABLE` 로 추가한다. 기존 사진·폴더·`productCode` 데이터는 그대로 보존하며 `fallbackToDestructiveMigration` 을 쓰지 않는다.
  - **LOT OCR 추출(`LotParser`, 순수 Kotlin)**: `(10) 499938200010220175`, `LOT 499938200010220175`, `LOT(10): L007MGZ2HM`, `로트 499938200010220175` 표기와 표기 없는 숫자 LOT(`499938200010220175`, `255055017000120929`, `305540700720080657`)·영문+숫자 LOT(`L007MGZ2HM`)를 모두 인식한다. 숫자 14~20자리 허용(기존 OCR 의 '순수 숫자 제외' 규칙을 LOT 에는 적용하지 않음), 공백·줄바꿈 제거, 영문 대문자 통일, 최대 32자, `(1O)`/`[10]`·숫자 속 O/I/L 등 OCR 오인식 보정. LOT 로 읽힌 토큰은 제품 코드 제안에서 제외해 `productCode` 와 섞지 않는다.
  - **GTIN·GS1 파싱(`GtinParser`·`Gs1Parser`)**: GS1 `(01)`·14자리 GTIN·EAN-13/UPC-A(앞자리 0 정규화) 추출과 mod-10 체크디짓 검증, `(17)` YYMMDD → `yyyy-MM-dd`(EXP), `(10)` LOT 해석(괄호 HRI·괄호 없는 DataMatrix/GS1-128·GS FNC1 구분자 지원).
  - **회사 판정(`CompanyClassifier`, 순수 Kotlin)**: 지원 회사 `Alcon`, `Acuvue(J&J)`, `CooperVision`, `Bausch+Lomb`, `인터로조(클라렌)`, `기타`, `미확인`. ① 내장 GTIN **전체 정확 일치** → ② OCR 브랜드/제품 라인(ACUVUE·OASYS·MOIST·VITA·MyDay·BIOFINITY·PROCLEAR·AIR OPTIX·TOTAL30·PRECISION7·BAUSCH·BIO TRUE·CLAREN 등) → ③ `미확인` 순서만 따른다. 박스 색상·디자인·외형·GTIN 접두사 추측 금지. 자동 판정은 UI 에 `추천` 배지를 붙이고, 저장 다이얼로그·사진 상세에서 사용자가 직접 선택·수정할 수 있다(`companyReason=manual`).
  - **바코드 인식(`MlKitBarcodeReader`, 오프라인 번들)**: `com.google.mlkit:barcode-scanning:17.3.0` 의 APK 내장 모델(`assets/mlkit_barcode_models/*.tflite`, `libbarhopper_v3.so`)로 DataMatrix·EAN-13·UPC-A·Code128 를 읽는다. 바코드에서 LOT 를 읽으면 OCR LOT 보다 우선하고 `lotSource=barcode` 로 저장하며 UI 에 `✓ 바코드로 읽음` 배지를 표시한다. `BarcodeScanner`·`Bitmap` 은 취소·예외와 무관하게 `NonCancellable` 대기 뒤 `close()`/`recycle()` 한다.
  - **회사별 필터·LOT 검색·동시 검색**: 파일링 화면에 `전체 / Alcon / Acuvue / CooperVision / Bausch+Lomb / 인터로조 / 미확인`(기타는 저장 사진이 있을 때) 회사 필터와 회사별 저장 개수 칩을 추가했다. 검색칸은 LOT·제품 코드 부분 일치(`2550550`, `L007MG`, `4999382`)를 지원하고 회사 필터와 동시 조합 검색이 된다. 그리드 타일에는 `[CooperVision]`, `LOT 255055017000120929`, 수량 `×N` 을 바로 표시하고 기존 제품 코드 배지도 유지한다.
  - **같은 GTIN+LOT 수량 관리(`PlaceQuantityTest`)**: 같은 GTIN+같은 LOT 기록을 다시 등록하거나 파일링하면 새 행을 만들지 않고 기존 기록의 `quantity` 를 +1 한다(뮤텍스로 직렬화). LOT 가 다르거나 GTIN 이 다르거나 없으면 절대 합치지 않고 별도 기록으로 유지한다.
  - **사진 상세 LOT 카드**: 회사(추천/직접 선택 배지)·제품·GTIN·LOT(큰 모노스페이스)·EXP·수량을 강조 표시하고 `수정` 다이얼로그에서 직접 고칠 수 있다.
  - **검증**: 단위 테스트 20파일 138개(`LotParserTest`·`GtinParserTest`·`CompanyClassifierTest`·`LabelRecognizerTest`·`PlaceQuantityTest`·`WorkCamDatabaseMigrationTest` 등) 전부 통과, `lintDebug` 0 errors, debug/release APK 빌드 성공, 병합 매니페스트에 `INTERNET` 없음·`CAMERA` 외 새 위험 권한 없음, `arm64-v8a` 단독·모든 `.so` 16KB 정렬(`zipalign -c -P 16`) 확인. `versionCode=6`, `versionName=0.2.0`.
- **0.1.4** (`versionCode 5`) — **온디바이스 한국어 OCR 자동 폴더 분류 추천**:
  - **폴더별 자동 분류 키워드 & 안경원 예시 프리셋(영문 중심)**: `folders.keywords` 컬럼 추가(Room v2→v3 `Migration(2, 3)` — `folders` 테이블 재생성으로 기존 폴더·사진 데이터 보존). 폴더 추가/수정 다이얼로그(`FolderNameDialog`·피커의 새 폴더)에서 쉼표로 구분한 키워드를 입력·수정할 수 있다. 실무에서 가장 많이 찍는 렌즈(안경렌즈 봉투·콘택트 박스)를 맨 앞에 두고 영문 브랜드·품명·규격·굴절률 키워드를 가장 촘촘하게 담아 첫 설치·업데이트 때 기본 폴더와 충돌 없이 **안경원 실무 예시 프리셋**을 한 번만 시드한다 — `렌즈·봉투`(굴절률 1.56·1.60·1.67·1.74, 도수/규격 SPH·CYL·AX·AXIS·ADD·PD·EP·BC·DIA·PRISM, 브랜드/라인업 ZEISS·HOYA·ESSILOR·NIKON·CHEMI·TOKAI·SEIKO·RODENSTOCK·NULUX·VARILUX·CLEARVIEW·TRANSITIONS·SENSITY·ACUVUE·ALCON·COOPER·BIOFINITY·OASYS·B&L, 렌즈·누진·변색·단초점·굴절률·콘택트·난시), `안경테`(RB, TF, GG, PR, OO, OAKLEY, RAY-BAN, TOM FORD, GUCCI, LINDBERG, SILHOUETTE, TITANIUM, FRAME, MADE IN, CE, 테, 프레임, 메탈, 뿔테), `영수증·서류`(TAX, VAT, INVOICE, RECEIPT, ORDER, TOTAL, CARD, 영수증, 거래명세서, 합계, 부가세, 사업자). 모두 일반 폴더라 자유롭게 수정·삭제·키워드 추가가 가능하고, 같은 이름의 폴더가 있으면 건드리지 않는다.
  - **한국어 OCR 기반 폴더 추천**: ML Kit `com.google.mlkit:text-recognition-korean:16.0.1`(한글+라틴 내장 모델, 기존 라틴 단독 의존성 대체 — 에셋 중복 충돌 방지)로 사진 글자를 읽고, 순수 Kotlin `FolderAutoClassifier` 가 각 폴더 키워드와 비교(대소문자·공백 무시, 한글 조사 부분 매칭, 영문 단어/접두사(4자+)/부분(5자+) 일치·구두점 변형 무시, 키워드 길이+매칭 수 점수)해 최고 점수 폴더와 일치 키워드를 돌려준다. `TextRecognizer`·`Bitmap` 은 취소·예외와 무관하게 `NonCancellable` 대기 뒤 `close()`/`recycle()`.
  - **원탭 추천 저장**: 촬영 직후 빠른 분류 카드(1장·연속 촬영 N장 묶음 모두, 최근 최대 6장 OCR 합산)에 **`📁 추천: [폴더명]`** 버튼을 띄워 탭 1번으로 추천 폴더 + OCR 제품 코드 후보와 함께 바로 영구 파일링. 폴더 저장·이동 다이얼로그(임시 보관함 `폴더로`·사진 상세·파일링 다중 선택 `이동`)에도 추천 행과 추천 폴더 강조를 넣었고, 사진 상세에는 자동 분류 추천 카드와 파일링 사진의 `폴더 이동` 재분류를 추가했다. 폴더 키워드를 고치면 이미 읽어 둔 OCR 텍스트로 추천을 다시 계산한다.
  - **보관함 선택 정리**: `VaultScreen` 다중 선택 중 필터·탭·목록이 바뀌면 화면에 보이지 않는 선택 ID 를 `SelectionPolicy.retainVisible` 로 걷어내고, 일괄 작업도 현재 보이는 선택만 대상으로 한다(`FilingScreen` 검색·폴더 변경에도 동일).
  - **검증**: sqlite-jdbc 로 실제 SQLite 에서 `MIGRATION_2_3`(기존 폴더·사진 보존, `keywords TEXT NOT NULL`, 프리셋 비충돌 시드, AUTOINCREMENT 연속)과 v1→v2→v3 연쇄 마이그레이션을 검증하는 `WorkCamDatabaseMigrationTest` 추가. 위험 권한 추가 0건, `INTERNET` 제거·`allowBackup=false`·`arm64-v8a` 16KB 정렬 유지. `versionCode=5`, `versionName=0.1.4`.
- **0.1.3** (`versionCode 4`) — **만기 없는 파일링(폴더) 공간 + 제품 코드**:
  - **파일링(폴더) 공간**: 보관함 상단 탭 `임시 보관 (7일)` ↔ `파일링 (폴더)` 로 두 공간을 분리. Room v2 로 안전 마이그레이션(`folders` 테이블 + `photos.folderId`/`expiresAt` nullable + `photos.productCode`, 데이터 보존·기존 임시보관 사진 유지). 기본 폴더(`기본 폴더`, 삭제 불가) 외에 **새 폴더 추가 / 이름 변경 / 삭제**(삭제 확인 다이얼로그에 소속 사진 건수 명시, 원본·썸네일·DB 행 동시 정리). 폴더별 3열 그리드로 모아 보기, 다중 선택 **공유(`FileProvider`)·갤러리 내보내기(`MediaStore`)·삭제**. 파일링 사진은 만기 없는 영구 보관으로 **만료 스캔·자동 삭제·임시보관 전체 삭제에서 항상 제외**(SQL + `ExpiryPolicy.isExpirySubject` 이중 가드, 단위 테스트 검증).
  - **분류 흐름 연결**: 빠른 분류 카드(1장·연속 촬영 N장 묶음 모두)에 **`📁 폴더 저장`** 액션 추가 → 폴더 선택(또는 즉석 새 폴더 추가) 다이얼로그에서 바로 영구 파일링. 임시 보관함 다중 선택의 **`폴더로`** 및 사진 상세의 **`폴더 저장`** 으로도 이동 가능(만료 임박·만료됨 사진도 즉시 만료 대상에서 제외).
  - **제품 코드(품번·모델코드)**: 사진마다 `productCode` 저장. 폴더 저장 다이얼로그·사진 상세에서 직접 입력·수정, **온디바이스 ML Kit Text Recognition(내장 모델)** 으로 사진 속 코드 후보(`RB5154`·`TF5401-F`·`GG0061O`·`49□21-145` 등)를 뽑아 제안 칩으로 표시. 파일링 그리드·상세에 **모노스페이스 코드 배지**로 따로 보이고, 파일링 공간의 **제품 코드 검색**으로 전체 폴더에서 바로 찾기. 위험 권한 추가 0건(ML Kit 가 합쳐 넣는 `INTERNET` 은 매니페스트에서 제거, 완전 오프라인).
  - **RAM·안정성**: 연속 촬영 썸네일 스트립을 `LazyRow` 로 전환(표시 항목만 구성) + `ThumbnailLoader` LruCache 유지, 파일링 그리드도 `LazyVerticalGrid`. OCR 은 취소돼도 ML Kit 작업이 끝난 뒤 비트맵·인식기를 해제한다. ML Kit의 32비트 `.so`(LOAD 정렬 4KB)는 16KB 페이지 정렬을 통과하지 못하고 용량만 늘리므로 `abiFilters`로 `arm64-v8a` 단독 빌드한다(포함된 모든 `.so`가 16KB 정렬). `versionCode=4`, `versionName=0.1.3`.
- **0.1.2** (`versionCode 3`) — **연속 촬영 묶음 공유**: 촬영 직후 빠른 분류 카드가 이번 촬영 묶음(방금 연속 촬영한 사진들)을 누적해 **`연속 촬영 N장`** 배지 + 가로 스크롤 썸네일 스트립(개별 `×`로 묶음에서 빼기)으로 보여주고, **`공유(N장)`** 을 누르면 `ACTION_SEND_MULTIPLE` 로 **N장 한꺼번에** 외부 앱 공유 시트가 뜬다. `7일 보관`·`갤러리`·`즉시 삭제` 도 묶음 전체에 일괄 동작하며, 카드 우상단 `×`로 묶음을 비우고 새 묶음을 시작한다. 보관함에서 삭제·이동되어 사라진 사진은 묶음에서 자동 제외.
- **0.1.1** (`versionCode 2`) — 보관함 `전체 삭제`(만료·상태 무관, 확인 다이얼로그 `전체 삭제(N장)`), 공유 읽기 권한 범위 축소(chooser + `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION` 만 사용, 사전 `grantUriPermission` 제거), 문서·테스트 정리.
- **0.1.0** (`versionCode 1`) — 1차 구현(카메라·7일 임시보관·갤러리 저장·다른 앱 공유).

## 구현된 기능

### 1. 실행 즉시 카메라 · 연속 촬영 · 빠른 분류

- 앱 실행 즉시 **촬영 탭**으로 진입(CameraX `Preview` + `ImageCapture`, 전·후면 전환). 첫 실행 시 `CAMERA` 권한만 요청.
- 셔터를 여러 번 눌러 **연속 촬영** — 촬영한 사진은 곧바로 압축되어 앱 내부 보관함에 `PENDING(미분류)` 상태로 저장된다.
- **촬영 직후 하단 빠른 분류 카드**: `즉시 삭제` / `7일 보관` / `갤러리` / `📁 폴더 저장` / `공유`. (설정에서 카드를 끄고 연속 촬영 후 한꺼번에 정리할 수도 있다.)
  - **연속 촬영 묶음**: 셔터를 여러 번 눌러 찍으면 이번 촬영 묶음이 촬영 순서대로 누적된다. 1장일 때는 기존과 같은 미리보기, 2장 이상이면 **`연속 촬영 N장`** 배지 + 가로 스크롤 썸네일 스트립(썸네일 우상단 `×`로 그 사진만 묶음에서 빼기)을 보여준다.
  - **`공유(N장)`** → 이번 묶음 N장을 `ACTION_SEND_MULTIPLE` 로 한꺼번에 다른 앱(카카오톡 등)에 공유. `7일 보관`·`갤러리`·`즉시 삭제`·`폴더 저장` 도 묶음 전체 N장에 일괄 적용한다.
  - **`📁 폴더 저장`** → 폴더 선택(또는 즉석 새 폴더 추가) 다이얼로그에서 폴더를 고르면 이번 묶음 전체가 그 폴더의 **영구 파일링**으로 저장된다. 다이얼로그에서 제품 코드를 입력하거나 OCR 제안 칩을 누를 수 있다.
  - 카드 우상단 `×`로 묶음을 비우면 다음 촬영부터 새 묶음으로 시작한다. 묶음 안 사진이 삭제·보관·갤러리 저장으로 정리되거나 보관함에서 사라지면 해당 ID 는 묶음에서 자동으로 빠진다.
- **한 화면 일괄 분류**: 상단 `미분류 N장 정리` → 보관함 `미분류` 필터에서 카드를 길게 누르거나 `선택` 으로 다중 선택 → `공유` / `갤러리` / `폴더로` / `7일 보관·+7일 연장` / `삭제`.
- **임시보관 전체 삭제**: 보관함 헤더의 `전체 삭제` → 확인 다이얼로그(`임시보관 전체 삭제`, 버튼 `전체 삭제(N장)`, `취소`) → 만료 시각·상태(`미분류`/`임시보관`/`만료됨`)와 상관없이 **임시 보관함**의 모든 사진을 한 번에 삭제한다. 원본 파일·썸네일 파일·메모리 캐시·Room DB 행을 함께 정리하며, 보관함이 비어 있으면(0장) 버튼이 비활성화된다. **파일링(폴더)에 저장한 사진**과 갤러리로 저장해 이미 보관함에서 빠진 사진은 대상이 아니고 그대로 남는다.

### 2. 파일링(폴더) 공간 — 만기 없는 영구 보관 · 제품 코드

- **공간 분리**: 보관함 상단 탭 **`임시 보관 (7일)`** ↔ **`파일링 (폴더)`**. 파일링 공간 사진은 `folderId != null`, `expiresAt = null`, `status = FILED` 로 저장되어 **만기 없이 영구 보관**된다.
- **폴더 관리**: 기본 폴더(`기본 폴더`, `isDefault=true`)가 항상 1개 있으며 삭제할 수 없다(이름 변경은 가능). `새 폴더` 추가, 선택한 폴더의 `이름 변경`·`삭제`(기본 폴더 제외). 폴더 이름은 앞뒤 공백 제거·연속 공백 정리 후 1~20자, 같은 이름 중복 불가(인라인 오류 표시). 폴더 삭제는 확인 다이얼로그에 `「폴더명」 폴더와 이 폴더의 사진 N장을 함께 삭제할까요?` 로 건수를 명시하고, 확인하면 소속 사진의 원본·썸네일·메모리 캐시·DB 행과 폴더를 함께 정리한다.
- **모아 보기·내보내기**: 폴더 칩으로 폴더를 고르면 3열 `LazyVerticalGrid` 로 사진을 보여 준다(썸네일은 `ThumbnailLoader` 축소 디코딩 + LruCache). 길게 누르기/`선택` → 다중 선택 → `공유`(`FileProvider` `ACTION_SEND_MULTIPLE`), `갤러리`(`MediaStore` 로 복사, **파일링 사진은 폴더에 그대로 유지**), `삭제`. 사진 상세에서도 공유·갤러리 저장·삭제 가능.
- **제품 코드(품번·모델코드)**: `photos.productCode`(nullable)에 저장.
  - **직접 입력·수정**: `📁 폴더 저장` 다이얼로그와 사진 상세의 `제품 코드` 카드(`입력`/`수정`)에서 입력. 앞뒤 공백 제거·대문자 통일, 비우면 코드 없음(null), 최대 24자.
  - **자동 인식 제안**: 온디바이스 **ML Kit Text Recognition v2 한국어 모델**(`text-recognition-korean`, 한글+라틴 내장, Play Services·인터넷 불필요)로 사진을 최대 2048px 로 축소 디코딩해 글자를 읽고, 순수 정규식 `ProductCodeParser` 가 제품 코드 후보를 추출해 **제안 칩**으로 보여 준다(누르면 입력칸에 채워짐). 예: `RB5154`, `TF5401-F`, `GG0061O`, `49□21-145`(박스 `□/ㅁ/口`·대시 변형 표준화). 날짜(`2026-12-20`)·순수 숫자·영문 단어·4자 미만 토큰은 제외. OCR 실패·글자 없음이면 아무것도 제안하지 않고 직접 입력은 그대로 가능(취소·예외 시에도 작업 완료를 기다려 인식기·비트맵 해제).
  - **따로 보이는 배지**: 파일링 그리드 타일 위(하단)와 사진 상세에 **모노스페이스 코드 배지**로 표시. 임시 보관함 카드에도 코드가 있으면 배지로 보인다.
  - **제품 코드 검색**: 파일링 공간 상단 검색칸에 코드 일부를 입력하면(대소문자·공백 무시 부분 일치) **전체 폴더에서** 일치하는 사진을 바로 보여 주고, 검색 결과 타일에 폴더 이름을 함께 표시한다. 검색 결과도 다중 선택 공유·갤러리·삭제 가능.
- **분류 흐름 연결**:
  - 빠른 분류 카드(1장·연속 N장) `📁 폴더 저장` → 폴더 선택 또는 즉석 `새 폴더 만들고 저장` + 제품 코드 입력.
  - 임시 보관함 다중 선택 `폴더로` → 같은 다이얼로그. 사진 상세 `폴더 저장` 도 동일. 만료 임박·만료됨(EXPIRED) 사진도 폴더 저장 시 즉시 `FILED`·`expiresAt=null` 로 바뀌어 만료 배너·자동 삭제 대상에서 빠진다.
- **만료 제외 안정장치**: `PhotoDao` 의 만료 조회(`findDueForExpiry`, `getExpiredTemp`), `getAllTemp`, 관찰 쿼리가 모두 `folderId IS NULL` 로 한정되며, `PhotoRepository.scanAndPurgeExpired`·`extendOrKeep`·`confirmKeep` 와 `ExpiryPolicy.isExpirySubject(folderId, expiresAt)` 가 한 번 더 거른다. `isPurgeDue(null, …)` 는 항상 false. 단위 테스트(`PhotoRepositoryFilingTest`, `ExpiryPolicyTest`, `DeleteAllPolicyTest`)로 검증.
- **Room v2 안전 마이그레이션**: `Migration(1, 2)` — `folders` 테이블 생성 + 기본 폴더 시드, `photos` 를 `expiresAt` nullable·`folderId`·`productCode` 포함 스키마로 재생성하며 기존 행을 그대로 이전(임시보관 사진은 `folderId=NULL` 로 7일 규칙 유지). 파일링 사진을 잃지 않도록 `fallbackToDestructiveMigration` 제거.

### 2-1. 자동 폴더 분류 추천 (온디바이스 한국어 OCR + 폴더 키워드)

- **폴더 자동 분류 키워드**: `folders.keywords`(쉼표 구분 문자열). 파일링(폴더) 화면의 `새 폴더`·`수정` 다이얼로그와 폴더 저장/이동 피커의 `새 폴더 만들고 저장` 에서 키워드를 입력·수정한다(키워드 1개 20자·최대 40개·전체 500자, 중복은 대소문자 무시해 제거). 폴더 헤더에 현재 키워드가 보인다.
- **안경원 실무 예시 프리셋(영문 중심 · 렌즈 우선)**: 새 DB 생성과 v2→v3 마이그레이션 때 기본 폴더(`기본 폴더`)와 충돌하지 않게 한 번만 시드한다. 가장 많이 찍는 렌즈를 맨 앞에 두고 키워드를 40개까지 촘촘히 담았다 — `렌즈·봉투`(굴절률 1.56, 1.60, 1.67, 1.74 / 도수·규격 SPH, CYL, AX, AXIS, ADD, PD, EP, BC, DIA, PRISM / 브랜드·라인업 ZEISS, HOYA, ESSILOR, NIKON, CHEMI, TOKAI, SEIKO, RODENSTOCK, NULUX, VARILUX, CLEARVIEW, TRANSITIONS, SENSITY, ACUVUE, ALCON, COOPER, BIOFINITY, OASYS, B&L / 렌즈, 누진, 변색, 단초점, 굴절률, 콘택트, 난시), `안경테`(RB, TF, GG, PR, OO, OAKLEY, RAY-BAN, TOM FORD, GUCCI, LINDBERG, SILHOUETTE, TITANIUM, FRAME, MADE IN, CE, 테, 프레임, 메탈, 뿔테), `영수증·서류`(TAX, VAT, INVOICE, RECEIPT, ORDER, TOTAL, CARD, 영수증, 거래명세서, 합계, 부가세, 사업자). 모두 `isDefault=false` 인 일반 폴더라 자유롭게 수정·삭제·키워드 변경이 가능하고, 같은 이름의 폴더가 이미 있으면 중복 생성하지 않는다.
- **매칭 규칙(`FolderAutoClassifier`, 순수 Kotlin)**: OCR 원문(한글+영문)과 키워드를 대소문자·공백 무시로 비교한다. 한글 키워드는 조사·띄어쓰기 변형을 잡도록 공백을 뺀 부분 문자열로 찾는다. 영문·숫자 키워드는 구두점·공백 변형을 흡수해서(`RAY-BAN` = `RAY BAN` = `RAYBAN`, `TOM FORD`, `B&L` = `BL`) ① 단어 일치(숫자와 붙은 품번 허용: `RB` → `RB5154`, `AX` → `AX180`) ② 접두사 일치(4자 이상: `FRAME` → `FRAMES`, `TRANSITION` → `TRANSITIONS`) ③ 부분 일치(5자 이상: `NULUX` ⊂ `HOYANULUX`) 순으로 본다. 짧은 약어는 다른 영단어 안에 우연히 들어간 경우를 막는다(`RB` ⊂ `BURBERRY`, `PR` ⊂ `PRODUCT`, `CE` ⊂ `ACETATE`, `ADD` ⊂ `ADDRESS` 제외). 점수 = 맞은 키워드 길이+1 합, 동점이면 맞은 키워드 수 → 가장 긴 키워드 → 폴더 순서로 최고 1순위를 고르고, 맞은 키워드 목록과 점수를 함께 돌려준다.
- **촬영 직후 원탭 추천**: 빠른 분류 카드(1장·연속 촬영 N장 모두)가 이번 촬영 묶음(최근 최대 6장)의 OCR 텍스트를 합산해 **`📁 추천: [폴더명]`** 버튼을 띄운다. 탭 1번으로 추천 폴더에 바로 영구 파일링하며, 함께 읽은 OCR 제품 코드 후보 1순위도 제품 코드로 저장한다(연속 촬영 중에는 220ms 디바운스 뒤 묶음 전체를 한 번에 OCR).
- **보관함·상세·폴더 이동 재분류**: 폴더 저장/이동 다이얼로그에 추천 행(`📁 추천: [폴더명] · 일치 키워드`)과 추천 폴더 강조 `추천` 배지가 뜬다. 사진 상세에는 자동 분류 추천 카드(추천 폴더로 저장/이동)가 있고, 파일링 사진은 `폴더 이동` 으로 다른 폴더로 재분류할 수 있다. 파일링 공간 다중 선택에도 `이동` 을 추가했다. 폴더 이름·키워드를 바꾸면 이미 읽어 둔 OCR 텍스트로 추천을 즉시 다시 계산한다.
- **보관함 선택 정리**: `VaultScreen` 다중 선택 중 필터·공간 탭·목록이 바뀌면 `SelectionPolicy.retainVisible` 로 화면에 보이지 않는 선택 ID 를 제거하고, 일괄 작업도 현재 보이는 선택만 대상으로 한다. `FilingScreen` 도 폴더/검색 변경 시 같은 규칙을 따른다.

### 3. 저장 분리 · 압축 · 백업 제외

- 촬영 원본은 CameraX `OutputFileOptions` 로 `cacheDir/workcam_raw` 에 받은 뒤 즉시 `filesDir/workcam/` 로 압축 저장 — **공용 갤러리(미디어 스캐너)에 노출되지 않는다.**
- 보관함 썸네일은 `filesDir/workcam_thumbs/`, 메타데이터(촬영·만료 시각·상태·해상도·용량·폴더·제품 코드·폴더 키워드)는 Room DB(`workcam.db`, v3)의 `photos`·`folders` 테이블. 파일링 사진도 같은 `filesDir/workcam/` 안에 저장되고 FileProvider 노출 경로도 그대로 하나다.
- **적정 해상도 압축 옵션**(설정 탭):
  - 업무용 1600px (권장) — 최대 1600px · 품질 82%
  - 용량 절약 1080px — 최대 1080px · 품질 75%
  - 원본 해상도 — 해상도 유지 · 품질 95%
  - EXIF 회전을 픽셀에 반영해 저장하므로 모든 방향에서 올바르게 표시된다.
- `android:allowBackup="false"`, `android:fullBackupContent="false"`, `dataExtractionRules`(cloud-backup·device-transfer 모두 root/file/database/sharedpref/external 제외)로 **삭제 대상 사진이 클라우드 백업으로 되살아나지 않는다.**

### 4. 갤러리 내보내기 (`갤러리 저장`)

- `중요(갤러리 저장)` 를 고른 사진만 `MediaStore` 로 공용 갤러리 `Pictures/WorkCam` 에 복사한다.
- **Android 10(API 29)+**: `IS_PENDING` + `RELATIVE_PATH` 사용, 저장소 권한 **불필요**.
- **Android 8~9(API 26~28)**: `WRITE_EXTERNAL_STORAGE`(`maxSdkVersion="28"`)를 저장 시점에 조건부 요청, `Pictures/WorkCam` 에 쓴 뒤 미디어 스캔.
- 갤러리 복사가 성공하면 앱 내부 임시본(원본·썸네일·DB 행)은 정리되어 보관함이 7일 임시 사진만 남긴다. **파일링(폴더) 사진**은 만기 없는 영구 보관이므로 갤러리에 복사만 하고 폴더에 그대로 둔다.
- **파일명**: LOT 가 있으면 `LOT_<정제한 LOT>.jpg`(`PhotoNaming.exportDisplayName`, 예: `LOT_499938200010220175.jpg`), 없으면 기존 `IMG_<촬영시각>.jpg`. 공백·줄바꿈·금지 문자는 제거하고 최대 32자. 같은 이름이 겹치면 레거시 경로는 `_2`, `_3` … 접미사(`PhotoNaming.uniqueFileName`), MediaStore(API 29+)는 자체 번호로 피한다.

### 5. 다른 앱으로 사진 공유 (`공유`)

- **촬영 직후 빠른 분류 카드 · 보관함 사진 상세 · 보관함 다중 선택** 어디서나 `공유` 버튼 제공. 연속 촬영 직후 카드의 `공유(N장)` 은 이번 촬영 묶음 전체를 한꺼번에 공유한다.
- `AndroidManifest.xml` 에 `androidx.core.content.FileProvider` 등록:
  - `authorities="${applicationId}.fileprovider"`, `exported="false"`, `grantUriPermissions="true"`
  - `res/xml/file_paths.xml` 은 `filesDir/workcam/`(`files-path`, 원본) 과 `cacheDir/workcam_share/`(`cache-path`, LOT 이름 공유용 임시 복사본)만 노출(썸네일·DB·그 밖의 캐시는 노출하지 않음).
- `FileProvider.getUriForFile()` 로 `content://` URI 를 만들어:
  - 1장 → `Intent.ACTION_SEND` (`image/jpeg`), `EXTRA_STREAM = Uri`
  - 여러 장 → `Intent.ACTION_SEND_MULTIPLE` (`image/jpeg`), `EXTRA_STREAM = ArrayList<Uri>`
  - `Intent.FLAG_GRANT_READ_URI_PERMISSION` + `ClipData`(모든 URI) 설정 후 `Intent.createChooser` 실행.
- **권한 범위 축소**: `queryIntentActivities` + `grantUriPermission` 으로 모든 공유 대상 앱에 미리 권한을 뿌리지 않는다. `ShareIntentFactory` 가 만든 **chooser + `ClipData` + `Intent.FLAG_GRANT_READ_URI_PERMISSION`** 만으로, 시스템 공유 시트에서 사용자가 실제로 고른 앱에만 임시 읽기 권한이 간다.
- 갤러리에 저장하지 않은 **7일 임시 보관 사진도 카카오톡·메일 등 다른 앱으로 바로 공유**된다. 내보내기 이름(LOT 가 있으면 `LOT_<lot>.jpg`)이 내부 파일 이름과 같으면 복사하지 않고 URI 읽기 권한만 임시로 주므로 앱 내부 원본은 예정대로 7일 후 만료·자동 삭제된다. 이름이 다르면 `cacheDir/workcam_share/` 에 그 이름으로 복사해 공유하고, 24시간이 지난 복사본은 만료 스캔·다음 공유 준비 때 정리한다(`PhotoSharing.purgeStaleShareFiles`).
- 순수 생성 로직은 `ShareIntentFactory`(`ShareRequest`)로 분리해 단위 테스트(`ShareIntentFactoryTest`)로 검증하고, 존재하는 파일만 고르는 `PhotoSharing.shareableFiles`·공유 준비(`prepareShareFiles`·`purgeStaleShareFiles`)는 `PhotoSharingTest` 로 검증한다.

### 6. 7일 만료 관리 (만료 시각 기준)

- 만료 시각 `expiresAt = 촬영 시각 + 7일`.
- **즉시 스캔**: 앱 실행 시(`WorkCamViewModel.init`), 보관함 화면 진입 시(`WorkCamApp`), 설정의 `지금 만료 정리 실행`.
- **일일 주기 정리**: `WorkManager` `PeriodicWorkRequestBuilder<ExpiryCleanupWorker>(1, TimeUnit.DAYS)` — 기기 꺼짐·배터리 최적화로 지연될 수 있어 앱 실행·보관함 진입 스캔이 실제 보장 장치다.
- **만료 처리 흐름**(`ExpiryPolicy`):
  1. 만료 시각이 지나면 `PENDING/TEMP` → `EXPIRED('만료됨')` 로 전환하고 `expiredAt` 기록. 바로 지우지 않고 보관함 상단 **만료 배너**와 `만료됨` 필터에 띄운다.
  2. **24시간 유예** 동안 `갤러리 저장` / `공유` / `+7일 연장` / `즉시 삭제` 중 선택 가능.
  3. 유예가 끝나면 **원본 파일 · 썸네일 파일 · 메모리 캐시 · Room DB 행**을 함께 삭제한다(`PhotoStore.deleteFiles` + `PhotoDao.deleteById`, 앱 시작 시 `workcam_raw` 캐시도 정리).
- **보관함 카드**: 상태 칩(`미분류`/`임시보관`/`만료됨`), 남은 일수(`D-6`, `D-1`…), `만료 예정 2026-12-27 (일) 14:32 · D-6`, 유예 남은 시간, 해상도·용량 표시.
- **상단 배너**: `만료 예정 D-1 · N장`(남은 시간 24시간 이하), `만료된 사진 N장 — 처리 필요`(가장 빠른 자동 삭제까지 남은 시간). 두 배너·만료 스캔·WorkManager 정리 모두 **임시 보관함(folderId == null)** 사진만 대상으로 하며, 파일링(폴더) 사진은 `expiresAt` 이 없고 SQL·정책 이중 가드로 절대 포함되지 않는다.
- **+7일 연장**: 남은 사진은 기존 만료일 + 7일, 이미 만료된 사진은 지금부터 + 7일(임시보관 복귀).

### 7. 권한

- `CAMERA` — 촬영(첫 화면에서 요청).
- `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`) — Android 9 이하에서 갤러리 저장 시에만 조건부 요청.
- WorkManager 라이브러리가 합쳐 넣는 `WAKE_LOCK`·`RECEIVE_BOOT_COMPLETED`·`ACCESS_NETWORK_STATE` 는 주기 정리 초기화·재예약에 필요해 유지하고, 쓰지 않는 `FOREGROUND_SERVICE` 는 매니페스트에서 `tools:node="remove"` 로 걷어냈다.
- 제품 코드·폴더 자동 분류 OCR 용 `com.google.mlkit:text-recognition-korean:16.0.1`(한글+라틴 모델 내장)과 LOT·GTIN 바코드용 `com.google.mlkit:barcode-scanning:17.3.0`(오프라인 번들 모델 `assets/mlkit_barcode_models/*.tflite`·`libbarhopper_v3.so` 포함)은 모두 **온디바이스** 인식이라 인터넷이 필요 없다. 라이브러리가 합쳐 넣는 `android.permission.INTERNET` 도 매니페스트에서 `tools:node="remove"` 로 걷어내 병합 매니페스트에 남지 않는다(위험 권한 추가 0건). 기존 라틴 단독 `text-recognition` 은 같은 에셋이 겹치지 않도록 한국어 패키지로 대체했다.
- 그 외 권한 없음(인터넷·연락처·위치·알림 없음). 공유는 `FileProvider` 읽기 권한 부여만 사용.

## 프로젝트 구조

```
app/src/main/java/com/kkabi/workcam/
├─ WorkCamApplication.kt / AppGraph.kt   # 앱 초기화, WorkManager 등록, 수동 DI
├─ MainActivity.kt                       # Compose 진입점
├─ domain/                               # 순수 계산(Android 의존 없음)
│  ├─ LotParser.kt                       # LOT OCR 후보 추출·정리·OCR 오인식 보정·검색 일치
│  ├─ GtinParser.kt / Gs1Parser.kt       # GTIN-14 체크디짓·EAN-13/UPC-A 정규화, GS1 (01)/(17)/(10) 해석
│  ├─ CompanyClassifier.kt               # GTIN 전체 일치 → OCR 브랜드 → 미확인 회사 판정·GTIN 사전
│  ├─ ProductLineNormalizer.kt           # 제품라인(2차 분류) 정규화·필터 그룹(Biofinity 등)·회사별 제품라인 옵션
│  ├─ BarcodeSelectionPolicy.kt          # 다중 패스 바코드 후보 중복 제거·유용 신호 판단·대표(LOT→GTIN) 선택
│  ├─ LabelRecognizer.kt                 # OCR+바코드 통합(바코드 LOT 우선)·다중 후보(candidateGtins/Lots)·제품 코드/LOT 분리
│  ├─ ExpiryPolicy.kt                    # 7일 만료·D-n·유예 24시간 규칙 + 파일링(만기 없음) 제외 가드
│  ├─ FilingPolicy.kt                    # 파일링 폴더 이름 검증·기본 폴더 보호·삭제 확인 문구·자동 분류 문구
│  ├─ FolderAutoClassifier.kt            # 순수 Kotlin 폴더 자동 분류(키워드 파싱/검증·매칭·점수 1순위)
│  ├─ FolderPresets.kt                   # 안경원 실무 예시 프리셋 폴더(안경테·렌즈·봉투·영수증·거래명세서)
│  ├─ SelectionPolicy.kt                 # 다중 선택 유지(보이는 교집합)·전체 선택/해제
│  ├─ FilingSearchPolicy.kt              # 파일링 검색 상태(LOT·EXP·제품코드·제품라인 + 회사/제품라인 필터)·같은 LOT 검색·서브칩 개수·파일링+임시보관 통합 검색
│  ├─ ProductCodeParser.kt               # 제품 코드 후보 추출·입력 정리·검색 일치
│  ├─ DeleteAllPolicy.kt                 # 임시보관 전체 삭제 규칙(파일링 제외·확인 문구·건수)
│  ├─ CaptureSessionPolicy.kt            # 연속 촬영 묶음 누적·제거·DB 필터·공유 ID·배지 문구
│  ├─ CompressionOption.kt               # 해상도·화질 옵션, 축소 크기·inSampleSize
│  ├─ PhotoNaming.kt / Formatters.kt     # 파일 이름·날짜·용량 표기 + 내보내기 LOT 파일명(`LOT_<lot>.jpg`)·정제·중복 `_2` 접미사
├─ data/                                 # Room v4
│  ├─ PhotoEntity.kt (PENDING/TEMP/EXPIRED/FILED, folderId·productCode·lot·gtin·productExpiry·company·quantity·lotSource·companyReason·productName)
│  ├─ FilingFolderEntity.kt (folders, keywords)
│  ├─ PhotoDao.kt / FilingFolderDao.kt / WorkCamDatabase.kt (Migration 1→2·2→3·3→4·새 DB 프리셋 시드)
│  └─ PhotoRepository.kt                 # 등록·만료 스캔·파일링/폴더·제품 코드·LOT 기록 저장·GTIN+LOT 수량 합치기
├─ ocr/
│  ├─ ProductCodeOcr.kt                  # OCR 계약(원문 텍스트+제품 코드 후보)
│  ├─ MlKitProductCodeOcr.kt             # ML Kit text-recognition-korean 온디바이스(한글+라틴 내장 모델)
│  ├─ BarcodeReader.kt                   # 바코드 계약(대표 원문+후보 목록+포맷)
│  └─ MlKitBarcodeReader.kt              # ML Kit barcode-scanning 오프라인 번들(DataMatrix·EAN-13·UPC-A·Code128) + 다중 패스(고대비·확대 크롭)
├─ storage/
│  ├─ PhotoStore.kt                      # filesDir/workcam, 썸네일, raw 캐시 (`PhotoFiles` 계약)
│  ├─ ImageCompressor.kt                 # EXIF 회전 보정 + 압축 + 썸네일
│  ├─ GalleryExporter.kt                 # MediaStore(29+) / 레거시(26~28) (`GalleryExport` 계약, 레거시 중복 이름 `_2`)
│  └─ ThumbnailLoader.kt                 # 축소 디코딩 + LruCache
├─ share/
│  ├─ ShareIntentFactory.kt              # ACTION_SEND / SEND_MULTIPLE + ClipData + 플래그
│  └─ PhotoSharing.kt                    # FileProvider content:// URI + Chooser 실행·LOT 이름 공유 복사본·오래된 캐시 정리
├─ settings/SettingsStore.kt
├─ work/                                 # ExpiryCleanupWorker, ExpiryWorkScheduler
└─ ui/                                   # WorkCamViewModel, WorkCamApp, theme, components, screens
   ├─ components/                        # PhotoImage · ProductCodeUi · LotUi(LOT 카드·회사 선택·LOT 배지) · FolderDialogs(폴더 저장/이동+추천+회사 선택)
   ├─ screens/CameraScreen.kt            # 실행 즉시 카메라·연속 촬영·빠른 분류 카드(LazyRow·📁 추천: [폴더명] 원탭·📁 폴더 저장)
   ├─ screens/VaultScreen.kt             # 임시 보관(7일): 공간 탭·배너·필터·다중 선택(폴더로)·선택 정리·전체 삭제
   ├─ screens/FilingScreen.kt            # 파일링(폴더): 회사 필터 칩(개수)·폴더 관리·LOT/제품 코드 검색(파일링+임시보관)·LOT/회사 배지 그리드
   ├─ screens/PhotoDetailScreen.kt       # 상세: 공유/갤러리/폴더 저장·이동/연장/삭제 + LOT 기록 카드(LOT 복사·같은 LOT 검색)·수정 다이얼로그·제품 코드·자동 분류 추천
   └─ screens/SettingsScreen.kt          # 압축 옵션·만료·파일링·제품 코드 안내·통계
```

## 빌드 · 테스트

```bash
# 요구: JDK 17, Android SDK Platform 35 / Build-Tools 35.0.0
# local.properties 예: sdk.dir=/path/to/android-sdk

./gradlew assembleDebug          # 디버그 APK
./gradlew testDebugUnitTest      # JVM 단위 테스트
./gradlew assembleRelease        # release APK (keystore.properties 있으면 고정 서명, 없으면 debug 서명 폴백)
```

단위 테스트(`app/src/test/...`, 23파일 194개):

- `ExpiryPolicyTest` — 7일 만료·D-n 올림·D-1 판정·+7일 연장·24시간 유예 후 자동 삭제 시점 + **파일링(`folderId!=null`)·만기 없음(`expiresAt=null`) 사진은 만료·삭제 대상이 아님** 검증
- `FilingPolicyTest` — 폴더 이름 정리·검증(빈 값·길이·중복), 기본 폴더 삭제 금지, 폴더 삭제 확인 문구·건수·안내 메시지
- `ProductCodeParserTest` — 제품 코드 후보(`RB5154`·`TF5401-F`·`GG0061O`·`49□21-145`) 추출, 박스/대시 변형 표준화, 날짜·숫자·영문 단어·짧은 토큰 제외, 중복 제거·개수 제한, 입력 정리·검색 일치
- `FolderAutoClassifierTest` — 키워드 파싱·정규화·검증(쉼표/세미콜론/줄바꿈·중복 제거·길이 제한), 한글 조사/공백 무시, 영문 대소문자·구두점 변형 무시(`RAY-BAN`=`RAYBAN`=`ray ban`, `B&L`=`BL`), 영문 단어/접두사(4자+)/부분(5자+) 일치와 짧은 약어 오매칭 방지(`RB` 는 `RB5154` 만, `BURBERRY`·`PRODUCT`·`ACETATE`·`ADDRESS` 제외), 점수/매칭 수 동점 처리, 여러 장 텍스트 합산, 영문 중심 안경원 예시 프리셋 3종 분류
- `PhotoRepositoryFolderKeywordsTest` — 폴더 추가·수정 시 키워드 정리·검증·저장, null 인자는 기존 키워드 유지, 저장된 키워드가 자동 분류 추천에 쓰이는지 검증
- `SelectionPolicyTest` — 필터·검색 변경 시 보이지 않는 선택 ID 제거, 전체 선택/해제, 보이는 선택만 일괄 작업 대상
- `LotParserTest` — 숫자 LOT(14~20자리·순수 숫자 포함), 영문+숫자 LOT(`L007MGZ2HM`), `(10)`·`LOT`·`LOT(10)`·`로트` 표기, 줄바꿈·공백 제거, OCR 오인식 보정, 최대 32자, 부분 일치 검색(`LOT=2550550`), GTIN `(01)` 값 제외, 실물 Acuvue LOT(`B01BCF4J6R`·`S878130102000002S9`·`334983510100000999`·`V00ZWSB0F1`·`V00ZWSC02G`·`V00ZWSC030`)와 `(8014)`/날짜 제외, Alcon `WATER CLUB` 8자리 코드 LOT 거부
- `GtinParserTest` — 실제 GTIN 3건 + 실물 사진 GTIN 12종·EAN-13/UPC-A 정규화, 체크디짓 거부, 콜론이 찍힌 `(01):` 추출, 다중 박스 GTIN, GS1 HRI·DataMatrix 원문·FNC1, `(17)` YYMMDD·`EXP (17): 2030-04-30` → `yyyy-MM-dd`·일 00·유효기한 OCR 표기·`Locale.ROOT` 고정
- `FilingSearchPolicyTest` — 같은 LOT 검색·검색어/회사 필터 통합 검색 + EXP 하이픈 무시 부분 일치(`2033`·`2033-01`·`203301`·`2032-09-30`·`20320930`)·null 안전, 회사 + 제품라인 서브칩 + EXP 동시 조합, 제품라인 이름 검색
- `CompanyClassifierTest` — GTIN 전체 정확 일치 → OCR 브랜드 → 미확인 우선순위, 접두사 오분류 금지(`0019009`·`00190090000000`·`0088829`·`0073390`), 실물 사진의 CooperVision Biofinity 7종·Acuvue 5종 GTIN, Acuvue(`OASYS MAX`·`OASYS`·`MOIST`·`VITA`·`TruEye`·`DEFINE`)·CooperVision(`Biofinity toric/sphere`·`MyDay`·`1 day asphere/toric`)·Alcon(`TOTAL 30`·`DAILIES TOTAL 1`·`WATER CLUB`) 제품라인 키워드, 단어 경계(`VITAMIN` 오매칭 금지), 수동 선택/manual 사유
- `ProductLineNormalizerTest` — Biofinity toric/sphere → `Biofinity` 그룹, 제품라인 정규화, Acuvue 대표 라인 6종과 `Acuvue(J&J)` 서브칩 그룹화(`FilingSearchPolicy.productLineCounts`), Biofinity 변형 합산, 검색어 일치
- `BarcodeSelectionPolicyTest` — 다중 패스·다중 박스 바코드 후보 중복 제거, GS1/EAN-13/UPC-A 해석, `WATER CLUB` 스티커 코드 무시, 대표 선택(LOT→GTIN→첫 값)
- `LabelRecognizerTest` — 실제 테스트 데이터 3건(CooperVision MyDay / Acuvue / 미확인) + 실물 Biofinity 두 박스·Acuvue OASYS 두 박스·Acuvue 4박스 스택·Alcon TOTAL 30/DAILIES TOTAL 1 + WATER CLUB 스티커, 바코드 LOT 의 OCR LOT 우선(`25505501700012092B` vs `255055017000120929`), EAN-13 바코드 GTIN, 다중 후보(`candidateGtins`·`candidateLots`), 제품 코드/LOT 분리
- `PlaceQuantityTest` — 같은 GTIN+LOT 수량 +1(새 행 없음·중복 파일 정리), 재인식 시 중복 증가 없음, 다른 LOT·다른 GTIN·GTIN 없음은 별도 기록, 파일링 중복 합치기, 수동 회사 선택·수동 LOT 수정
- `WorkCamDatabaseMigrationTest` — 실제 SQLite(테스트 전용 sqlite-jdbc)로 `MIGRATION_2_3`·`MIGRATION_3_4`(LOT 컬럼 8개·quantity 기본 1·기존 사진/폴더/productCode 보존)과 v1→v2→v3→v4 연쇄 마이그레이션, 프리셋 비충돌 시드·시드 멱등성 검증
- `DeleteAllPolicyTest` — 임시보관 전체 삭제 대상이 `PENDING`/`TEMP`/`EXPIRED` 이며 **파일링(`FILED`·`folderId!=null`)은 제외**, 0장 비활성, 건수 명시 확인 문구
- `CaptureSessionPolicyTest` — 연속 촬영 묶음 누적(중복 방지·촬영 순서)·일부/전체 정리 시 제거·보관함 DB 에서 사라진 ID 자동 필터링·카드 닫기 초기화·2장 이상 `ACTION_SEND_MULTIPLE` 다중 공유 ID 전달·배지/버튼 문구
- `PhotoRepositoryDeleteAllTest` — 가짜 DAO·파일 저장소로 임시보관 전체 삭제 시 DB 행·원본·썸네일 동시 정리, 빈 보관함·부분 삭제 후 전체 삭제·DB 에 없는 파일 보존 검증
- `PhotoRepositoryFilingTest` — 폴더로 옮긴 사진(만료됨 포함)이 `FILED`·`expiresAt=null`·제품 코드로 바뀌고 만료 스캔·자동 삭제에서 절대 지워지지 않음, 임시보관 전체 삭제가 파일링 사진을 남김, 폴더 추가/이름 변경/삭제(소속 사진 파일·DB 동시 정리, 기본 폴더 보호), 기본 폴더 1회 생성, 제품 코드 저장·수정·지움, 갤러리 내보내기 후 파일링 사진은 폴더 유지·임시보관은 내부본 삭제 검증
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
- 버전은 루트 `version.properties`(`versionCode`, `versionName`)가 단일 기준이다(현재 `versionCode=8`, `versionName=0.3.0`).

### CI (GitHub Actions · 고정 서명)

- `.github/workflows/build-apk.yml` 이 `main` 푸시·PR·수동 실행마다 `ci/ci.sh` 의 단계(`sdk` → `prepare-signing` → `test` → `build` → `verify`)를 실행한다.
- 서명 키는 저장소 시크릿 `ANDROID_SIGNING_BUNDLE_BASE64`(keystore + `signing.properties` tar.gz → base64)로 복원하며, 키·비밀번호는 저장소에 커밋하지 않는다. 시크릿이 없으면 debug 키로 폴백한다.
- `verify` 단계에서 release APK 의 서명 인증서 SHA-256 이 `EXPECTED_SIGNING_SHA256` 과 일치하는지 확인하고, `workcam-release-apk`(릴리스 APK)·`workcam-debug-apk`(디버그 APK) 아티팩트를 올린다.
- 로컬에서 같은 절차로 검증할 때: `WORKCAM_KEYSTORE_PATH=<jks> WORKCAM_KEY_ALIAS=workcam WORKCAM_KEYSTORE_PASSWORD=... bash ci/ci.sh build <jks>` 후 `EXPECTED_SIGNING_SHA256=<지문> bash ci/ci.sh verify <jks>`.

## 알려진 제한 · 다음 단계

- 이번 PR 은 0.3.0 변경(실물 사진 GTIN 사전 확장·2단 분류·EXP 검색·오프라인 다중 패스 스캔·다중 박스 후보 안내·WATER CLUB 코드 보호)이며, 실기기에서의 다중 패스 인식률·측면/홀로그램 사진 인식·2단 서브칩 화면 배치는 `[까비]` 검수·병합 후 APK 로 확인이 필요하다.
- 회사 판정은 GTIN 전체 일치와 OCR 브랜드 근거만 쓰며 자동 판정에는 `추천` 배지를 붙인다. 실제 박스 사진에서 GTIN 사전에 없는 제품은 OCR 브랜드가 없으면 `미확인` 으로 남으므로, 저장 다이얼로그나 사진 상세에서 회사를 직접 고칠 수 있다. GTIN 사전(`GtinCatalog`)은 전체 14자리가 확인된 GTIN 만 추가한다.
- 온디바이스 OCR 은 ML Kit 한국어 모델(한글+라틴·숫자 내장)을 쓰고, 바코드는 오프라인 번들 `barcode-scanning` 모델을 쓴다. 사진 각도·조명·인쇄 품질에 따라 인식률이 달라질 수 있어 LOT·GTIN·제품 코드 제안은 참고용이며 저장 전 확인하는 것이 좋다. OCR·바코드 처리 중에는 최근 최대 6장만 읽어 지연을 묶어 둔다.
- `[까비]` 검수·병합·서명 CI·APK 전달 → 실기기 확인 결과를 노션 안건에 `[이름]`으로 공유.
