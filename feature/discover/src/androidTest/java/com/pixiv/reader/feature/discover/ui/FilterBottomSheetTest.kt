package com.pixiv.reader.feature.discover.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.pixiv.reader.shared.SearchLangOption
import com.pixiv.reader.core.ui.R as UiR
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FilterBottomSheetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val applied = mutableListOf<SearchFilters>()

    private fun show(
        type: SearchType,
        filters: SearchFilters = SearchFilters(),
        hasQuery: Boolean = true,
        premium: Boolean = false,
    ) {
        var visible by mutableStateOf(true)
        compose.setContent {
            PixivReaderTheme {
                if (visible) FilterBottomSheet(
                    filters = filters,
                    type = type,
                    hasQuery = hasQuery,
                    toolOptions = listOf("SAI"),
                    genreOptions = emptyList(),
                    langOptions = listOf(SearchLangOption("pt", "Português")),
                    isPremium = premium,
                    onDismiss = { visible = false },
                    onApply = { applied += it },
                )
            }
        }
    }

    private fun text(id: Int) = compose.onNodeWithText(compose.activity.getString(id))

    private fun option(id: Int) = option(compose.activity.getString(id))

    private fun option(label: String): SemanticsNodeInteraction {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label))
        return compose.onNodeWithText(label)
    }

    private fun assertClosedWith(vararg expected: SearchFilters) {
        text(R.string.filter_title_default).assertDoesNotExist()
        compose.runOnIdle { assertEquals(expected.toList(), applied) }
    }

    @Test fun backKeepsDraftAndResetOnlyAppliesOnConfirmation() {
        show(SearchType.ILLUST, hasQuery = false)
        text(R.string.filter_row_genre).assertDoesNotExist()
        text(R.string.filter_row_bookmark_premium).assertExists()
        text(R.string.filter_row_target).performScrollTo().performClick()
        option(R.string.filter_match_exact).performClick()
        text(R.string.filter_row_sort).performScrollTo().performClick()
        option(R.string.filter_popular).assertIsSelected()
        compose.onNodeWithContentDescription(compose.activity.getString(UiR.string.core_cd_back)).performClick()
        text(R.string.filter_match_exact).assertExists()
        val type = compose.activity.getString(R.string.search_type_illust)
        compose.onNodeWithText(compose.activity.getString(R.string.filter_active_summary, type, 1)).assertExists()
        text(R.string.filter_reset).performClick()
        text(R.string.filter_reset).assertIsNotEnabled()
        text(R.string.filter_match_partial).assertExists()
        compose.runOnIdle { assertEquals(0, applied.size) }
        text(R.string.filter_apply).performClick()
        assertClosedWith(SearchFilters())
    }

    @Test fun closeDiscardsPremiumIllustrationSort() {
        show(SearchType.ILLUST, premium = true)
        text(R.string.filter_row_sort).performScrollTo().performClick()
        option(R.string.filter_sort_male).performClick()
        text(R.string.filter_sort_male).assertExists()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.common_close)).performClick()
        assertClosedWith()
    }

    @Test fun novelSearchCommitsLanguageAndClearsSwitchWithoutLosingIllustrationTool() {
        show(SearchType.NOVEL, SearchFilters(tool = "SAI", isOriginalOnly = true))
        text(R.string.filter_row_content_type).assertDoesNotExist()
        text(R.string.filter_row_lang).performScrollTo().performClick()
        option("Português").performClick()
        text(R.string.filter_row_other).performScrollTo().performClick()
        text(R.string.filter_original_only).performScrollTo().performClick()
        text(R.string.common_confirm).performClick()
        compose.runOnIdle { assertEquals(0, applied.size) }
        text(R.string.search_action).performClick()
        assertClosedWith(SearchFilters(tool = "SAI", lang = "pt"))
    }

    @Test fun novelLengthRejectsReversedBoundsAndAppliesOnlyAfterSearch() {
        show(SearchType.NOVEL)
        text(R.string.filter_row_body_length).performScrollTo().performClick()
        option(R.string.filter_body_length_custom_char).performClick()
        text(R.string.common_confirm).assertIsNotEnabled()
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextReplacement("200")
        fields[1].performTextReplacement("100")
        text(R.string.common_confirm).assertIsNotEnabled()
        fields[1].performTextReplacement("300")
        text(R.string.common_confirm).performClick()
        compose.runOnIdle { assertEquals(0, applied.size) }
        text(R.string.search_action).performClick()
        assertClosedWith(SearchFilters(bodyLengthUnit = 0, bodyLengthMin = 200, bodyLengthMax = 300))
    }

    @Test fun illustrationToolSelectionPreservesNovelSwitches() {
        val filters = SearchFilters(isOriginalOnly = true, isReplaceableOnly = true)
        show(SearchType.ILLUST, filters)
        text(R.string.filter_row_other).performScrollTo().performClick()
        text(R.string.filter_row_tool).performScrollTo().performClick()
        option("SAI").performClick()
        text(R.string.common_confirm).performClick()
        text(R.string.search_action).performClick()
        assertClosedWith(filters.copy(tool = "SAI"))
    }
}
