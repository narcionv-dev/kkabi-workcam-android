package com.kkabi.workcam.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kkabi.workcam.AppGraph
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.data.PhotoStatus
import com.kkabi.workcam.domain.CaptureSessionPolicy
import com.kkabi.workcam.domain.CompressionOption
import com.kkabi.workcam.domain.DeleteAllPolicy
import com.kkabi.workcam.settings.AppSettings
import com.kkabi.workcam.share.PhotoSharing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class WorkCamViewModel(app: Application) : AndroidViewModel(app) {

    private val graph = AppGraph.get(app)
    private val repository = graph.repository

    val photoStore = graph.photoStore
    val galleryExporter = graph.galleryExporter

    val photos: StateFlow<List<PhotoEntity>> = repository.observePhotos()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val settings: StateFlow<AppSettings> = graph.settingsStore.settings

    /** 이번 촬영 묶음 — 연속 촬영으로 방금 찍은 사진들을 촬영 순서대로 유지한다. */
    private val _sessionCaptured = MutableStateFlow<List<PhotoEntity>>(emptyList())
    val sessionCaptured: StateFlow<List<PhotoEntity>> = _sessionCaptured.asStateFlow()

    /** 이번 촬영 묶음 사진 ID 목록 — 일괄 공유·보관·갤러리·삭제에 그대로 넘긴다. */
    val sessionCapturedIds: StateFlow<List<Long>> = sessionCaptured
        .map { list -> list.map { it.id } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 보관함(photos)에 한 번이라도 나타났던 세션 ID — DB 에서 사라진 항목만 골라내기 위한 표시. */
    private val seenSessionIds = mutableSetOf<Long>()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    init {
        // 앱 실행 시 만료 스캔 즉시 실행 (기기 꺼짐·배터리 최적화로 WorkManager 가 밀려도 누락 방지)
        runExpiryScan()
        // 보관함에서 삭제·이동되어 DB 에서 사라진 사진은 촬영 묶음에서도 자동으로 뺀다.
        viewModelScope.launch {
            photos.collect { all -> pruneSessionAgainst(all) }
        }
    }

    /** 만료 스캔 + 유예 종료 항목 자동 정리. [announce] 가 true 면 결과를 스낵바로 알린다. */
    fun runExpiryScan(announce: Boolean = false) {
        if (_scanning.value) return
        viewModelScope.launch {
            _scanning.value = true
            try {
                graph.photoStore.purgeRawCache()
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

    /** 즉시 삭제 — 원본·썸네일·DB 행 함께. */
    fun deletePhotos(ids: List<Long>) {
        viewModelScope.launch {
            val deleted = repository.deletePhotos(ids)
            clearSessionIfIn(ids)
            _message.value = "사진 ${deleted}장을 삭제했습니다."
        }
    }

    /**
     * 임시보관 전체 삭제 — 상태(미분류·임시보관·만료됨)·만료 시각과 무관하게
     * 보관함의 모든 사진을 원본·썸네일·메모리 캐시·DB 행까지 함께 지운다.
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

    /** 갤러리 저장(MediaStore 복사 후 앱 내부 임시본 삭제). API 26~28 권한 확인은 UI 에서 먼저 한다. */
    fun exportToGallery(ids: List<Long>) {
        viewModelScope.launch {
            val result = repository.exportToGallery(ids)
            clearSessionIfIn(ids)
            _message.value = when {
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
            val files = repository.getFiles(ids)
            if (files.isEmpty()) {
                _message.value = "공유할 사진이 없습니다."
                return@launch
            }
            val opened = PhotoSharing.shareFiles(context, files)
            if (!opened) {
                _message.value = "공유 시트를 열 수 있는 앱이 없습니다."
            }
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

    /** 묶음에 든 사진이 정리(삭제·갤러리 저장·보관)되면 묶음에서도 뺀다. */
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
}
