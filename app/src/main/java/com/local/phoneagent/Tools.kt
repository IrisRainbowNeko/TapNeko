package com.local.phoneagent

import org.json.JSONArray
import org.json.JSONObject

/** The agent's tools, defined once and translated per provider in Sessions.kt. */
object PhoneTools {

    /** Actions that may change what is on screen; later UI actions in the same turn are skipped. */
    val SCREEN_CHANGING = setOf("tap", "tap_xy", "long_press", "scroll", "swipe", "system_button", "open_app", "shell", "show_chat", "hide_chat",
        "drag", "scroll_to", "wait_for", "open_link", "open_settings", "run_steps")

    /** Tools that neither change nor need a fresh look at the screen (a turn of only these reuses the last screen). */
    val NO_SCREEN = setOf("update_plan", "use_skill", "list_apps")

    /** Actions that act on the UI (skipped once the screen may have changed this turn). */
    val UI_ACTIONS = SCREEN_CHANGING + setOf("input", "set_value", "done")

    const val MAX_STEPS = 12
    val STEP_ACTIONS = listOf("tap", "long_press", "input", "wait_for", "wait_gone", "scroll_to", "back", "home",
        "open_app", "open_link", "open_settings", "wait")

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

    fun defs(shell: Boolean, sshHosts: List<String> = emptyList(), chat: Boolean = false, skills: Boolean = false): List<ToolDef> = buildList {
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
        add(ToolDef("scroll_to", "Scroll a list until an element whose text or description contains text appears, then stop " +
                "(up to max_scrolls, and it stops at the end of the list). Use it instead of repeated scroll calls to find an item " +
                "in a long list. The matching element is in the next element list.",
            obj("text" to str("Text to look for (case-insensitive, part of the label is enough)"),
                "direction" to enum("Where to look: down = further down the list (default)", "up", "down", "left", "right"),
                "index" to int("Scrollable area index (optional; default: the largest scrollable area)"),
                "max_scrolls" to int("Maximum scrolls, default 15"), required = listOf("text"))))
        add(ToolDef("drag", "Press and hold, then move to another place and release: for moving home-screen icons or widgets, " +
                "reordering list items, dragging files. For a slider, set_value is more reliable. Give each end as an element index or as x/y coordinates. " +
                "It holds before moving (hold_ms) so the item gets picked up, and holds again at the end (end_hold_ms), e.g. so a " +
                "folder opens or the page turns when an icon is held at the screen edge.",
            obj("from_index" to int("Element to pick up"), "from_x" to int("Start X"), "from_y" to int("Start Y"),
                "to_index" to int("Element to drop on"), "to_x" to int("End X"), "to_y" to int("End Y"),
                "hold_ms" to int("Hold before moving, default 700 (0 for a plain slider drag)"),
                "duration_ms" to int("Movement time, default 700"),
                "end_hold_ms" to int("Hold at the end before releasing, default 400"), sensitive)))
        add(ToolDef("set_value", "Set a slider (volume, brightness, a seek bar; listed with \"slider value=… range=…\" in the element " +
                "list) to a value in its range, e.g. the range's maximum for \"as loud as possible\". More reliable than drag or tap_xy " +
                "for sliders. The result says the value it ended up at.",
            obj("index" to int("Slider element index"), "value" to num("The value to set, within the slider's range"),
                required = listOf("index", "value"))))
        add(ToolDef("run_steps", "Do several steps in a row in one turn, when you already know the way (from a skill, or a path you " +
                "are sure of, like Settings → Display → Brightness). Each step finds its target by its on-screen text and waits for it " +
                "to appear (up to timeout), so steps work across screen changes (an index from the current list works too). The run " +
                "stops at the first step that fails or whose target or expected text doesn't show up, and reports which steps ran, so " +
                "you can look at the new screen and continue. Don't use it to explore screens you haven't seen.",
            obj("steps" to JSONObject().put("type", "array").put("description", "The steps in order, at most $MAX_STEPS")
                    .put("items", obj(
                        "action" to enum("What to do", *STEP_ACTIONS.toTypedArray()),
                        "text" to str("tap/long_press: text or description of the element; wait_for/wait_gone/scroll_to: text to look " +
                                "for; input: the text to type (case-insensitive, part of the label is enough)"),
                        "index" to int("Element index from the current list, instead of text (for icons without text). Indexes " +
                                "change with the screen, so after step 1 the element is found by its text instead"),
                        "field" to str("input: label or hint of the text field to type into (default: the focused field)"),
                        "submit" to bool("input: press Enter/Search after typing"),
                        "app" to str("open_app: app name"), "url" to str("open_link: the link"),
                        "page" to str("open_settings: settings page (as in open_settings)"),
                        "package" to str("open_settings: package for app_details / app_notifications"),
                        "direction" to enum("scroll_to: direction, default down", "up", "down", "left", "right"),
                        "seconds" to num("wait: seconds, 0.5 to 5"),
                        "timeout" to num("Seconds to wait for this step's target (or for wait_for), default 5, max 15"),
                        "expect" to str("Optional: text that must be on screen after this step (waits up to timeout); the run " +
                                "stops if it doesn't appear"),
                        sensitive, required = listOf("action"))),
                required = listOf("steps"))))
        add(ToolDef("swipe", "Custom swipe, e.g. for edge swipes or flicking. It does not hold first; to move an item, use drag.",
            obj("x1" to int("Start X"), "y1" to int("Start Y"), "x2" to int("End X"), "y2" to int("End Y"),
                "duration_ms" to int("Duration in ms, default 400"), required = listOf("x1", "y1", "x2", "y2"))))
        add(ToolDef("system_button", "System navigation: back, home, recent apps, or pull down the notification shade.",
            obj("button" to enum("Button", "back", "home", "recents", "notifications"), required = listOf("button"))))
        add(ToolDef("open_app", "Launch an app by name. Faster than looking for its icon on the home screen.",
            obj("app" to str("App name as shown on the phone, e.g. Settings, 微信, Chrome. For a work-profile, clone or private " +
                    "copy add the profile in brackets, e.g. \"Chrome [work]\" (list_apps shows them)."), required = listOf("app"))))
        add(ToolDef("list_apps", "List the installed apps (name, profile and package name). Use it when open_app can't find an app, to " +
                "check whether an app is installed, or to get a package name for open_settings.",
            obj("query" to str("Only apps whose name or package contains this (optional)"))))
        add(ToolDef("open_link", "Open a link: a web page (https://…) in the default browser, or an app link (like weixin://, " +
                "alipays://, market://details?id=…, tel:, mailto:, geo:) in the app that handles it.",
            obj("url" to str("The link"), required = listOf("url"))))
        add(ToolDef("open_settings", "Open a page of the system Settings app directly. app_details and app_notifications need the " +
                "app's package (from list_apps).",
            obj("page" to enum("Settings page", *Agent.SETTINGS_PAGE_NAMES.toTypedArray()),
                "package" to str("Package name, for app_details and app_notifications"), required = listOf("page"))))
        if (chat) {
            add(ToolDef("hide_chat", "Move the TapNeko chat aside and show the phone screen behind it: the app the user (or you) had " +
                    "open before. Use it when the task is about what is on the user's screen (\"this page\", \"the current app\") or to " +
                    "continue in the app you were using. To open a particular app, call open_app directly instead.", obj()))
            add(ToolDef("show_chat", "Bring the TapNeko chat to the front of the phone screen, so the user can follow your progress " +
                    "there instead of looking at whatever app you left open. Use it when you are done with the phone UI and the rest of " +
                    "the task doesn't need the screen (e.g. only ssh or shell commands). Not needed right before done. After it you " +
                    "can't see the phone UI; call open_app to use the phone again.", obj()))
        }
        add(ToolDef("wait", "Wait a fixed time. To wait for a page to load, prefer wait_for.",
            obj("seconds" to num("Seconds, 0.5 to 15"), required = listOf("seconds"))))
        add(ToolDef("wait_for", "Wait until an element whose text or description contains text appears on screen (or, with gone, " +
                "disappears), e.g. a page title after loading or a \"Loading\" spinner going away. Returns as soon as it does.",
            obj("text" to str("Text to wait for (case-insensitive)"), "gone" to bool("Wait for it to disappear instead"),
                "timeout" to num("Seconds, default 10, max 30"), required = listOf("text"))))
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
        if (skills) {
            add(ToolDef("use_skill", "Read a skill (instructions for a kind of task on this phone, listed in the system prompt). " +
                    "It does not change the screen, so call it together with this turn's action.",
                obj("name" to str("Skill name, as listed"), required = listOf("name"))))
        }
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
