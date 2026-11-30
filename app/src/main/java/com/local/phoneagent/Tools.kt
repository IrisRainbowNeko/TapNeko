package com.local.phoneagent

import org.json.JSONArray
import org.json.JSONObject

/** The agent's tools, defined once and translated per provider in Sessions.kt. */
object PhoneTools {

    /** Actions that may change what is on screen; later UI actions in the same turn are skipped. */
    val SCREEN_CHANGING = setOf("tap", "tap_xy", "long_press", "scroll", "swipe", "system_button", "open_app", "shell")

    /** Actions that act on the UI (skipped once the screen may have changed this turn). */
    val UI_ACTIONS = SCREEN_CHANGING + setOf("input", "done")

    private fun obj(vararg props: Pair<String, JSONObject>, required: List<String> = emptyList()) = JSONObject()
        .put("type", "object")
        .put("properties", JSONObject().apply { props.forEach { (k, v) -> put(k, v) } })
        .put("required", JSONArray(required))
        .put("additionalProperties", false)

    private fun int(desc: String) = JSONObject().put("type", "integer").put("description", desc)
    private fun num(desc: String) = JSONObject().put("type", "number").put("description", desc)
    private fun str(desc: String) = JSONObject().put("type", "string").put("description", desc)
    private fun bool(desc: String) = JSONObject().put("type", "boolean").put("description", desc)
    private fun enum(desc: String, vararg values: String) =
        JSONObject().put("type", "string").put("enum", JSONArray(values.toList())).put("description", desc)

    private val sensitive = "sensitive" to bool("这个动作是否是付款、转账、下单、发送消息/邮件、发布、删除数据等难以撤回的操作")

    fun defs(shell: Boolean, sshHosts: List<String> = emptyList()): List<ToolDef> = buildList {
        add(ToolDef("tap", "点击屏幕元素列表中编号为 index 的元素（截图上同一编号的彩色框）。",
            obj("index" to int("元素编号"), sensitive, required = listOf("index"))))
        add(ToolDef("tap_xy", "点击坐标。只在元素列表里没有、但截图上能看到目标时使用。坐标与截图同一坐标系。",
            obj("x" to int("横坐标"), "y" to int("纵坐标"), sensitive, required = listOf("x", "y"))))
        add(ToolDef("long_press", "长按元素（给 index）或坐标（给 x、y）。",
            obj("index" to int("元素编号"), "x" to int("横坐标"), "y" to int("纵坐标"))))
        add(ToolDef("input", "在输入框里输入文字（会替换原有内容）。给 index 时先点击那个输入框；不给则输入到当前焦点输入框。" +
                "同一屏幕上连续填写多个输入框时，可以在一轮里调用多次。",
            obj("text" to str("要输入的文字"), "index" to int("输入框编号（可选）"),
                "submit" to bool("输入后是否按回车/搜索键提交"), sensitive, required = listOf("text"))))
        add(ToolDef("scroll", "滚动以查看更多内容。direction 是想看到的内容方向：down=看下面更多。index 可选，指定在哪个可滚动区域内滚动。",
            obj("direction" to enum("方向", "up", "down", "left", "right"), "index" to int("可滚动区域编号（可选）"),
                required = listOf("direction"))))
        add(ToolDef("swipe", "自定义滑动，例如滑块、拖动、侧滑。",
            obj("x1" to int("起点横坐标"), "y1" to int("起点纵坐标"), "x2" to int("终点横坐标"), "y2" to int("终点纵坐标"),
                "duration_ms" to int("持续时间，默认 400"), required = listOf("x1", "y1", "x2", "y2"))))
        add(ToolDef("system_button", "系统导航：返回、回到桌面、最近任务、下拉通知栏。",
            obj("button" to enum("按键", "back", "home", "recents", "notifications"), required = listOf("button"))))
        add(ToolDef("open_app", "按名称直接启动应用，比在桌面上找图标快。",
            obj("app" to str("应用名称，例如 设置、微信、Chrome"), required = listOf("app"))))
        add(ToolDef("wait", "等待页面加载。",
            obj("seconds" to num("秒数，0.5 到 15"), required = listOf("seconds"))))
        add(ToolDef("update_plan", "记录或更新任务计划和笔记。多步骤任务开始时先调用一次；完成一个子目标或发现新情况时更新。" +
                "笔记用来保存已经收集到、最后要告诉用户的信息。计划和笔记会一直显示给你，上下文被压缩后也不会丢失。不改变屏幕，可以和动作工具在同一轮一起调用。",
            obj("plan" to JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))
                    .put("description", "完整的子目标列表（可选，只在计划变化时提供）"),
                "current" to int("正在进行的子目标序号，从 1 开始（可选）"),
                "notes" to str("完整的笔记内容，会替换之前的笔记（可选）"))))
        add(ToolDef("ask_user", "缺少必要信息，或需要用户本人操作（登录、验证码、人脸识别、支付密码）时，向用户提问并等待回复。" +
                "如果回答可以从几个候选里选（选哪一个、要不要继续、确认与否），在 options 里给出 2 到 4 个简短的候选回复，" +
                "它们会显示成按钮，用户点一下就能回复；用户也可以不选，自己输入。",
            obj("question" to str("要问用户的问题"),
                "options" to JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))
                    .put("description", "可选：2 到 4 个候选回复，每个不超过 15 个字，例如 [\"发送\", \"先不发\"]"),
                required = listOf("question"))))
        if (shell) {
            add(ToolDef("shell", "通过 Shizuku 以 adb shell 权限执行命令，返回退出码和输出。只在界面操作做不到、或明显更可靠时使用。",
                obj("command" to str("要执行的命令"), required = listOf("command"))))
        }
        if (sshHosts.isNotEmpty()) {
            add(ToolDef("ssh", "通过 SSH 在用户的电脑上执行一条 shell 命令，返回退出码和输出（stdout/stderr）。" +
                    "每次调用都是一个新的非交互 shell（没有终端，cd 和环境变量不会保留到下一次；需要时用 cd 目录 && 命令）。" +
                    "不改变手机屏幕，可以在一轮里调用多次。",
                obj("host" to enum("主机名称（设置里添加的电脑）", *sshHosts.toTypedArray()),
                    "command" to str("要执行的命令（bash 语法），不能需要交互输入"),
                    "timeout" to int("超时秒数，默认 60，最大 600；耗时更长的任务用 nohup 放到后台"),
                    required = listOf("host", "command"))))
        }
        add(ToolDef("done", "结束任务。message 会作为结果卡片直接展示给用户。",
            obj("success" to bool("任务是否完成"),
                "message" to str("给用户的结果：先给结论；查询类任务写出完整结果（数字、列表、要点），可以多行"),
                required = listOf("success", "message"))))
    }
}
