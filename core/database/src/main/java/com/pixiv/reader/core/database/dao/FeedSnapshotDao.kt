package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.pixiv.reader.core.database.entity.FeedSnapshotEntity

@Dao
interface FeedSnapshotDao {

    @Query("SELECT * FROM feed_snapshot WHERE feedKey = :feedKey LIMIT 1")
    suspend fun get(feedKey: String): FeedSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FeedSnapshotEntity)

    @Query("DELETE FROM feed_snapshot WHERE feedKey = :feedKey")
    suspend fun delete(feedKey: String)

    @Query("DELETE FROM feed_snapshot WHERE feedKey = :base OR instr(feedKey, :base || ':') = 1")
    suspend fun deleteVariants(base: String)

    @Transaction
    suspend fun deleteDamaged(feedKey: String, raw: String) {
        if (get(feedKey)?.payloadJson == raw) delete(feedKey)
    }

    // 同一账号同一信息流只留一套首屏。成功返回空页时也要淘汰旧内容。
    @Transaction
    suspend fun replaceFeed(base: String, entity: FeedSnapshotEntity?) {
        deleteVariants(base)
        if (entity != null) upsert(entity)
    }

    @Query("DELETE FROM feed_snapshot")
    suspend fun clearAll()
}
