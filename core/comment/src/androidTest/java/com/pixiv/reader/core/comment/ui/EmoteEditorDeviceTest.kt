package com.pixiv.reader.core.comment.ui

import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.SuccessResult
import com.pixiv.api.model.Comment
import com.pixiv.api.model.User
import com.pixiv.reader.core.comment.data.EmoteSegment
import com.pixiv.reader.core.comment.state.AndroidCommentData
import com.pixiv.reader.core.interaction.CommentComposer
import com.pixiv.reader.core.interaction.CommentDrafts
import com.pixiv.reader.core.interaction.InteractionVersion
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class EmoteEditorDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun nativeMentionAndEmoteRoundTripThroughSharedDraft() {
        val drafts = CommentDrafts { InteractionVersion(1, 1) }
        val composer = CommentComposer("illust:10", AndroidCommentData, drafts)
        val handle = EmoteFieldHandle()
        val editor = ImageLoader.Builder(compose.activity).components {
            // 一律使用内存占位图，设备测试不请求表情 CDN。
            add(Interceptor { chain -> SuccessResult(ColorDrawable(), chain.request, DataSource.MEMORY) })
        }.build()
        Coil.setImageLoader(editor)
        try {
            compose.setContent {
                val target by composer.target.collectAsState()
                val text by composer.draft.collectAsState("")
                PixivReaderTheme(dynamicColor = false) {
                    EmoteCommentField(text, composer::edit, "", handle = handle, mentionName = target.reply?.user?.name)
                }
            }
            compose.runOnIdle {
                composer.edit("未发主评论")
                composer.replyTo(Comment(id = 73, user = User(id = 7, name = "星 野")), 70)
            }
            compose.runOnIdle {
                val edit = requireNotNull(handle.view)
                assertEquals(listOf(EmoteSegment.Mention("星 野")), edit.text.toSegments())
                composer.edit(requireNotNull(handle.insertEmote("star")))
                edit.text.append("晚安")
            }
            compose.runOnIdle {
                val edit = requireNotNull(handle.view)
                assertEquals("@星 野 (star)晚安", drafts.read("comment:illust:10:73"))
                assertEquals("@星 野 (star)晚安", edit.text.toDraftText())
                assertEquals(4, edit.length())
                edit.text.delete(1, 2)
                assertEquals("@星 野 晚安", drafts.read("comment:illust:10:73"))
                edit.text.clear()
            }
            compose.runOnIdle {
                assertNull(composer.target.value.reply)
                assertEquals("未发主评论", requireNotNull(handle.view).text.toDraftText())
            }
        } finally {
            Coil.reset()
            editor.shutdown()
        }
    }
}
