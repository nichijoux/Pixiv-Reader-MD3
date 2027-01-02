/* ═══════════════════════════════════════════════════════════
   PixivReader 发布页脚本
   职责：Release 数据拉取 / 更新日志渲染 / 中英切换 / 轻交互。
   无任何依赖；所有网络请求均为只读的 GitHub 公开 API。
   ═══════════════════════════════════════════════════════════ */
(() => {
  'use strict';

  const REPO = 'nichijoux/Pixiv-Reader-MD3';
  const API_URL = `https://api.github.com/repos/${REPO}/releases/latest`;
  const RELEASES_URL = `https://github.com/${REPO}/releases`;
  const CACHE_KEY = 'pr_release_cache';

  /* ── 英文文案字典（中文为默认语言，直接写在 HTML 中） ── */
  const I18N = {
    'meta.desc': 'Explore illustrations, manga and novels with PixivReader, an unofficial open-source Pixiv client. See screenshots and installation guides for Android, Windows and Linux.',
    'meta.title': 'PixivReader — Pixiv art, manga and novels',
    'a11y.skip': 'Skip to main content',
    'nav.pageAria': 'Page navigation',
    'nav.ui': 'Mobile',
    'nav.features': 'Tablet & desktop',
    'log.kicker': 'What\'s new',
    'theme': 'Appearance',
    'theme.system': 'System',
    'theme.light': 'Light',
    'theme.dark': 'Dark',
    'nav.langAria': 'Switch to 中文',
    'nav.github': 'View source on GitHub',
    'nav.download': 'Download',
    'nav.menu': 'Navigation menu',
    'intro': 'An unofficial Pixiv client for art, manga and novels.',
    'scene.discover': 'Discover',
    'scene.home': 'Home',
    'scene.illust': 'Art',
    'scene.reader': 'Novels',
    'scene.ranking': 'Manga',
    'help': 'More information',
    'wide.0': 'Artwork',
    'shot.android-detail-actions': 'Artwork details',
    'shot.android-detail-actions-dark': 'Dark mode',
    'shot.android-viewer-actions': 'Full screen',
    'wide.1': 'Discover & save',
    'shot.windows-home-rail': 'Home feed',
    'shot.windows-search-filter': 'Search filters',
    'shot.windows-bookmarks': 'Bookmarks',
    'shot.windows-commands': 'Command palette',
    'wide.2': 'Novels & manga',
    'shot.tablet-novel': 'Android · Novel details',
    'shot.windows-novel-detail': 'Windows · Split view',
    'shot.windows-novel-wide': 'Windows · Chapters',
    'shot.windows-manga-series': 'Windows · Manga series',
    'wide.3': 'Reading',
    'shot.linux-reader-settings': 'Theme & type size',
    'shot.linux-contents': 'Contents',
    'shot.linux-reader-typesetting': 'Page layout',
    'shot.linux-reader-progress': 'Reading progress',
    'previous': 'Previous image',
    'next': 'Next image',
    'close': 'Close',
    'dl.title': 'Download PixivReader',
    'dl.all': 'Past releases',
    'dl.platform': 'Choose your platform',
    'help.android': 'Use arm64-v8a for most phones and tablets, armeabi-v7a for older 32-bit ARM devices and x86_64 for compatible emulators.',
    'android.0': 'Choose an APK',
    'android.0.detail': 'Match the package to your processor.',
    'android.1': 'Allow installation',
    'android.1.detail': 'Follow the Android permission prompt.',
    'android.2': 'Open the app',
    'android.2.detail': 'Sign in on the official pixiv page.',
    'help.windows': 'Choose either the EXE or MSI installer. Extract the entire portable ZIP and keep the app and runtime folders.',
    'dl.unsigned': 'Unsigned desktop preview',
    'dl.guide': 'Setup and build guide',
    'windows.0': 'Choose a format',
    'windows.0.detail': 'EXE, MSI or portable ZIP.',
    'windows.1': 'Install or extract',
    'windows.1.detail': 'Run the installer or extract the entire ZIP.',
    'windows.2': 'Open PixivReader',
    'windows.2.detail': 'Use Start or the extracted folder.',
    'help.linux': 'Tested on Ubuntu 24.04 x64. For the portable archive, preserve the lib directory and executable permissions.',
    'linux.0': 'Choose a format',
    'linux.0.detail': 'Use DEB on Ubuntu 24.04.',
    'linux.1': 'Install or extract',
    'linux.1.detail': 'Open the DEB in Software Install or extract the archive.',
    'linux.2': 'Open PixivReader',
    'linux.2.detail': 'Use the app menu or the bin directory.',
    'build.t': 'Build from source',
    'build.d': 'Requires JDK 21 and the Android SDK (compileSdk 37)',
    'log.all': 'Full release notes',
    'notes.downloads': 'Downloads',
    'notes.downloads.text': 'Long filenames retain their extensions. Desktop now matches manually selected documents to the correct download progress.',
    'notes.artwork': 'Browsing and viewing',
    'notes.artwork.text': 'Fixed animation playback after pausing and stale covers in the ranking widget.',
    'notes.reader': 'Novel reader',
    'notes.reader.text': 'Faster searches in long novels and more accurate reading positions in local Markdown files.',
    'faq.kicker': 'FAQ',
    'faq.offline.q': 'Offline reading',
    'faq.1.q': 'Sign-in',
    'faq.2.q': 'Account risks',
    'faq.3.q': 'Reading position',
    'faq.4.q': 'APK formats',
    'faq.5.q': 'Permissions',
    'faq.6.q': 'Updates',
    'faq.7.q': 'Tablets',
    'faq.8.q': 'Related projects',
    'faq.offline.a': 'Open downloaded works in Downloads. The reader also opens local TXT, EPUB and Markdown files.',
    'faq.1.a': 'Sign in on the official pixiv page to browse online. On desktop, choose Offline mode in Network settings to open local documents.',
    'faq.2.a': 'PixivReader is an unofficial client. Accessing pixiv through third-party clients carries a theoretical account risk — please evaluate it yourself. This project is for learning purposes only and the author is not responsible for account issues.',
    'faq.3.a': 'Progress is stored on this device. Online and downloaded copies of a novel have separate reading positions.',
    'faq.4.a': 'Release builds are split by ABI to keep them small: arm64-v8a (modern phones & tablets), armeabi-v7a (older 32-bit devices), and x86_64 (emulators & ChromeOS, available on GitHub Releases).',
    'faq.5.a': 'Since Android 8.0 the system requires per-app approval: on the screen that pops up, allow the browser or file manager you downloaded the APK with to "install unknown apps", then go back and install again.',
    'faq.6.a': 'Use Me → About & Updates → Check for updates in the app — it checks GitHub Releases (with stable or pre-release channel selection) and downloads the APK in-app. You can also download the new APK from this page and install it over the old version; all local data is kept.',
    'faq.7.a': 'Yes. Wider screens show a side navigation bar and room for a list and details side by side.',
    'faq.8.a': 'None — PixivReader is an independent project. Its API layer draws on the open-source projects Pixiv-Shaft and pixiv-api-kotlin, both GPL-2.0, credited in the footer.',
    'foot.license': 'Open source under GPL-2.0',
    'foot.disclaimer.t': 'Disclaimer',
    'foot.disclaimer.d': 'PixivReader is an unofficial third-party client, not affiliated with pixiv or Pixiv Inc. The pixiv name and trademarks belong to their respective owners. Use at your own risk; for learning purposes only.',
    'foot.credits.t': 'Credits',
    'foot.credits.d': 'The API layer draws on these open-source projects:',
    'caption.discover': 'Search by tag or find the source of an image.',
    'caption.home': 'Browse recommendations in their original proportions.',
    'caption.illust': 'View artwork full screen and pinch to zoom.',
    'caption.reader': 'Set type size and spacing. Resume where you left off.',
    'caption.ranking': 'Explore daily, weekly and monthly manga charts.',
    'source': 'Previews use sample data.',
    'dl.recommended': 'Recommended',
    'dl.local': 'This device'
  };

  let lang = 'zh';
  // 与页面内置的版本摘要配套，限流或离线时仍能使用已核对的安装包。
  const bundled = {
    tag_name: 'v1.1.2',
    assets: [
      'PixivReader-1.1.2-arm64-v8a.apk',
      'PixivReader-1.1.2-armeabi-v7a.apk',
      'PixivReader-1.1.2-x86_64.apk',
      'PixivReader-1.1.2.exe',
      'PixivReader-1.1.2.msi',
      'PixivReader-1.1.2-windows-x64.zip',
      'pixiv-reader_1.1.2_amd64.deb',
      'PixivReader-1.1.2-linux-x64.tar.gz'
    ].map(name => ({ name }))
  };
  let releaseData = bundled;

  const $ = (sel, root = document) => root.querySelector(sel);
  const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));

  /** HTML 转义，防止 Release 正文注入 */
  const esc = (s) => String(s)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;').replace(/'/g, '&#39;');

  /* ── 语言切换 ─────────────────────────────────────────── */

  /* 中文原文的快照：中文只写在 HTML 里、不在字典中重复，
     切回中文时据此回填，修复「来回切换后停留在英文」的问题 */
  const zhSnapshots = new Map();

  function snapshotZh() {
    $$('[data-i18n]').forEach((el) => zhSnapshots.set(el, el.textContent));
    $$('[data-i18n-alt]').forEach(el => zhSnapshots.set(el, el.alt));
    $$('[data-i18n-aria]').forEach((el) => zhSnapshots.set(el, el.getAttribute('aria-label')));
  }

  /** 把页面切到指定语言：en 取字典、zh 回填快照，并同步 html lang / meta / 动态文案 */
  function setLang(next) {
    lang = next;
    try { localStorage.setItem('pr_lang', lang); } catch (_) { /* 隐私模式忽略 */ }

    $$('[data-i18n]').forEach((el) => {
      const value = lang === 'en' ? (I18N[el.dataset.i18n] ?? null) : (zhSnapshots.get(el) ?? null);
      if (value !== null) el.textContent = value;
    });
    $$('[data-i18n-alt]').forEach(el => {
      el.alt = lang === 'en' ? I18N[el.dataset.i18nAlt] : zhSnapshots.get(el);
    });
    $$('[data-i18n-aria]').forEach((el) => {
      const value = lang === 'en' ? (I18N[el.dataset.i18nAria] ?? null) : (zhSnapshots.get(el) ?? null);
      if (value !== null) el.setAttribute('aria-label', value);
    });

    document.documentElement.lang = lang === 'en' ? 'en' : 'zh-Hans';

    // meta 描述是属性值而非文本，单独切换（中文原文记录在 dataset.orig）
    const desc = $('meta[name="description"]');
    if (desc) desc.setAttribute('content', lang === 'en' ? I18N['meta.desc'] : (desc.dataset.orig || ''));

    // 切换按钮展示的是「目标语言」
    const btn = $('#lang-btn');
    btn.textContent = lang === 'en' ? '中文' : 'EN';

    renderRelease();
  }

  /** 初始化：先快照中文原文，再恢复上次语言选择并绑定切换按钮 */
  function initLang() {
    snapshotZh();
    const descEl = $('meta[name="description"]');
    if (descEl) descEl.dataset.orig = descEl.getAttribute('content') || '';

    let saved = null;
    try { saved = localStorage.getItem('pr_lang'); } catch (_) { /* 忽略 */ }
    if (saved === 'en') setLang('en');
    $('#lang-btn').addEventListener('click', () => setLang(lang === 'zh' ? 'en' : 'zh'));
  }

  /* ── Release 数据 ─────────────────────────────────────── */

  // 与 scripts/release_assets.py 的公开文件名对应，只为 Release 实际包含的文件提供直链。
  const formats = {
    android: [
      ['-arm64-v8a.apk', '64 位 APK', '64-bit APK', 'arm64-v8a'],
      ['-armeabi-v7a.apk', '32 位 APK', '32-bit APK', 'armeabi-v7a'],
      ['-x86_64.apk', 'x86_64 APK', 'x86_64 APK', 'x86_64']
    ],
    windows: [
      ['.exe', 'EXE 安装包', 'EXE installer', 'x64'],
      ['-windows-x64.zip', 'ZIP 便携版', 'Portable ZIP', 'x64'],
      ['.msi', 'MSI 安装包', 'MSI installer', 'x64']
    ],
    linux: [
      ['_amd64.deb', 'DEB 安装包', 'DEB package', 'Ubuntu 24.04'],
      ['-linux-x64.tar.gz', 'TAR.GZ 便携版', 'Portable TAR.GZ', 'x64']
    ]
  };

  function initDownloads() {
    const tabs = $$('.platform-tabs button');
    const agent = navigator.userAgentData?.platform || navigator.userAgent;
    const platform = /Android/i.test(agent) ? 'android'
      : /Windows|Win32/i.test(agent) ? 'windows'
      : /Linux/i.test(agent) ? 'linux' : null;
    const recommended = tabs.find(tab => tab.id === 'os-' + platform);
    if (recommended) {
      recommended.append(document.createElement('small'));
    }

    function select(tab) {
      tabs.forEach(button => {
        const active = button === tab;
        button.setAttribute('aria-selected', String(active));
        button.tabIndex = active ? 0 : -1;
        document.getElementById(button.getAttribute('aria-controls')).hidden = !active;
      });
      $('.platform-tabs').style.setProperty('--os', tabs.indexOf(tab));
      $('.build').hidden = tab !== tabs[0];
    }
    tabs.forEach(tab => tab.addEventListener('click', () => select(tab)));
    $('.platform-tabs').addEventListener('keydown', event => {
      const i = tabs.indexOf(event.target);
      const next = { ArrowRight: i + 1, ArrowLeft: i - 1, Home: 0, End: tabs.length - 1 }[event.key];
      if (typeof next !== 'number') return;
      event.preventDefault();
      const tab = tabs[(next + tabs.length) % tabs.length];
      select(tab);
      tab.focus({ preventScroll: true });
    });
    select(location.hash === '#install' ? tabs[0] : recommended || tabs[0]);
  }

  function renderPackages(platform, definitions) {
    const { tag_name: tag, assets } = releaseData;
    const panel = $('#panel-' + platform);
    const container = $('.packages', panel);
    const english = lang === 'en';
    container.replaceChildren();
    for (const [suffix, zh, en, arch] of definitions) {
      const file = assets.find(asset => asset.name.endsWith(suffix));
      if (!file) continue;
      const link = document.createElement('a');
      link.className = 'package-link';
      link.href = RELEASES_URL + '/download/' + tag + '/' + encodeURIComponent(file.name);
      const label = document.createElement('strong');
      label.textContent = english ? en : zh;
      const info = document.createElement('small');
      const size = file.size ? (file.size / 1048576).toFixed(1) + ' MB' : '';
      info.textContent = [label.textContent.includes(arch) ? '' : arch, size].filter(Boolean).join(' · ');
      link.append(label, info);
      container.append(link);
    }
    const available = !!container.childElementCount;
    const badge = $('#os-' + platform + ' small');
    if (badge) {
      badge.textContent = available ? (english ? I18N['dl.recommended'] : '推荐')
        : (english ? I18N['dl.local'] : '本机');
    }
    const warning = $('.signing', panel);
    if (warning) warning.hidden = !available;
    if (!available) {
      const message = document.createElement('p');
      message.textContent = english ? tag + ' has no installer for this platform.' : tag + ' 未提供此平台的安装包';
      container.append(message);
    }
  }

  function renderRelease() {
    const { tag_name: tag, published_at: published, body } = releaseData;
    $('[data-release="version"]').textContent = tag;
    $('[data-release="date"]').textContent = published ? new Date(published).toLocaleDateString(
      lang === 'en' ? 'en-US' : 'zh-CN', { year: 'numeric', month: 'long', day: 'numeric' }
    ) : '';
    for (const [platform, types] of Object.entries(formats)) renderPackages(platform, types);

    // 新版本没有更新说明时，保留内置摘要，并明确标注摘要对应的版本。
    const notesTag = body ? tag : bundled.tag_name;
    const summary = $('.highlights');
    const notes = $('#release-body');
    summary.hidden = notesTag !== bundled.tag_name;
    notes.hidden = !summary.hidden;
    if (!notes.hidden) notes.innerHTML = renderMarkdown(body);
    $('[data-release="notes-version"]').textContent = notesTag;
    $('.log-more').href = RELEASES_URL + '/tag/' + notesTag;
  }

  function acceptRelease(data) {
    if (!/^v\d+\.\d+\.\d+$/.test(data?.tag_name) || data.draft || data.prerelease ||
        !Number.isFinite(Date.parse(data.published_at)) ||
        data.tag_name.localeCompare(releaseData.tag_name, 'en', { numeric: true }) < 0 ||
        !Array.isArray(data.assets)) return false;
    const assets = data.assets.filter(a => typeof a?.name === 'string' &&
      /^pixiv[-_]?reader[-_][\w.~-]+$/i.test(a.name) &&
      Object.values(formats).some(types => types.some(([suffix]) => a.name.endsWith(suffix))));
    if (!assets.length) return false;
    releaseData = {
      tag_name: data.tag_name, published_at: data.published_at,
      body: typeof data.body === 'string' ? data.body.trim() : '',
      assets: assets.map(({ name, size }) => ({ name, size }))
    };
    return true;
  }

  async function loadRelease() {
    let cached;
    let retryAfter = 0;
    try {
      cached = JSON.parse(localStorage.getItem(CACHE_KEY) || sessionStorage.getItem(CACHE_KEY));
      retryAfter = Number(sessionStorage.getItem('pr_release_retry'));
    } catch { /* 隐私模式或旧缓存不可用时使用内置版本 */ }
    const valid = acceptRelease(cached);
    renderRelease();
    if (Date.now() < retryAfter || (valid && Date.now() - cached.checkedAt < 15 * 60 * 1000)) return;

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 6500);
    try {
      const res = await fetch(API_URL, { signal: controller.signal, headers: { Accept: 'application/vnd.github+json' } });
      if (res.status === 403 || res.status === 429) {
        const reset = Number(res.headers.get('X-RateLimit-Reset')) * 1000;
        const retry = reset > Date.now() ? reset : Date.now() + 5 * 60 * 1000;
        sessionStorage.setItem('pr_release_retry', String(retry));
        return;
      }
      if (!res.ok || !acceptRelease(await res.json())) return;
    } catch {
      return;
    } finally {
      clearTimeout(timer);
    }
    renderRelease();
    try {
      localStorage.setItem(CACHE_KEY, JSON.stringify({ ...releaseData, checkedAt: Date.now() }));
    } catch { /* 存储受限不影响本次展示 */ }
  }

  /* ── 更新日志渲染（markdown 子集，先转义再处理标记） ──── */

  /** 行内标记：**加粗**、`代码`、[链接](url)；输入已整体转义 */
  function inlineMd(s) {
    return esc(s)
      .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
      .replace(/`([^`]+)`/g, '<code>$1</code>')
      .replace(/\[([^\]]+)\]\((https:\/\/[^)\s]+)\)/g, '<a href="$2" target="_blank" rel="noopener">$1</a>');
  }

  /** 极简 markdown → HTML：仅支持 ### 标题、- 列表、行内标记与普通段落 */
  function renderMarkdown(src) {
    const out = [];
    let inList = false;
    const closeList = () => { if (inList) { out.push('</ul>'); inList = false; } };

    for (const raw of String(src || '').split(/\r?\n/)) {
      const line = raw.trim();
      if (!line) { closeList(); continue; }
      const heading = line.match(/^#{2,4}\s+(.*)$/);
      if (heading) { closeList(); out.push(`<h4>${inlineMd(heading[1])}</h4>`); continue; }
      const item = line.match(/^[-*]\s+(.*)$/);
      if (item) {
        if (!inList) { out.push('<ul>'); inList = true; }
        out.push(`<li>${inlineMd(item[1])}</li>`);
        continue;
      }
      closeList();
      out.push(`<p>${inlineMd(line)}</p>`);
    }
    closeList();
    return out.join('');
  }

  function initHints() {
    const layer = $('.hints');
    const label = $('#label-tip');
    let tip;
    let trigger;
    let timer;
    function hide() {
      clearTimeout(timer);
      if (tip) tip.hidden = true;
      tip = trigger = null;
    }
    function show(button) {
      hide();
      trigger = button;
      tip = document.getElementById(button.getAttribute('aria-describedby')) || label;
      if (tip === label) tip.textContent = button.getAttribute('aria-label');
      tip.hidden = false;
      const rect = button.getBoundingClientRect();
      const left = rect.left + (rect.width - tip.offsetWidth) / 2;
      tip.style.left = Math.max(10, Math.min(innerWidth - tip.offsetWidth - 10, left)) + 'px';
      const right = rect.right + 8;
      const room = button.closest('.package-info')?.getBoundingClientRect().right;
      if (right + tip.offsetWidth <= room) {
        tip.style.left = right + 'px';
        tip.style.top = Math.max(10, rect.top + (rect.height - tip.offsetHeight) / 2) + 'px';
      } else {
        const top = rect.top - tip.offsetHeight - 10;
        tip.style.top = (top > $('.nav').offsetHeight ? top : rect.bottom + 10) + 'px';
      }
    }
    // 让提示脱离滚动动画的变换层，避免被卡片裁切。
    for (const button of $$('[data-tip]')) {
      const description = document.getElementById(button.getAttribute('aria-describedby'));
      if (description) layer.append(description);
      button.addEventListener('pointerenter', e => {
        if (e.pointerType === 'touch') return;
        hide();
        timer = setTimeout(() => show(button), 260);
      });
      button.addEventListener('pointerleave', e => {
        if (e.pointerType !== 'touch') hide();
      });
      button.addEventListener('focus', () => {
        if (button.matches(':focus-visible')) show(button);
      });
      button.addEventListener('blur', hide);
      button.addEventListener('click', e => {
        const touch = e.pointerType === 'touch';
        if (button.classList.contains('hint') || (touch && description)) {
          if (touch && trigger === button) hide();
          else show(button);
        } else hide();
      });
    }
    document.addEventListener('pointerdown', e => {
      if (trigger && !trigger.contains(e.target)) hide();
    });
    document.addEventListener('keydown', e => { if (e.key === 'Escape') hide(); });
    window.addEventListener('scroll', hide, { passive: true });
    window.addEventListener('resize', hide);
  }

  function initFaq() {
    const topics = $$('.faq-list button');
    topics.forEach(topic => topic.addEventListener('click', () => {
      for (const button of topics) {
        const open = button === topic && button.getAttribute('aria-expanded') !== 'true';
        button.setAttribute('aria-expanded', String(open));
        document.getElementById(button.getAttribute('aria-controls')).hidden = !open;
      }
    }));
  }

  function bindSwipe(element, advance) {
    let drag;
    let swiped = false;
    element.addEventListener('pointerdown', e => {
      if (e.button || !e.isPrimary) return;
      const link = e.target.closest('a, #viewer-image');
      if (!link) return;
      link.setPointerCapture(e.pointerId);
      drag = { id: e.pointerId, x: e.clientX, y: e.clientY };
      swiped = false;
    });
    element.addEventListener('pointermove', e => {
      if (e.pointerId !== drag?.id) return;
      const dx = e.clientX - drag.x;
      if (!swiped && (Math.abs(dx) < 8 || Math.abs(dx) < Math.abs(e.clientY - drag.y))) return;
      swiped = true;
      element.classList.add('dragging');
      element.style.setProperty('--drag', 86 * Math.tanh(dx / 150) + 'px');
    });
    function release(e) {
      if (e.pointerId !== drag?.id) return;
      const dx = e.clientX - drag.x;
      drag = null;
      element.classList.remove('dragging');
      element.style.removeProperty('--drag');
      if (swiped && e.type === 'pointerup' && Math.abs(dx) > 38) {
        advance(dx < 0 ? 1 : -1);
      }
    }
    element.addEventListener('pointerup', release);
    element.addEventListener('pointercancel', release);

    element.addEventListener('click', e => {
      if (swiped && e.detail) e.preventDefault();
    }, true);
  }

  function initGallery(tab) {
    const viewer = $('#viewer');
    const image = $('#viewer-image');
    let turnPage;
    let returnFocus;

    function display(links, index) {
      const preview = $('img', links[index]);
      const width = preview.naturalWidth || preview.width;
      const height = preview.naturalHeight || preview.height;
      image.width = width;
      image.height = height;
      image.style.setProperty('--ratio', width / height);
      image.src = links[index].href;
      image.alt = preview.alt;
      $('#viewer-title').textContent = preview.alt + ' · ' + (index + 1) + ' / ' + links.length;
    }

    function connect(stage, controls, initial) {
      const links = $$('a', stage);
      const buttons = $$('button', controls);
      const labels = $$('.frame-labels span', stage.parentElement);
      const half = Math.floor(links.length / 2);
      let current;
      function select(index) {
        current = (index + links.length) % links.length;
        controls.style.setProperty('--choice', current);
        links.forEach((link, i) => {
          const selected = current === i;
          link.dataset.position = (i - current + links.length + half) % links.length - half;
          link.tabIndex = selected ? 0 : -1;
          if (labels.length) {
            link.inert = !selected;
            labels[i].hidden = !selected;
          } else {
            link.setAttribute('aria-hidden', String(!selected));
          }
          buttons[i].setAttribute('aria-pressed', String(selected));
        });
      }
      function advance(delta) {
        select(current + delta);
        if (viewer.open) display(links, current);
      }
      select(initial);
      bindSwipe(stage, advance);
      buttons.forEach((button, i) => button.addEventListener('click', () => select(i)));
      controls.addEventListener('keydown', e => {
        if (!['ArrowLeft', 'ArrowRight'].includes(e.key)) return;
        e.preventDefault();
        select(buttons.indexOf(e.target) + (e.key === 'ArrowRight' ? 1 : -1));
        buttons[current].focus({ preventScroll: true });
      });
      links.forEach((link, i) => link.addEventListener('click', e => {
        if (e.defaultPrevented || e.metaKey || e.ctrlKey || e.shiftKey) return;
        if (i !== current) {
          e.preventDefault();
          select(i);
        } else if (viewer.showModal) {
          e.preventDefault();
          turnPage = advance;
          returnFocus = () => links[current].focus({ preventScroll: true });
          display(links, current);
          viewer.showModal();
        }
      }));
    }

    const initial = $$('[data-scene]').findIndex(b => b.dataset.scene === (tab === 'phone' ? 'home' : tab));
    connect($('.deck'), $('.choices'), initial < 0 ? 2 : initial);
    for (const group of $$('.platforms figure')) {
      const controls = document.createElement('div');
      controls.className = 'thumbnails';
      const labels = document.createElement('div');
      labels.className = 'frame-labels';
      labels.setAttribute('aria-live', 'polite');
      const bar = document.createElement('div');
      bar.className = 'frame-bar';
      for (const img of $$('.frames img', group)) {
        const caption = document.createElement('span');
        caption.dataset.i18n = img.dataset.i18nAlt;
        caption.textContent = img.alt;
        labels.append(caption);
        const button = document.createElement('button');
        button.type = 'button';
        button.append(img.cloneNode());
        controls.append(button);
      }
      bar.append(labels, controls);
      group.append(bar);
      connect($('.frames', group), controls, 0);
    }

    bindSwipe(image, delta => turnPage(delta));
    viewer.addEventListener('click', e => {
      if (e.target === viewer) viewer.close();
      if (e.target.dataset.step) turnPage(Number(e.target.dataset.step));
    });
    viewer.addEventListener('close', () => returnFocus?.());
    viewer.addEventListener('keydown', e => {
      if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
        e.preventDefault();
        turnPage(e.key === 'ArrowLeft' ? -1 : 1);
      }
    });
    if (tab === 'tablet' && !location.hash) $('#tablet').scrollIntoView({ block: 'center' });
  }

  function initNav() {
    const header = $('.nav');
    const toggle = $('#nav-toggle');
    const features = $('#features');
    const wideList = $('.wide-list');
    const panels = $$('.platforms figure');
    const reduced = matchMedia('(prefers-reduced-motion: reduce)');

    // 在语言快照之前复用图注，桌面目录和移动端图片保持同一顺序。
    for (const panel of panels) {
      const link = document.createElement('a');
      link.href = '#' + panel.id;
      const caption = document.createElement('span');
      caption.className = 'legend';
      caption.append(...$('.legend', panel).cloneNode(true).children);
      link.append(caption);
      wideList.append(link);
    }

    function setMenu(open) {
      header.classList.toggle('nav-open', open);
      toggle.setAttribute('aria-expanded', String(open));
    }
    toggle.addEventListener('click', event => {
      const open = !header.classList.contains('nav-open');
      setMenu(open);
      if (open && !event.detail) $('.nav-links a').focus({ preventScroll: true });
    });
    matchMedia('(min-width: 931px)').addEventListener('change', () => setMenu(false));
    document.addEventListener('keydown', event => {
      if (event.key === 'Escape' && header.classList.contains('nav-open')) {
        setMenu(false);
        toggle.focus();
      }
    });
    document.addEventListener('click', event => {
      if (!header.contains(event.target)) setMenu(false);
    });

    // 使用布局坐标，避免截图的缩放和倾斜改变滚动目标。
    function panelLine() {
      const firstCenter = panels[0].offsetTop - features.offsetTop + panels[0].offsetHeight / 2;
      return Math.min((innerHeight + header.offsetHeight) / 2, header.offsetHeight + firstCenter);
    }
    const links = $$('.nav-links a, .get');
    const sections = links.map(link => $(link.hash));
    const index = $$('a', wideList);
    function mark(items, i) {
      const prev = items.find(item => item.hasAttribute('aria-current'));
      if (prev === items[i]) return;
      prev?.removeAttribute('aria-current');
      items[i]?.setAttribute('aria-current', 'location');
    }
    function update() {
      const y = scrollY + header.offsetHeight + 24;
      let section = sections.findIndex(el => el.offsetTop <= y && y < el.offsetTop + el.offsetHeight);
      // 高窗口可能同时容纳最后几个区块，滚到页底时优先标记实际点击的目标。
      if (scrollY + innerHeight >= document.documentElement.scrollHeight - 2) {
        const target = links.findIndex((link, i) => link.hash === location.hash &&
          sections[i].offsetTop >= y - 26);
        section = target >= 0 ? target : links.findIndex(link => link.hash === '#changelog');
      }
      const line = scrollY + panelLine();
      const panel = panels.findIndex((el, i) => !panels[i + 1] ||
        line < (el.offsetTop + el.offsetHeight + panels[i + 1].offsetTop) / 2);
      mark(links, section);
      if (!index[panel].hasAttribute('aria-current')) {
        wideList.style.setProperty('--panel', panel);
        mark(index, panel);
      }
    }
    window.addEventListener('scroll', update, { passive: true });
    window.addEventListener('resize', update);
    update();

    // 只有主动点击站内导航时才控制滚动。任何手动输入立即交还控制权。
    let frame;
    function cancel() {
      cancelAnimationFrame(frame);
    }
    for (const type of ['wheel', 'touchstart', 'pointerdown', 'keydown', 'popstate']) {
      window.addEventListener(type, cancel, { passive: true });
    }
    function navigate(event) {
      if (event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      const hash = event.currentTarget.hash;
      const target = $(hash);
      if (!target) return;
      event.preventDefault();
      setMenu(false);
      cancel();
      const start = scrollY;
      const width = innerWidth;
      const top = panels.includes(target)
        ? target.offsetTop + target.offsetHeight / 2 - panelLine()
        : target.offsetTop - header.offsetHeight;
      const end = Math.max(0, Math.min(top, document.documentElement.scrollHeight - innerHeight));
      const distance = end - start;
      if (location.hash !== hash) history.pushState(null, '', hash);
      const duration = Math.min(1350, 350 + 16 * Math.sqrt(Math.abs(distance)));
      let elapsed = 0;
      let previous;
      function move(now) {
        if (innerWidth !== width) return;
        // 首次解码或合成较慢时限制单帧位移，避免补帧时跳过整段截图。
        elapsed += Math.min(32, now - (previous ?? now));
        previous = now;
        const t = reduced.matches || Math.abs(distance) < 2 ? 1 : Math.min(1, elapsed / duration);
        const eased = (1 - Math.cos(Math.PI * t)) / 2;
        window.scrollTo({ top: start + distance * eased, behavior: 'instant' });
        if (t < 1) frame = requestAnimationFrame(move);
        else {
          target.focus({ preventScroll: true });
          update();
        }
      }
      frame = requestAnimationFrame(move);
    }
    $$('.nav a[href^="#"], .wide-list a').forEach(link => link.addEventListener('click', navigate));
  }

  /* ── 主题：深色 / 亮色 / 跟随系统 ─────────────────────── */

  const THEME_KEY = 'pr_theme';
  const modes = $$('[data-mode]');
  const THEME_MEDIA = window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null;
  let theme = 'system';

  /** 当前系统是否偏好深色（无 matchMedia 时按深色兜底） */
  function systemPrefersDark() {
    return THEME_MEDIA ? THEME_MEDIA.matches : true;
  }

  /** 把偏好落到 <html data-theme>、theme-color 与按钮图标 / 标签上 */
  function applyTheme() {
    const dark = theme === 'dark' || (theme === 'system' && systemPrefersDark());
    document.documentElement.dataset.theme = dark ? 'dark' : 'light';
    const meta = $('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', dark ? '#000000' : '#FFFFFF');

    modes.forEach(button => button.setAttribute('aria-pressed', String(button.dataset.mode === theme)));
    $('.theme-picker').style.setProperty('--mode', modes.findIndex(button => button.dataset.mode === theme));
  }

  function initTheme() {
    try { theme = localStorage.getItem(THEME_KEY) || 'system'; } catch { /* 使用系统主题 */ }
    const query = new URLSearchParams(location.search).get('theme');
    const valid = value => modes.some(button => button.dataset.mode === value);
    if (!valid(theme)) theme = 'system';
    if (valid(query)) theme = query;
    applyTheme();
    for (const button of modes) {
      button.addEventListener('click', () => {
        theme = button.dataset.mode;
        try { localStorage.setItem(THEME_KEY, theme); } catch { /* 仅本次生效 */ }
        applyTheme();
      });
    }
    THEME_MEDIA?.addEventListener('change', () => { if (theme === 'system') applyTheme(); });
  }

  /* ── 启动 ─────────────────────────────────────────────── */
  const params = new URLSearchParams(location.search);
  initTheme();
  initNav();
  initDownloads();
  initHints();
  initFaq();
  initGallery(params.get('tab'));
  initLang();
  if (params.get('lang') === 'en') setLang('en');
  loadRelease();
})();
