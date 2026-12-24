package com.pixiv.reader.desktop

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.PersonOff
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class DistributionLibrariesTest {
    @get:Rule val folder = TemporaryFolder()

    private class Usage {
        val icons = listOf(
            Icons.Filled.PersonOff, Icons.Outlined.PersonOff, Icons.AutoMirrored.Filled.Article, Icons.Filled.Settings,
        )
        val reflected = Class.forName("androidx.compose.material.icons.filled.FolderOpenKt")
    }

    private fun library(type: String) =
        File(Class.forName(type, false, javaClass.classLoader).protectionDomain.codeSource.location.toURI())

    private val core = library("androidx.compose.material.icons.Icons")
    private val extended = library("androidx.compose.material.icons.filled.PersonOffKt")
    private val sqlite = library("org.sqlite.JDBC")
    private val jna = library("com.sun.jna.Native")

    private fun jar(entry: String, data: ByteArray): File = folder.newFile().apply {
        ZipOutputStream(outputStream()).use {
            it.putNextEntry(ZipEntry(entry))
            it.write(data)
        }
    }

    private fun trim(platform: String, database: File = sqlite, iconLibrary: File = extended): File {
        val output = folder.newFolder()
        val name = Usage::class.java.name.replace('.', '/') + ".class"
        val app = jar(name, requireNotNull(javaClass.getResourceAsStream("/$name")).use { it.readBytes() })
        DistributionLibraries.main(arrayOf(output.path, platform, core.path, iconLibrary.path, database.path, jna.path, app.path))
        return output
    }

    private fun File.entries() = ZipFile(this).use { jar ->
        jar.entries().asSequence().filterNot { it.isDirectory }.associate { it.name to it.crc }
    }

    @Test fun retainsReferencedStylesAndTheirCoreDependencies() {
        val output = trim("windows")
        val prefix = "androidx/compose/material/icons/"
        val classes = output.resolve(extended.name).entries().keys.filter { it.endsWith(".class") }
        assertEquals(
            setOf("filled/PersonOffKt", "outlined/PersonOffKt", "automirrored/filled/ArticleKt", "filled/FolderOpenKt"),
            classes.map { it.removePrefix(prefix).removeSuffix(".class") }.toSet(),
        )
        val base = output.resolve(core.name).entries()
        assertTrue("${prefix}filled/SettingsKt.class" in base)
        assertTrue("${prefix}IconsKt.class" in base)
        assertTrue("${prefix}Icons\$AutoMirrored\$Filled.class" in base)
        assertFalse("${prefix}outlined/SettingsKt.class" in base)
    }

    @Test fun retainsOnlyHostBinariesAndPreservesClassesServicesAndLicenses() {
        val extensions = setOf("dll", "so", "dylib", "a", "jnilib")
        for (platform in listOf("windows", "linux")) {
            val output = trim(platform)
            val windows = platform == "windows"
            val db = if (windows) "Windows/x86_64/sqlitejdbc.dll" else "Linux/x86_64/libsqlitejdbc.so"
            val dispatch = if (windows) "win32-x86-64/jnidispatch.dll" else "linux-x86-64/libjnidispatch.so"
            val binaries = setOf("org/sqlite/native/$db", "com/sun/jna/$dispatch")
            for (source in listOf(sqlite, jna)) {
                val expected = source.entries().filterKeys {
                    it in binaries || it.substringAfterLast('.') !in extensions
                }
                assertEquals(expected, output.resolve(source.name).entries())
            }
        }
    }

    @Test fun rejectsSignedLibrariesAndMissingTargets() {
        val wrongArch = jar("org/sqlite/native/Windows/x86/sqlitejdbc.dll", byteArrayOf(1))
        val error = assertThrows(IllegalStateException::class.java) { trim("windows", database = wrongArch) }
        assertTrue(error.message.orEmpty().contains("sqlitejdbc.dll"))
        val signedIcons = jar("META-INF/TEST.RSA", byteArrayOf(1))
        val signature = assertThrows(IllegalStateException::class.java) { trim("linux", iconLibrary = signedIcons) }
        assertTrue(signature.message.orEmpty().contains("签名"))
    }
}
