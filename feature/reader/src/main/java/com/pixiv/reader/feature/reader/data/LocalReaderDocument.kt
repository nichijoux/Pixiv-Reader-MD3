package com.pixiv.reader.feature.reader.data

import kotlinx.coroutines.ensureActive
import android.content.Context
import android.net.Uri
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.parser.EpubNovelParser
import com.pixiv.reader.core.novel.parser.MarkdownNovelParser
import com.pixiv.reader.core.novel.parser.TxtNovelParser
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun loadLocalDocument(context: Context, entry: DownloadEntryEntity): NovelDocument? =
    withContext(Dispatchers.IO) {
        val path = entry.localPath ?: return@withContext null
        val uri = Uri.parse(path).takeIf { it.scheme == "content" }
        val file = if (uri == null) File(path).takeIf(File::isFile) ?: return@withContext null else null
        try {
            when (ExportFormat.from(entry.format)) {
                ExportFormat.EPUB -> {
                    val check = { ensureActive() }
                    val source = file ?: context.cacheEpub(requireNotNull(uri), Long.MAX_VALUE, check)
                    try {
                        EpubNovelParser.parse(source, checkActive = check)
                    } finally {
                        if (file == null) source.delete()
                    }
                }
                ExportFormat.TXT, ExportFormat.MARKDOWN -> {
                    val text = if (file != null) file.readText() else {
                        uri ?: return@withContext null
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: return@withContext null
                    }
                    if (entry.format == DownloadEntryEntity.FORMAT_MARKDOWN) MarkdownNovelParser.parse(text)
                    else TxtNovelParser.parse(text)
                }
                else -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
