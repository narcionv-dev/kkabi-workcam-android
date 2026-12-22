package com.kkabi.workcam.storage

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.kkabi.workcam.domain.PhotoNaming
import java.io.File

/** PhotoRepository 가 의존하는 갤러리 내보내기 계약 — 단위 테스트에서는 가짜 구현으로 대체한다. */
interface GalleryExport {
    /** 공용 갤러리로 복사에 성공하면 true, 실패(권한·공간 부족 등)하면 false. */
    fun export(source: File, displayName: String): Boolean
}

/**
 * '중요(갤러리 저장)' 선택 시에만 공용 갤러리(Pictures/WorkCam)로 복사한다.
 *
 * - Android 10(API 29)+ : MediaStore + IS_PENDING, 저장소 권한 불필요.
 * - Android 8~9(API 26~28) : WRITE_EXTERNAL_STORAGE 필요, Pictures/WorkCam 에 쓴 뒤 미디어 스캔.
 */
class GalleryExporter(context: Context) : GalleryExport {
    private val appContext = context.applicationContext

    companion object {
        const val ALBUM_NAME = "WorkCam"
        const val MIME_TYPE = "image/jpeg"
    }

    fun hasPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return true
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun export(source: File, displayName: String): Boolean {
        if (!source.isFile) return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                exportScoped(source, displayName)
            } else {
                exportLegacy(source, displayName)
            }
        }.getOrNull() != null
    }

    private fun exportScoped(source: File, displayName: String): Uri? {
        val resolver = appContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, MIME_TYPE)
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + File.separator + ALBUM_NAME
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: return null
        val copied: Boolean = runCatching {
            val out = resolver.openOutputStream(uri) ?: return@runCatching false
            out.use { output ->
                source.inputStream().use { input -> input.copyTo(output) }
            }
            true
        }.getOrDefault(false)
        if (!copied) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }
        val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
        resolver.update(uri, done, null, null)
        return uri
    }

    @Suppress("DEPRECATION")
    private fun exportLegacy(source: File, displayName: String): Uri? {
        if (!hasPermission()) return null
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), ALBUM_NAME)
        if (!dir.exists() && !dir.mkdirs()) return null
        // 같은 이름(LOT_... 등)이 이미 있으면 덮어쓰지 않고 `_2`, `_3` … 번호를 붙인다.
        val targetName = PhotoNaming.uniqueFileName(displayName) { File(dir, it).exists() }
        val target = File(dir, targetName)
        source.copyTo(target, overwrite = false)
        MediaScannerConnection.scanFile(appContext, arrayOf(target.absolutePath), arrayOf(MIME_TYPE), null)
        return Uri.fromFile(target)
    }
}
