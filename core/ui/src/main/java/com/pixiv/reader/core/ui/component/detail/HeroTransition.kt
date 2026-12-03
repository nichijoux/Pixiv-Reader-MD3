package com.pixiv.reader.core.ui.component.detail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.theme.heroNavPopEnterFadeSpec

/** 固定短 tween 与路由 enter/exit spring 解耦：双 spring 并联会导致 bounds 拖尾后猛跳。 */
private const val HERO_BOUNDS_MOTION_MS = 200
private const val HERO_CHROME_Z_INDEX = 1f
private const val SEARCH_BAR_HERO_Z_INDEX = 2f

/** 卡片点击时的封面快照，供详情加载期占位衔接 morph（aspectRatio 为 null 时按 1.5f 兜底）。 */
data class HeroSeed(
    val coverUrl: String,
    val aspectRatio: Float?,
)

/**
 * 进程级一次性 hero 种子暂存（仅主线程使用，无需加锁）。
 * 键须经 [illustCoverKey]/[novelCoverKey] 带类型前缀防串用；`consume` 取出即删，
 * 详情路由销毁时须调 `clear` 兜底清理命中缓存未消费的残留。
 */
object HeroSeedStore {

    private val seeds = mutableMapOf<String, HeroSeed>()

    /** 最近一次点击卡片的 hero key；列表卡片仅在命中时挂载 sharedBounds，避免滚动期全屏批量注册与双遍测量。 */
    var activeKey by mutableStateOf<String?>(null)
        private set

    fun seed(key: String, value: HeroSeed, activateHero: Boolean = true) {
        seeds[key] = value
        if (activateHero) activeKey = key
    }

    fun consume(key: String): HeroSeed? = seeds.remove(key)

    fun clear(key: String) {
        seeds.remove(key)
    }

    fun activate(key: String?) {
        activeKey = key
    }
}

/** core:ui 不依赖 navigation-compose，经此下发根级 SharedTransitionScope；未提供时 hero 退化为无操作。 */
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** 详情路由 composable 提供的可见性作用域，用于跨 NavHost 与内层 Tab 卡片匹配进出场。 */
val LocalNavAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * 是否允许挂载 hero 共享边界：平板 Master-Detail 双栏与隐藏 Tab / 邻页置为 false，
 * 保留 [HeroSeed] 占位能力但不注册 `sharedBounds`，避免同屏双可见冲突与跳二级页误触发。
 */
val LocalHeroMorphEnabled = compositionLocalOf { true }

fun illustCoverKey(id: Long): String = "illust_cover_$id"

fun novelCoverKey(id: Long): String = "novel_cover_$id"

const val SEARCH_BAR_HERO_KEY = "search_bar"

/**
 * 搜索栏专用共享边界：与卡片封面的 [LocalHeroMorphEnabled] 解耦，由宿主以 [enabled] 按需门控，
 * 仅在首页↔搜索层互斥进出场期间挂载，日常浏览零注册开销且避免跨路由误触发。
 */
@Composable
fun Modifier.searchBarHeroBounds(
    key: String = SEARCH_BAR_HERO_KEY,
    animatedVisibilityScope: AnimatedVisibilityScope,
    enabled: Boolean,
): Modifier {
    if (!enabled) return this
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val boundsSpec: FiniteAnimationSpec<Rect> = remember {
        tween(
            durationMillis = HERO_BOUNDS_MOTION_MS,
            easing = FastOutSlowInEasing,
        )
    }
    return with(sharedScope) {
        this@searchBarHeroBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = { _, _ -> boundsSpec },
            zIndexInOverlay = SEARCH_BAR_HERO_Z_INDEX,
        )
    }
}

/**
 * 双 CompositionLocal 均可用且 [LocalHeroMorphEnabled] 为 true 时挂 `sharedBounds`，否则原样返回；
 * [onlyWhenActive] 设为 true（供瀑布流/列表卡片使用）时仅在 [HeroSeedStore.activeKey] 命中本卡片键才挂 `sharedBounds`，
 * 消除高速滚动期全屏卡片反复向根部 SharedTransitionLayout 注册/注销共享节点的开销。
 */
@Composable
fun Modifier.heroBoundsModifier(
    key: String,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    onlyWhenActive: Boolean = false,
): Modifier {
    if (!LocalHeroMorphEnabled.current) return this
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val visibilityScope = animatedVisibilityScope ?: LocalNavAnimatedVisibilityScope.current
        ?: return this
    if (onlyWhenActive) {
        val isActive by remember(key) { derivedStateOf { HeroSeedStore.activeKey == key } }
        if (!isActive) return this
    }
    // boundsTransform 非组合上下文，须在组合期提前构造 spec
    val boundsSpec: FiniteAnimationSpec<Rect> = remember {
        tween(
            durationMillis = HERO_BOUNDS_MOTION_MS,
            easing = FastOutSlowInEasing,
        )
    }
    return with(sharedScope) {
        this@heroBoundsModifier.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = visibilityScope,
            boundsTransform = { _, _ -> boundsSpec },
        )
    }
}

@Composable
fun Modifier.heroReturnChrome(): Modifier {
    if (!LocalHeroMorphEnabled.current) return this
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val transition = LocalNavAnimatedVisibilityScope.current?.transition ?: return this
    if (transition.currentState == EnterExitState.Visible ||
        transition.targetState != EnterExitState.Visible
    ) return this

    // 提到共享层会绕过 NavHost 的整页透明度，在共享层内用同一规格补上淡入。
    val fadeSpec = heroNavPopEnterFadeSpec(MaterialTheme.motionScheme)
    val opacity by transition.animateFloat(transitionSpec = { fadeSpec }, label = "heroReturnChrome") {
        if (it == EnterExitState.Visible) 1f else 0f
    }
    return with(sharedScope) {
        this@heroReturnChrome
            .renderInSharedTransitionScopeOverlay(zIndexInOverlay = HERO_CHROME_Z_INDEX)
            .graphicsLayer { alpha = if (isTransitionActive) opacity else 1f }
    }
}

/** 详情加载期一次性消费 [HeroSeed] 渲染占位衔接 morph；无种子（深链/平板直切）时不渲染。 */
@Composable
fun HeroSeedCover(
    key: String,
    modifier: Modifier = Modifier,
    height: Dp? = null,
    contentScale: ContentScale = ContentScale.Crop,
) {
    // remember 缓存 consume 结果：种子取出即删，避免重组二次消费拿到 null
    val seed = remember(key) { HeroSeedStore.consume(key) } ?: return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (height != null) Modifier.height(height)
                // 1.5f 与 IllustPagePager 通用兜底一致，避免接棒高度跳变
                else Modifier.aspectRatio(seed.aspectRatio ?: 1.5f),
            )
            .heroBoundsModifier(key),
    ) {
        PixivImage(
            url = seed.coverUrl.ifBlank { null },
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = contentScale,
        )
    }
}
