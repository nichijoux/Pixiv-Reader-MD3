import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.InstrumentationParameters
import com.android.build.api.instrumentation.InstrumentationScope
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.HostTestBuilder
import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import javax.inject.Inject

class PdfAssetsPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val android = project.extensions.getByType(ApplicationAndroidComponentsExtension::class.java)
        android.onVariants(android.selector().all()) { variant ->
            val pack = project.tasks.register("pack${variant.name.replaceFirstChar(Char::uppercase)}PdfAssets", PackPdfAssets::class.java)
            variant.artifacts.use(pack).wiredWithDirectories(PackPdfAssets::source, PackPdfAssets::output)
                .toTransform(SingleArtifact.ASSETS)
            variant.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.sources?.resources
                ?.addGeneratedSourceDirectory(pack, PackPdfAssets::output)
            variant.instrumentation.transformClassesWith(PdfAssetVisitor::class.java, InstrumentationScope.ALL) {}
        }
    }
}

@CacheableTask
abstract class PackPdfAssets : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val source: DirectoryProperty
    @get:OutputDirectory abstract val output: DirectoryProperty
    @get:Inject abstract val files: FileSystemOperations

    @TaskAction
    fun pack() {
        val path = "com/tom_roush/fontbox/resources/cmap"
        val maps = source.get().dir(path).asFile.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
        // 嵌入 TrueType 使用 Identity 编码，正常导出不应打开压缩包。
        val direct = setOf("Identity-H", "Identity-V")
        check(maps.map { it.name }.containsAll(direct)) { "PDFBox 字符映射目录已变更" }
        val packed = maps.filterNot { it.name in direct }
        val font = "pdf_fonts/DroidSansFallbackFull"
        files.sync { spec ->
            spec.from(source)
            spec.into(output)
            spec.exclude(packed.map { "$path/${it.name}" })
            spec.exclude("$font.ttf")
        }
        packFont(font)
        val options = LZMA2Options(6).apply { dictSize = 1024 * 1024 }
        val archive = output.get().file("$path/maps.xz").asFile
        DataOutputStream(XZOutputStream(archive.outputStream().buffered(), options)).use { out ->
            out.writeInt(packed.size)
            for (map in packed) {
                out.writeUTF(map.name)
                out.writeInt(Math.toIntExact(map.length()))
                map.inputStream().use { it.copyTo(out) }
            }
        }
    }

    private fun packFont(font: String) {
        val bytes = source.get().file("$font.ttf").asFile.readBytes()
        val table = ByteBuffer.wrap(bytes)
        val loca = (0 until table.getShort(4).toInt()).map { 12 + it * 16 }
            .single { table.getInt(it) == 0x6c6f6361 } // loca
        val start = table.getInt(loca + 8)
        val end = Math.addExact(start, table.getInt(loca + 12))
        require(start >= 0 && end in start + 4..bytes.size)
        // 同一字节位置的相邻偏移量差值更适合 APK 的 Deflate，保留原表长度和字形数据。
        for (i in end - 1 downTo start + 4) bytes[i] = (bytes[i] - bytes[i - 4]).toByte()
        DataOutputStream(output.get().file("$font.delta").asFile.outputStream().buffered()).use { out ->
            out.writeInt(start)
            out.writeInt(end)
            out.write(bytes)
        }
    }
}

// PDFBox 2.0.27 的资源入口固定调用 AssetManager.open，没有可注册的资源提供器。
// 仅替换这个调用，保持参数栈与返回值一致。入口变更时中止构建，避免生成缺资源的包。
abstract class PdfAssetVisitor : AsmClassVisitorFactory<InstrumentationParameters.None> {
    override fun isInstrumentable(classData: ClassData) =
        classData.className == "com.tom_roush.pdfbox.android.PDFBoxResourceLoader"

    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor) =
        object : ClassVisitor(Opcodes.ASM9, nextClassVisitor) {
            private var replaced = 0

            override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor {
                val next = super.visitMethod(access, name, descriptor, signature, exceptions)
                if (name != "getStream") return next
                return object : MethodVisitor(Opcodes.ASM9, next) {
                    override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean) {
                        if (opcode == Opcodes.INVOKEVIRTUAL && owner == "android/content/res/AssetManager" &&
                            name == "open" && descriptor == "(Ljava/lang/String;)Ljava/io/InputStream;") {
                            replaced++
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "com/pixiv/reader/app/PdfAssets", "open",
                                "(Landroid/content/res/AssetManager;Ljava/lang/String;)Ljava/io/InputStream;", false)
                        } else super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
                    }
                }
            }

            override fun visitEnd() {
                check(replaced == 1) { "PDFBox 资源入口已变更" }
                super.visitEnd()
            }
        }
}
