package com.pixiv.reader.core.ui.component.input

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseHistoryListTest {
    @Test fun collapsedRowUsesFirstTopLevelHeadingNotGenericSectionName() {
        val notes = "### 新增\r\n\r\n- **本地 `JSON` 备份**：可恢复设置。\r\n- 另一项"
        assertEquals("本地 JSON 备份", releaseHeadline(notes))
    }

    @Test fun olderBulletsRemainReadableAndNoTitleIsInvented() {
        assertEquals("修复分页", releaseHeadline("### 修复\n- 修复分页"))
        assertEquals("", releaseHeadline("### 新增\n  - 嵌套内容"))
    }
}
