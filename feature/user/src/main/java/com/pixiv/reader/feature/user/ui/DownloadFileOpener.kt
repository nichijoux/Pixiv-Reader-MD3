package com.pixiv.reader.feature.user.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.ExportFormat
import java.io.File

internal fun openWithSystemApp(context: Context, entry: DownloadEntryEntity): Boolean {
    val path = entry.localPath ?: return false
    // MediaStore uri（content://media/...）不含文件名，mime 用索引 format 字段推断
    val mime = ExportFormat.from(entry.format)?.mime
        ?: MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(path.substringAfterLast('.', "").lowercase()) ?: "*/*"
    val intent = Intent(Intent.ACTION_VIEW)
    if (path.startsWith("content://")) {
        intent.setDataAndType(Uri.parse(path), mime)
    } else {
        val file = File(path)
        if (!file.exists()) return false
        val uri = runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file) }.getOrNull() ?: return false
        intent.setDataAndType(uri, mime)
    }
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return runCatching { context.startActivity(intent) }.isSuccess
}
