package com.kkabi.workcam.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kkabi.workcam.AppGraph
import com.kkabi.workcam.data.FilingFolderEntity
import com.kkabi.workcam.data.FolderResult
import com.kkabi.workcam.data.LotRecordResult
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.CaptureSessionPolicy
import com.kkabi.workcam.domain.CompanyClassifier
import com.kkabi.workcam.domain.CompressionOption
import com.kkabi.workcam.domain.ContactLensCompany
import com.kkabi.workcam.domain.DeleteAllPolicy
import com.kkabi.workcam.domain.FilingPolicy
import com.kkabi.workcam.domain.FilingSearchPolicy
import com.kkabi.workcam.domain.FolderAutoClassifier
import com.kkabi.workcam.domain.FolderSuggestion
import com.kkabi.workcam.domain.LabelRecognizer
import com.kkabi.workcam.domain.RecognizedLabel
import com.kkabi.workcam.settings.AppSettings
import com.kkabi.workcam.share.PhotoSharing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import kotlin.coroutines.coroutineContext

/** 다이얼로그에서 보여 주는 현재 사진의 LOT 기록 요약. */
data class PhotoLotUi(
    val lot: String? = null,
    val gtin: String? = null,
    val productExpiry: String? = null,
    val company: String? = null,
    val companyReason: String? = null,
    val productName: String? = null,
    val lotSource: String? = null,
    val quantity: Int = 1
) {
    val isRecommendedCompany: Boolean
        get() = !company.isNullOrBlank() &&
            company != ContactLensCompany.UNKNOWN.storageValue &&
            companyReason != CompanyClassifier.REASON_MANUAL

    val manualCompanySelected: Boolean
        get() = companyReason == CompanyClassifier.REASON_MANUAL
}

internal fun PhotoEntity.toLotUi(): PhotoLotUi = PhotoLotUi(
    lot = lot,
    gtin = gtin,
    productExpiry = productExpiry,
    company = company ?: ContactLensCompany.UNKNOWN.storageValue,
    companyReason = companyReason,
    productName = productName,
    lotSource = lotSource,
    quantity = quantity
)

class WorkCamViewModel(app: Application) : AndroidViewModel(app) {

    private val graph = AppGraph.get(app)
    private val repository = graph.repository

    val photoStore = graph.photoStore
    val galleryExporter = graph.galleryExporter

    /** 7일 임시 보관함 사진(folderId == null). */
    val photos: StateFlow<List<PhotoEntity>> = repository.observeTempPhotos()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 파일링(폴더) 공간 사진(folderId != null, 만기 없음). */
    val filedPhotos: StateFlow<List<PhotoEntity>> = repository.observeFiledPhotos()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 파일링 폴더 목록(기본 폴더가 항상 맨 앞). */
    val folders: StateFlow<List<FilingFolderEntity>> = repository.observeFolders()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val settings: StateFlow<AppSettings> = graph.settingsStore.settings

    /** 파일링 화면 검색 상태(검색어 + 회사 필터). 사진 상세 `같은 LOT 검색` 으로도 채워진다. */
    private val _filingSearch = MutableStateFlow(FilingSearchPolicy.State())
    val filingSearch: StateFlow<FilingSearchPolicy.State> = _filingSearch.asStateFlow()

    /** 파일링 화면 검색어를 바꾼다(회사 필터는 유지). */
    fun setFilingSearchQuery(rawQuery: String) {
        _filingSearch.value = _filingSearch.value.copy(query = rawQuery)
    }

    /** 파일링 화면 회사 필터를 바꾼다 — null 이면 전체. 회사를 바꾸면 제품라인 서브칩 필터도 초기화한다. */
    fun setFilingCompanyFilter(company: ContactLensCompany?) {
        _filingSearch.value = _filingSearch.value.copy(
            companyFilter = company?.storageValue,
            productLineFilter = null
        )
    }

    /** 파일링 화면 제품라인 서브칩 필터를 바꾼다 — null 이면 해당 회사의 전체. */
    fun setFilingProductLineFilter(productLine: String?) {
        _filingSearch.value = _filingSearch.value.copy(
            productLineFilter = productLine?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    /**
     * 사진 상세의 `같은 LOT 검색` — 해당 LOT 을 검색어로 채우고 회사 필터를 `전체`로 초기화한다.
     * 파일링 화면(FilingScreen)은 이 상태를 그대로 읽어 검색 결과를 보여 준다.
     * @return 검색 상태를 바꿨으면 true, 검색어로 쓸 수 있는 LOT 가 없으면 false.
     */
    fun searchSameLot(rawLot: String?): Boolean {
        val next = FilingSearchPolicy.searchSameLot(rawLot, _filingSearch.value) ?: return false
        _filingSearch.value = next
        return true
    }

    /** 이번 촬영 묶음 — 연속 촬영으로 방금 찍은 사진들을 촬영 순서대로 유지한다. */
    private val _sessionCaptured = MutableStateFlow<List<PhotoEntity>>(emptyList())
    val sessionCaptured: StateFlow<List<PhotoEntity>> = _sessionCaptured.asStateFlow()

    /** 이번 촬영 묶음 사진 ID 목록 — 일괄 공유·보관·갤러리·삭제·폴더 저장에 그대로 넘긴다. */
    val sessionCapturedIds: StateFlow<List<Long>> = sessionCaptured
        .map { list -> list.map { it.id } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 보관함(photos)에 한 번이라도 나타났던 세션 ID — DB 에서 사라진 항목만 골라내기 위한 표시. */
    private val seenSessionIds = mutableSetOf<Long>()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    /** 제품 코드 OCR 제안 칩 목록(열린 다이얼로그 하나에만 쓰는 임시 상태). */
    private val _ocrSuggestions = MutableStateFlow<List<String>>(emptyList())
    val ocrSuggestions: StateFlow<List<String>> = _ocrSuggestions.asStateFlow()

    private val _ocrLoading = MutableStateFlow(false)
    val ocrLoading: StateFlow<Boolean> = _ocrLoading.asStateFlow()
    private var ocrJob: Job? = null

    /** 폴더 저장·이동 다이얼로그의 자동 분류 추천(열린 다이얼로그 기준). */
    private val _ocrFolderSuggestion = MutableStateFlow<FolderSuggestion?>(null)
    val ocrFolderSuggestion: StateFlow<FolderSuggestion?> = _ocrFolderSuggestion.asStateFlow()
    private var dialogOcrText: String = ""

    /** 폴더 저장·이동 다이얼로그에 보여 줄 현재 사진의 LOT·GTIN·회사 기록. */
    private val _ocrLotState = MutableStateFlow<PhotoLotUi?>(null)
    val ocrLotState: StateFlow<PhotoLotUi?> = _ocrLotState.asStateFlow()

    /** 촬영 직후 빠른 분류 카드(1장·연속 N장)의 자동 분류 추천. */
    private val _sessionSuggestion = MutableStateFlow<FolderSuggestion?>(null)
    val sessionSuggestion: StateFlow<FolderSuggestion?> = _sessionSuggestion.asStateFlow()

    private val _sessionSuggestionLoading = MutableStateFlow(false)
    val sessionSuggestionLoading: StateFlow<Boolean> = _sessionSuggestionLoading.asStateFlow()

    /** 이번 촬영 묶음 OCR 에서 읽은 제품 코드 후보 1순위 — 추천 폴더 원탭 저장에 함께 저장한다. */
    private val _sessionSuggestedCode = MutableStateFlow<String?>(null)
    val sessionSuggestedCode: StateFlow<String?> = _sessionSuggestedCode.asStateFlow()
    private var sessionOcrText: String = ""

    /** 사진 상세 화면의 자동 분류 추천. */
    private val _photoSuggestion = MutableStateFlow<FolderSuggestion?>(null)
    val photoSuggestion: StateFlow<FolderSuggestion?> = _photoSuggestion.asStateFlow()

    private val _photoSuggestionLoading = MutableStateFlow(false)
    val photoSuggestionLoading: StateFlow<Boolean> = _photoSuggestionLoading.asStateFlow()

    private val _photoSuggestedCode = MutableStateFlow<String?>(null)
    val photoSuggestedCode: StateFlow<String?> = _photoSuggestedCode.asStateFlow()
    private var photoOcrText: String = ""
    private var photoSuggestionJob: Job? = null

    init {
        // 새 설치본에도 기본 폴더("기본 폴더")가 항상 있게 준비한다.
        viewModelScope.launch { runCatching { repository.ensureDefaultFolder() } }
        // 앱 실행 시 만료 스캔 즉시 실행 (기기 꺼짐·배터리 최적화로 WorkManager 가 밀려도 누락 방지)
        runExpiryScan()
        // 보관함에서 삭제·이동되어 DB 에서 사라진 사진은 촬영 묶음에서도 자동으로 뺀다.
        viewModelScope.launch {
            photos.collect { all -> pruneSessionAgainst(all) }
        }
        // 촬영 묶음(1장·연속 N장)이 바뀌면 온디바이스 OCR 로 글자를 읽어 폴더 자동 분류 추천을 계산한다.
        viewModelScope.launch {
            sessionCaptured
                .map { list -> list.map { it.id } }
                .distinctUntilChanged()
                .collectLatest { ids -> refreshSessionSuggestion(ids) }
        }
        // 폴더 이름·키워드를 수정하면 이미 읽어 둔 OCR 텍스트로 추천을 다시 계산한다.
        viewModelScope.launch {
            folders.collect { list ->
                if (list.isEmpty()) return@collect
                _sessionSuggestion.value = FolderAutoClassifier.classify(sessionOcrText, list)
                _ocrFolderSuggestion.value = FolderAutoClassifier.classify(dialogOcrText, list)
                _photoSuggestion.value = FolderAutoClassifier.classify(photoOcrText, list)
            }
        }
    }

    /** 만료 스캔 + 유예 종료 항목 자동 정리. [announce] 가 true 면 결과를 스낵바로 알린다. */
    fun runExpiryScan(announce: Boolean = false) {
        if (_scanning.value) return
        viewModelScope.launch {
            _scanning.value = true
            try {
                graph.photoStore.purgeRawCache()
                // 공유용 임시 복사본(cacheDir/workcam_share)도 오래된 것만 정리해 누수를 막는다.
                runCatching {
                    PhotoSharing.purgeStaleShareFiles(PhotoSharing.shareDirectory(getApplication()))
                }
                val result = repository.scanAndPurgeExpired()
                if (announce) {
                    _message.value = when {
                        result.markedExpired == 0 && result.purged == 0 -> "정리할 만료 사진이 없습니다."
                        result.markedExpired > 0 && result.purged > 0 ->
                            "만료 ${result.markedExpired}장 처리 대기 · ${result.purged}장 자동 삭제했습니다."
                        result.markedExpired > 0 -> "만료된 사진 ${result.markedExpired}장을 처리 대기로 옮겼습니다."
                        else -> "유예가 끝난 ${result.purged}장을 자동 삭제했습니다."
                    }
                }
            } catch (t: Throwable) {
                if (announce) _message.value = "만료 정리 중 문제가 발생했습니다."
            } finally {
                _scanning.value = false
            }
        }
    }

    fun createRawCaptureFile(): File = photoStore.createRawCaptureFile()

    /** 카메라가 raw 파일을 저장한 직후 — 압축·보관함 등록을 백그라운드에서 마친다. */
    fun onCaptureSaved(rawFile: File) {
        val option = settings.value.compression
        viewModelScope.launch {
            try {
                val entity = repository.registerCaptured(rawFile, option)
                addToSession(entity)
            } catch (t: Throwable) {
                runCatching { rawFile.delete() }
                _message.value = "촬영본을 저장하지 못했습니다: ${t.message ?: "알 수 없는 오류"}"
            }
        }
    }

    fun onCaptureError(rawFile: File, reason: String?) {
        runCatching { rawFile.delete() }
        _message.value = "촬영 실패: ${reason ?: "다시 시도해 주세요."}"
    }

    /** 빠른 분류 카드 닫기(×) — 이번 촬영 묶음을 비우고 다음 촬영은 새 묶음으로 시작한다. */
    fun dismissQuickCard() {
        _sessionCaptured.value = CaptureSessionPolicy.clear(_sessionCaptured.value)
        seenSessionIds.clear()
    }

    /** 빠른 분류 카드에서 사진 1장만 묶음에서 뺀다(보관함에는 그대로 남는다). */
    fun removeFromSession(photoId: Long) {
        val current = _sessionCaptured.value
        val remaining = CaptureSessionPolicy.remove(current.map { it.id }, listOf(photoId)).toSet()
        if (remaining.size == current.size) return
        _sessionCaptured.value = current.filter { it.id in remaining }
        seenSessionIds.retainAll(remaining)
    }

    /** '7일 임시보관' 확정(미분류 → TEMP). */
    fun confirmKeep(ids: List<Long>) {
        viewModelScope.launch {
            val changed = repository.confirmKeep(ids)
            clearSessionIfIn(ids)
            _message.value = if (changed > 0) "7일 임시보관함에 보관했습니다." else "이미 보관 중인 사진입니다."
        }
    }

    /** '7일 보관 / +7일 연장' — 미분류는 보관 확정, 보관 중·만료 항목은 +7일. */
    fun extendOrKeep(ids: List<Long>) {
        viewModelScope.launch {
            val before = photos.value.associateBy { it.id }
            val hasPendingOnly = ids.isNotEmpty() && ids.all { before[it]?.state == PhotoStatus.PENDING }
            repository.extendOrKeep(ids)
            clearSessionIfIn(ids)
            _message.value = if (hasPendingOnly) "7일 임시보관함에 보관했습니다." else "보관 기간을 7일 연장했습니다."
        }
    }

    /** 즉시 삭제 — 원본·썸네일·DB 행 함께. 임시보관·파일링 사진 모두 대상. */
    fun deletePhotos(ids: List<Long>) {
        viewModelScope.launch {
            val deleted = repository.deletePhotos(ids)
            clearSessionIfIn(ids)
            _message.value = "사진 ${deleted}장을 삭제했습니다."
        }
    }

    /**
     * 임시보관 전체 삭제 — 상태(미분류·임시보관·만료됨)·만료 시각과 무관하게
     * 임시 보관함의 모든 사진을 원본·썸네일·메모리 캐시·DB 행까지 함께 지운다.
     * 파일링(폴더)에 저장한 사진은 만기 없는 영구 보관이므로 절대 지우지 않는다.
     */
    fun deleteAllPhotos() {
        viewModelScope.launch {
            try {
                val deleted = repository.deleteAllPhotos()
                _sessionCaptured.value = emptyList()
                seenSessionIds.clear()
                _message.value = DeleteAllPolicy.resultMessage(deleted)
            } catch (t: Throwable) {
                _message.value = "전체 삭제 중 문제가 발생했습니다."
            }
        }
    }

    /** 갤러리 저장(MediaStore 복사). 임시보관 사진은 내부본을 정리하고, 파일링 사진은 폴더에 그대로 둔다. */
    fun exportToGallery(ids: List<Long>) {
        viewModelScope.launch {
            val result = repository.exportToGallery(ids)
            clearSessionIfIn(ids)
            _message.value = when {
                result.exported > 0 && result.failed == 0 && result.keptInFiling > 0 ->
                    "갤러리에 내보냈습니다 (Pictures/WorkCam) · ${result.exported}장 " +
                        "(파일링 ${result.keptInFiling}장은 폴더에 유지)"
                result.exported > 0 && result.failed == 0 ->
                    "갤러리에 저장했습니다 (Pictures/WorkCam) · ${result.exported}장"
                result.exported > 0 && result.failed > 0 ->
                    "갤러리 저장 ${result.exported}장 성공 · ${result.failed}장 실패 (권한·저장 공간 확인)"
                else -> "갤러리 저장에 실패했습니다. 저장 권한과 공간을 확인해 주세요."
            }
        }
    }

    /** 다른 앱으로 공유 — 갤러리 저장 여부와 무관하게 FileProvider URI 로 전달한다. */
    fun sharePhotos(context: Context, ids: List<Long>) {
        viewModelScope.launch {
            val photos = repository.getSharePhotos(ids)
            if (photos.isEmpty()) {
                _message.value = "공유할 사진이 없습니다."
                return@launch
            }
            val opened = PhotoSharing.shareItems(
                context,
                photos.map { PhotoSharing.ShareItem(it.file, it.displayName) }
            )
            if (!opened) {
                _message.value = "공유 시트를 열 수 있는 앱이 없습니다."
            }
        }
    }

    /**
     * 임시 보관함(또는 다른 폴더) 사진을 파일링 폴더로 옮긴다 — 영구 파일링 전환.
     * 만료 임박·만료됨 사진도 즉시 만료 배너·자동 삭제 대상에서 빠진다.
     * [productCode] 를 입력했으면 저장하면서 제품 코드로 함께 기록한다.
     */
    fun filePhotos(ids: List<Long>, folderId: Long, productCode: String? = null) {
        if (ids.isEmpty()) {
            _message.value = FilingPolicy.fileNothingMessage()
            return
        }
        viewModelScope.launch {
            val folderName = folders.value.firstOrNull { it.id == folderId }?.name ?: "폴더"
            val outcome = repository.filePhotosDetailed(ids, folderId, productCode)
            clearSessionIfIn(ids)
            _message.value = fileOutcomeMessage(folderName, outcome.changed, outcome.merged)
        }
    }

    /** 폴더 선택 시트에서 즉석으로 새 폴더(이름+자동 분류 키워드)를 만들고 바로 사진을 저장한다. */
    fun createFolderAndFile(
        rawName: String,
        photoIds: List<Long>,
        productCode: String? = null,
        rawKeywords: String = ""
    ) {
        if (photoIds.isEmpty()) {
            _message.value = FilingPolicy.fileNothingMessage()
            return
        }
        viewModelScope.launch {
            when (val result = repository.addFolder(rawName, rawKeywords)) {
                is FolderResult.Invalid -> _message.value = result.message
                is FolderResult.Success -> {
                    val outcome = repository.filePhotosDetailed(photoIds, result.folder.id, productCode)
                    clearSessionIfIn(photoIds)
                    _message.value = when {
                        outcome.changed > 0 && outcome.merged > 0 ->
                            "같은 GTIN·LOT 기록이 있어 ${outcome.merged}장은 수량 +1 로 합쳤습니다."
                        outcome.changed > 0 -> FilingPolicy.fileToNewFolderMessage(result.folder.name, outcome.changed)
                        else -> FilingPolicy.folderAddedMessage(result.folder.name)
                    }
                }
            }
        }
    }

    /** 폴더 저장·이동 다이얼로그에서 회사를 직접 고른다(자동 추천 대신 manual 로 저장). */
    fun selectCompany(photoIds: List<Long>, rawCompany: String?) {
        val company = ContactLensCompany.fromStorage(rawCompany) ?: return
        // 칩 선택을 즉시 반영하고 DB 에도 저장한다.
        _ocrLotState.value = _ocrLotState.value?.copy(
            company = company.storageValue,
            companyReason = CompanyClassifier.REASON_MANUAL
        )
        viewModelScope.launch {
            repository.updateCompany(photoIds, company.storageValue)
        }
    }

    /** 사진 상세에서 LOT·GTIN·EXP·회사·제품라인을 직접 수정한다. */
    fun updateLotRecord(
        photoId: Long,
        rawLot: String?,
        rawGtin: String?,
        rawExpiry: String?,
        rawCompany: String?,
        rawProductName: String? = null
    ) {
        viewModelScope.launch {
            val updated = repository.updateLotRecord(
                photoId, rawLot, rawGtin, rawExpiry, rawCompany, rawProductName
            )
            _message.value = when {
                updated == null -> "사진을 찾을 수 없습니다."
                updated.lot == null && updated.gtin == null && updated.productExpiry == null ->
                    "LOT 기록을 비웠습니다."
                else -> "LOT 기록을 저장했습니다" + (updated.lot?.let { " · LOT $it" } ?: "")
            }
        }
    }

    /** 제품 코드 직접 입력·수정(빈 값이면 지움). 임시 보관함·파일링 사진 모두 가능. */
    fun updateProductCode(photoId: Long, rawCode: String?) {
        viewModelScope.launch {
            val updated = repository.updateProductCode(photoId, rawCode)
            _message.value = when {
                updated == null -> "사진을 찾을 수 없습니다."
                updated.productCode == null -> "제품 코드를 지웠습니다."
                else -> "제품 코드 「${updated.productCode}」를 저장했습니다."
            }
        }
    }

    /**
     * 사진에서 제품 코드 후보와 폴더 자동 분류 추천을 OCR 로 읽는다(온디바이스).
     * 폴더 저장·이동·코드 수정 다이얼로그를 열 때 호출한다.
     * 여러 장 묶음이면 최근 사진(최대 [MAX_OCR_PHOTOS]장)의 글자를 합산해 폴더를 추천하고,
     * 제품 코드 제안은 가장 최근 사진의 결과를 쓴다.
     */
    fun loadCodeSuggestions(photoIds: List<Long>) {
        ocrJob?.cancel()
        ocrJob = null
        _ocrSuggestions.value = emptyList()
        _ocrFolderSuggestion.value = null
        dialogOcrText = ""
        if (photoIds.isEmpty()) {
            _ocrLoading.value = false
            return
        }
        val job = viewModelScope.launch {
            _ocrLoading.value = true
            try {
                val batch = recognizePhotos(photoIds)
                dialogOcrText = batch.combinedText
                _ocrSuggestions.value = batch.latestCodes
                _ocrFolderSuggestion.value = FolderAutoClassifier.classify(dialogOcrText, folders.value)
                // 로딩 중 사용자가 회사를 직접 골랐으면 그 선택을 유지한다.
                if (_ocrLotState.value?.manualCompanySelected != true) {
                    _ocrLotState.value = batch.latestPhoto?.toLotUi()
                }
            } catch (t: CancellationException) {
                throw t
            } catch (_: Throwable) {
                dialogOcrText = ""
                _ocrSuggestions.value = emptyList()
                _ocrFolderSuggestion.value = null
                _ocrLotState.value = null
            } finally {
                if (ocrJob === coroutineContext[Job]) _ocrLoading.value = false
            }
        }
        ocrJob = job
    }

    /** OCR 제안 상태 정리 — 다이얼로그를 닫을 때 호출해 작업·메모리를 남기지 않는다. */
    fun clearCodeSuggestions() {
        ocrJob?.cancel()
        ocrJob = null
        _ocrSuggestions.value = emptyList()
        _ocrFolderSuggestion.value = null
        _ocrLotState.value = null
        dialogOcrText = ""
        _ocrLoading.value = false
    }

    /** 사진 상세 — 온디바이스 OCR 로 글자를 읽어 자동 분류 추천을 계산한다. */
    fun loadPhotoSuggestion(photoId: Long) {
        photoSuggestionJob?.cancel()
        photoSuggestionJob = null
        _photoSuggestion.value = null
        _photoSuggestedCode.value = null
        photoOcrText = ""
        val job = viewModelScope.launch {
            _photoSuggestionLoading.value = true
            try {
                val batch = recognizePhotos(listOf(photoId))
                photoOcrText = batch.combinedText
                _photoSuggestedCode.value = batch.latestCodes.firstOrNull()
                _photoSuggestion.value = FolderAutoClassifier.classify(photoOcrText, folders.value)
            } catch (t: CancellationException) {
                throw t
            } catch (_: Throwable) {
                photoOcrText = ""
                _photoSuggestion.value = null
            } finally {
                if (photoSuggestionJob === coroutineContext[Job]) _photoSuggestionLoading.value = false
            }
        }
        photoSuggestionJob = job
    }

    /** 사진 상세 OCR 추천 상태 정리 — 상세를 닫을 때 작업·메모리를 남기지 않는다. */
    fun clearPhotoSuggestion() {
        photoSuggestionJob?.cancel()
        photoSuggestionJob = null
        photoOcrText = ""
        _photoSuggestion.value = null
        _photoSuggestionLoading.value = false
        _photoSuggestedCode.value = null
    }

    /** 촬영 직후 빠른 분류 카드의 추천 폴더 원탭 저장 — 추천 폴더 + OCR 제품 코드 후보로 바로 영구 파일링. */
    fun fileSessionToSuggested(ids: List<Long>, suggestion: FolderSuggestion, existingCode: String?) {
        filePhotos(ids, suggestion.folder.id, existingCode ?: _sessionSuggestedCode.value)
    }

    /** 파일링 공간 — 새 폴더 추가(이름 + 자동 분류 키워드). */
    fun addFolder(rawName: String, rawKeywords: String = "") {
        viewModelScope.launch {
            when (val result = repository.addFolder(rawName, rawKeywords)) {
                is FolderResult.Invalid -> _message.value = result.message
                is FolderResult.Success -> _message.value = FilingPolicy.folderAddedMessage(result.folder.name)
            }
        }
    }

    /** 파일링 공간 — 폴더 이름·자동 분류 키워드 수정(기본 폴더 포함). */
    fun updateFolder(folderId: Long, rawName: String, rawKeywords: String) {
        viewModelScope.launch {
            when (val result = repository.renameFolder(folderId, rawName, rawKeywords)) {
                is FolderResult.Invalid -> _message.value = result.message
                is FolderResult.Success -> _message.value = FilingPolicy.folderUpdatedMessage(result.folder.name)
            }
        }
    }

    /** 파일링 공간 — 폴더 이름 변경(키워드는 유지). */
    fun renameFolder(folderId: Long, rawName: String) {
        viewModelScope.launch {
            when (val result = repository.renameFolder(folderId, rawName)) {
                is FolderResult.Invalid -> _message.value = result.message
                is FolderResult.Success -> _message.value = FilingPolicy.folderRenamedMessage(result.folder.name)
            }
        }
    }

    /** 파일링 공간 — 폴더 삭제(기본 폴더 불가). 소속 사진도 원본·썸네일·DB 행까지 함께 정리한다. */
    fun deleteFolder(folderId: Long) {
        viewModelScope.launch {
            val result = repository.deleteFolder(folderId)
            _message.value = result.message
        }
    }

    private data class OcrBatch(
        val combinedText: String,
        val latestCodes: List<String>,
        val latestLabel: RecognizedLabel? = null,
        val latestPhoto: PhotoEntity? = null
    )

    /**
     * 줄 단위로 나열된 사진 파일들을 온디바이스 OCR + 바코드 스캔으로 읽는다.
     * 연속 촬영 묶음은 최근 [MAX_OCR_PHOTOS]장을 합산해 폴더 추천에 쓰고,
     * 제품 코드·LOT 기록은 가장 최근 사진의 결과를 돌려준다.
     * 읽은 LOT·GTIN·EXP·회사 추천은 사진 행에 바로 저장한다(사용자가 고친 manual 값은 유지).
     */
    private suspend fun recognizePhotos(ids: List<Long>, mergeDuplicates: Boolean = false): OcrBatch {
        val targets = ids.takeLast(MAX_OCR_PHOTOS)
        val entries = repository.getPhotosWithFiles(targets)
        val texts = ArrayList<String>()
        var latestCodes: List<String> = emptyList()
        var latestLabel: RecognizedLabel? = null
        var latestPhoto: PhotoEntity? = null
        for ((photo, file) in entries) {
            val result = graph.productCodeOcr.recognize(file)
            val barcode = runCatching { graph.barcodeReader.scan(file) }.getOrNull()
            val label = LabelRecognizer.recognize(
                ocrText = result.rawText,
                barcodeRaw = barcode?.rawValue,
                barcodeRawValues = barcode?.candidates?.map { it.rawValue }.orEmpty()
            )
            if (result.rawText.isNotBlank()) texts += result.rawText
            if (result.productCodes.isNotEmpty()) latestCodes = result.productCodes
            latestLabel = label
            latestPhoto = photo
        }
        var savedPhoto = latestPhoto
        val label = latestLabel
        if (latestPhoto != null && label != null && !label.isEmpty) {
            val outcome = repository.applyRecognition(
                latestPhoto.id,
                label,
                mergeDuplicate = mergeDuplicates
            )
            when (outcome) {
                is LotRecordResult.Saved -> {
                    savedPhoto = outcome.photo
                    if (label.hasMultipleCandidates) {
                        _message.value = multiCandidateMessage(label)
                    }
                }
                is LotRecordResult.Merged -> {
                    savedPhoto = outcome.keptPhoto
                    _message.value = "같은 GTIN·LOT 기록이라 수량을 ${outcome.keptPhoto.quantity}(으)로 합쳤습니다." +
                        if (label.hasMultipleCandidates) " · 한 컷에서 후보 ${label.candidateCount}건 감지" else ""
                }
                is LotRecordResult.NotFound -> Unit
            }
        }
        return OcrBatch(
            combinedText = texts.joinToString("\n"),
            latestCodes = latestCodes,
            latestLabel = latestLabel,
            latestPhoto = savedPhoto
        )
    }

    /** 한 컷에서 서로 다른 박스(2~5박스)의 GTIN·LOT 후보가 여러 건 잡혔을 때의 안내. */
    private fun multiCandidateMessage(label: RecognizedLabel): String =
        "한 컷에서 GTIN·LOT 후보 ${label.candidateCount}건을 감지했습니다. 대표 1건만 기록했으며, 다른 박스는 개별 촬영해 주세요."

    /** 파일링 결과 메시지 — 같은 GTIN+LOT 으로 수량이 합쳐진 경우를 함께 알린다. */
    private fun fileOutcomeMessage(folderName: String, changed: Int, merged: Int): String = when {
        changed > 0 && merged > 0 && merged == changed ->
            "같은 GTIN·LOT 기록이 있어 ${merged}건의 수량을 +1 했습니다."
        changed > 0 && merged > 0 ->
            FilingPolicy.fileMessage(folderName, changed - merged) +
                " (같은 GTIN·LOT ${merged}건은 수량 +1)"
        changed > 0 -> FilingPolicy.fileMessage(folderName, changed)
        else -> FilingPolicy.fileNothingMessage()
    }

    /** 이번 촬영 묶음의 OCR 텍스트로 폴더 자동 분류 추천을 계산한다(연속 촬영 중에는 잠깐 모았다가 실행). */
    private suspend fun refreshSessionSuggestion(ids: List<Long>) {
        _sessionSuggestion.value = null
        _sessionSuggestedCode.value = null
        sessionOcrText = ""
        if (ids.isEmpty()) {
            _sessionSuggestionLoading.value = false
            return
        }
        _sessionSuggestionLoading.value = true
        try {
            delay(SESSION_OCR_DEBOUNCE_MS)
            // 촬영 직후에는 같은 GTIN+LOT 기록을 새로 만들지 않고 수량으로 합친다.
            val batch = recognizePhotos(ids, mergeDuplicates = true)
            sessionOcrText = batch.combinedText
            _sessionSuggestedCode.value = batch.latestCodes.firstOrNull()
            _sessionSuggestion.value = FolderAutoClassifier.classify(sessionOcrText, folders.value)
        } catch (t: CancellationException) {
            throw t
        } catch (_: Throwable) {
            sessionOcrText = ""
            _sessionSuggestion.value = null
        } finally {
            _sessionSuggestionLoading.value = false
        }
    }

    /** 새 촬영본을 이번 촬영 묶음 끝에 누적한다(중복 무시, 촬영 순서 유지). */
    private fun addToSession(entity: PhotoEntity) {
        val current = _sessionCaptured.value
        val ids = current.map { it.id }
        if (CaptureSessionPolicy.add(ids, entity.id).size == ids.size) return
        _sessionCaptured.value = current + entity
    }

    /**
     * 보관함(photos) 변화에 맞춰 묶음을 걸러낸다.
     * 한 번이라도 보관함 목록에 보였던 사진이 사라지면 제거하고,
     * 아직 Room 목록에 반영되기 전인 방금 찍은 사진은 남긴다.
     */
    private fun pruneSessionAgainst(all: List<PhotoEntity>) {
        val current = _sessionCaptured.value
        if (current.isEmpty()) {
            seenSessionIds.clear()
            return
        }
        val existing = all.mapTo(HashSet()) { it.id }
        val updated = current.filter { photo ->
            when {
                photo.id in existing -> {
                    seenSessionIds.add(photo.id)
                    true
                }
                photo.id !in seenSessionIds -> true
                else -> false
            }
        }
        if (updated.size != current.size) {
            _sessionCaptured.value = updated
            val kept = updated.mapTo(HashSet()) { it.id }
            seenSessionIds.retainAll(kept)
        }
    }

    /** 묶음에 든 사진이 정리(삭제·갤러리 저장·보관·폴더 저장)되면 묶음에서도 뺀다. */
    private fun clearSessionIfIn(ids: List<Long>) {
        val current = _sessionCaptured.value
        val remaining = CaptureSessionPolicy.remove(current.map { it.id }, ids).toSet()
        if (remaining.size == current.size) return
        _sessionCaptured.value = current.filter { it.id in remaining }
        seenSessionIds.retainAll(remaining)
    }

    fun setCompression(option: CompressionOption) {
        graph.settingsStore.setCompression(option)
    }

    fun setShowQuickClassifyCard(enabled: Boolean) {
        graph.settingsStore.setShowQuickClassifyCard(enabled)
    }

    fun postMessage(text: String) {
        _message.value = text
    }

    fun clearMessage() {
        _message.value = null
    }

    private companion object {
        /** 연속 촬영 중 매 장마다 OCR 을 다시 돌리지 않도록 셔터가 잠깐 멈출 때까지 기다리는 시간. */
        const val SESSION_OCR_DEBOUNCE_MS = 220L

        /** 한 번의 추천 계산에서 OCR 로 읽는 최근 사진 수 상한(선택이 아주 많아도 시간·메모리를 묶어 둔다). */
        const val MAX_OCR_PHOTOS = 6
    }
}
