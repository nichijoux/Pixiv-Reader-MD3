package com.pixiv.reader.core.datastore

import com.pixiv.reader.core.common.config.ReaderEdit
import com.pixiv.reader.core.common.config.ReaderTypography
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.pixiv.reader.core.common.config.IllustDisplayConfig
import org.junit.Assert.*
import org.junit.Test

class BrowsePreferencesTest {
    @Test fun readerEditDoesNotRewriteClampedFieldsButResetClearsOverrides() {
        val raw = PreferencesBackupSnapshot(readerFontSize = 17.5f, readerLineSpacing = 2f, readerTheme = 2)
        val state = raw.readerSettings(1f, false, legacyLineHeight = true)
        val tap = ReaderUpdate(state) { it.copy(volumeKeyPaging = true) }
        assertEquals(PreferencesBackupSnapshot(viewerVolumeKeyPaging = true), tap.changes)
        val reset = ReaderUpdate(state, ReaderEdit.ResetTypography)
        assertEquals(ReaderTypography.LINE, reset.changes.readerLineSpacing)
        assertEquals(ReaderTypography.SIZE.toFloat(), reset.changes.readerFontSize)
        assertNull(reset.changes.readerTheme)
        assertNull(reset.changes.viewerVolumeKeyPaging)
    }

    @Test fun androidDefaultsAndRotationPreserveTheTwoColumnKeys() {
        val prefs = mutablePreferencesOf()
        fun display() = SettingsSnapshot(prefs.imageFields()).display
        assertEquals(IllustDisplayConfig(), display())
        val portrait = intPreferencesKey("waterfall_columns_portrait")
        val landscape = intPreferencesKey("waterfall_columns_landscape")
        prefs[landscape] = 5
        assertNull(display().resolvedColumns(false))
        prefs[portrait] = 2
        prefs[intPreferencesKey("detail_image_quality")] = 1
        prefs[intPreferencesKey("thumb_image_quality")] = 1
        prefs[booleanPreferencesKey("double_tap_bookmark")] = false
        prefs[KEY_ILLUST_COMPACT_CARD] = true
        val before = display()
        prefs[KEY_APP_LANGUAGE] = "ja"
        prefs[KEY_APP_FONT_FOLLOW_SYSTEM] = true
        assertEquals(before, display())
        assertEquals(IllustDisplayConfig.fromPreferences(2, 5, true, 1, 1, false), before)
        assertFalse(before.shouldUseOriginalDetail())
        assertTrue(before.copy(isUnmeteredNetwork = true).shouldUseOriginalDetail())
        prefs[portrait] = -8
        assertEquals(0, display().portraitColumns)
        assertEquals(-8, prefs[portrait])
        assertEquals(5, display().landscapeColumns)
    }
}
