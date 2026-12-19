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
 */
object PhotoSharing {

    fun authority(context: Context): String = "${context.packageName}.fileprovider"

    fun contentUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, authority(context), file)

    /**
     * [files] 중 실제 존재하는 사진만 모아 공유 시트를 띄운다.
     * @return 공유 시트를 띄웠으면 true, 공유할 파일이 없거나 실패하면 false.
     */
    fun shareFiles(
        context: Context,
        files: List<File>,
        title: String = ShareIntentFactory.CHOOSER_TITLE
    ): Boolean {
        val existing = files.filter { it.isFile }
        if (existing.isEmpty()) return false
        return runCatching {
            val uriStrings = existing.map { contentUri(context, it).toString() }
            val send = ShareIntentFactory.buildSendIntent(context, uriStrings)

            // 일부 구형 공유 앱은 chooser 플래그만으로 권한을 못 받으므로 해석 가능한 앱에 직접 부여한다.
            val targets = context.packageManager.queryIntentActivities(send, 0)
            val uris = uriStrings.map { Uri.parse(it) }
            targets.forEach { info ->
                val packageName = info.activityInfo?.packageName ?: return@forEach
                uris.forEach { uri ->
                    runCatching {
                        context.grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
            }

            val chooser = Intent.createChooser(send, title).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (context !is Activity) {
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
