### 修复

- **检查更新遇 GitHub API 403/429 自动降级网页端**：共享代理节点等出口 IP 触发 GitHub 匿名 API 限流时，自动回退至不计入 REST API 配额的 GitHub Releases 网页端点（正式版走 `releases/latest` 重定向与附件页，预发布版走 `releases.atom` 与附件页），完整恢复版本检测、更新日志展示与 APK 应用内下载。

### 优化

- **检查更新接入 ETag 条件缓存与可读限流提示**：请求附带 `If-None-Match`，命中 `304 Not Modified` 直接复用缓存且不消耗配额；当 API 与网页降级均受限时，按 `X-RateLimit-Reset` 提示切换节点或预计可重试时间（简/繁/英三语）。
