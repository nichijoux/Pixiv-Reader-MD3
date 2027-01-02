package com.pixiv.reader.feature.discover.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.SkeletonLine
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes

@Composable
fun NovelSearchSkeleton() {
    val color = skeletonPulseColor()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        items(count = 6) {
            androidx.compose.material3.Card(
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                shape = AppShapes.large,
            ) {
                Row(modifier = Modifier.padding(Spacing.mdPlus)) {
                    SkeletonBlock(Modifier.width(104.dp).aspectRatio(3f / 4f), color, AppShapes.card)
                    Column(modifier = Modifier.padding(start = Spacing.mdPlus).weight(1f)) {
                        SkeletonLine(Modifier.fillMaxWidth(0.75f), color, 16.dp)
                        SkeletonLine(Modifier.padding(top = Spacing.smPlus).fillMaxWidth(0.4f), color)
                        Row(
                            modifier = Modifier.padding(top = Spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SkeletonBlock(Modifier.size(Sizes.s28), color, AppShapes.circle)
                            SkeletonLine(Modifier.padding(start = Spacing.sm).width(90.dp), color, 10.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UserSearchSkeleton() {
    val color = skeletonPulseColor()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        items(count = 5) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppShapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Row(modifier = Modifier.fillMaxWidth().height(120.dp)) {
                    repeat(3) {
                        SkeletonBlock(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            color = color,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = Spacing.mdPlus, end = Spacing.mdPlus, bottom = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.offset(y = (-24).dp)) {
                        SkeletonBlock(Modifier.size(Sizes.s64), color, AppShapes.circle)
                    }
                    Spacer(Modifier.width(12.dp))
                    SkeletonLine(Modifier.weight(1f), color, 16.dp)
                    Spacer(Modifier.width(10.dp))
                    SkeletonBlock(Modifier.width(72.dp).height(40.dp), color, MaterialTheme.shapes.large)
                }
            }
        }
    }
}
