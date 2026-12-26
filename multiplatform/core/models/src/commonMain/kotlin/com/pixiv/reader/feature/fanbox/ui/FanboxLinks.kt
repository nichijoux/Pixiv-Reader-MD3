package com.pixiv.reader.feature.fanbox.ui

expect fun openFanboxLink(
    url: String,
    title: String,
    onOpenWeb: (String, String) -> Unit,
    onExternal: (String) -> Unit,
)
