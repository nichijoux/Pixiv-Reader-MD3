package com.pixiv.reader.shared

import com.pixiv.reader.core.network.translate.TranslationClient
import com.pixiv.reader.core.network.translate.LlmPreset
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.TranslationTestResult

interface Translations : TranslationClient {
    suspend fun save(settings: TranslationSettings)
    suspend fun savePreset(preset: LlmPreset)
    suspend fun deletePreset(name: String)
    suspend fun listModels(endpoint: String, key: String): Result<List<String>>
    suspend fun test(settings: TranslationSettings, text: String): TranslationTestResult
}
