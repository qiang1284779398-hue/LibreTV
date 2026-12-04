# Gravity Pocket — Antigravity ACP Android 原型

## 当前状态

这是一个 Android 原生聊天界面原型，使用 ACP JSON-RPC 与 Antigravity CLI 通信。**当前版本还不是独立客户端**：现有连接方式仍要求同一台手机上的 Termux 启动 ACP 桥接服务。

- 不使用 Gemma 或其他本地模型冒充 Antigravity。
- 不使用云端中转服务器或远程桌面。
- 不提取、复制或转交 Google 登录令牌。
- Android UI 负责显示 Agent 消息、工具活动和权限审批。

## 当前构建中的技术验证

正在增加一个 APK 内置的 Android ARM64 原生进程探针，用来验证 Android 16 应用能否从 APK 自带的 nativeLibraryDir 启动原生子进程。

探针只验证 Android 进程启动机制，不是 Antigravity CLI，也不代表官方 CLI 已能在普通 APK 沙盒中运行。

## 独立运行的阻塞项

Google 官方文档说明，ACP 客户端通过启动 `agy acp` 子进程并经 stdin/stdout 交换 JSON-RPC；官方 Android CLI 支持说明指向 Termux 环境。普通 Android APK 还需要验证：

1. 官方 Android CLI 及其运行时依赖能否在应用私有目录内启动；
2. 官方 Google 登录回调能否在应用内安全完成，凭据继续由 CLI 自己管理；
3. Android Storage Access Framework 的项目目录能否安全映射为 CLI 可访问的工作目录；
4. CLI 的 shell、Git、文件操作等工具是否在应用沙盒内正常工作。

在这些项目通过真实设备测试前，不会宣称“无需 Termux、安装 APK 即可直接使用”。

## 构建

GitHub Actions 会构建 ARM64 Android Debug APK，并上传原始 `app-debug.apk`：

https://github.com/qiang1284779398-hue/LibreTV/actions

## 官方协议参考

- ACP 文档：https://antigravity.google/docs/cli/acp
- ACP 客户端认证与配置：https://antigravity.google/docs/ide/extensions/acp/
- CLI 入门：https://antigravity.google/docs/getting-started
