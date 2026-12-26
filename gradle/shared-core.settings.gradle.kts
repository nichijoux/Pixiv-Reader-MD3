// 仅登记两个正式入口共同编译的模块。允许的生产依赖由各自的 checkModuleDependencies 校验。
val sharedCore = mapOf(
    ":core:models" to emptySet<String>(),
    ":core:interaction" to setOf(":core:models"),
    ":core:labels" to emptySet(),
    ":core:components" to setOf(":core:models", ":core:labels"),
    ":core:readerui" to setOf(":core:components"),
    ":core:libraryui" to setOf(":core:components"),
    ":core:browseui" to setOf(":core:components", ":core:interaction"),
)
include(*sharedCore.keys.toTypedArray())
gradle.extra["sharedCore"] = sharedCore
gradle.extra["sharedUi"] = sharedCore.keys - setOf(":core:models", ":core:interaction", ":core:labels")
