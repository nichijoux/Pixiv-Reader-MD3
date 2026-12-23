package com.pixiv.reader.core.ui.component.text

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.network.translate.effectiveTargetLang

/** 由 Android 宿主负责浏览器跳转，切换配置后使用新的上下文。 */
@Composable
fun rememberCaptionTranslation(translator: TextTranslator): CaptionTranslation {
    val context = LocalContext.current
    return remember(context, translator) {
        CaptionTranslation(
            settings = translator.settings,
            language = { it.effectiveTargetLang() },
            translate = { text, language -> translator.translate(text, language) },
            openBrowser = { text, language ->
                runCatching {
                    val url = TextTranslator.webTranslateUrl(text, language)
                    context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                }
            },
        )
    }
}
