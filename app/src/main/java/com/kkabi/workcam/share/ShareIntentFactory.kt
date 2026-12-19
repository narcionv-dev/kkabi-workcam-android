package com.kkabi.workcam.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 다른 앱으로 사진을 공유하기 위한 Intent 생성 로직.
 *
 * - 1장: ACTION_SEND, EXTRA_STREAM = Uri
 * - 여러 장: ACTION_SEND_MULTIPLE, EXTRA_STREAM = ArrayList<Uri>
 * - FLAG_GRANT_READ_URI_PERMISSION + ClipData 로 받는 앱에 임시 읽기 권한만 준다.
 * - 갤러리에 저장하지 않은 7일 임시 보관 사진도 FileProvider content:// URI 로 바로 공유된다.
 *   (공유는 파일을 복사하지 않으므로 앱 내부 원본은 예정대로 7일 후 만료·삭제된다.)
 */
data class ShareRequest(
    val action: String,
    val mimeType: String,
    val uriStrings: List<String>,
    val grantReadUriPermission: Boolean,
    val clipLabel: String,
    /** 권한 부여 범위 — 항상 chooser + ClipData 로 사용자가 고른 앱에만 준다. */
    val grantMode: String = ShareIntentFactory.GRANT_MODE_CHOOSER_CLIP_DATA
) {
    val isMultiple: Boolean get() = action == ShareIntentFactory.ACTION_SEND_MULTIPLE
}

object ShareIntentFactory {
    // android.jar 상수와 같은 값 — 단위 테스트(JVM)에서도 Android 클래스 없이 검증할 수 있게 문자열로 둔다.
    const val ACTION_SEND = "android.intent.action.SEND"
    const val ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"
    const val MIME_TYPE_JPEG = "image/jpeg"
    const val CHOOSER_TITLE = "사진 공유"
    const val DEFAULT_CLIP_LABEL = "업무용 사진"
    const val EXTRA_STREAM = "android.intent.extra.STREAM"

    /**
     * 읽기 권한 부여 범위 — chooser + ClipData + FLAG_GRANT_READ_URI_PERMISSION 만 쓴다.
     * queryIntentActivities 로 해석 가능한 모든 공유 앱에 미리 grantUriPermission 을
     * 뿌리지 않고, 시스템 공유 시트에서 사용자가 고른 앱에만 임시로 읽기 권한이 간다.
     */
    const val GRANT_MODE_CHOOSER_CLIP_DATA = "chooser_clip_data"

    /**
     * 공유 요청의 순수 명세. URI 목록이 비었으면 예외.
     * 중복 URI는 한 번만, 순서는 입력 순서를 유지한다.
     */
    fun createRequest(
        uriStrings: List<String>,
        mimeType: String = MIME_TYPE_JPEG,
        clipLabel: String = DEFAULT_CLIP_LABEL
    ): ShareRequest {
        val cleaned = uriStrings.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        require(cleaned.isNotEmpty()) { "공유할 사진이 없습니다." }
        val action = if (cleaned.size == 1) ACTION_SEND else ACTION_SEND_MULTIPLE
        return ShareRequest(
            action = action,
            mimeType = mimeType,
            uriStrings = cleaned,
            grantReadUriPermission = true,
            clipLabel = clipLabel,
            grantMode = GRANT_MODE_CHOOSER_CLIP_DATA
        )
    }

    /** Android 공유 Intent 본문. ClipData 와 읽기 권한 플래그를 함께 설정한다. */
    fun buildSendIntent(
        context: Context,
        uriStrings: List<String>,
        mimeType: String = MIME_TYPE_JPEG
    ): Intent {
        val request = createRequest(uriStrings, mimeType)
        val uris = request.uriStrings.map { Uri.parse(it) }
        return Intent(request.action).apply {
            type = request.mimeType
            if (uris.size == 1) {
                putExtra(Intent.EXTRA_STREAM, uris.first())
            } else {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
            clipData = ClipData.newUri(context.contentResolver, request.clipLabel, uris.first()).apply {
                uris.drop(1).forEach { uri -> addItem(ClipData.Item(uri)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** 시스템 공유 시트(Chooser) Intent. */
    fun createChooserIntent(
        context: Context,
        uriStrings: List<String>,
        title: String = CHOOSER_TITLE,
        mimeType: String = MIME_TYPE_JPEG
    ): Intent {
        val send = buildSendIntent(context, uriStrings, mimeType)
        return Intent.createChooser(send, title).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
