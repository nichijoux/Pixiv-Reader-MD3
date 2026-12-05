package com.pixiv.reader.feature.user.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.database.dao.ReadLaterDao
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** 加入 / 移出的唯一入口在卡片长按菜单（全局动作宿主），本页只提供类型筛选与清空。 */
@HiltViewModel
class ReadLaterViewModel @Inject constructor(
    private val readLaterDao: ReadLaterDao,
) : ViewModel() {

    private val items = TypedItems(viewModelScope, readLaterDao::observeByType)

    fun itemsFor(type: String): StateFlow<List<ReadLaterEntity>> = items.forType(type)

    fun clearAll() {
        viewModelScope.launch { readLaterDao.clearAll() }
    }
}
