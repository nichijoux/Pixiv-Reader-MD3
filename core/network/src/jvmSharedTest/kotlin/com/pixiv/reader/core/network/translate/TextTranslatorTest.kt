package com.pixiv.reader.core.network.translate

import java.util.Locale
import kotlinx.coroutines.test.runTest
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextTranslatorTest {
    @Test fun invalidResponseFieldsCannotHideValidAlternativesOrCrashParsing() {
        assertNull(TextTranslator.parseMicrosoftTranslateJson("""[{"translations":null}]"""))
        assertNull(TextTranslator.parseMyMemoryJson("""{"responseData":false}"""))
        assertNull(TextTranslator.parseLlmTranslateJson("""{"choices":[{"message":[]}]}"""))
        assertEquals(listOf("visible"), TextTranslator.parseLlmModelsJson(
            """{"data":null,"models":[null,{"name":"visible"}]}""",
        ))
    }

    @Test fun plainTextUsesTheSameByteLimitAsTheReaderAndPreservesWholeCharacters() = runTest {
        val calls = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            calls += requireNotNull(request.url.queryParameter("q"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"responseData":{"translatedText":"ok"}}""".toResponseBody()).build()
        }.build()
        val translator = TextTranslator(TranslationSettings(provider = TranslationProvider.MYMEMORY.id), client)
        val text = "字".repeat(419) + "𠮷" + "😊".repeat(255)
        translator.translate(text, "en").getOrThrow()
        assertEquals(text, calls.joinToString(""))
        assertTrue(calls.all { it.length <= 420 && it.toByteArray().size <= 500 })
    }

    @Test fun cachedAndBrowserRequestsEndAtCompleteCharacters() = runTest {
        val calls = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            calls += (request.body as FormBody).value(0)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""[[["ok"]]]""".toResponseBody()).build()
        }.build()
        val translator = TextTranslator(client = client)
        val prefix = "A".repeat(4_999)
        translator.translate(prefix + "😊A", "ja").getOrThrow()
        translator.translate(prefix + "😊B", "ja").getOrThrow()
        assertEquals(listOf(prefix), calls)
        val caption = "A".repeat(1_999)
        assertEquals(caption, TextTranslator.webTranslateUrl(caption + "𠮷B").toHttpUrl().queryParameter("text"))
    }

    @Test fun credentialedErrorsDoNotExposeReplyDetailsDuringATest() = runTest {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val (code, data) = when {
                request.url.encodedPath.endsWith("/auth") -> 200 to "token"
                request.url.host.contains("microsoft") -> 429 to """{"error":{"message":"private text"}}"""
                else -> 200 to """{"error":"private text"}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("reply")
                .body(data.toResponseBody()).build()
        }.build()
        val translator = TextTranslator(client = client)
        assertEquals("HTTP 429", translator.testTranslation(TranslationSettings(provider = "microsoft"), "test").errorMessage)
        val draft = TranslationSettings(provider = "libre_translate", libreApiKey = "fixture")
        val failed = translator.testTranslation(draft, "test")
        assertFalse(failed.isSuccess)
        assertNull(failed.errorMessage)
        assertEquals(TranslationFailure.SERVICE, failed.failure)
    }

    @Test fun exceptionsDoNotExposePrivateRequestDetailsDuringATest() = runTest {
        val client = OkHttpClient.Builder().addInterceptor {
            throw java.io.IOException("private endpoint and text")
        }.build()
        val failed = TextTranslator(client = client).testTranslation(TranslationSettings(), "test")
        assertFalse(failed.isSuccess)
        assertNull(failed.errorMessage)
        assertEquals(TranslationFailure.SERVICE, failed.failure)
    }

    @Test fun oldNullPresetsKeepOtherSettingsAndTheLastNamedPresetWins() {
        val saved = TranslationSettings.fromJson(
            """{"provider":"custom_llm","targetLanguage":"ja","llmPresets":[
              {"name":" Demo ","baseUrl":"https://one.invalid","model":"first"},null,
              {"name":"local","baseUrl":"http://127.0.0.1:11434/v1"},
              {"name":"DEMO","baseUrl":"https://two.invalid","model":"last"}]}""",
        )
        assertEquals("ja", saved.targetLanguage)
        assertEquals(listOf("local", "DEMO"), saved.llmPresets.map { it.name })
        assertEquals("last", saved.llmPresets.last().model)
        assertEquals(saved, TranslationSettings.fromJson(TranslationSettings.toJson(saved)))
    }

    @Test fun credentialedFailuresNeverEchoServiceTextInSettings() = runTest {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).code(403).protocol(Protocol.HTTP_1_1)
                .message("denied")
                .body("""{"error":{"message":"fake-secret"}}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val translator = TextTranslator(client = http)
        val draft = TranslationSettings(provider = "custom_llm", llmBaseUrl = "https://model.invalid", llmApiKey = "fake-secret")
        assertEquals("HTTP 403", translator.fetchLlmModels(draft.llmBaseUrl, draft.llmApiKey).exceptionOrNull()?.message)
        assertEquals("HTTP 403", translator.testTranslation(draft, "hello").errorMessage)
    }

    @Test fun endpointPathsNeverMoveIntoQueriesAndDoNotContainLoginFields() {
        val base = "https://model.invalid/compat/v1?version=1"
        assertEquals("https://model.invalid/compat/v1/chat/completions?version=1", TranslationSettings.resolveLlmUrl(base))
        assertEquals("https://model.invalid/compat/v1/models?version=1", TranslationSettings.resolveLlmModelsUrl(base))
        assertEquals("https://model.invalid/compat/v1/translate?version=1", TranslationSettings.resolveLibreUrl(base))
        assertEquals(base, TranslationSettings.resolveLlmUrl("$base#"))
        assertNull(TranslationSettings.resolveLlmUrl("https://user@model.invalid/v1"))
        assertNull(TranslationSettings.resolveLlmModelsUrl("https://model.invalid/v1#wrong"))
        assertNull(TranslationSettings.resolveLibreUrl("https://model.invalid/\npath"))
    }


    @Test
    fun `parsers handle google microsoft mymemory libre and llm payloads`() {
        assertEquals(
            "你好，世界。第二句。",
            TextTranslator.parseGoogleTranslateJson("""[[["你好，世界。","Hello",null,null,1],["第二句。","Two",null,null,1]],null,"en"]"""),
        )
        assertNull(TextTranslator.parseGoogleTranslateJson("not json"))
        assertNull(TextTranslator.parseGoogleTranslateJson("[]"))

        assertEquals(
            "你好世界",
            TextTranslator.parseMicrosoftTranslateJson("""[{"translations":[{"text":"你好世界","to":"zh-Hans"}]}]"""),
        )
        assertEquals(
            "Rock & Roll's",
            TextTranslator.parseMyMemoryJson("""{"responseData":{"translatedText":"Rock &amp; Roll&#39;s"},"responseStatus":200}"""),
        )
        assertTrue(runCatching {
            TextTranslator.parseMyMemoryJson("""{"responseStatus":403,"responseDetails":"LIMIT"}""")
        }.isFailure)

        assertEquals("你好", TextTranslator.parseLibreTranslateJson("""{"translatedText":"你好"}"""))
        assertEquals("翻译结果", TextTranslator.parseLlmTranslateJson("""{"choices":[{"message":{"content":"<think>x</think>\n翻译结果"}}]}"""))
        assertEquals("AB", TextTranslator.parseLlmTranslateJson("""{"choices":[{"message":{"content":[{"type":"text","text":"A"},{"type":"text","text":"B"}]}}]}"""))
        assertEquals("Invalid key", TextTranslator.extractErrorMessage("""{"error":{"message":"Invalid key"}}"""))
    }

    @Test
    fun `url resolution validation and language helpers work`() {
        assertEquals("https://api.openai.com/v1/chat/completions", TranslationSettings.resolveLlmUrl("https://api.openai.com"))
        assertEquals("https://api.openai.com/v1/chat/completions", TranslationSettings.resolveLlmUrl("https://api.openai.com/v1/"))
        assertEquals("https://api.deepseek.com/v1/chat/completions", TranslationSettings.resolveLlmUrl("https://api.deepseek.com/v1/chat/completions"))
        assertEquals("https://example.com/custom", TranslationSettings.resolveLlmUrl("https://example.com/custom#"))
        assertNull(TranslationSettings.resolveLlmUrl("ftp://bad"))
        assertEquals("https://api.openai.com/v1/models", TranslationSettings.resolveLlmModelsUrl("https://api.openai.com"))
        assertEquals("https://api.openai.com/v1/models", TranslationSettings.resolveLlmModelsUrl("https://api.openai.com/v1/chat/completions"))
        assertEquals("https://generativelanguage.googleapis.com/v1beta/openai/models", TranslationSettings.resolveLlmModelsUrl("https://generativelanguage.googleapis.com/v1beta/openai"))
        assertEquals(listOf("deepseek-chat", "gpt-4o-mini"), TextTranslator.parseLlmModelsJson("""{"data":[{"id":"gpt-4o-mini"},{"id":"deepseek-chat"},{"id":"gpt-4o-mini"}]}"""))
        assertEquals(listOf("qwen2.5:7b"), TextTranslator.parseLlmModelsJson("""{"models":[{"name":"qwen2.5:7b"}]}"""))
        assertEquals("https://libre.example.com/translate", TranslationSettings.resolveLibreUrl("https://libre.example.com/"))

        val partial = TranslationSettings.fromJson("""{"provider":"custom_llm"}""")
        assertEquals(TranslationProvider.CUSTOM_LLM, partial.providerEnum)
        assertEquals("", partial.llmApiKey)
        assertTrue(partial.copy(llmModel = "").validate().isFailure)
        assertTrue(partial.copy(llmBaseUrl = "http://127.0.0.1:11434/v1", llmModel = "qwen2.5:7b").validate().isSuccess)

        assertEquals("zh-CN", TextTranslator.targetLangForLocale(Locale.SIMPLIFIED_CHINESE))
        assertEquals("zh-TW", TextTranslator.targetLangForLocale(Locale.TRADITIONAL_CHINESE))
        assertEquals("en", TextTranslator.targetLangForLocale(Locale.US))
        assertTrue(TextTranslator.webTranslateUrl("こんにちは", "zh-CN").startsWith("https://translate.google.com/?sl=auto&tl=zh-CN&text="))
        assertEquals("ja", TextTranslator.detectSourceLangForMyMemory("こんにちは", "zh-CN"))
        assertEquals(listOf("a\nb", "c\nd"), TextTranslator.splitTextIntoChunks("a\nb\nc\nd", 4))
    }

    @Test
    fun `translate caches results retries expired microsoft token and isolates draft tests`() = runTest {
        var msAuthCalls = 0
        var msTranslateCalls = 0
        var lastLlmAuth: String? = null
        val jsonType = "application/json; charset=utf-8".toMediaType()
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                val (code, body) = when {
                    url.startsWith("https://edge.microsoft.com/translate/auth") -> 200 to "tok-${++msAuthCalls}"
                    url.startsWith("https://api-edge.cognitive.microsofttranslator.com/translate") ->
                        if (++msTranslateCalls == 1) 401 to """{"error":"expired"}""" else 200 to """[{"translations":[{"text":"微软译文"}]}]"""
                    url == "https://api.example.com/v1/chat/completions" -> {
                        lastLlmAuth = req.header("Authorization")
                        200 to """{"choices":[{"message":{"content":"LLM 译文"}}]}"""
                    }
                    url == "https://api.example.com/v1/models" -> {
                        lastLlmAuth = req.header("Authorization")
                        200 to """{"data":[{"id":"m-2"},{"id":"m-1"}]}"""
                    }
                    else -> 404 to "{}"
                }
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("OK")
                    .body(body.toResponseBody(jsonType)).build()
            }
            .build()

        var persisted: TranslationSettings? = null
        val translator = TextTranslator(
            initialSettings = TranslationSettings(provider = TranslationProvider.MICROSOFT.id, targetLanguage = "zh-CN"),
            client = mockClient,
            persistSettings = { persisted = it },
        )

        assertEquals("微软译文", translator.translate("テスト").getOrThrow())
        assertEquals(2, msAuthCalls)
        assertEquals("微软译文", translator.translate("テスト").getOrThrow())
        assertEquals(2, msTranslateCalls)

        val llmDraft = TranslationSettings(
            provider = TranslationProvider.CUSTOM_LLM.id,
            targetLanguage = "zh-CN",
            llmBaseUrl = "https://api.example.com/v1",
            llmApiKey = "sk-test",
            llmModel = "test-model",
        )
        val probe = translator.testTranslation(llmDraft, "テスト")
        assertTrue(probe.isSuccess)
        assertEquals("LLM 译文", probe.translatedText)
        assertEquals("Bearer sk-test", lastLlmAuth)
        assertEquals(TranslationProvider.MICROSOFT, translator.settings.value.providerEnum)

        translator.applySettings(llmDraft)
        assertEquals(llmDraft, persisted)
        assertEquals("LLM 译文", translator.translate("テスト").getOrThrow())
        val invalid = translator.testTranslation(llmDraft.copy(llmModel = ""), "テスト")
        assertFalse(invalid.isSuccess)
        assertEquals(TranslationFailure.SETTINGS, invalid.failure)

        // 预设保存、覆盖、删除与拉取模型
        val preset = LlmPreset("MyLLM", "https://api.example.com/v1", "sk-test", "m-1", "")
        translator.saveLlmPreset(preset)
        assertEquals(listOf(preset), translator.settings.value.llmPresets)
        translator.applySettings(TranslationSettings()) // 切换配置不丢失已保存预设
        assertEquals(listOf(preset), translator.settings.value.llmPresets)
        translator.deleteLlmPreset("MyLLM")
        assertTrue(translator.settings.value.llmPresets.isEmpty())

        assertEquals(listOf("m-1", "m-2"), translator.fetchLlmModels("https://api.example.com/v1", "sk-test").getOrThrow())
    }
}
