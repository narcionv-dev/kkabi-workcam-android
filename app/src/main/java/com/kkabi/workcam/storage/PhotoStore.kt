package com.kkabi.workcam.storage

import android.content.Context
import com.kkabi.workcam.data.PhotoEntity
import com.kkabi.workcam.domain.CompressionOption
import com.kkabi.workcam.domain.PhotoNaming
import java.io.File

/** PhotoRepository 가 의존하는 파일 저장소 계약 — 단위 테스트에서는 가짜 구현으로 대체한다. */
interface PhotoFiles {
    fun processCaptured(rawFile: File, option: CompressionOption, capturedAt: Long): PhotoStore.ProcessedPhoto
    fun deleteFiles(photo: PhotoEntity)
    fun photoFile(photo: PhotoEntity): File
}

/**
 * 앱 내부 저장소 배치.
 *
 * - filesDir/workcam/          : 7일 임시 보관 원본 (FileProvider 로 공유 가능한 유일한 폴더)
 * - filesDir/workcam_thumbs/   : 보관함 썸네일 (공유·노출 대상 아님)
 * - cacheDir/workcam_raw/      : CameraX 가 방금 찍은 raw 파일을 잠시 쓰는 곳
 *
 * 전부 앱 내부라 미디어 스캐너(공용 갤러리)에 노출되지 않는다.
 */
class PhotoStore(context: Context) : PhotoFiles {
    private val appContext = context.applicationContext

    val photosDir: File
        get() = File(appContext.filesDir, "workcam").apply { mkdirs() }
    val thumbsDir: File
        get() = File(appContext.filesDir, "workcam_thumbs").apply { mkdirs() }
    val rawDir: File
        get() = File(appContext.cacheDir, "workcam_raw").apply { mkdirs() }

    override fun photoFile(photo: PhotoEntity): File = File(photosDir, photo.fileName)
    fun thumbFile(photo: PhotoEntity): File = File(thumbsDir, photo.thumbName)

    fun createRawCaptureFile(): File = File(rawDir, "raw_${System.nanoTime()}.jpg")

    data class ProcessedPhoto(
        val fileName: String,
        val thumbName: String,
        val width: Int,
        val height: Int,
        val sizeBytes: Long
    )

    /** raw 촬영 파일을 압축·저장하고 썸네일을 만든 뒤 raw 를 지운다. */
    override fun processCaptured(rawFile: File, option: CompressionOption, capturedAt: Long): ProcessedPhoto {
        val base = uniqueBaseName(capturedAt)
        val fileName = "$base.jpg"
        val thumbName = "$base.thumb.jpg"
        val outFile = File(photosDir, fileName)
        try {
            val result = ImageCompressor.compress(rawFile, outFile, option)
            val thumbFile = File(thumbsDir, thumbName)
            if (!ImageCompressor.createThumbnail(outFile, thumbFile)) {
                // 썸네일을 못 만들면 원본을 대신 쓰게 해 카드가 비지 않게 한다.
                outFile.copyTo(thumbFile, overwrite = true)
            }
            return ProcessedPhoto(
                fileName = fileName,
                thumbName = thumbName,
                width = result.width,
                height = result.height,
                sizeBytes = result.sizeBytes
            )
        } catch (t: Throwable) {
            runCatching { outFile.delete() }
            throw t
        } finally {
            runCatching { rawFile.delete() }
        }
    }

    /** 원본·썸네일·메모리 캐시를 함께 삭제한다(DB 행은 Repository 가 지운다). */
    override fun deleteFiles(photo: PhotoEntity) {
        val original = photoFile(photo)
        val thumb = thumbFile(photo)
        ThumbnailLoader.invalidate(original.absolutePath)
        ThumbnailLoader.invalidate(thumb.absolutePath)
        runCatching { original.delete() }
        runCatching { thumb.delete() }
    }

    /** 앱이 비정상 종료 등으로 남긴 raw 캐시를 정리한다. */
    fun purgeRawCache() {
        runCatching { rawDir.listFiles()?.forEach { it.delete() } }
    }

    private fun uniqueBaseName(capturedAt: Long): String {
        val base = PhotoNaming.baseName(capturedAt)
        if (!File(photosDir, "$base.jpg").exists()) return base
        var index = 1
        while (index < 1000) {
            val candidate = "${base}_$index"
            if (!File(photosDir, "$candidate.jpg").exists()) return candidate
            index++
        }
        return "${base}_${System.nanoTime()}"
    }
}
