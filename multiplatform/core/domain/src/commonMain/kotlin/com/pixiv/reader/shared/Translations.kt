package com.pixiv.reader.shared

import com.pixiv.reader.core.network.translate.LlmPreset
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.TranslationTestResult
import kotlinx.coroutines.flow.StateFlow

interface Translations {
    val settings: StateFlow<TranslationSettings>
    suspend fun save(settings: TranslationSettings)
    suspend fun savePreset(preset: LlmPreset)
    suspend fun deletePreset(name: String)
    suspend fun listModels(endpoint: String, key: String): Result<List<String>>
    suspend fun test(settings: TranslationSettings, text: String): TranslationTestResult
    fun language(settings: TranslationSettings): String
    fun host(settings: TranslationSettings): String?
    fun browserUrl(text: String, language: String): String
    suspend fun translate(text: String, language: String, approved: TranslationSettings? = null): String
}
