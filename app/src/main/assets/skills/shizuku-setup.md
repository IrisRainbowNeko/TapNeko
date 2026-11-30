---
name: Set up Shizuku
description: Install Shizuku, start it with wireless debugging (no computer needed) and let TapNeko use it; also for restarting Shizuku after a reboot
app: Shizuku
---

Shizuku gives TapNeko adb-level shell access and makes background mode possible. It needs Android 11+ and Wi-Fi (wireless debugging only works on Wi-Fi). Pairing is done once; after every reboot only the start step (6) is needed again. Tell the user at the start what you are going to do, and stop to ask_user whenever the phone asks for the user's PIN, password or fingerprint.

1. Check what is already done: use list_apps with "Shizuku". If it is installed, open it: the top card says whether it is running. If it is running, skip to step 7.
2. Install (only if missing; ask_user first, since it installs an app):
   - If Google Play is installed: open_link "market://details?id=moe.shizuku.privileged.api" and tap Install.
   - Otherwise: open_link "https://github.com/RikkaApps/Shizuku/releases/latest", download the .apk under Assets, and open it. If the system says the browser isn't allowed to install apps, tell the user and turn on "Allow from this source" only after they agree. Confirm the installer's prompts.
3. Developer options: open_settings "developer". If that fails or shows something else, developer options are off: open_settings "about", use scroll_to to find the build number and tap it 7 times (one tap per turn), entering nothing yourself if a PIN is asked (ask_user). Where the build number is:
   - Pixel / stock Android: About phone → Build number
   - Samsung: About phone → Software information → Build number
   - Xiaomi / Redmi / POCO: About phone → OS version (MIUI / HyperOS version)
   - OPPO / OnePlus / realme: About device → Version → Build number
   - vivo / iQOO: System management (系统管理) → About phone → Software version (软件版本号)
   - Huawei / Honor: About phone → Build number (版本号)
   Chinese labels: 版本号 (build number), 开发者选项 (developer options), 无线调试 (wireless debugging).
4. Start pairing in Shizuku: open_app "Shizuku", in the "Start via Wireless debugging" card tap "Pairing" (配对). Allow Shizuku's notifications if it asks: the pairing code is entered in a notification. Shizuku now shows a notification that it is searching for the pairing service.
5. Pair: open_settings "developer", scroll_to "Wireless debugging" and open it (tap the text, not only the switch). Turn it on and allow it on this network if asked. Tap "Pair device with pairing code"; a dialog shows a 6-digit code and stays open. Without closing it, pull down the notification shade (system_button notifications), find Shizuku's notification, tap "Enter pairing code", input the 6 digits and send. Wait for "Pairing successful" (wait_for). If pairing fails, turn wireless debugging off and on and try again. MIUI/HyperOS: if it fails right after entering the code, the notification style must be "Android" (Settings → Notifications → Notification shade).
6. Start: open_app "Shizuku" and tap "Start" (启动) in the wireless debugging card. Wait for the top card to say Shizuku is running (wait_for "running" / "正在运行"). If it doesn't start, turn wireless debugging off and on, then tap Start again.
7. Let TapNeko use it: in Shizuku open "Authorized applications" (已授权的应用) and turn on TapNeko. (TapNeko's own screens are hidden from you; the user can also tap "Authorize Shizuku" in TapNeko's side menu.)
8. Finish with done: say what was done, that after every reboot Shizuku has to be started again (step 6, Wi-Fi on), and that the user can let Shizuku run in the background (battery: unrestricted) so it isn't killed. Device notes if ADB permission seems limited: Xiaomi "USB debugging (Security settings)", OPPO/OnePlus disable "Permission monitoring", Meizu disable "Flyme payment protection" in developer options.
