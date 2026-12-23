package com.pixiv.reader.desktop

import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.shared.*
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path

/** 只允许运行在命名隔离目录。用安装目录内的业务库验证桌面升级和卸载后的数据。 */
object UpgradeHostCheck {
    @JvmStatic fun main(args: Array<String>) = runBlocking {
        val dir = dataDirectory().toAbsolutePath().normalize()
        val testHome = Path.of(requireNotNull(System.getenv("PIXIV_READER_TEST_HOME"))).toRealPath()
        check(testHome.fileName.toString().startsWith("pixiv-upgrade-"))
        check(dir.parent.toRealPath() == testHome && !Files.isSymbolicLink(dir))
        val mode = args.single()
        check(mode in setOf("seed", "upgrade", "reinstall"))
        val book = Work(42, Kind.NOVEL, "桌面升级测试", Creator(987, "Fixture"))
        val local = testHome.resolve("book.epub").toString()
        val key = DownloadKey("novel", 42, "epub")
        val download = Download(key, book, 101, "cancelled", .5f)
        if (mode == "seed") {
            check(!Files.exists(dir))
            DesktopLibrary(dir, 101).use { store ->
                store.save(Preferences(language = "ja", readerSize = 19))
                store.remember(book)
                store.remember(book, later = true)
                store.savePosition(42, "", 127, "online")
                store.savePosition(42, local, 311, "local")
                store.put(download)
            }
        }
        DesktopLibrary(dir, 101).use { store ->
            check(store.preferences.value.let { it.language == "ja" && it.readerSize == 19 })
            check(store.list(Query(Feed.HISTORY), null).items.single() == book)
            check(store.isLater(book))
            check(store.position(42, "") == if (mode == "reinstall") 503 else 127)
            check(store.position(42, local) == 311)
            check(store.queue().single() == download)
            if (mode == "upgrade") store.savePosition(42, "", 503, "online")
        }
        DesktopLibrary(dir, 102).use { other ->
            check(other.list(Query(Feed.HISTORY), null).items.isEmpty())
            check(other.position(42, "") == 0)
            check(other.queue().isEmpty())
        }
        println("Data check passed in phase $mode")
    }
}
