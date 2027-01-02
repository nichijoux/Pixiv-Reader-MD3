package com.pixiv.reader.feature.user.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot as SettingsChange
import com.pixiv.reader.core.network.session.NetworkForm
import com.pixiv.reader.core.network.translate.TranslationSettings

// 草稿可能含密钥，只由当前会话的 ViewModel 或窗口持有，不写入可恢复状态。
class SettingsDrafts {
    var network by mutableStateOf<NetworkForm?>(null)
        private set
    var translation by mutableStateOf<TranslationSettings?>(null)
        private set

    fun editNetwork(value: NetworkForm, saved: NetworkForm?) {
        network = value.takeUnless { it == saved }
    }

    fun editTranslation(value: TranslationSettings, saved: TranslationSettings) {
        translation = value.form().takeUnless { it == saved.form() }
    }

    fun hasChanges(savedNetwork: NetworkForm, savedTranslation: TranslationSettings): Boolean =
        network?.changedFrom(savedNetwork) == true || translation?.changedFrom(savedTranslation) == true

    fun networkSaved(submitted: NetworkForm) {
        if (network == submitted) network = null
    }

    fun translationSaved(submitted: TranslationSettings) {
        if (translation == submitted) translation = null
    }

    fun clear() {
        network = null
        translation = null
    }
}

// 写入由账号或 ViewModel 的作用域承载。切换语言必须等提交完成，不能由销毁中的页面负责落盘。
class SettingsEditor(
    private val launch: (suspend () -> Unit) -> Unit,
    private val persist: suspend (SettingsChange) -> Unit,
) {
    var switchingLanguage by mutableStateOf(false)
        private set

    fun save(change: SettingsChange) = launch { persist(change) }

    fun setLanguage(language: String, applied: () -> Unit) {
        if (switchingLanguage) return
        switchingLanguage = true
        launch {
            try {
                persist(SettingsChange(appLanguage = language))
                applied()
            } finally {
                switchingLanguage = false
            }
        }
    }

    fun saveTemplates(single: String, series: String) = save(
        SettingsChange(novelFileNameTemplate = single, novelFileNameTemplateSeries = series),
    )
}
