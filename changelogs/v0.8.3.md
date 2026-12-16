### 修复

- **修复免责声明页与外观风格向导底栏撑满整屏问题**：移除 `DisclaimerScreen` 与 `AppearanceSetupScreen` 中 `Scaffold.bottomBar` 内误用的全屏高度 `AdaptiveContentBox`，改为包裹内容高度并居中限宽布局，解决勾选栏与操作按钮被顶至状态栏下方并遮挡正文内容的问题。
