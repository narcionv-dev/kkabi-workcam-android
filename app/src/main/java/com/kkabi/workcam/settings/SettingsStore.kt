package com.kkabi.workcam.settings

import android.content.Context
import com.kkabi.workcam.domain.CompressionOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AppSettings(
    val compression: CompressionOption = CompressionOption.DEFAULT,
    /** 촬영 직후 화면 하단에 빠른 분류 카드(즉시 삭제/7일 보관/갤러리/공유)를 띄운다. */
    val showQuickClassifyCard: Boolean = true
)

/** 앱 설정은 기기 SharedPreferences 에만 저장한다(백업 제외). */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("workcam_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun setCompression(option: CompressionOption) {
        prefs.edit().putString(KEY_COMPRESSION, option.name).apply()
        _settings.update { it.copy(compression = option) }
    }

    fun setShowQuickClassifyCard(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_QUICK_CARD, enabled).apply()
        _settings.update { it.copy(showQuickClassifyCard = enabled) }
    }

    private fun read(): AppSettings = AppSettings(
        compression = CompressionOption.fromName(prefs.getString(KEY_COMPRESSION, null)),
        showQuickClassifyCard = prefs.getBoolean(KEY_QUICK_CARD, true)
    )

    private companion object {
        const val KEY_COMPRESSION = "compression_option"
        const val KEY_QUICK_CARD = "show_quick_classify_card"
    }
}
