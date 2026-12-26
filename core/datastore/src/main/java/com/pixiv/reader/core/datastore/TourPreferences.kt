package com.pixiv.reader.core.datastore

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.pixiv.reader.core.common.config.Tour

internal val legacyTourOwner = longPreferencesKey("tour_legacy_uid")
private val legacyKeys = mapOf(
    Tour.MAIN to KEY_ONBOARDING_COMPLETE,
    Tour.ILLUST to booleanPreferencesKey("illust_detail_tour_complete"),
    Tour.NOVEL to booleanPreferencesKey("novel_detail_tour_complete"),
    Tour.VIEWER to booleanPreferencesKey("viewer_gesture_hint_complete"),
    Tour.READER to booleanPreferencesKey("reader_gesture_hint_complete"),
)

private fun key(uid: Long) = stringSetPreferencesKey("seen_tours_$uid")

// 升级前只有安装级标记。由首个有效账号继续读写原键，其他账号不会继承或重置它们。
internal fun MutablePreferences.bindTours(uid: Long) {
    if (uid > 0 && this[legacyTourOwner] == null) this[legacyTourOwner] = uid
}

internal fun Preferences.seenTours(uid: Long): Set<String> {
    if (uid <= 0) return emptySet()
    if (uid != this[legacyTourOwner]) return this[key(uid)].orEmpty()
    return legacyKeys.mapNotNullTo(mutableSetOf()) { (tour, field) ->
        tour.key.takeIf { this[field] == true }
    }
}

internal fun MutablePreferences.editTours(uid: Long, change: (Set<String>) -> Set<String>) {
    require(uid > 0)
    bindTours(uid)
    val previous = seenTours(uid)
    val next = change(previous)
    if (next == previous) return
    if (uid == this[legacyTourOwner]) {
        legacyKeys.forEach { (tour, field) ->
            val seen = tour.key in next
            if (seen != (tour.key in previous)) this[field] = seen
        }
    } else {
        this[key(uid)] = next
    }
}
