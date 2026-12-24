package com.pixiv.reader.desktop

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** 只生成交给 jpackage 的副本，编译、运行和测试继续使用完整的依赖。 */
object DistributionLibraries {
    private const val icons = "androidx/compose/material/icons/"
    private val iconReference = Regex("""androidx[./]compose[./]material[./]icons[./][\w$./]+""")
    private val signature = Regex("""(?i)META-INF/(?:[^/]+\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)""")
    private val sqliteBinary = Regex("""org/sqlite/native/[^/]+/[^/]+/(?:lib)?sqlitejdbc\.(?:dll|so|dylib)""")
    private val jnaBinary = Regex("""com/sun/jna/[^/]+/(?:lib)?jnidispatch\.(?:dll|so|jnilib|a)""")

    @JvmStatic fun main(args: Array<String>) {
        val output = File(args[0])
        val windows = when (args[1]) {
            "windows" -> true
            "linux" -> false
            else -> error("不支持的目标系统 ${args[1]}")
        }
        val (core, extended, sqlite, jna) = args.slice(2..5).map(::File)
        val otherJars = args[6].split(File.pathSeparatorChar).map(::File)
        output.mkdirs()
        ZipFile(core).use { base ->
            ZipFile(extended).use { extra ->
                val libraries = listOf(base, extra)
                val used = usedIcons(libraries, otherJars + sqlite + jna)
                for (library in libraries) {
                    copyJar(library, output) { !it.startsWith(icons) || !it.endsWith(".class") || it in used }
                }
            }
        }
        val sqlitePath = if (windows) "Windows/x86_64/sqlitejdbc.dll" else "Linux/x86_64/libsqlitejdbc.so"
        val jnaPath = if (windows) "win32-x86-64/jnidispatch.dll" else "linux-x86-64/libjnidispatch.so"
        copyNative(sqlite, output, sqliteBinary, "org/sqlite/native/$sqlitePath")
        copyNative(jna, output, jnaBinary, "com/sun/jna/$jnaPath")
    }

    private fun usedIcons(libraries: List<ZipFile>, otherJars: List<File>): Set<String> {
        val used = mutableSetOf<String>()
        fun scan(jar: ZipFile, entry: ZipEntry) {
            // JVM 常量池中的类名和描述符使用 ASCII 子集，按原字节匹配完整包名，也覆盖反射字面量。
            val text = jar.getInputStream(entry).use { it.readBytes().toString(Charsets.ISO_8859_1) }
            for (match in iconReference.findAll(text)) {
                val name = match.value.removeSuffix(".class").replace('.', '/') + ".class"
                if (used.add(name)) {
                    for (library in libraries) library.getEntry(name)?.let { scan(library, it) }
                }
            }
        }
        for (file in otherJars) {
            ZipFile(file).use { jar ->
                for (entry in jar.entries()) if (entry.name.endsWith(".class")) scan(jar, entry)
            }
        }
        return used
    }

    private fun copyNative(file: File, output: File, binary: Regex, target: String) {
        ZipFile(file).use { jar ->
            check((jar.getEntry(target)?.size ?: 0) > 0) { "${file.name} 缺少有效的 $target" }
            copyJar(jar, output) { it == target || !binary.matches(it) }
        }
    }

    private fun copyJar(jar: ZipFile, output: File, keep: (String) -> Boolean) {
        val source = File(jar.name)
        val entries = jar.entries().asSequence().toList()
        check(entries.none { signature.matches(it.name) }) { "不能裁剪已签名的 ${source.name}" }
        check(entries.distinctBy { it.name }.size == entries.size) { "${source.name} 包含重复条目" }
        ZipOutputStream(output.resolve(source.name).outputStream().buffered()).use { zip ->
            for (entry in entries) {
                if (!keep(entry.name)) continue
                zip.putNextEntry(ZipEntry(entry).apply { if (method == ZipEntry.DEFLATED) compressedSize = -1 })
                jar.getInputStream(entry).use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
}
