package com.pixiv.reader.shared

data class SearchGenreOption(val id: Int, val label: String?)
data class SearchLangOption(val code: String?, val name: String?)

data class SearchOptions(
    val tools: List<String> = emptyList(),
    val genres: List<SearchGenreOption> = emptyList(),
    val languages: List<SearchLangOption> = emptyList(),
)
