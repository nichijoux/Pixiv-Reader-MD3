package com.pixiv.reader.core.download

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.pixiv.reader.core.common.download.completeFile
import com.pixiv.reader.core.common.download.publishAvailable
import com.pixiv.reader.core.common.download.publishOrRollback
import java.io.File
import java.io.OutputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardOpenOption

@RequiresApi(Build.VERSION_CODES.Q)
fun ContentResolver.publishMedia(
    collection: Uri,
    name: String,
    mime: String,
    relativePath: String,
    size: Long,
    active: () -> Unit,
    record: (Uri) -> Unit,
    write: (OutputStream) -> Unit,
    creationFailure: () -> String = { "Cannot create pending gallery entry" },
    writeFailure: () -> String = { "Cannot write pending gallery entry" },
): Uri {
    active()
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    return publishPending(
        create = { checkNotNull(insert(collection, values), creationFailure) },
        write = { pending ->
            checkNotNull(openOutputStream(pending), writeFailure).use(write)
            checkPublishedSize(pending, size)
            active()
            // 先写回执，发布成功后即使索引中断也只需复核该 URI。
            record(pending)
        },
        publish = { finishPublication(it, active) },
        discard = { delete(it, "${MediaStore.MediaColumns.IS_PENDING}=1", null) },
    )
}

internal fun <T : Any> publishPending(
    create: () -> T?,
    write: (T) -> Unit,
    publish: (T) -> Int,
    discard: (T) -> Unit,
): T {
    val pending = checkNotNull(create())
    return publishOrRollback(
        publish = {
            write(pending)
            check(publish(pending) == 1)
            pending
        },
        rollback = { discard(pending) },
    )
}

fun writePrivateExport(
    dir: File,
    name: String,
    id: Long? = null,
    record: (File) -> Unit = {},
    reuse: (File) -> Boolean = { false },
    active: () -> Unit = {},
    write: (OutputStream) -> Unit,
): File = publishAvailable(name, id) { candidate ->
    active()
    val target = File(dir, candidate)
    val stream = try {
        Files.newOutputStream(target.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
    } catch (_: FileAlreadyExistsException) {
        return@publishAvailable target.takeIf(reuse)
    }
    publishOrRollback(
        publish = {
            stream.use(write)
            check(completeFile(target.length()))
            active()
            record(target)
            target
        },
        rollback = { target.delete() },
    )
} ?: error("No free filename")

fun File.copyExport(output: OutputStream, expected: Long, active: () -> Unit) {
    val copied = inputStream().use { input ->
        input.readChunks(active) { bytes, count, _ -> output.write(bytes, 0, count) }
    }
    check(completeFile(copied, expected)) { "Incomplete export" }
    active()
}
