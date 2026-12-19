package com.kkabi.workcam.share

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * 앱 내부 임시 사진 파일을 FileProvider content:// URI 로 바꿔 다른 앱에 공유한다.
 * 노출 경로는 res/xml/file_paths.xml 의 filesDir/workcam/ 하나뿐이다.
 *
 * 읽기 권한은 [ShareIntentFactory] 가 만든 chooser + ClipData + FLAG_GRANT_READ_URI_PERMISSION
 * 만으로 부여한다. queryIntentActivities 로 모든 공유 대상 앱에 미리 grantUriPermission 을
 * 뿌리지 않으므로, 시스템 공유 시트에서 사용자가 실제로 고른 앱에만 임시 권한이 간다.
 */
object PhotoSharing {

    fun authority(context: Context): String = "${context.packageName}.fileprovider"

    fun contentUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, authority(context), file)

    /** 실제 존재하는 파일만 남긴다(디렉터리·삭제된 파일 제외). 순수 파일 검사라 단위 테스트 가능. */
    fun shareableFiles(files: List<File>): List<File> = files.filter { it.isFile }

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
}
