package com.kkabi.workcam.share

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.kkabi.workcam.domain.PhotoNaming
import java.io.File

/**
 * 앱 내부 임시 사진 파일을 FileProvider content:// URI 로 바꿔 다른 앱에 공유한다.
 * 노출 경로는 res/xml/file_paths.xml 의 filesDir/workcam/ 과 공유용 cacheDir/workcam_share/ 뿐이다.
 *
 * - 내보내기 이름(LOT 가 있으면 `LOT_<lot>.jpg`)이 내부 파일 이름과 같으면 복사하지 않고 원본을 공유한다.
 * - 다르면 cacheDir/workcam_share/ 에 내보내기 이름으로 복사해 공유하므로 받는 앱에 LOT 이름으로 보인다.
 *   복사본은 오래된 것(기본 24시간)만 정리해 누수를 막고, 방금 공유한 파일은 받는 앱이 읽도록 남겨 둔다.
 * - 읽기 권한은 [ShareIntentFactory] 가 만든 chooser + ClipData + FLAG_GRANT_READ_URI_PERMISSION
 *   만으로 부여한다. queryIntentActivities 로 모든 공유 대상 앱에 미리 grantUriPermission 을
 *   뿌리지 않으므로, 시스템 공유 시트에서 사용자가 실제로 고른 앱에만 임시 권한이 간다.
 */
object PhotoSharing {

    /** 공유용 임시 복사본을 두는 cacheDir 하위 폴더 — file_paths.xml 의 workcam_share 경로와 일치한다. */
    const val SHARE_CACHE_DIR = "workcam_share"

    /** 공유 캐시 파일을 정리하기 전까지 남겨 두는 시간(24시간). */
    const val SHARE_CACHE_TTL_MS = 24 * 60 * 60 * 1000L

    /** 공유할 사진 한 건 — 앱 내부 원본 파일과 공유 시 보여 줄 내보내기 이름. */
    data class ShareItem(
        val file: File,
        val displayName: String
    )

    fun authority(context: Context): String = "${context.packageName}.fileprovider"

    fun contentUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, authority(context), file)

    /** 공유용 임시 복사본 폴더(cacheDir/workcam_share). */
    fun shareDirectory(context: Context): File = File(context.cacheDir, SHARE_CACHE_DIR)

    /** 실제 존재하는 파일만 남긴다(디렉터리·삭제된 파일 제외). 순수 파일 검사라 단위 테스트 가능. */
    fun shareableFiles(files: List<File>): List<File> = files.filter { it.isFile }

    /**
     * 공유할 사진을 준비한다.
     * - 내보내기 이름([ShareItem.displayName])이 원본 파일 이름과 다르면 [shareDir] 에 그 이름으로 복사한다.
     *   같은 이름이 이미 있으면 `_2`, `_3` … 번호를 붙인다.
     * - 이름이 같으면 복사하지 않고 원본을 그대로 쓴다.
     * - 복사에 실패하면 원본으로라도 공유한다. 존재하지 않는 원본은 건너뛴다.
     * - 준비 전에 오래된 공유 캐시([purgeStaleShareFiles])를 정리한다.
     */
    fun prepareShareFiles(
        items: List<ShareItem>,
        shareDir: File,
        now: Long = System.currentTimeMillis()
    ): List<File> {
        purgeStaleShareFiles(shareDir, now)
        val prepared = ArrayList<File>()
        for (item in items) {
            val source = item.file
            if (!source.isFile) continue
            if (item.displayName == source.name) {
                prepared += source
                continue
            }
            if (!shareDir.exists()) shareDir.mkdirs()
            val targetName = PhotoNaming.uniqueFileName(item.displayName) { File(shareDir, it).exists() }
            val target = File(shareDir, targetName)
            val copied = runCatching {
                source.copyTo(target, overwrite = false)
                true
            }.getOrDefault(false)
            prepared += if (copied) target else source
        }
        return prepared
    }

    /**
     * 오래된 공유 캐시 파일을 지운다 — 누수 방지. 지운 파일 수를 돌려준다.
     * 방금 공유한 파일은 받는 앱이 아직 읽을 수 있어 [ttlMs] 가 지난 것만 지운다.
     */
    fun purgeStaleShareFiles(
        shareDir: File,
        now: Long = System.currentTimeMillis(),
        ttlMs: Long = SHARE_CACHE_TTL_MS
    ): Int {
        val files = shareDir.listFiles() ?: return 0
        var deleted = 0
        for (file in files) {
            if (!file.isFile) continue
            if (now - file.lastModified() >= ttlMs) {
                if (runCatching { file.delete() }.getOrDefault(false)) deleted++
            }
        }
        return deleted
    }

    /**
     * [files] 중 실제 존재하는 사진만 모아 공유 시트를 띄운다.
     * @return 공유 시트를 띄웠으면 true, 공유할 파일이 없거나 실패하면 false.
     */
    fun shareFiles(
        context: Context,
        files: List<File>,
        title: String = ShareIntentFactory.CHOOSER_TITLE
    ): Boolean {
        val existing = shareableFiles(files)
        if (existing.isEmpty()) return false
        return runCatching {
            val uriStrings = existing.map { contentUri(context, it).toString() }
            val chooser = ShareIntentFactory.createChooserIntent(context, uriStrings, title)
            if (context !is Activity) {
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    /**
     * 내보내기 이름(LOT 이름)으로 공유할 사진을 준비해 공유 시트를 띄운다.
     * 이름이 내부 파일과 같으면 복사하지 않고 원본을 공유한다.
     */
    fun shareItems(
        context: Context,
        items: List<ShareItem>,
        title: String = ShareIntentFactory.CHOOSER_TITLE
    ): Boolean {
        val prepared = prepareShareFiles(items, shareDirectory(context), System.currentTimeMillis())
        return shareFiles(context, prepared, title)
    }
}
