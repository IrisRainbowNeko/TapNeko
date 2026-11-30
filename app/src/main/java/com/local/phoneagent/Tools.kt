package com.local.phoneagent

import org.json.JSONArray
import org.json.JSONObject

/** The agent's tools, defined once and translated per provider in Sessions.kt. */
object PhoneTools {

    /** Actions that may change what is on screen; later UI actions in the same turn are skipped. */
    val SCREEN_CHANGING = setOf("tap", "tap_xy", "long_press", "scroll", "swipe", "system_button", "open_app", "shell", "show_chat", "hide_chat")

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

    private val sensitive = "sensitive" to bool("Whether this action is hard to undo: paying, transferring money, placing an order, " +
            "sending a message/email, publishing, deleting data, etc.")

    fun defs(shell: Boolean, sshHosts: List<String> = emptyList(), chat: Boolean = false): List<ToolDef> = buildList {
        add(ToolDef("tap", "Tap the element with this index in the screen element list (the colored box with the same number on the screenshot).",
            obj("index" to int("Element index"), sensitive, required = listOf("index"))))
        add(ToolDef("tap_xy", "Tap a coordinate. Use only when the target is visible on the screenshot but missing from the element list. " +
                "Coordinates use the same system as the screenshot.",
            obj("x" to int("X coordinate"), "y" to int("Y coordinate"), sensitive, required = listOf("x", "y"))))
        add(ToolDef("long_press", "Long-press an element (give index) or a coordinate (give x and y).",
            obj("index" to int("Element index"), "x" to int("X coordinate"), "y" to int("Y coordinate"))))
        add(ToolDef("input", "Type text into a text field (replaces its current content). With index, that field is tapped first; " +
                "without it, the text goes to the focused field. To fill several fields on the same screen you may call this " +
                "several times in one turn.",
            obj("text" to str("Text to type"), "index" to int("Text field index (optional)"),
                "submit" to bool("Press Enter/Search after typing"), sensitive, required = listOf("text"))))
        add(ToolDef("scroll", "Scroll to see more content. direction is where the content you want to see is: down = see more below. " +
                "index (optional) picks the scrollable area to scroll in.",
            obj("direction" to enum("Direction", "up", "down", "left", "right"), "index" to int("Scrollable area index (optional)"),
                required = listOf("direction"))))
        add(ToolDef("swipe", "Custom swipe, e.g. for sliders, dragging or edge swipes.",
            obj("x1" to int("Start X"), "y1" to int("Start Y"), "x2" to int("End X"), "y2" to int("End Y"),
                "duration_ms" to int("Duration in ms, default 400"), required = listOf("x1", "y1", "x2", "y2"))))
        add(ToolDef("system_button", "System navigation: back, home, recent apps, or pull down the notification shade.",
            obj("button" to enum("Button", "back", "home", "recents", "notifications"), required = listOf("button"))))
        add(ToolDef("open_app", "Launch an app by name. Faster than looking for its icon on the home screen.",
            obj("app" to str("App name as shown on the phone, e.g. Settings, 微信, Chrome"), required = listOf("app"))))
        if (chat) {
            add(ToolDef("hide_chat", "Move the TapNeko chat aside and show the phone screen behind it: the app the user (or you) had " +
                    "open before. Use it when the task is about what is on the user's screen (\"this page\", \"the current app\") or to " +
                    "continue in the app you were using. To open a particular app, call open_app directly instead.", obj()))
            add(ToolDef("show_chat", "Bring the TapNeko chat to the front of the phone screen, so the user can follow your progress " +
                    "there instead of looking at whatever app you left open. Use it when you are done with the phone UI and the rest of " +
                    "the task doesn't need the screen (e.g. only ssh or shell commands). Not needed right before done. After it you " +
                    "can't see the phone UI; call open_app to use the phone again.", obj()))
        }
        add(ToolDef("wait", "Wait for a page to load.",
            obj("seconds" to num("Seconds, 0.5 to 15"), required = listOf("seconds"))))
        add(ToolDef("update_plan", "Record or update the task plan and notes. Call it once at the start of a multi-step task, and update it " +
                "when a subgoal is done or something new comes up. Notes hold information you have gathered and will report to the user. " +
                "The plan and notes stay visible to you, even after the context is compacted. It does not change the screen, so call it " +
                "in the same turn as an action.",
            obj("plan" to JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))
                    .put("description", "The full list of subgoals (optional; only when the plan changes)"),
                "current" to int("Number of the subgoal in progress, starting at 1 (optional)"),
                "notes" to str("The full notes; replaces the previous notes (optional)"))))
        add(ToolDef("ask_user", "Ask the user a question and wait for the reply, when required information is missing or the user must act " +
                "themselves (log in, verification code, face unlock, payment password). If the answer is a choice (which one, continue " +
                "or not, confirm), give 2 to 4 short candidate replies in options: they are shown as buttons the user can tap, and the " +
                "user can still type something else. Write the question and options in the user's language.",
            obj("question" to str("The question for the user, in the user's language"),
                "options" to JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))
                    .put("description", "Optional: 2 to 4 short candidate replies (a few words each), e.g. [\"Send\", \"Not now\"]"),
                required = listOf("question"))))
        if (shell) {
            add(ToolDef("shell", "Run a command with adb shell privileges through Shizuku; returns the exit code and output. Use it only when " +
                    "the UI can't do the job or this is clearly more reliable. Never run uiautomator or touch accessibility settings: it " +
                    "disconnects TapNeko's accessibility service and ends the task.",
                obj("command" to str("The command to run"), required = listOf("command"))))
        }
        if (sshHosts.isNotEmpty()) {
            add(ToolDef("ssh", "Run one shell command on one of the user's computers over SSH; returns the exit code and output (stdout/stderr). " +
                    "Each call is a new non-interactive shell (no terminal; cd and environment variables do not carry over to the next " +
                    "call, so use `cd dir && command`). It does not change the phone screen, so you may call it several times in one turn.",
                obj("host" to enum("Host name (a computer the user added in settings)", *sshHosts.toTypedArray()),
                    "command" to str("The command (bash syntax); it must not wait for interactive input"),
                    "timeout" to int("Timeout in seconds, default 60, max 600; run longer jobs in the background with nohup"),
                    required = listOf("host", "command"))))
        }
        add(ToolDef("done", "Finish the task. message is shown to the user as the result card.",
            obj("success" to bool("Whether the task was completed"),
                "message" to str("The result for the user, in the user's language: conclusion first; for lookups, write out the full " +
                        "result (numbers, lists, key points); may be several lines"),
                required = listOf("success", "message"))))
    }
}
