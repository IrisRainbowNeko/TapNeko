package com.local.phoneagent

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/** One numbered thing on screen the model can act on. Bounds are in real screen pixels. */
data class Element(
    val index: Int,
    val node: AccessibilityNodeInfo,
    val bounds: Rect,
    val label: String,
    val className: String,
    val editable: Boolean,
    val scrollable: Boolean,
)

data class ScreenState(
    val packageName: String,
    val appLabel: String,
    val description: String,       // element listing sent to the model
    val elements: Map<Int, Element>,
    val screenWidth: Int,
    val screenHeight: Int,
    val scale: Float,               // model coords = screen px * scale
    val keyboardOpen: Boolean,
)

/**
 * Turns the accessibility windows into a compact, numbered listing:
 *   [3] Button "发送" (512,1180) focused
 *       · "张三：明天见"
 * Interactive nodes get a number; plain text that sits under no interactive node also
 * gets a number (tapping its centre usually works). Coordinates are in model space.
 */
class ScreenReader(private val service: AccessibilityService) {

    private val ownPackage = service.packageName

    /** [displayId] > 0 reads the background screen instead of the user's. */
    fun read(scale: Float, screenW: Int, screenH: Int, displayId: Int = -1): ScreenState {
        val elements = LinkedHashMap<Int, Element>()
        val sb = StringBuilder()
        val screen = Rect(0, 0, screenW, screenH)
        var keyboardOpen = false
        var topPackage = ""

        val windows = try {
            if (displayId > 0) service.windowsOnAllDisplays.get(displayId).orEmpty() else service.windows
        } catch (e: Exception) { emptyList() }
        // service.windows is ordered top-most first (dialogs and the notification shade before the app)
        val roots = mutableListOf<Pair<AccessibilityWindowInfo?, AccessibilityNodeInfo>>()
        for (w in windows) {
            when (w.type) {
                AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY,
                AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER,
                AccessibilityWindowInfo.TYPE_MAGNIFICATION_OVERLAY -> continue
                AccessibilityWindowInfo.TYPE_INPUT_METHOD -> { keyboardOpen = true; continue }
                AccessibilityWindowInfo.TYPE_SYSTEM -> {
                    // status bar / nav bar are noise; the notification shade or a system dialog is not.
                    // The background screen has no system UI of its own: anything there is a transient decoration.
                    if (displayId > 0 || (!w.isActive && !w.isFocused)) continue
                }
            }
            val root = w.root ?: continue
            if (root.packageName?.toString() == ownPackage) continue
            roots += w to root
        }
        if (roots.isEmpty() && displayId <= 0) {
            service.rootInActiveWindow?.let {
                if (it.packageName?.toString() != ownPackage) roots += null to it
            }
        }

        val counter = intArrayOf(0)
        for ((w, root) in roots) {
            val pkg = root.packageName?.toString() ?: ""
            if (topPackage.isEmpty() && (w == null || w.type == AccessibilityWindowInfo.TYPE_APPLICATION)) {
                topPackage = pkg
            }
            val title = w?.title?.toString()?.takeIf { it.isNotBlank() }
            sb.append("== Window: ").append(title ?: appLabel(pkg)).append(" (").append(pkg).append(")")
            if (w?.isActive == true) sb.append(" [active]")
            sb.append(" ==\n")
            walk(root, 0, false, false, screen, scale, sb, elements, counter)
        }
        if (topPackage.isEmpty()) topPackage = roots.firstOrNull()?.second?.packageName?.toString() ?: ""

        var text = sb.toString()
        if (text.length > MAX_CHARS) text = text.take(MAX_CHARS) + "\n…(too much on screen, truncated)"
        if (displayId > 0 && roots.isEmpty()) text = "(The background screen is empty: no app is open on it. Use open_app to start one.)"
        else if (elements.isEmpty()) text += "\n(No interactive elements could be read; this may be a game, video or custom-drawn UI. Use the screenshot and tap_xy.)"

        return ScreenState(
            packageName = topPackage,
            appLabel = appLabel(topPackage),
            description = text,
            elements = elements,
            screenWidth = screenW,
            screenHeight = screenH,
            scale = scale,
            keyboardOpen = keyboardOpen,
        )
    }

    private fun walk(
        node: AccessibilityNodeInfo,
        depth: Int,
        underInteractive: Boolean,
        suppressText: Boolean,
        screen: Rect,
        scale: Float,
        sb: StringBuilder,
        elements: MutableMap<Int, Element>,
        counter: IntArray,
    ) {
        if (depth > MAX_DEPTH || counter[0] >= MAX_ELEMENTS) return
        if (!node.isVisibleToUser) return
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        if (!bounds.intersect(screen) || bounds.width() <= 1 || bounds.height() <= 1) return

        val ownLabel = labelOf(node)
        val interactive = node.isEnabled && (node.isClickable || node.isLongClickable || node.isEditable ||
                node.isCheckable || node.isScrollable)
        val className = node.className?.toString()?.substringAfterLast('.') ?: "View"
        val indent = "  ".repeat(minOf(depth, 6))
        var childSuppress = suppressText
        var printed = false

        if (interactive || (ownLabel.isNotEmpty() && !underInteractive)) {
            var label = ownLabel
            if (label.isEmpty() && interactive && !node.isScrollable) {
                label = collectChildText(node, 3)
                if (label.isNotEmpty()) childSuppress = true
            }
            if (label.isEmpty() && interactive) {
                node.viewIdResourceName?.substringAfter(":id/")?.let { label = "id:$it" }
            }
            val idx = ++counter[0]
            elements[idx] = Element(idx, node, Rect(bounds), label, className, node.isEditable, node.isScrollable)
            val cx = ((bounds.centerX()) * scale).toInt()
            val cy = ((bounds.centerY()) * scale).toInt()
            sb.append(indent).append('[').append(idx).append("] ").append(className)
            if (label.isNotEmpty()) sb.append(" \"").append(label).append('"')
            sb.append(" (").append(cx).append(',').append(cy).append(')')
            val flags = flagsOf(node, interactive)
            if (flags.isNotEmpty()) sb.append(' ').append(flags)
            sb.append('\n')
            printed = true
        } else if (ownLabel.isNotEmpty() && !suppressText) {
            sb.append(indent).append("· \"").append(ownLabel).append("\"\n")
            printed = true
        }

        val nextDepth = if (printed) depth + 1 else depth
        val nextUnder = underInteractive || interactive
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            walk(child, nextDepth, nextUnder, childSuppress, screen, scale, sb, elements, counter)
        }
    }

    private fun flagsOf(n: AccessibilityNodeInfo, interactive: Boolean): String {
        val f = mutableListOf<String>()
        if (n.isEditable) f += "editable"
        if (n.isPassword) f += "password"
        if (n.isScrollable) f += "scrollable"
        if (n.isCheckable) f += if (n.isChecked) "checked" else "unchecked"
        if (n.isSelected) f += "selected"
        if (n.isFocused) f += "focused"
        if (n.isLongClickable && !n.isClickable) f += "long-press-only"
        if (!interactive) f += "text"
        return f.joinToString(" ")
    }

    private fun labelOf(n: AccessibilityNodeInfo): String {
        val parts = mutableListOf<String>()
        n.text?.toString()?.let { if (it.isNotBlank()) parts += it }
        n.contentDescription?.toString()?.let { if (it.isNotBlank() && it !in parts) parts += it }
        if (parts.isEmpty()) n.hintText?.toString()?.let { if (it.isNotBlank()) parts += "hint: $it" }
        n.stateDescription?.toString()?.let { if (it.isNotBlank()) parts += it }
        return clean(parts.joinToString(" | "))
    }

    private fun collectChildText(node: AccessibilityNodeInfo, max: Int): String {
        val out = mutableListOf<String>()
        fun rec(n: AccessibilityNodeInfo, d: Int) {
            if (out.size >= max || d > 8) return
            for (i in 0 until n.childCount) {
                val c = n.getChild(i) ?: continue
                if (!c.isVisibleToUser) continue
                val l = labelOf(c)
                if (l.isNotEmpty()) out += l
                if (out.size >= max) return
                rec(c, d + 1)
            }
        }
        rec(node, 0)
        return clean(out.joinToString(" / "))
    }

    private fun clean(s: String): String {
        val t = s.replace('\n', ' ').replace('"', '\'').replace(Regex("\\s+"), " ").trim()
        return if (t.length > MAX_LABEL) t.take(MAX_LABEL) + "…" else t
    }

    private val labelCache = HashMap<String, String>()
    fun appLabel(pkg: String): String {
        if (pkg.isEmpty()) return service.getString(R.string.ag_app_unknown)
        return labelCache.getOrPut(pkg) {
            try {
                val pm = service.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) { pkg }
        }
    }

    companion object {
        private const val MAX_DEPTH = 60
        private const val MAX_ELEMENTS = 300
        private const val MAX_LABEL = 80
        private const val MAX_CHARS = 14000
    }
}
