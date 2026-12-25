package com.pixiv.reader.core.common.parse

enum class BackStep { POP, CLOSE_SEARCH, HOME, EXIT_GUEST, STAY }

// 弹窗和双栏内的返回先由宿主分派。这里仅处理仍未消费的页面及主导航返回。
fun backStep(
    canPop: Boolean,
    search: Boolean = false,
    searchFromPage: Boolean = false,
    home: Boolean = false,
    guest: Boolean = false,
): BackStep = when {
    search && !(searchFromPage && canPop) -> BackStep.CLOSE_SEARCH
    canPop -> BackStep.POP
    guest -> BackStep.EXIT_GUEST
    home -> BackStep.HOME
    else -> BackStep.STAY
}

enum class BookStep { OPEN, RETURN, REPLACE, STAY }

fun bookStep(current: OpenTarget?, previous: OpenTarget?, target: OpenTarget): BookStep {
    if (current == target) return BookStep.STAY
    if (current is OpenTarget.Reader && target is OpenTarget.Reader) return BookStep.REPLACE
    if (previous == target && (
            current is OpenTarget.Reader && target is PixivLink && target.type == PixivLinkType.NOVEL ||
            target is OpenTarget.Reader && current is PixivLink && current.type == PixivLinkType.NOVEL
        )) return BookStep.RETURN
    return BookStep.OPEN
}
