package com.pixiv.reader.core.datastore

import com.pixiv.reader.core.common.config.ReaderEdit
import com.pixiv.reader.core.common.config.ReaderTypography
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.pixiv.reader.core.common.config.IllustDisplayConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BrowsePreferencesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun accountFlagsKeepLateWritesWithTheOriginalUid() = runBlocking {
        val flag = AccountFlag.RankingMultiPageOnly
        suspend fun open(block: suspend (DataStore<Preferences>) -> Unit) {
            val job = SupervisorJob()
            try {
                block(PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) {
                    folder.root.resolve("browse.preferences_pb")
                })
            } finally {
                job.cancelAndJoin()
            }
        }
        open { store ->
            store.edit { it[KEY_ILLUST_COMPACT_CARD] = true }
            val previous = store.accountFlags(7)
            assertFalse(previous.observe(flag).first())
            val current = store.accountFlags(8)
            previous.set(flag, true)
            assertFalse(current.observe(flag).first())
            val guest = store.accountFlags(0)
            guest.set(flag, true)
            assertTrue(guest.observe(flag).first())
            assertEquals(2, store.data.first().asMap().size)
        }
        open { store ->
            assertTrue(store.accountFlags(7).observe(flag).first())
            assertFalse(store.accountFlags(0).observe(flag).first())
            assertEquals(true, store.data.first()[KEY_ILLUST_COMPACT_CARD])
        }
    }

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
