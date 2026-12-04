# Pocket AI — 本地 AI 手机客户端

本项目已从 Antigravity ACP 远程/终端桥接原型转向真正的手机本地 AI 对话应用。

## 目标
- 原生 Android 对话界面，类似常见 AI 助手。
- 使用 Google LiteRT-LM Kotlin Runtime 在手机本地推理。
- 不需要 Termux、电脑、API Key、云端推理服务或中转服务器。
- 模型文件由用户自行下载并导入；模型不塞进 APK，避免 APK 膨胀。

## 首次使用
1. 安装 APK。
2. 在应用内打开模型下载页，按页面要求接受 Gemma 模型许可条款。
3. 下载 LiteRT-LM 格式的 Gemma 3 1B INT4 模型（约 584 MB）。
4. 回到应用，点「导入 .litertlm 模型」选择文件。
5. 点「加载模型」，之后直接对话。

模型页面：https://huggingface.co/litert-community/Gemma3-1B-IT
建议文件：gemma3-1b-it-int4.litertlm

## 当前边界
- 模型完全在手机运行，聊天内容不发送给云端模型服务。
- 当前版本提供本地聊天和编程问答；尚未接入项目文件读写、终端执行、自动修改代码、图像/语音。
- 1B 模型是轻量模型，不等同于 GPT-6 或 Antigravity 大模型；复杂编程任务能力有限。
- 首次模型加载会占用内存，运行时请保留足够可用内存。
- Gemma 模型受其许可条款约束，使用前请阅读并接受。

## Runtime
Google LiteRT-LM Kotlin API: https://ai.google.dev/edge/litert-lm
