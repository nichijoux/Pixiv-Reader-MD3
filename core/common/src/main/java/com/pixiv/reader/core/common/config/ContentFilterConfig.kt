package com.pixiv.reader.core.common.config

/** 全局内容过滤配置（安全模式隐藏 R-18、过滤 AI 生成作品）。 */
data class ContentFilterConfig(
    val hideR18: Boolean = false,
    val hideAi: Boolean = false,
) {
    val isActive: Boolean get() = hideR18 || hideAi

    fun acceptsWork(isR18: Boolean, isAi: Boolean): Boolean {
        if (hideR18 && isR18) return false
        if (hideAi && isAi) return false
        return true
    }
}
