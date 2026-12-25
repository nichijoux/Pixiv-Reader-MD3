package com.pixiv.reader.app.actions

import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.network.favorite.FavoriteActions
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object LocalActionsModule {
    @Provides
    @Singleton
    fun localActions(favorites: FavoriteActions, preferences: UserPreferences) =
        LocalActions(favorites::interactionVersion, preferences::editFilters)
}
