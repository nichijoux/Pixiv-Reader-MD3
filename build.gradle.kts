// 顶层构建文件：声明插件版本，模块各自 apply
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

// 在配置阶段只读取声明的项目依赖，检查架构时无需解析外部构件。
val checkModuleDependencies = tasks.register("checkModuleDependencies") {
    group = "verification"
    description = "检查模块依赖方向与循环依赖"
    // Android 测试配置会自动依赖自身的主产物，只检查生产配置。
    val production = Regex("(debug|release)?(api|implementation|compileOnly|runtimeOnly)", RegexOption.IGNORE_CASE)
    val graph = rootProject.subprojects.associate { module ->
        module.path to module.configurations
            .filter { production.matches(it.name) }
            .flatMap { it.dependencies.withType<ProjectDependency>() }
            .map { it.path }
            .distinct()
    }
    doLast {
        val checked = mutableSetOf<String>()
        val stack = mutableListOf<String>()
        fun visit(source: String) {
            check(source !in stack) { "循环依赖 ${(stack + source).joinToString(" → ")}" }
            if (!checked.add(source)) return
            stack.add(source)
            for (target in graph.getValue(source)) {
                val allowed = when {
                    source == ":app" -> true
                    source.startsWith(":feature:") -> target.startsWith(":core:")
                    source.startsWith(":core:") -> target.startsWith(":core:") || target.startsWith(":lib:")
                    else -> target.startsWith(":lib:")
                }
                check(allowed) { "禁止模块依赖 $source → $target" }
                visit(target)
            }
            stack.removeAt(stack.lastIndex)
        }
        graph.keys.forEach(::visit)
        logger.lifecycle("模块依赖检查通过，共 ${graph.values.sumOf { it.size }} 条项目依赖")
    }
}

project(":app").tasks.matching { it.name == "check" }.configureEach {
    dependsOn(checkModuleDependencies)
}
