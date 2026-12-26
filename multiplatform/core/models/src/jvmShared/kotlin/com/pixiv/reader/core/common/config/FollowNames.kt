package com.pixiv.reader.core.common.config

import java.text.Collator
import java.util.Locale

private val names = Collator.getInstance(Locale.CHINA).apply { strength = Collator.PRIMARY }

fun compareFollowNames(a: String, b: String): Int = names.compare(a, b)
