package com.pixiv.reader.feature.novel.state

internal data class SeriesRequestToken(val seriesId: Long, val generation: Long)

internal class SeriesRequestGate(initialSeriesId: Long) {
    var seriesId: Long = initialSeriesId
        private set
    private var generation = 0L

    fun currentToken() = SeriesRequestToken(seriesId, generation)

    fun switchTo(seriesId: Long) {
        this.seriesId = seriesId
        generation++
    }

    fun isCurrent(token: SeriesRequestToken): Boolean =
        token.seriesId == seriesId && token.generation == generation
}
