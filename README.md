<p align="center"><img src="icon/final.png" width="128" alt="TapNeko icon"></p>

<h1 align="center">TapNeko</h1>

<p align="center">An on-device AI agent that operates your Android phone for you.</p>

<p align="center"><b>English</b> · <a href="README.zh-CN.md">简体中文</a></p>

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/chat.png" width="240"><br><sub>Chat</sub></td>
    <td align="center"><img src="docs/screenshots/agent-view.png" width="240"><br><sub>Agent View: each step's reasoning and actions</sub></td>
    <td align="center"><img src="docs/screenshots/running.png" width="240"><br><sub>Floating panel while running</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/result-card.png" width="240"><br><sub>Result card</sub></td>
    <td align="center"><img src="docs/screenshots/model-effort.png" width="240"><br><sub>Per-chat model and effort</sub></td>
    <td align="center"><img src="docs/screenshots/approval-modes.png" width="240"><br><sub>Approval modes</sub></td>
  </tr>
</table>

TapNeko reads the screen through an accessibility service, hands the UI elements and a screenshot to the model you configure, and taps, swipes and types as the model decides until the task is done. The whole agent loop runs on the phone; no computer or ADB is needed.

## Features

- **Chat-style tasks**: a ChatGPT-like conversation UI with follow-ups (later messages carry the earlier conversation and actions), image attachments and chat history. After you send, the chat stays in front; the agent leaves it only when it needs the phone UI (to open an app, or to look at the page you had open before the chat). Tasks that only use SSH, shell or a direct answer never leave the chat, and once the phone part is done and only remote commands are left, the agent switches back to it.
- **Rewind, edit and branch**: the buttons under your message edit and resend it or rewind the chat to it (the later messages are removed and the model no longer sees them); the branch button under a reply starts a new chat from there and keeps the original as it is. Long-press a button to see its name. Only the chat is rewound: what the agent already did on the phone stays done.
- **Agent View**: each step's reasoning, actions, approvals and questions are shown live as a timeline you can expand.
- **Approval modes** (inspired by Codex):
  - Ask every time: sensitive actions (paying, sending, deleting, …) and shell commands wait for you to tap "Allow" on the floating panel.
  - Approve for me: a low-effort reviewer model allows, denies or hands it to you; anything involving payment always asks you.
  - Full access: never asks (after a risk warning).
- **Per-chat model and reasoning effort**: switch them from the pill next to the input box; defaults follow settings.
- **Several model APIs**: Claude (Anthropic Messages), DeepSeek, Grok (xAI), OpenAI Responses and OpenAI-compatible Chat Completions, with model lists fetched from the API. Each API keeps its own URL, key and model, so switching back and forth doesn't lose them.
- **DeepSeek**: pick "DeepSeek" and enter an API key. The default model `deepseek-flash` can see screenshots; `deepseek-v4-pro` is text-only, so only the element list is sent. Effort levels match what DeepSeek supports: default / no thinking / low / high / max.
- **Grok**: pick "Grok" and enter an xAI API key (console.x.ai), or the address of a Grok gateway that speaks the OpenAI chat/completions format. The default model is `grok-4.7` at low effort; the effort levels follow what xAI documents for each model (or what the gateway's model list reports).
- **Shizuku shell (optional)**: with Shizuku authorized and the switch on, the agent can run commands as the shell user. Read-only commands run directly, others follow the approval mode, and dangerous ones always ask. No Shizuku yet? Tap "Shizuku not running" in the side menu and the agent installs Shizuku and starts it with wireless debugging (Android 11+, on Wi-Fi, no computer needed) using the built-in "Set up Shizuku" skill; it asks before installing and lets you enter your PIN yourself. After a reboot the same button starts Shizuku again.
- **Background mode (virtual screen, Android 14+, needs Shizuku)**: turn on Settings → Capabilities → Background mode and the agent opens apps, taps and types on an invisible virtual display while you keep using the phone. A small floating window shows a live picture of that screen and the progress, with Stop, and To front to move it to your screen and take over. When you must do something yourself (log in, a captcha or slider, a payment), the agent asks you to tap To front, do it on your screen and reply; the task then goes on on your screen. Tap its title bar (or the picture) to fold it into a small "Background · Step N" bubble, e.g. while you watch a video; tap again to unfold. Apps opened there are muted. The virtual screen stays between tasks (follow-ups continue where the last task stopped) and is released after 15 idle minutes or when you close it (Close takes two taps, since it also closes the apps on it). Limits: an app can only be on one screen at a time (the agent asks before taking an app you have open); the background screen has no launcher, notification shade or soft keyboard, only Back; pages that block screen capture (payments, passwords) are black there. Tasks keep running while the phone is locked, but the preview shows no picture on the lock screen.
- **Bank mode switch (Android 13+, needs Shizuku once)**: many banking apps refuse to run while developer options or USB debugging are on, or while apps not from an app store have accessibility on (TapNeko too). Settings → Capabilities → Bank mode switch adds a Quick Settings tile: tap it to turn developer options, USB and wireless debugging and those accessibility services off, tap again to put everything back as it was (other developer options are left alone). Turning USB debugging off stops Shizuku. When you turn bank mode off while on Wi-Fi, TapNeko starts Shizuku again through wireless debugging and hands it to the running apps that use it (otherwise they would only see it after a restart); without Wi-Fi the tile offers to open Shizuku so you can start it yourself.
- **Freezer guard (needs Shizuku and Android 17's `am unfreeze --sticky`)**: Android can freeze apps that sit in the background so they stop using CPU and battery, but that also cuts off apps that keep their own connection for messages because they have no Google push (QQ, for example). Settings → Freezer guard → Freeze background apps turns the freezer on and keeps the apps you list (QQ by default; package names, one per line) unfrozen: a small helper running under Shizuku marks each of their processes, including restarted ones, as "don't freeze". Whenever Shizuku isn't running (after a reboot, or in bank mode) the freezer is switched off so those apps don't miss messages. With "Start Shizuku by itself" on, TapNeko starts Shizuku through wireless debugging once the screen is unlocked on Wi-Fi (Shizuku shows on screen for a few seconds). Turning the switch off puts the freezer setting back as it was.
- **SSH to your computers**: add computers under Settings → SSH hosts (password, an imported private key, or an Ed25519 key the app generates) and the agent can log in and run commands, e.g. "how much disk space is left on my desktop" or "check the nginx logs on the server". It can only reach hosts you added; read-only queries run directly, other commands follow the approval mode, and reading key or credential files needs approval too. The host key is remembered on first connect and a changed key is refused. Notes per host (purpose, project directory) are passed to the agent. Hosts can be grouped (collapsible, color-coded), use a SOCKS5 proxy (e.g. a proxy app's mixed port on the phone), or be imported from a JSON file (format below).
- **Floating panel**: shows progress and Stop while running, and a result card (Copy / Details) when done.
- **Pick-and-confirm replies**: when the agent asks something ("Which Alex should I send it to?", "Which size?"), it offers a few candidate replies you can pick right on the floating panel and send with Send (so a stray tap doesn't answer); they also show as options in the chat. Tap "Write my own" to type something else.
- **English and Chinese**: the app UI follows the phone's language; on Android 13 and later you can also pick it for TapNeko alone under system Settings → Apps → TapNeko → Language. Prompts, tool descriptions and screen annotations sent to the model are always in English (models follow English instructions more reliably), while result cards, questions and suggested replies use the language of your message.
- **Custom instructions**: Settings → Custom instructions is a text box for what the agent should know or do on every task (e.g. "order food with Meituan, delivered to my office; always ask me before paying"). It is added to the system prompt; what you ask in a task wins over it, and the safety rules still apply.
- **Skills**: a skill is a Markdown note that teaches the agent how to do one kind of thing (e.g. "send a WeChat message", "arrange home-screen icons", "set up Shizuku"). The agent sees the name and description of each enabled skill and reads the full text only when it needs it, so many skills cost little context. Under Settings → Skills you can turn skills on and off, edit them, create new ones, or import `.md` files (an optional front matter with `name` / `description` / `app`; without it the file name becomes the name). A few built-in skills ship with the app, and an edited built-in skill can be reset. After a task finishes, tap Save as skill in the chat and the model writes up what worked (and what didn't) as a skill for you to review and save.
- **More action tools**: besides tap, type and swipe, the agent can:
  - drag (press, hold, move, release) to move home-screen icons or reorder lists;
  - set a slider (volume, brightness, …) straight to a value; sliders show up in the element list with their value and range;
  - type into editors that aren't ordinary text fields, like the Termux terminal (Android 13 and later, through the keyboard connection of the accessibility service);
  - scroll a list until a given text appears;
  - wait for a text to appear or disappear instead of waiting a fixed time;
  - open a web link, an app link (like `weixin://`) or a system settings page (Wi-Fi, battery, an app's details, …) directly;
  - list the installed apps and open apps in a work profile, clone or private space (e.g. `Chrome [work]`);
  - run a known sequence in one turn (e.g. Settings → System → Date & time): each step finds its target by its on-screen text, waits for it and scrolls down to it if needed, and the run stops at the first step that doesn't work, so the model looks again and continues. Fewer model calls on paths it already knows, such as those in a skill.
- **In-app updates**: Settings → Updates checks GitHub for the latest release, by hand or automatically on the first launch each day (can be turned off, and a version can be skipped). The APK is checked against the SHA-256 GitHub publishes and handed to the system installer, which asks you to confirm. The first update asks you to allow TapNeko to install unknown apps.
- **Token-saving context management**: native tool calling, Set-of-Mark screenshot labels, old screenshots collapsed to a one-line summary, and automatic context compaction on long tasks (which keeps the agent's reasoning and the actions that failed or changed nothing, so it doesn't walk the same dead end again). App names match in English and Chinese whatever the phone's language ("美团" finds Meituan).

## Requirements

- Android 11 (API 30) or later
- An LLM API (Anthropic, DeepSeek, xAI Grok, OpenAI Responses or any OpenAI-compatible service) and an API key
- Optional: [Shizuku](https://shizuku.rikka.app/) for shell access and background mode (which also needs Android 14+)
- Optional: a computer running an SSH server. On Android 17 and later, reaching computers on the local network needs the "local network" permission (requested when you add a host)

## Privacy

With the accessibility service on, what is on the screen (including chats and personal information) and screenshots are sent to the model service you configure. TapNeko declares itself an accessibility tool, so Android also lets it read and operate screens it hides from other accessibility apps (such as Wi-Fi settings and Do Not Disturb on Android 17); risky actions still go through the approval mode you choose. Only use services you trust, and be careful on sensitive pages. API keys stay in the app's data on the phone; SSH hosts (including passwords and private keys) are stored on the phone encrypted with a key in the Android Keystore. Commands run over SSH and their output are also sent to the model service.

## Usage

1. Install the APK, open TapNeko, and fill in the API type, base URL, API key and model under Settings.
2. Turn on the TapNeko accessibility service in system settings when prompted (the floating panel is drawn by the accessibility service, so no extra permission is needed).
3. Back in the chat, type a task (e.g. "Open Settings and tell me the Android version and security patch date") and send it.

### Importing SSH hosts

Settings → SSH hosts → Import from file reads a JSON file like this one. Hosts are merged by name: a host with the same name is replaced, others are added.

```json
{
  "groups": [{ "name": "Lab", "color": 2 }],
  "hosts": [
    {
      "name": "3090-1", "group": "Lab",
      "host": "203.0.113.5", "port": 22, "user": "alice",
      "auth": "key", "privateKey": "-----BEGIN OPENSSH PRIVATE KEY-----\n…",
      "proxy": "127.0.0.1:7890",
      "hostKey": "ssh-ed25519 AAAAC3Nza…",
      "note": "8× RTX 3090, code in ~/proj"
    }
  ]
}
```

- `auth`: `key` (with `privateKey` and optional `passphrase`), `password` (with `password`) or `appKey` (the app's own key)
- `hostKey` is optional, in `known_hosts` "type base64" form; if missing, the key is remembered on first connect
- `proxy` is an optional SOCKS5 proxy; `color` is a color number from 0 to 7
- The file contains private keys and passwords: delete it after importing

## Building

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

## Evaluation

`eval/` has a regression suite of 29 tasks that runs on a phone over adb and checks the results
automatically (pass rate, steps, requests, tokens, time), to compare versions and models:

```bash
python3 eval/run_eval.py run --serial <adb serial>
```

See [eval/README.md](eval/README.md).

## Project layout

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
| `BankMode.kt` | Bank mode Quick Settings tile (switches developer options, debugging and accessibility off and back) |
| `FreezeGuard.kt` / `GuardService.kt` | Freezer guard: turns the cached-apps freezer on and off, starts Shizuku, and the helper that keeps the listed apps unfrozen |
| `Ssh.kt` / `SshSettings.kt` | SSH host storage, connection and execution (JSch), and the settings screen |
| `Updater.kt` | Checks, downloads, verifies and installs new versions from GitHub Releases |
| `Eval.kt` / `eval/` | adb-only entry point for evaluation runs, and the task set and runner |
| `Skills.kt` / `SkillsUi.kt` / `assets/skills/` (English), `assets/skills-zh/` (Chinese) | Skill storage, import, prompt section and "save as skill", the settings screen, and the built-in skills |
| `App.kt` / `res/values/strings*.xml` (English), `res/values-zh/` (Chinese) | UI text in both languages |

## License

Copyright 2026 IrisRainbowNeko

Licensed under the [Apache License, Version 2.0](LICENSE).
