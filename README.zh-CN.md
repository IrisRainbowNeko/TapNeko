<p align="center"><img src="icon/final.png" width="128" alt="TapNeko icon"></p>

<h1 align="center">TapNeko</h1>

<p align="center">在手机上运行的 AI 智能体：你说一句话，它替你点、滑、输入。</p>

<p align="center"><a href="README.md">English</a> · <b>简体中文</b></p>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/chat.png" width="240"><br><sub>对话页</sub></td>
    <td align="center"><img src="docs/screenshots/agent-view.png" width="240"><br><sub>Agent View：每一步的思考和操作</sub></td>
    <td align="center"><img src="docs/screenshots/running.png" width="240"><br><sub>执行中的悬浮窗</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/result-card.png" width="240"><br><sub>结果卡片</sub></td>
    <td align="center"><img src="docs/screenshots/model-effort.png" width="240"><br><sub>每个会话的模型和思考强度</sub></td>
    <td align="center"><img src="docs/screenshots/approval-modes.png" width="240"><br><sub>审批模式</sub></td>
  </tr>
</table>

TapNeko 通过无障碍服务读取屏幕，把界面元素和截图交给你配置的大模型，再按模型的决定点击、滑动、输入，直到任务完成。整个智能体循环都跑在手机上，不需要电脑或 ADB。

## 功能

- **对话式任务**：ChatGPT 风格的会话界面，支持多轮追问（后续消息会带上之前的对话和操作记录）、附带图片、查看历史会话。发送后对话页留在前台，只有需要操作手机界面时智能体才切出去（打开应用，或切到你打开对话前看的页面）；只跑 SSH、shell 或直接回答的任务不会离开对话页，手机上的操作做完、只剩远程命令时也会切回来。
- **回退、编辑和分支**：自己发的消息下面有编辑后重发、回退到这条消息的按钮（回退后之后的消息会被删掉，模型也不再看到）；回复下面的分支按钮从这里分出一个新会话，原会话保持不变。长按按钮可以看到它的名字。回退的只是对话，智能体已经在手机上做过的操作不会撤销。
- **Agent View**：每一步的思考、操作、审批和提问都以时间线形式实时展示，可展开查看细节。
- **审批模式**（参考 Codex）：
  - 每次询问：支付、发送、删除等敏感操作和 shell 命令都要你在悬浮窗上点「允许」。
  - 替我审批：由一个低强度的审核模型判断放行、拒绝或交给你确认；涉及付款时始终问你。
  - 完全放行：不再询问（会先弹出风险提示）。
- **每个会话独立的模型和思考强度**：在输入框旁的胶囊按钮里切换，默认跟随设置。
- **多种模型接口**：Claude（Anthropic Messages）、DeepSeek、Grok（xAI）、OpenAI Responses、OpenAI 兼容的 Chat Completions，可从接口拉取模型列表。每种接口的地址、Key 和模型分开保存，切换后再切回不用重填。
- **DeepSeek**：选「DeepSeek」并填入 API Key 即可，默认模型 `deepseek-flash`（能看截图）。`deepseek-v4-pro` 只接受文字，会自动改为只发送屏幕元素列表，不发截图。思考强度按 DeepSeek 实际支持的档位显示：默认 / 不思考 / 低 / 高 / 极限。
- **Grok**：选「Grok」并填入 xAI 的 API Key（在 console.x.ai 创建），也可以填兼容 OpenAI chat/completions 格式的 Grok 转发地址。默认模型 `grok-4.7`、低思考强度；思考强度档位按 xAI 文档里各模型支持的显示（转发站的模型列表里有的话以它为准）。
- **Shizuku shell（可选）**：授权 Shizuku 并打开开关后，智能体可以以 shell 身份执行命令；只读命令直接执行，其余按审批模式处理，危险命令始终询问。还没有 Shizuku？在侧边栏点「Shizuku 未运行」，智能体会按内置的「配置 Shizuku」技能帮你安装 Shizuku，并用无线调试启动它（Android 11+，需要连 Wi-Fi，不需要电脑）；安装前会先问你，锁屏密码由你自己输入。重启手机后点同一个按钮就能重新启动 Shizuku。
- **后台运行（虚拟屏幕，Android 14+，需要 Shizuku）**：打开「设置 → 能力 → 后台运行」后，智能体在一块看不见的虚拟屏幕上打开应用、点按和输入，你可以同时正常使用手机。悬浮小窗实时显示后台屏幕的画面和进度，可以随时「停止」或点「前台」把它移到你的屏幕上接手。遇到要你亲自做的事（登录、验证码、滑块、付款），智能体会请你点「前台」，你在自己屏幕上做完后回复它，任务接着在你的屏幕上继续。点小窗标题栏（或画面）可以把它收成一个小气泡，只显示「后台 · 第 N 步」，看视频时不挡画面，再点一下展开。后台打开的应用会被静音；虚拟屏幕在任务之间保留（追问时接着上次的画面），空闲 15 分钟或点「关闭」后释放（「关闭」会一起关掉上面的应用，所以要点两下）。限制：同一个应用不能同时出现在两块屏幕上（要用你正在前台用的应用时会先问你）；后台屏幕没有桌面、通知栏和软键盘，只有返回键；禁止截屏的页面（支付、密码）在后台是黑的。锁屏后任务仍会继续，但锁屏时预览窗不显示画面。
- **银行模式开关（Android 13+，第一次需要 Shizuku）**：很多银行 App 检测到开发者选项、USB 调试，或者非应用商店安装的应用（包括 TapNeko）开着无障碍，就不让用。在「设置 → 能力 → 银行模式开关」里把它加到下拉快捷设置：点一下临时关掉开发者选项、USB 调试、无线调试和这些无障碍服务，再点一下全部恢复原样（其他开发者选项不受影响）。关掉 USB 调试会让 Shizuku 停止。连着 Wi‑Fi 关闭银行模式时，TapNeko 会通过无线调试自动重新启动 Shizuku，并把它重新交给正在运行、依赖 Shizuku 的应用（否则它们要重启后才能用上）；没有 Wi‑Fi 时开关会提示并帮你打开 Shizuku，手动启动即可。
- **后台冻结守护（需要 Shizuku，以及 Android 17 的 `am unfreeze --sticky`）**：Android 可以把放在后台的应用冻结，不再占用 CPU 和电量；但没有谷歌推送、靠自己的长连接收消息的应用（比如 QQ）也会被冻住，收不到消息。在「设置 → 后台冻结守护 → 冻结后台应用」打开后，TapNeko 会开启冻结，同时让你列出的应用（默认 QQ，包名每行一个）保持不冻结：一个在 Shizuku 下运行的小助手会把它们的每个进程（包括重启后的新进程）标记为“不冻结”。Shizuku 没运行时（比如刚重启，或开着银行模式），冻结会自动关闭，这些应用不会漏消息。打开「自动启动 Shizuku」后，屏幕解锁且连着 Wi‑Fi 时，TapNeko 会通过无线调试自动启动 Shizuku（Shizuku 会在屏幕上出现几秒）。关掉开关后，冻结设置恢复成原来的样子。
- **SSH 远程电脑**：在「设置 → SSH 主机」里添加电脑（密码、导入的私钥，或应用自己生成的 Ed25519 密钥），智能体就能登录上去执行命令，比如「看看台式机硬盘还剩多少」「在服务器上看看 nginx 日志」。智能体只能连接你添加的主机；只读查询直接执行，其余命令按审批模式处理，读取密钥等凭据文件也要审批。首次连接时记住主机指纹，之后指纹变化会拒绝连接。可以给每台电脑写备注（用途、项目目录），会告诉智能体。主机可以分组（可折叠、带颜色），可以设置 SOCKS5 代理（比如手机上 Clash 的混合端口），也可以从 JSON 文件批量导入（见下方格式）。
- **悬浮窗**：执行中显示进度和「停止」，任务结束后显示结果卡片（复制 / 详情）。
- **选项回复提问**：智能体提问时（比如「发给哪个张三？」「要哪个规格？」），会给出几个候选回复，直接在悬浮窗上选一个再点「确定」就能回复（防止误触），不用回到应用打字；对话页里也会显示成可选的选项。想回复别的内容就点「自己输入」。
- **中英文界面**：应用界面跟随手机语言；Android 13 及以上也可以在系统「设置 → 应用 → TapNeko → 语言」里单独给 TapNeko 选语言。发给模型的提示词、工具说明和屏幕标注始终是英文（模型对英文指令的理解更稳），结果卡片、提问和候选回复会用你这条消息的语言。
- **自定义指令**：「设置 → 自定义指令」里写下每个任务都要遵守的话（比如「点外卖用美团，送到公司地址；付款前一律先问我」），会加进系统提示词。任务里的要求优先于它，安全规则照常生效。
- **技能**：技能是一段 Markdown 说明，教智能体怎么做某类事（比如「微信发消息」「整理桌面图标」「配置 Shizuku」）。智能体能看到已启用技能的名称和简介，需要时再读全文，所以技能多也不怎么占上下文。「设置 → 技能」里可以开关、编辑、新建，或从 `.md` 文件导入（文件开头可以写 `name` / `description` / `app` 三行 front matter，没有的话用文件名当名称）。自带几个内置技能，改过的内置技能可以恢复默认。任务完成后点对话里的「存为技能」，模型会把这次的做法（包括走过的弯路）总结成一个技能，你检查、修改后保存。
- **更多操作工具**：除了点按、输入、滑动，智能体还可以：
  - 拖动（按住、移动、松开），用来移动桌面图标、给列表排序；
  - 把滑块（音量、亮度等）直接设到某个值；元素列表里的滑块会带上当前值和范围；
  - 给不是普通文本框的编辑区打字，比如 Termux 终端（Android 13 及以上，通过无障碍服务的输入法连接）；
  - 滚动查找，一直滚到出现某段文字为止；
  - 等待某段文字出现或消失，不用干等固定时间；
  - 直接打开网页链接、应用链接（如 `weixin://`）或系统设置的某一页（Wi-Fi、电池、某个应用的详情页等）；
  - 列出已安装的应用，并打开工作资料、分身或私密空间里的应用（如 `Chrome [work]`）；
  - 一次做完一串已知步骤（比如 设置 → 系统 → 日期和时间）：每一步按屏幕上的文字找目标，等它出现，必要时往下滚动去找；哪一步对不上就停下，模型重新看屏幕再接着做。走已知路径（比如技能里写好的）时能少调几次模型。
- **应用内更新**：「设置 → 更新」里可以手动检查 GitHub 上的最新版本，也可以每天第一次打开时自动检查（可关闭，可跳过某个版本）。下载后用 GitHub 公布的 SHA-256 校验，再交给系统安装器，由你确认安装。第一次更新时系统会要求允许 TapNeko「安装未知应用」。
- **省 token 的上下文管理**：原生工具调用、Set-of-Mark 截图标注、旧截图压缩为一行摘要、长任务自动压缩上下文（会保留智能体的思路和没起作用、失败的操作，压缩后不会再走同一条死路）。应用名中英文都能搜到，不管手机是什么语言（搜「美团」能找到 Meituan）。

## 要求

- Android 11（API 30）及以上
- 一个大模型 API（Anthropic、DeepSeek、xAI Grok、OpenAI Responses 或任何 OpenAI 兼容服务）和 API Key
- 可选：[Shizuku](https://shizuku.rikka.app/)，用于 shell 能力和后台运行（后台运行还需要 Android 14+）
- 可选：开着 SSH 服务的电脑。Android 17 及以上连接局域网里的电脑需要允许「本地网络」权限（添加主机时会请求）

## 隐私提示

开启无障碍服务后，当前屏幕上的内容（包括聊天记录和个人信息）以及截图会被发送到你在设置中配置的模型服务。TapNeko 声明为无障碍工具，所以 Android 也允许它读取和操作那些对其他无障碍应用隐藏的页面（比如 Android 17 上的 Wi-Fi 设置和勿扰模式）；有风险的操作仍按你选的审批方式处理。请只使用你信任的服务，并留意敏感页面。API Key 只保存在本机的应用数据里；SSH 主机（含密码和私钥）用 Android Keystore 里的密钥加密后保存在本机。通过 SSH 执行的命令及其输出也会发送给模型服务。

## 使用

1. 安装 APK，打开 TapNeko，在「设置」里填写接口类型、Base URL、API Key 和模型。
2. 按提示在系统设置里开启 TapNeko 无障碍服务（悬浮窗由无障碍服务绘制，不需要额外权限）。
3. 回到对话页，输入任务（例如「打开设置，看看系统版本和安全补丁日期」），点发送。

## 批量导入 SSH 主机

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

## 构建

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

## 评测

`eval/` 里有一套 29 个任务的回归评测，通过 adb 在手机上运行并自动判定结果（通过率、步数、请求数、token、耗时），用来比较不同版本和模型：

```bash
python3 eval/run_eval.py run --serial <adb 序列号>
```

详见 [eval/README.md](eval/README.md)。

## 项目结构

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
| `BankMode.kt` | 银行模式快捷开关（临时关掉开发者选项、调试和无障碍，再恢复） |
| `FreezeGuard.kt` / `GuardService.kt` | 后台冻结守护：开关系统的后台冻结、启动 Shizuku，以及让列出的应用保持不冻结的小助手 |
| `Ssh.kt` / `SshSettings.kt` | SSH 主机的存储、连接与执行（JSch），以及设置界面 |
| `Updater.kt` | 从 GitHub Releases 检查、下载、校验并安装新版本 |
| `Eval.kt` / `eval/` | 仅限 adb 的评测入口，以及任务集和运行脚本 |
| `Skills.kt` / `SkillsUi.kt` / `assets/skills/`（英文）、`assets/skills-zh/`（中文） | 技能的存储、导入、提示词和「存为技能」，设置界面，以及内置技能 |
| `App.kt` / `res/values/strings*.xml`（英文）、`res/values-zh/`（中文） | 界面文字的中英文版本 |

## 许可

Copyright 2026 IrisRainbowNeko

基于 [Apache License 2.0](LICENSE) 发布。
