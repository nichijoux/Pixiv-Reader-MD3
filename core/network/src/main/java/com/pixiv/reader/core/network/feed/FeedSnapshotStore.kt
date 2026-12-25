package com.pixiv.reader.core.network.feed

import com.google.gson.Gson
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.snapshotKey
import com.pixiv.reader.core.database.dao.FeedSnapshotDao
import com.pixiv.reader.core.database.entity.FeedSnapshotEntity
import java.lang.reflect.Type
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 信息流首屏快照存取（冷启动秒开，无 TTL，刷新即覆盖）；反序列化失败时删行自愈并返回 null。 */
class FeedSnapshotStore internal constructor(
    private val feedSnapshotDao: FeedSnapshotDao,
    private val owner: Long = 0L,
) {
    // 每个 ViewModel 固定使用创建时的账号，旧请求晚到也不会写入新账号的首屏。
    @Inject constructor(dao: FeedSnapshotDao, session: SessionManager) : this(dao, session.loggedInUid)

    private fun key(name: String) = if (owner == 0L) name else "$owner:$name"

    private val gson = Gson()

    suspend fun <T> save(
        feedKey: String, items: List<T>, elementType: Type, nextUrl: String? = null, rules: FeedFilter? = null,
    ) {
        if (items.isEmpty() && rules == null) return
        withContext(Dispatchers.IO) {
            try {
                val base = key(feedKey)
                val entity = if (items.isEmpty()) null else FeedSnapshotEntity(
                    feedKey = if (rules == null) base else "$base:${rules.snapshotKey()}",
                    payloadJson = gson.toJson(items, elementType),
                    nextUrl = nextUrl,
                )
                if (rules == null) feedSnapshotDao.upsert(requireNotNull(entity))
                else feedSnapshotDao.replaceFeed(base, entity)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 首屏已可用，写缓存失败不影响浏览。
            }
        }
    }

    suspend fun <T> restore(feedKey: String, elementType: Type, rules: FeedFilter? = null): Pair<List<T>, String?>? {
        return withContext(Dispatchers.IO) {
            val base = key(feedKey)
            val name = if (rules == null) base else "$base:${rules.snapshotKey()}"
            val entity = feedSnapshotDao.get(name) ?: return@withContext null
            try {
                val items = gson.fromJson<List<T?>>(entity.payloadJson, elementType).orEmpty().filterNotNull()
                if (items.isEmpty()) error("empty snapshot")
                items to entity.nextUrl
            } catch (e: CancellationException) {
                // 协程取消不是数据损坏，透传取消且不删快照
                throw e
            } catch (e: Exception) {
                runCatching { feedSnapshotDao.delete(name) }
                null
            }
        }
    }

    suspend fun clearAll() {
        withContext(Dispatchers.IO) {
            runCatching { feedSnapshotDao.clearAll() }
        }
    }

    companion object {
        const val KEY_HOME_RECOMMEND = "home_recommend"

        const val KEY_HOME_FOLLOW = "home_follow"

        const val KEY_HOME_TAGS = "home_tags"

        const val KEY_NOVEL_FEED = "novel_feed"
    }
}
