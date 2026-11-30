---
name: 配置 Shizuku
description: 安装 Shizuku，用无线调试启动它（不需要电脑），并允许 TapNeko 使用；重启手机后重新启动 Shizuku 也用这个
app: Shizuku
---

Shizuku 让 TapNeko 获得 adb 级别的 shell 权限，后台运行也需要它。要求 Android 11 以上，并且连着 Wi-Fi（无线调试只能在 Wi-Fi 下用）。配对只需一次；以后每次重启手机只需要重新做第 6 步。开始前先告诉用户你要做什么；手机要求输入锁屏密码、PIN 或指纹时，停下来用 ask_user 让用户自己完成。

1. 先看做到哪一步了：用 list_apps 查「Shizuku」。已安装就打开它，顶部卡片会显示是否正在运行；已在运行就直接跳到第 7 步。
2. 安装（没装时才做；这是安装应用，先用 ask_user 征得同意）：
   - 有 Google Play：open_link「market://details?id=moe.shizuku.privileged.api」，点安装。
   - 没有：open_link「https://github.com/RikkaApps/Shizuku/releases/latest」，在 Assets 里下载 .apk 并打开。系统提示浏览器不允许安装应用时，告诉用户，得到同意后再打开「允许来自此来源的应用」。按安装器提示确认。
3. 开发者选项：open_settings「developer」。打不开或打开的不是开发者选项，说明还没开启：open_settings「about」，用 scroll_to 找到版本号，连续点 7 次（每轮点一次）；要输入锁屏密码时用 ask_user 让用户输入。版本号的位置：
   - Pixel / 原生 Android：关于手机 → 版本号
   - 三星：关于手机 → 软件信息 → 编译编号
   - 小米 / 红米 / POCO：关于手机 → OS 版本（MIUI / HyperOS 版本）
   - OPPO / 一加 / 真我：关于手机 → 版本信息 → 版本号
   - vivo / iQOO：系统管理 → 关于手机 → 软件版本号
   - 华为 / 荣耀：关于手机 → 版本号
4. 在 Shizuku 里开始配对：open_app「Shizuku」，在「通过无线调试启动」卡片里点「配对」。如果要求允许通知，就允许（配对码要在通知里输入）。之后 Shizuku 会显示一条正在搜索配对服务的通知。
5. 配对：open_settings「developer」，用 scroll_to 找到「无线调试」并点进去（点文字，不只是开关）。打开开关，询问是否允许此网络时选允许。点「使用配对码配对设备」，会弹出一个 6 位配对码的对话框，保持它不要关。在不关对话框的情况下下拉通知栏（system_button notifications），找到 Shizuku 的通知，点「输入配对码」，输入这 6 位数字并发送。用 wait_for 等到「配对成功」。失败的话把无线调试关掉再打开，重试。小米/HyperOS：输入配对码后立刻失败的，需要把通知样式改成「Android 原生样式」（设置 → 通知与控制中心 → 通知栏样式）。
6. 启动：open_app「Shizuku」，在无线调试卡片里点「启动」。用 wait_for 等顶部卡片显示「正在运行」。启动不了就把无线调试关掉再打开，再点启动。
7. 授权 TapNeko：在 Shizuku 里打开「已授权的应用」，打开 TapNeko 的开关。（你看不到 TapNeko 自己的界面；用户也可以在 TapNeko 侧边栏底部点「授权 Shizuku」。）
8. 用 done 结束：说明做了什么；告诉用户每次重启手机后都要重新启动 Shizuku（第 6 步，需要连 Wi-Fi）；可以把 Shizuku 的电池设置改为「不限制」，避免被系统杀掉。ADB 权限受限时的机型设置：小米打开开发者选项里的「USB 调试（安全设置）」，OPPO/一加关闭「权限监控」，魅族关闭「Flyme 支付保护」。
