package com.pixiv.reader.feature.fanbox.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import com.pixiv.reader.core.network.fanbox.FanboxHeaderInterceptor
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.feature.fanbox.R
import java.net.URI
import org.json.JSONObject

private const val PIXIV_ACCOUNTS_HOST = "accounts.pixiv.net"
private const val FANBOX_API_HOST = "api.fanbox.cc"

/**
 * 移动版侧边栏修复脚本（onPageFinished 注入）。
 *
 * 实测（CDP）：汉堡点击事件链与 DOM 开合状态均正常，但打开态容器高度为 0（inline
 * `height:100vh !important` 也被压制），侧边栏「不可见、不可点」。唯一可靠的解法是
 * `min-height`（盒模型下限，height:0 无法覆盖）；打开信号取 overlay 计算样式
 * visibility:visible，因其带过渡延迟，须延迟多次重试；关闭时移除，避免遮罩层挡点击。
 */
private const val FANBOX_SIDEBAR_FIX_JS = """(function(){
  if (window.__fanboxFixInstalled) return;
  window.__fanboxFixInstalled = true;
  var apply = function(){
    var o = document.querySelector('[class*="MenuModal__Overlay"]');
    var w = document.querySelector('[class*="MenuModal__MenuWrapper"]');
    if (!o || !w) return;
    var open = getComputedStyle(o).visibility === 'visible';
    var target = Math.round(window.innerHeight * 0.9) + 'px';
    if (open) {
      if (o.getBoundingClientRect().height < 100) o.style.setProperty('min-height', target, 'important');
      if (w.getBoundingClientRect().height < 100) w.style.setProperty('min-height', target, 'important');
    } else {
      o.style.removeProperty('min-height');
      w.style.removeProperty('min-height');
    }
  };
  var schedule = function(){ [0, 150, 500, 1200].forEach(function(d){ setTimeout(apply, d); }); };
  new MutationObserver(schedule).observe(document.body, {attributes:true, subtree:true, attributeFilter:['class','style']});
  schedule();
})();"""

/** 仅接受无 userInfo 的 http(s) 地址。 */
private fun parseWebUrl(url: String?): URI? {
    if (url == null) return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    return uri.takeIf { (scheme == "http" || scheme == "https") && it.host != null && it.userInfo == null }
}

private fun isAllowedWebUrl(url: URI, authFlow: Boolean): Boolean {
    if (!url.scheme.equals("https", ignoreCase = true) || (url.port != -1 && url.port != 443)) return false
    val host = url.host?.lowercase() ?: return false
    // 登录流程会跳转第三方 SSO 或反爬验证域名，放行标准 HTTPS 站点以免中断登录回调。
    return if (authFlow) true else FanboxHeaderInterceptor.isAllowedWebHost(host)
}

private fun openExternalWebUrl(context: Context, url: String?) {
    // 只交校验过的 HTTP(S) 地址给外部应用
    val target = parseWebUrl(url) ?: return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target.toString()))) }
}

/**
 * 登录引导、创作者主页、方案页、详情网页兜底等统一入口。普通浏览只放行 FANBOX 站内与
 * Pixiv 账号域，登录模式按精确主机名额外放行 SSO 中转页，站外 HTTP(S) 链接交系统浏览器。
 *
 * WebView 必开第三方 cookie（登录跨域种 cookie 必需）；登录完成（走过 accounts 域 + 回到 fanbox
 * 域 + FANBOXSESSID 存在）自动关闭本页，由首页 ON_RESUME 的重试刷出原生内容。
 */
@Composable
fun FanboxWebRoute(
    url: String?,
    title: String?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: "FANBOX"

    // 按实际主机与路径识别登录入口，再用同一白名单校验初始地址和后续导航。
    val initialUrl = remember(url) { parseWebUrl(url) }
    val authFlow = initialUrl?.let {
        it.host.equals("www.fanbox.cc", ignoreCase = true) && it.rawPath.trimEnd('/') == "/login"
    } == true
    val allowed = initialUrl?.let { isAllowedWebUrl(it, authFlow) } == true
    LaunchedEffect(url) {
        if (!allowed) {
            if (initialUrl != null) openExternalWebUrl(context, url)
            onBack()
        }
    }

    // 由 WebView 的历史回调更新状态，BackHandler 随导航重新判断是否可回退。
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    val haptic = rememberHapticCue()

    BackHandler(enabled = canGoBack) {
        webView?.goBack()
    }

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = resolvedTitle,
                onBack = onBack,
                singleLineOverflow = TextOverflow.Ellipsis,
                actions = {
                    IconButton(onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        webView?.reload()
                    }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.fanbox_web_refresh))
                    }
                    if (initialUrl != null) {
                        IconButton(onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            openExternalWebUrl(context, url)
                        }) {
                            Icon(Icons.Filled.OpenInBrowser, contentDescription = stringResource(R.string.fanbox_web_open_external))
                        }
                    }
                },
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        if (url != null && allowed) {
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val browser = runCatching { WebView(ctx) }.getOrNull()
                    if (browser == null) {
                        android.widget.FrameLayout(ctx).apply {
                            post {
                                openExternalWebUrl(ctx, url)
                                onBack()
                            }
                        }
                    } else browser.apply {
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = false
                            allowContentAccess = false
                            // 视口与窗口相关（缺 WebChromeClient / 视口设置时，页面 JS 对话框、
                            // window.open、target=_blank 会静默失效——侧边栏「登录」即此类）
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            javaScriptCanOpenWindowsAutomatically = true
                            mediaPlaybackRequiresUserGesture = false
                        }
                        // this = WebView；CookieManager 是 setAcceptThirdPartyCookies 的调用方
                        runCatching {
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                        }
                        // 不启用多窗口：target=_blank 在当前视图内导航（仍走白名单分流）
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            private var sawAccountsLogin = false
                            private var loginDone = false

                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest,
                            ): Boolean {
                                val url = request.url.toString()
                                val target = parseWebUrl(url) ?: return true
                                if (request.isForMainFrame && target.host.equals(PIXIV_ACCOUNTS_HOST, true)) sawAccountsLogin = true
                                if (isAllowedWebUrl(target, authFlow)) return false
                                // 子框架的站外跳转不应主动启动外部浏览器。
                                if (request.isForMainFrame) {
                                    openExternalWebUrl(ctx, url)
                                }
                                return true
                            }

                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                val target = parseWebUrl(url)
                                if (target?.host.equals(PIXIV_ACCOUNTS_HOST, true)) sawAccountsLogin = true
                                if (target != null && isAllowedWebUrl(target, authFlow)) return
                                // 表单提交等导航可能绕过 shouldOverrideUrlLoading。
                                view.stopLoading()
                                if (target != null) openExternalWebUrl(ctx, url)
                            }

                            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                                super.doUpdateVisitedHistory(view, url, isReload)
                                canGoBack = view.canGoBack()
                            }

                            /** 每次导航完成都修复侧边栏，并在此判定 SSO 是否完成。 */
                            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                super.onPageFinished(view, finishedUrl)
                                val finished = parseWebUrl(finishedUrl) ?: return
                                val page = view?.takeIf { it.url == finishedUrl } ?: return
                                if (!isAllowedWebUrl(finished, authFlow)) return
                                val finishedHost = finished.host?.lowercase() ?: return
                                if (finishedHost == PIXIV_ACCOUNTS_HOST) sawAccountsLogin = true
                                val onFanbox = finishedHost == "fanbox.cc" || finishedHost.endsWith(".fanbox.cc")
                                if (!onFanbox || finishedHost == FANBOX_API_HOST) return

                                // 防止回调与下一次导航竞争时注入其他页面
                                val origin = JSONObject.quote("https://$finishedHost")
                                page.evaluateJavascript(
                                    "if (location.origin === $origin) $FANBOX_SIDEBAR_FIX_JS",
                                    null,
                                )
                                val silentReturn = authFlow && finishedHost == "www.fanbox.cc" && finished.path == "/"
                                if ((!sawAccountsLogin && !silentReturn) || loginDone) return
                                val has = runCatching {
                                    CookieManager.getInstance()
                                        .getCookie(FanboxHeaderInterceptor.FANBOX_URL)
                                        ?.contains("${FanboxHeaderInterceptor.SESSION_COOKIE}=") == true
                                }.getOrDefault(false)
                                if (has) {
                                    loginDone = true
                                    // 立即刷盘，确保后续原生请求能读到新 cookie
                                    runCatching { CookieManager.getInstance().flush() }
                                    // 清掉 SSO 链历史并自动关闭本页，由首页 ON_RESUME 重试刷出原生内容
                                    page.clearHistory()
                                    canGoBack = false
                                    onBack()
                                }
                            }
                        }
                        webView = this
                        loadUrl(url)
                    }
                },
                onRelease = {
                    if (it !is WebView) return@AndroidView
                    webView = null
                    canGoBack = false
                    // 离页必停加载 + 移出父容器，否则后台继续跑脚本并泄漏视图
                    it.stopLoading()
                    it.webChromeClient = null
                    (it.parent as? android.view.ViewGroup)?.removeView(it)
                    it.destroy()
                },
            )
            val motion = MaterialTheme.motionScheme
            AnimatedVisibility(
                visible = loadProgress in 1..99,
                enter = fadeIn(motion.fastEffectsSpec()),
                exit = fadeOut(motion.fastEffectsSpec()),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                LinearProgressIndicator(
                    progress = { (loadProgress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            }
            // 随页面生命周期暂停/恢复 WebView，避免退到后台后继续计时或耗电。
            val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    when (event) {
                        androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> webView?.onPause()
                        androidx.lifecycle.Lifecycle.Event.ON_RESUME -> webView?.onResume()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
        }
    }
}
