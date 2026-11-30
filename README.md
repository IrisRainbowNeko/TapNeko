<p align="center"><img src="icon/final.png" width="128" alt="TapNeko icon"></p>

<h1 align="center">TapNeko</h1>

<p align="center">An on-device AI agent that operates your Android phone for you.<br>
在手机上运行的 AI 智能体：你说一句话，它替你点、滑、输入。</p>

<p align="center"><a href="#中文">中文</a> · <a href="#english">English</a></p>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/chat.png" width="240"><br><sub>对话页 · Chat</sub></td>
    <td align="center"><img src="docs/screenshots/agent-view.png" width="240"><br><sub>Agent View：每一步的思考和操作 · Each step's reasoning and actions</sub></td>
    <td align="center"><img src="docs/screenshots/running.png" width="240"><br><sub>执行中的悬浮窗 · Floating panel while running</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/result-card.png" width="240"><br><sub>结果卡片 · Result card</sub></td>
    <td align="center"><img src="docs/screenshots/model-effort.png" width="240"><br><sub>每个会话的模型和思考强度 · Per-chat model and effort</sub></td>
    <td align="center"><img src="docs/screenshots/approval-modes.png" width="240"><br><sub>审批模式 · Approval modes</sub></td>
  </tr>
</table>

---

## 中文

TapNeko 通过无障碍服务读取屏幕，把界面元素和截图交给你配置的大模型，再按模型的决定点击、滑动、输入，直到任务完成。整个智能体循环都跑在手机上，不需要电脑或 ADB。

### 功能

- **对话式任务**：ChatGPT 风格的会话界面，支持多轮追问（后续消息会带上之前的对话和操作记录）、附带图片、查看历史会话。发送后对话页留在前台，只有需要操作手机界面时智能体才切出去（打开应用，或切到你打开对话前看的页面）；只跑 SSH、shell 或直接回答的任务不会离开对话页，手机上的操作做完、只剩远程命令时也会切回来。
- **Agent View**：每一步的思考、操作、审批和提问都以时间线形式实时展示，可展开查看细节。
- **审批模式**（参考 Codex）：
  - 每次询问：支付、发送、删除等敏感操作和 shell 命令都要你在悬浮窗上点「允许」。
  - 替我审批：由一个低强度的审核模型判断放行、拒绝或交给你确认；涉及付款时始终问你。
  - 完全放行：不再询问（会先弹出风险提示）。
- **每个会话独立的模型和思考强度**：在输入框旁的胶囊按钮里切换，默认跟随设置。
- **多种模型接口**：Claude（Anthropic Messages）、DeepSeek、OpenAI Responses、OpenAI 兼容的 Chat Completions，可从接口拉取模型列表。每种接口的地址、Key 和模型分开保存，切换后再切回不用重填。
- **DeepSeek**：选「DeepSeek」并填入 API Key 即可，默认模型 `deepseek-flash`（能看截图）。`deepseek-v4-pro` 只接受文字，会自动改为只发送屏幕元素列表，不发截图。思考强度按 DeepSeek 实际支持的档位显示：默认 / 不思考 / 低 / 高 / 极限。
- **Shizuku shell（可选）**：授权 Shizuku 并打开开关后，智能体可以以 shell 身份执行命令；只读命令直接执行，其余按审批模式处理，危险命令始终询问。
- **后台运行（虚拟屏幕，Android 14+，需要 Shizuku）**：打开「设置 → 能力 → 后台运行」后，智能体在一块看不见的虚拟屏幕上打开应用、点按和输入，你可以同时正常使用手机。悬浮小窗实时显示后台屏幕的画面和进度，可以随时「停止」或点「前台」把它移到你的屏幕上接手。点小窗标题栏（或画面）可以把它收成一个小气泡，只显示「后台 · 第 N 步」，看视频时不挡画面，再点一下展开。后台打开的应用会被静音；虚拟屏幕在任务之间保留（追问时接着上次的画面），空闲 15 分钟或点「关闭」后释放。限制：同一个应用不能同时出现在两块屏幕上（要用你正在前台用的应用时会先问你）；后台屏幕没有桌面、通知栏和软键盘，只有返回键；禁止截屏的页面（支付、密码）在后台是黑的。锁屏后任务仍会继续，但锁屏时预览窗不显示画面。
- **SSH 远程电脑**：在「设置 → SSH 主机」里添加电脑（密码、导入的私钥，或应用自己生成的 Ed25519 密钥），智能体就能登录上去执行命令，比如「看看台式机硬盘还剩多少」「在服务器上看看 nginx 日志」。智能体只能连接你添加的主机；只读查询直接执行，其余命令按审批模式处理，读取密钥等凭据文件也要审批。首次连接时记住主机指纹，之后指纹变化会拒绝连接。可以给每台电脑写备注（用途、项目目录），会告诉智能体。主机可以分组（可折叠、带颜色），可以设置 SOCKS5 代理（比如手机上 Clash 的混合端口），也可以从 JSON 文件批量导入（见下方格式）。
- **悬浮窗**：执行中显示进度和「停止」，任务结束后显示结果卡片（复制 / 详情）。
- **选项回复提问**：智能体提问时（比如「发给哪个张三？」「要哪个规格？」），会给出几个候选回复，直接在悬浮窗上选一个再点「确定」就能回复（防止误触），不用回到应用打字；对话页里也会显示成可选的选项。想回复别的内容就点「自己输入」。
- **跟随你的语言**：发给模型的提示词、工具说明和屏幕标注都是英文（模型对英文指令的理解更稳），结果卡片、提问和候选回复会用你这条消息的语言。
- **技能**：技能是一段 Markdown 说明，教智能体怎么做某类事（比如「微信发消息」「整理桌面图标」）。智能体能看到已启用技能的名称和简介，需要时再读全文，所以技能多也不怎么占上下文。「设置 → 技能」里可以开关、编辑、新建，或从 `.md` 文件导入（文件开头可以写 `name` / `description` / `app` 三行 front matter，没有的话用文件名当名称）。自带几个内置技能，改过的内置技能可以恢复默认。任务完成后点对话里的「存为技能」，模型会把这次的做法（包括走过的弯路）总结成一个技能，你检查、修改后保存。
- **更多操作工具**：除了点按、输入、滑动，智能体还可以：
  - 拖动（按住、移动、松开），用来移动桌面图标、给列表排序、拖滑块；
  - 滚动查找，一直滚到出现某段文字为止；
  - 等待某段文字出现或消失，不用干等固定时间；
  - 直接打开网页链接、应用链接（如 `weixin://`）或系统设置的某一页（Wi-Fi、电池、某个应用的详情页等）；
  - 列出已安装的应用，并打开工作资料、分身或私密空间里的应用（如 `Chrome [work]`）。
- **应用内更新**：「设置 → 更新」里可以手动检查 GitHub 上的最新版本，也可以每天第一次打开时自动检查（可关闭，可跳过某个版本）。下载后用 GitHub 公布的 SHA-256 校验，再交给系统安装器，由你确认安装。第一次更新时系统会要求允许 TapNeko「安装未知应用」。
- **省 token 的上下文管理**：原生工具调用、Set-of-Mark 截图标注、旧截图压缩为一行摘要、长任务自动压缩上下文。

### 要求

- Android 11（API 30）及以上
- 一个大模型 API（Anthropic、DeepSeek、OpenAI Responses 或任何 OpenAI 兼容服务）和 API Key
- 可选：[Shizuku](https://shizuku.rikka.app/)，用于 shell 能力和后台运行（后台运行还需要 Android 14+）
- 可选：开着 SSH 服务的电脑。Android 17 及以上连接局域网里的电脑需要允许「本地网络」权限（添加主机时会请求）

### 隐私提示

开启无障碍服务后，当前屏幕上的内容（包括聊天记录和个人信息）以及截图会被发送到你在设置中配置的模型服务。请只使用你信任的服务，并留意敏感页面。API Key 只保存在本机的应用数据里；SSH 主机（含密码和私钥）用 Android Keystore 里的密钥加密后保存在本机。通过 SSH 执行的命令及其输出也会发送给模型服务。

### 使用

1. 安装 APK，打开 TapNeko，在「设置」里填写接口类型、Base URL、API Key 和模型。
2. 按提示在系统设置里开启 TapNeko 无障碍服务（悬浮窗由无障碍服务绘制，不需要额外权限）。
3. 回到对话页，输入任务（例如「打开设置，看看系统版本和安全补丁日期」），点发送。

### 批量导入 SSH 主机

「设置 → SSH 主机 → 从文件导入」读取这样的 JSON 文件。按名称合并：同名主机会被覆盖，其余新增。

```json
{
  "groups": [{ "name": "实验室", "color": 2 }],
  "hosts": [
    {
      "name": "3090-1", "group": "实验室",
      "host": "203.0.113.5", "port": 22, "user": "alice",
      "auth": "key", "privateKey": "-----BEGIN OPENSSH PRIVATE KEY-----\n…",
      "proxy": "127.0.0.1:7890",
      "hostKey": "ssh-ed25519 AAAAC3Nza…",
      "note": "8 张 3090，代码在 ~/proj"
    }
  ]
}
```

- `auth`：`key`（配合 `privateKey`、可选 `passphrase`）、`password`（配合 `password`）或 `appKey`（应用自己的密钥）
- `hostKey` 可选，格式同 `known_hosts` 的「类型 base64」；不填则首次连接时记住
- `proxy` 可选，SOCKS5 代理；`color` 是 0–7 的颜色编号
- 文件里有私钥和密码，导入后记得删掉

### 构建

需要 JDK 17+ 和 Android SDK（compileSdk 37）。

```bash
./gradlew :app:assembleDebug
```

Release 构建使用 R8 压缩。签名用的 `sign.sh` 和 `build.sh` 会读取项目根目录下的 `local.build.env`（不提交到仓库），可以在里面设置：

```bash
JAVA_HOME=/path/to/jdk
ANDROID_HOME=$HOME/Android/Sdk
GRADLE_PROXY=127.0.0.1:7890        # 可选，Gradle 下载代理
KEYSTORE=$HOME/keys/release.jks
KEY_ALIAS=release
KEY_PASS_FILE=$HOME/keys/release.pass
BUILD_TOOLS=$HOME/Android/Sdk/build-tools/36.0.0
```

然后：

```bash
./build.sh :app:assembleRelease && ./sign.sh   # 输出 TapNeko.apk
```

### 项目结构

| 文件 | 作用 |
| --- | --- |
| `AgentService.kt` | 无障碍服务：读屏、截图、执行手势和输入 |
| `ScreenReader.kt` | 把窗口树整理成带编号的元素列表 |
| `Agent.kt` | 智能体循环、审批、上下文压缩 |
| `Sessions.kt` / `Tools.kt` / `Llm.kt` | 各模型接口的会话、工具定义和 HTTP 客户端 |
| `Conversations.kt` | 会话和消息的存储 |
| `MainActivity.kt` / `Theme.kt` | Jetpack Compose 界面 |
| `Overlay.kt` | 悬浮窗（进度、确认、结果卡片、后台屏幕预览） |
| `ShellService.kt` / `ShizukuShell.kt` | Shizuku shell 服务 |
| `VirtualScreen.kt` | 后台虚拟屏幕（创建、画面、启动应用、移到前台） |
| `Ssh.kt` / `SshSettings.kt` | SSH 主机的存储、连接与执行（JSch），以及设置界面 |
| `Updater.kt` | 从 GitHub Releases 检查、下载、校验并安装新版本 |
| `Skills.kt` / `SkillsUi.kt` / `assets/skills/` | 技能的存储、导入、提示词和「存为技能」，设置界面，以及内置技能 |

---

## English

TapNeko reads the screen through an accessibility service, hands the UI elements and a screenshot to the model you configure, and taps, swipes and types as the model decides until the task is done. The whole agent loop runs on the phone; no computer or ADB is needed.

### Features

- **Chat-style tasks**: a ChatGPT-like conversation UI with follow-ups (later messages carry the earlier conversation and actions), image attachments and chat history. After you send, the chat stays in front; the agent leaves it only when it needs the phone UI (to open an app, or to look at the page you had open before the chat). Tasks that only use SSH, shell or a direct answer never leave the chat, and once the phone part is done and only remote commands are left, the agent switches back to it.
- **Agent View**: each step's reasoning, actions, approvals and questions are shown live as a timeline you can expand.
- **Approval modes** (inspired by Codex):
  - Ask every time: sensitive actions (paying, sending, deleting, …) and shell commands wait for you to tap "Allow" on the floating panel.
  - Approve for me: a low-effort reviewer model allows, denies or hands it to you; anything involving payment always asks you.
  - Full access: never asks (after a risk warning).
- **Per-chat model and reasoning effort**: switch them from the pill next to the input box; defaults follow settings.
- **Several model APIs**: Claude (Anthropic Messages), DeepSeek, OpenAI Responses and OpenAI-compatible Chat Completions, with model lists fetched from the API. Each API keeps its own URL, key and model, so switching back and forth doesn't lose them.
- **DeepSeek**: pick "DeepSeek" and enter an API key. The default model `deepseek-flash` can see screenshots; `deepseek-v4-pro` is text-only, so only the element list is sent. Effort levels match what DeepSeek supports: default / no thinking / low / high / max.
- **Shizuku shell (optional)**: with Shizuku authorized and the switch on, the agent can run commands as the shell user. Read-only commands run directly, others follow the approval mode, and dangerous ones always ask.
- **Background mode (virtual screen, Android 14+, needs Shizuku)**: turn on Settings → 能力 → 后台运行 and the agent opens apps, taps and types on an invisible virtual display while you keep using the phone. A small floating window shows a live picture of that screen and the progress, with Stop, and 前台 to move it to your screen and take over. Tap its title bar (or the picture) to fold it into a small "后台 · 第 N 步" bubble, e.g. while you watch a video; tap again to unfold. Apps opened there are muted. The virtual screen stays between tasks (follow-ups continue where the last task stopped) and is released after 15 idle minutes or when you close it. Limits: an app can only be on one screen at a time (the agent asks before taking an app you have open); the background screen has no launcher, notification shade or soft keyboard, only Back; pages that block screen capture (payments, passwords) are black there. Tasks keep running while the phone is locked, but the preview shows no picture on the lock screen.
- **SSH to your computers**: add computers under Settings → SSH hosts (password, an imported private key, or an Ed25519 key the app generates) and the agent can log in and run commands, e.g. "how much disk space is left on my desktop" or "check the nginx logs on the server". It can only reach hosts you added; read-only queries run directly, other commands follow the approval mode, and reading key or credential files needs approval too. The host key is remembered on first connect and a changed key is refused. Notes per host (purpose, project directory) are passed to the agent. Hosts can be grouped (collapsible, color-coded), use a SOCKS5 proxy (e.g. a proxy app's mixed port on the phone), or be imported from a JSON file (format below).
- **Floating panel**: shows progress and Stop while running, and a result card (Copy / Details) when done.
- **Pick-and-confirm replies**: when the agent asks something ("Which Alex should I send it to?", "Which size?"), it offers a few candidate replies you can pick right on the floating panel and send with 确定 (so a stray tap doesn't answer); they also show as options in the chat. Tap "自己输入" to type something else.
- **Follows your language**: prompts, tool descriptions and screen annotations sent to the model are in English (models follow English instructions more reliably), while result cards, questions and suggested replies use the language of your message. The app UI itself is in Chinese.
- **Skills**: a skill is a Markdown note that teaches the agent how to do one kind of thing (e.g. "send a WeChat message", "arrange home-screen icons"). The agent sees the name and description of each enabled skill and reads the full text only when it needs it, so many skills cost little context. Under Settings → 技能 you can turn skills on and off, edit them, create new ones, or import `.md` files (an optional front matter with `name` / `description` / `app`; without it the file name becomes the name). A few built-in skills ship with the app, and an edited built-in skill can be reset. After a task finishes, tap 存为技能 in the chat and the model writes up what worked (and what didn't) as a skill for you to review and save.
- **More action tools**: besides tap, type and swipe, the agent can:
  - drag (press, hold, move, release) to move home-screen icons, reorder lists or move sliders;
  - scroll a list until a given text appears;
  - wait for a text to appear or disappear instead of waiting a fixed time;
  - open a web link, an app link (like `weixin://`) or a system settings page (Wi-Fi, battery, an app's details, …) directly;
  - list the installed apps and open apps in a work profile, clone or private space (e.g. `Chrome [work]`).
- **In-app updates**: Settings → 更新 checks GitHub for the latest release, by hand or automatically on the first launch each day (can be turned off, and a version can be skipped). The APK is checked against the SHA-256 GitHub publishes and handed to the system installer, which asks you to confirm. The first update asks you to allow TapNeko to install unknown apps.
- **Token-saving context management**: native tool calling, Set-of-Mark screenshot labels, old screenshots collapsed to a one-line summary, and automatic context compaction on long tasks.

### Requirements

- Android 11 (API 30) or later
- An LLM API (Anthropic, DeepSeek, OpenAI Responses or any OpenAI-compatible service) and an API key
- Optional: [Shizuku](https://shizuku.rikka.app/) for shell access and background mode (which also needs Android 14+)
- Optional: a computer running an SSH server. On Android 17 and later, reaching computers on the local network needs the "local network" permission (requested when you add a host)

### Privacy

With the accessibility service on, what is on the screen (including chats and personal information) and screenshots are sent to the model service you configure. Only use services you trust, and be careful on sensitive pages. API keys stay in the app's data on the phone; SSH hosts (including passwords and private keys) are stored on the phone encrypted with a key in the Android Keystore. Commands run over SSH and their output are also sent to the model service.

### Usage

1. Install the APK, open TapNeko, and fill in the API type, base URL, API key and model under 设置 (Settings).
2. Turn on the TapNeko accessibility service in system settings when prompted (the floating panel is drawn by the accessibility service, so no extra permission is needed).
3. Back in the chat, type a task (e.g. "Open Settings and tell me the Android version and security patch date") and send it.

#### Importing SSH hosts

Settings → SSH hosts → 从文件导入 (Import from file) reads a JSON file like the example under [批量导入 SSH 主机](#批量导入-ssh-主机) (field names are the same in any language). Hosts are merged by name: a host with the same name is replaced, others are added.

- `auth`: `key` (with `privateKey` and optional `passphrase`), `password` (with `password`) or `appKey` (the app's own key)
- `hostKey` is optional, in `known_hosts` "type base64" form; if missing, the key is remembered on first connect
- `proxy` is an optional SOCKS5 proxy; `color` is a color number from 0 to 7
- The file contains private keys and passwords: delete it after importing

### Building

Requires JDK 17+ and the Android SDK (compileSdk 37).

```bash
./gradlew :app:assembleDebug
```

Release builds are shrunk with R8. The `sign.sh` and `build.sh` scripts read `local.build.env` in the project root (not committed), where you can set:

```bash
JAVA_HOME=/path/to/jdk
ANDROID_HOME=$HOME/Android/Sdk
GRADLE_PROXY=127.0.0.1:7890        # optional proxy for Gradle downloads
KEYSTORE=$HOME/keys/release.jks
KEY_ALIAS=release
KEY_PASS_FILE=$HOME/keys/release.pass
BUILD_TOOLS=$HOME/Android/Sdk/build-tools/36.0.0
```

Then:

```bash
./build.sh :app:assembleRelease && ./sign.sh   # produces TapNeko.apk
```

### Project layout

| File | Purpose |
| --- | --- |
| `AgentService.kt` | Accessibility service: reads the screen, takes screenshots, performs gestures and input |
| `ScreenReader.kt` | Turns the window tree into a numbered element list |
| `Agent.kt` | Agent loop, approvals, context compaction |
| `Sessions.kt` / `Tools.kt` / `Llm.kt` | Per-API sessions, tool definitions and HTTP clients |
| `Conversations.kt` | Storage for chats and messages |
| `MainActivity.kt` / `Theme.kt` | Jetpack Compose UI |
| `Overlay.kt` | Floating panel (progress, confirmation, result card, background screen preview) |
| `ShellService.kt` / `ShizukuShell.kt` | Shizuku shell service |
| `VirtualScreen.kt` | Background virtual screen (creation, frames, launching apps, moving to the main screen) |
| `Ssh.kt` / `SshSettings.kt` | SSH host storage, connection and execution (JSch), and the settings screen |
| `Updater.kt` | Checks, downloads, verifies and installs new versions from GitHub Releases |
| `Skills.kt` / `SkillsUi.kt` / `assets/skills/` | Skill storage, import, prompt section and "save as skill", the settings screen, and the built-in skills |

---

## License / 许可

Copyright 2026 IrisRainbowNeko

Licensed under the [Apache License, Version 2.0](LICENSE).
