package com.local.phoneagent

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.RippleDrawable
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CompletableDeferred

/**
 * Small floating panel drawn as an accessibility overlay (no SYSTEM_ALERT_WINDOW needed).
 * All methods must be called on the main thread.
 */
@SuppressLint("SetTextI18n", "ClickableViewAccessibility")
class Overlay(private val service: AccessibilityService, private val onStop: () -> Unit) {

    private val wm = service.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var titleView: TextView
    private lateinit var statusView: TextView
    private lateinit var actionRow: LinearLayout
    /** Suggested replies to the agent's question, one full-width button each. */
    private lateinit var optionsBox: LinearLayout
    private var pendingConfirm: CompletableDeferred<Boolean>? = null
    private var resultRoot: View? = null
    /** Background mode: the floating preview shows progress; the panel only appears to ask the user something. */
    private var background = false
    /** Our chat is on screen: it shows the progress itself, so the panel steps aside. */
    private var appInFront = false
    /** The panel is asking the user something (confirm / question) and must stay visible. */
    private var asking = false

    private fun dp(v: Int) = (v * service.resources.displayMetrics.density).toInt()
    private fun dpf(v: Int) = v * service.resources.displayMetrics.density

    private enum class Pill { PRIMARY, NEUTRAL, DANGER }

    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    /** Violet-tinted dark card shared by the status panel and the result card. */
    private fun cardBackground() = GradientDrawable().apply {
        cornerRadius = dpf(22)
        setColor(Color.argb(242, 30, 27, 46))
        setStroke(dp(1), Color.argb(90, 185, 174, 255))
    }

    private fun appIcon(sizeDp: Int) = ImageView(service).apply {
        setImageResource(R.mipmap.ic_launcher_bg)
        scaleType = ImageView.ScaleType.CENTER_CROP
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) =
                outline.setRoundRect(0, 0, view.width, view.height, dpf(sizeDp) * 0.3f)
        }
        clipToOutline = true
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    private fun header(title: TextView, sub: String?): LinearLayout = LinearLayout(service).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(appIcon(22))
        addView(title.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) }
        })
        if (sub != null) addView(TextView(service).apply {
            text = sub; textSize = 11f; setTextColor(SUBTLE)
        })
    }

    private fun pill(label: String, style: Pill, action: () -> Unit) = TextView(service).apply {
        text = label
        textSize = 14f
        typeface = medium
        gravity = Gravity.CENTER
        setPadding(dp(18), dp(8), dp(18), dp(8))
        val shape = GradientDrawable().apply {
            cornerRadius = dpf(100)
            when (style) {
                Pill.PRIMARY -> setColor(LAVENDER)
                Pill.NEUTRAL -> { setColor(Color.TRANSPARENT); setStroke(dp(1), Color.rgb(92, 86, 120)) }
                Pill.DANGER -> setColor(Color.rgb(74, 37, 48))
            }
        }
        setTextColor(when (style) {
            Pill.PRIMARY -> Color.rgb(30, 27, 46)
            Pill.NEUTRAL -> TEXT
            Pill.DANGER -> Color.rgb(255, 180, 171)
        })
        background = RippleDrawable(ColorStateList.valueOf(Color.argb(60, 255, 255, 255)), shape, null)
        isClickable = true
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { marginStart = dp(8) }
    }

    private fun overlayParams() = WindowManager.LayoutParams(
        (service.resources.displayMetrics.widthPixels * 0.92).toInt(),
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        y = dp(36)
    }

    fun show() {
        hideResult()
        if (root != null) return
        titleView = TextView(service).apply {
            textSize = 12f; typeface = medium; setTextColor(LAVENDER); text = "TapNeko · " + service.getString(R.string.ov_running)
        }
        statusView = TextView(service).apply {
            setTextColor(TEXT)
            textSize = 14f
            maxLines = 5
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.15f)
            text = service.getString(R.string.ov_preparing)
            setPadding(0, dp(8), 0, dp(10))
        }
        actionRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        optionsBox = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, 0, 0, dp(10))
        }
        val head = header(titleView, null)
        root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground()
            elevation = dpf(8)
            setPadding(dp(16), dp(14), dp(14), dp(12))
            addView(head)
            addView(statusView)
            addView(optionsBox)
            addView(actionRow)
        }
        resetButtons()
        params = overlayParams()
        enableDrag(head, root!!, params)
        enableDrag(statusView, root!!, params)
        wm.addView(root, params)
        refreshPanel()
    }

    fun hide() {
        background = false
        asking = false
        pendingConfirm?.complete(false)
        pendingConfirm = null
        root?.let { runCatching { wm.removeView(it) } }
        root = null
    }

    /**
     * Card that stays on screen after a task ends, so answers aren't lost when the status panel goes away.
     * Scrollable text, plus Copy / Details (opens the app) / Close.
     */
    fun showResult(status: Agent.Status, task: String, message: String, onDetails: () -> Unit) {
        hide()
        hideResult()
        val (title, color) = when (status) {
            Agent.Status.DONE -> service.getString(R.string.ov_result_done) to Color.rgb(143, 217, 168)
            Agent.Status.STOPPED -> service.getString(R.string.ov_result_stopped) to Color.rgb(200, 196, 214)
            else -> service.getString(R.string.ov_result_unfinished) to Color.rgb(255, 180, 171)
        }
        val text = message.replace("**", "").replace("__", "")
        val titleView = TextView(service).apply {
            setTextColor(color); textSize = 16f; typeface = medium; this.text = title
        }
        val taskView = TextView(service).apply {
            setTextColor(SUBTLE)
            textSize = 12f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            this.text = task
            setPadding(0, dp(8), 0, dp(10))
        }
        val maxH = (service.resources.displayMetrics.heightPixels * 0.45).toInt()
        val scroll = object : ScrollView(service) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST))
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            background = GradientDrawable().apply { cornerRadius = dpf(14); setColor(Color.argb(255, 40, 36, 60)) }
            addView(TextView(service).apply {
                setTextColor(TEXT)
                textSize = 15f
                setLineSpacing(0f, 1.2f)
                setTextIsSelectable(false)
                this.text = text
                setPadding(dp(14), dp(12), dp(14), dp(12))
            })
        }
        val buttons = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(12), 0, 0)
            addView(pill(service.getString(R.string.ov_copy), Pill.NEUTRAL) {
                service.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("TapNeko", text))
                Toast.makeText(service, service.getString(R.string.ov_copied), Toast.LENGTH_SHORT).show()
            })
            addView(pill(service.getString(R.string.ov_details), Pill.NEUTRAL) { hideResult(); onDetails() })
            addView(pill(service.getString(R.string.ov_close), Pill.PRIMARY) { hideResult() })
        }
        val head = header(titleView, "TapNeko")
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground()
            elevation = dpf(8)
            setPadding(dp(16), dp(14), dp(14), dp(12))
            addView(head)
            addView(taskView)
            addView(scroll)
            addView(buttons)
        }
        val lp = overlayParams()
        enableDrag(head, card, lp)
        wm.addView(card, lp)
        resultRoot = card
    }

    fun hideResult() {
        resultRoot?.let { runCatching { wm.removeView(it) } }
        resultRoot = null
    }

    fun setStatus(text: String) {
        if (previewRunning()) {
            previewStatus?.text = text
            // "第 3 步：思考中…" → "第 3 步" (or "Step 3: …" → "Step 3") for the collapsed bubble.
            previewShort = text.lineSequence().first().split("：", ": ", limit = 2).first().take(12)
            updatePreviewTitle()
        }
        if (root == null) return
        statusView.text = text
    }

    fun setBackground(on: Boolean) {
        background = on
        refreshPanel()
    }

    fun setAppInFront(on: Boolean) {
        appInFront = on
        refreshPanel()
    }

    /** In background mode, or while our chat is in front, the panel is only on screen while it asks the user something. */
    private fun panelNeeded(needed: Boolean) {
        asking = needed
        refreshPanel()
    }

    private fun refreshPanel() {
        root?.visibility = if (asking || (!background && !appInFront)) View.VISIBLE else View.GONE
    }

    /** Let injected gestures fall through the panel while [block] runs. */
    fun setTouchable(touchable: Boolean) {
        val r = root ?: return
        params.flags = if (touchable) params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        runCatching { wm.updateViewLayout(r, params) }
    }

    /** Hide the panel from our own screenshots (leaves it alone while it's stepped aside). */
    fun setVisible(visible: Boolean) {
        val r = root ?: return
        if (r.visibility == View.GONE) return
        r.visibility = if (visible) View.VISIBLE else View.INVISIBLE
    }

    /** Shows Allow / Deny; returns the user's choice. */
    fun askConfirm(description: String): CompletableDeferred<Boolean> {
        val d = CompletableDeferred<Boolean>()
        pendingConfirm?.complete(false)
        pendingConfirm = d
        panelNeeded(true)
        setTouchable(true)
        setTitle(service.getString(R.string.ov_confirm_title), AMBER)
        statusView.text = description
        showButtons(listOf(
            Triple(service.getString(R.string.ov_deny), Pill.NEUTRAL) { finishConfirm(false) },
            Triple(service.getString(R.string.ov_allow), Pill.PRIMARY) { finishConfirm(true) },
        ))
        return d
    }

    private fun finishConfirm(ok: Boolean) {
        pendingConfirm?.complete(ok)
        pendingConfirm = null
        resetButtons()
    }

    /**
     * The agent's question. [options] become one-tap reply buttons ([onPick]); the user can still open the
     * app and type something else ([onReply]).
     */
    fun showQuestion(question: String, options: List<String>, onPick: (String) -> Unit, onReply: () -> Unit) {
        if (root == null) return
        panelNeeded(true)
        setTitle(service.getString(R.string.ov_question_title), AMBER)
        statusView.text = question
        optionsBox.removeAllViews()
        // Tapping an option only selects it; 确定 sends it. One stray tap shouldn't answer for the user.
        var picked: String? = null
        fun buttons() = showButtons(buildList {
            add(Triple(service.getString(R.string.ov_stop), Pill.DANGER) { onStop() })
            add(if (options.isEmpty()) Triple(service.getString(R.string.ov_go_reply), Pill.PRIMARY, onReply) else Triple(service.getString(R.string.ov_type_own), Pill.NEUTRAL, onReply))
            picked?.let { opt ->
                add(Triple(service.getString(R.string.ov_send), Pill.PRIMARY) {
                    clearOptions()
                    statusView.text = service.getString(R.string.ov_replied, opt)
                    showButtons(listOf(Triple(service.getString(R.string.ov_stop), Pill.DANGER) { onStop() }))
                    panelNeeded(false)
                    onPick(opt)
                })
            }
        })
        options.forEachIndexed { i, opt ->
            optionsBox.addView(optionButton(opt) {
                picked = opt
                for (j in 0 until optionsBox.childCount) styleOption(optionsBox.getChildAt(j) as TextView, j == i)
                buttons()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { if (i > 0) topMargin = dp(6) }
            })
        }
        optionsBox.visibility = if (options.isEmpty()) View.GONE else View.VISIBLE
        buttons()
    }

    private fun optionButton(label: String, action: () -> Unit) = TextView(service).apply {
        text = label
        textSize = 15f
        typeface = medium
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(10), dp(14), dp(10))
        styleOption(this, false)
        isClickable = true
        setOnClickListener { action() }
    }

    private fun styleOption(v: TextView, selected: Boolean) {
        val shape = GradientDrawable().apply {
            cornerRadius = dpf(14)
            setColor(if (selected) Color.argb(255, 88, 78, 150) else Color.argb(255, 48, 43, 74))
            setStroke(dp(if (selected) 2 else 1), if (selected) LAVENDER else Color.argb(140, 185, 174, 255))
        }
        v.background = RippleDrawable(ColorStateList.valueOf(Color.argb(70, 185, 174, 255)), shape, null)
        v.setTextColor(if (selected) Color.WHITE else TEXT)
        v.text = (if (selected) "✓ " else "") + v.text.toString().removePrefix("✓ ")
    }

    private fun clearOptions() {
        if (root == null) return
        optionsBox.removeAllViews()
        optionsBox.visibility = View.GONE
    }

    fun resetButtons() {
        panelNeeded(false)
        if (root != null) setTitle(service.getString(R.string.ov_running), LAVENDER)
        clearOptions()
        showButtons(listOf(Triple(service.getString(R.string.ov_stop), Pill.DANGER) { onStop() }))
    }

    private fun setTitle(t: String, color: Int) {
        titleView.text = "TapNeko · $t"
        titleView.setTextColor(color)
    }

    private fun showButtons(buttons: List<Triple<String, Pill, () -> Unit>>) {
        actionRow.removeAllViews()
        for ((label, style, action) in buttons) actionRow.addView(pill(label, style, action))
    }

    // ---------------------------------------------------------------- background screen preview

    private var preview: LinearLayout? = null
    private var previewImage: ImageView? = null
    private var previewStatus: TextView? = null
    private var previewButtons: LinearLayout? = null
    private var previewTitle: TextView? = null
    private var previewToggle: TextView? = null
    private var previewParams: WindowManager.LayoutParams? = null
    private var previewWidth = 0
    /** Collapsed to a small bubble (no picture): kept for the whole service lifetime, across tasks. */
    private var previewCollapsed = false
    private var previewShort = service.getString(R.string.ov_preparing_short)
    private var previewRunning: () -> Boolean = { false }
    private var previewActions: Triple<() -> Unit, () -> Unit, () -> Unit>? = null
    private var shownFrame = -1L
    private var shownRunning: Boolean? = null
    private var decoding = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val decoder = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val ticker = object : Runnable {
        override fun run() {
            if (preview == null) return
            tickPreview()
            handler.postDelayed(this, 250)
        }
    }

    /**
     * Small floating window with a live picture of the background screen, the agent's status, and
     * Stop / move-to-my-screen / close. Draggable anywhere; stays between tasks while the screen exists.
     */
    fun showPreview(onStop: () -> Unit, onFront: () -> Unit, onClose: () -> Unit, isRunning: () -> Boolean) {
        previewRunning = isRunning
        previewActions = Triple(onStop, onFront, onClose)
        if (preview != null) { shownRunning = null; tickPreview(); return }
        val m = service.resources.displayMetrics
        val w = (minOf(m.widthPixels, m.heightPixels) * 0.30).toInt()
        val imgW = w - dp(16)
        val ratio = if (VirtualScreen.width > 0) VirtualScreen.height.toFloat() / VirtualScreen.width else 2.2f
        val title = TextView(service).apply {
            text = service.getString(R.string.ov_bg_screen); textSize = 11f; typeface = medium; setTextColor(LAVENDER)
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6) }
        }
        val toggle = TextView(service).apply {
            text = "—"; textSize = 12f; setTextColor(SUBTLE); setPadding(dp(8), 0, dp(2), 0)
        }
        val head = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(appIcon(16))
            addView(title)
            addView(toggle)
        }
        val image = ImageView(service).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, dpf(10))
            }
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(imgW, (imgW * ratio).toInt()).apply { topMargin = dp(6) }
        }
        val status = TextView(service).apply {
            setTextColor(TEXT); textSize = 11f; maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(6), 0, dp(4))
            text = service.getString(R.string.ov_preparing)
        }
        val buttons = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground().apply { cornerRadius = dpf(16) }
            elevation = dpf(8)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(head)
            addView(image)
            addView(status)
            addView(buttons)
        }
        val lp = WindowManager.LayoutParams(
            w, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(10)
            // Upper right: clear of the input box and send button, also with the keyboard open.
            y = (m.heightPixels * 0.11).toInt()
        }
        // Tap the header or the picture to collapse / expand; drag either to move the window.
        enableDrag2d(head, card, lp) { setPreviewCollapsed(!previewCollapsed) }
        enableDrag2d(image, card, lp) { setPreviewCollapsed(true) }
        wm.addView(card, lp)
        preview = card; previewImage = image; previewStatus = status; previewButtons = buttons
        previewTitle = title; previewToggle = toggle; previewParams = lp; previewWidth = w
        shownFrame = -1L; shownRunning = null
        setPreviewCollapsed(previewCollapsed)
        handler.post(ticker)
    }

    fun hidePreview() {
        handler.removeCallbacks(ticker)
        preview?.let { runCatching { wm.removeView(it) } }
        preview = null; previewImage = null; previewStatus = null; previewButtons = null
        previewTitle = null; previewToggle = null; previewParams = null
    }

    /** Collapsed: just a small bubble with the step, for when the user doesn't want to watch (a video, say). */
    private fun setPreviewCollapsed(collapsed: Boolean) {
        previewCollapsed = collapsed
        val card = preview ?: return
        val lp = previewParams ?: return
        val v = if (collapsed) View.GONE else View.VISIBLE
        previewImage?.visibility = v
        previewStatus?.visibility = v
        previewButtons?.visibility = v
        previewToggle?.visibility = v
        lp.width = if (collapsed) WindowManager.LayoutParams.WRAP_CONTENT else previewWidth
        (previewTitle?.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.width = if (collapsed) LinearLayout.LayoutParams.WRAP_CONTENT else 0
            it.weight = if (collapsed) 0f else 1f
        }
        updatePreviewTitle()
        if (collapsed) { previewImage?.setImageDrawable(null); shownFrame = -1L }
        runCatching { wm.updateViewLayout(card, lp) }
    }

    private fun updatePreviewTitle() {
        previewTitle?.text = if (previewCollapsed) service.getString(R.string.ov_bg_collapsed, previewShort) else service.getString(R.string.ov_bg_screen)
    }

    private fun tickPreview() {
        val (onStop, onFront, onClose) = previewActions ?: return
        if (!VirtualScreen.active) { hidePreview(); return }
        if (VirtualScreen.idleExpired()) { onClose(); return }
        val running = previewRunning()
        if (running != shownRunning) {
            shownRunning = running
            previewButtons?.let { row ->
                row.removeAllViews()
                if (running) row.addView(smallPill(service.getString(R.string.ov_stop), Pill.DANGER, onStop))
                row.addView(smallPill(service.getString(R.string.ov_to_front), Pill.NEUTRAL, onFront))
                if (!running) row.addView(closePill(onClose))
            }
            if (!running) previewStatus?.text = service.getString(R.string.ov_bg_idle_hint)
            previewShort = if (running) service.getString(R.string.ov_bg_running) else service.getString(R.string.ov_bg_idle)
            updatePreviewTitle()
        }
        if (previewCollapsed) return
        val img = previewImage ?: return
        // Locked phone: whatever the agent has open must not show on the lock screen.
        val locked = service.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
        if (locked) {
            if (img.drawable != null) { img.setImageDrawable(null); shownFrame = -1L }
            return
        }
        val n = VirtualScreen.frameCount
        if (n == shownFrame || decoding) return
        shownFrame = n
        decoding = true
        val maxW = img.layoutParams.width
        decoder.execute {
            val bmp = VirtualScreen.frame(maxW)
            handler.post {
                decoding = false
                val target = previewImage
                val locked = service.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
                if (target == null || bmp == null || locked) { bmp?.recycle(); return@post }
                target.setImageBitmap(bmp)
            }
        }
    }

    /**
     * Closing the background screen also closes the apps on it (and whatever the user was in the middle of
     * there), and it sits right next to "To front": it takes a second tap within a few seconds.
     */
    private fun closePill(onClose: () -> Unit): TextView {
        var armed = false
        lateinit var p: TextView
        val disarm = Runnable {
            armed = false
            p.text = service.getString(R.string.ov_close)
            previewStatus?.text = service.getString(R.string.ov_bg_idle_hint)
        }
        p = smallPill(service.getString(R.string.ov_close), Pill.PRIMARY) {
            handler.removeCallbacks(disarm)
            if (armed) { armed = false; onClose(); return@smallPill }
            armed = true
            p.text = service.getString(R.string.ov_close_confirm)
            previewStatus?.text = service.getString(R.string.ov_close_hint)
            handler.postDelayed(disarm, 4000)
        }
        return p
    }

    private fun smallPill(label: String, style: Pill, action: () -> Unit) = pill(label, style, action).apply {
        textSize = 12f
        maxLines = 1
        // The preview is narrow: two English labels must still fit on one line.
        setPadding(dp(6), dp(5), dp(6), dp(5))
        (layoutParams as LinearLayout.LayoutParams).marginStart = dp(3)
    }

    /** Drag in both directions; [lp] uses gravity END, so x grows to the left. */
    private fun enableDrag2d(handle: View, window: View, lp: WindowManager.LayoutParams, onTap: () -> Unit) {
        var sx = 0; var sy = 0
        var tx = 0f; var ty = 0f
        var moved = false
        val slop = android.view.ViewConfiguration.get(service).scaledTouchSlop
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = e.rawX; ty = e.rawY; moved = false; true }
                MotionEvent.ACTION_UP -> { if (!moved) onTap(); true }
                MotionEvent.ACTION_MOVE -> {
                    if (!moved && Math.hypot((e.rawX - tx).toDouble(), (e.rawY - ty).toDouble()) < slop) return@setOnTouchListener true
                    moved = true
                    lp.x = (sx - (e.rawX - tx)).toInt().coerceAtLeast(0)
                    lp.y = (sy + (e.rawY - ty)).toInt().coerceAtLeast(0)
                    runCatching { wm.updateViewLayout(window, lp) }
                    true
                }
                else -> true
            }
        }
    }

    private fun enableDrag(handle: View, window: View, lp: WindowManager.LayoutParams) {
        var startY = 0
        var touchY = 0f
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startY = lp.y; touchY = e.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    lp.y = (startY + (e.rawY - touchY)).toInt().coerceAtLeast(0)
                    runCatching { wm.updateViewLayout(window, lp) }
                    true
                }
                else -> true
            }
        }
    }

    private companion object {
        val LAVENDER = Color.rgb(185, 174, 255)
        val AMBER = Color.rgb(242, 184, 102)
        val TEXT = Color.rgb(236, 232, 248)
        val SUBTLE = Color.rgb(160, 154, 184)
    }
}
