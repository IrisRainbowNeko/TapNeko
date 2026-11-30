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
            textSize = 12f; typeface = medium; setTextColor(LAVENDER); text = "TapNeko · 正在执行"
        }
        statusView = TextView(service).apply {
            setTextColor(TEXT)
            textSize = 14f
            maxLines = 5
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.15f)
            text = "准备中…"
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
    }

    fun hide() {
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
            Agent.Status.DONE -> "✓  任务完成" to Color.rgb(143, 217, 168)
            Agent.Status.STOPPED -> "■  已停止" to Color.rgb(200, 196, 214)
            else -> "!  未完成" to Color.rgb(255, 180, 171)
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
            addView(pill("复制", Pill.NEUTRAL) {
                service.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("TapNeko", text))
                Toast.makeText(service, "已复制", Toast.LENGTH_SHORT).show()
            })
            addView(pill("详情", Pill.NEUTRAL) { hideResult(); onDetails() })
            addView(pill("关闭", Pill.PRIMARY) { hideResult() })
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
        if (root == null) return
        statusView.text = text
    }

    /** Let injected gestures fall through the panel while [block] runs. */
    fun setTouchable(touchable: Boolean) {
        val r = root ?: return
        params.flags = if (touchable) params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        runCatching { wm.updateViewLayout(r, params) }
    }

    fun setVisible(visible: Boolean) {
        root?.visibility = if (visible) View.VISIBLE else View.INVISIBLE
    }

    /** Shows Allow / Deny; returns the user's choice. */
    fun askConfirm(description: String): CompletableDeferred<Boolean> {
        val d = CompletableDeferred<Boolean>()
        pendingConfirm?.complete(false)
        pendingConfirm = d
        setTouchable(true)
        setTitle("需要你确认", AMBER)
        statusView.text = description
        showButtons(listOf(
            Triple("拒绝", Pill.NEUTRAL) { finishConfirm(false) },
            Triple("允许", Pill.PRIMARY) { finishConfirm(true) },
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
        setTitle("智能体在问你", AMBER)
        statusView.text = question
        optionsBox.removeAllViews()
        options.forEachIndexed { i, opt ->
            optionsBox.addView(optionButton(opt) {
                clearOptions()
                statusView.text = "已回复：$opt"
                showButtons(listOf(Triple("停止", Pill.DANGER) { onStop() }))
                onPick(opt)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { if (i > 0) topMargin = dp(6) }
            })
        }
        optionsBox.visibility = if (options.isEmpty()) View.GONE else View.VISIBLE
        showButtons(listOf(
            Triple("停止", Pill.DANGER) { onStop() },
            if (options.isEmpty()) Triple("去回复", Pill.PRIMARY, onReply) else Triple("自己输入", Pill.NEUTRAL, onReply),
        ))
    }

    private fun optionButton(label: String, action: () -> Unit) = TextView(service).apply {
        text = label
        textSize = 15f
        typeface = medium
        setTextColor(TEXT)
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(10), dp(14), dp(10))
        val shape = GradientDrawable().apply {
            cornerRadius = dpf(14)
            setColor(Color.argb(255, 48, 43, 74))
            setStroke(dp(1), Color.argb(140, 185, 174, 255))
        }
        background = RippleDrawable(ColorStateList.valueOf(Color.argb(70, 185, 174, 255)), shape, null)
        isClickable = true
        setOnClickListener { action() }
    }

    private fun clearOptions() {
        if (root == null) return
        optionsBox.removeAllViews()
        optionsBox.visibility = View.GONE
    }

    fun resetButtons() {
        if (root != null) setTitle("正在执行", LAVENDER)
        clearOptions()
        showButtons(listOf(Triple("停止", Pill.DANGER) { onStop() }))
    }

    private fun setTitle(t: String, color: Int) {
        titleView.text = "TapNeko · $t"
        titleView.setTextColor(color)
    }

    private fun showButtons(buttons: List<Triple<String, Pill, () -> Unit>>) {
        actionRow.removeAllViews()
        for ((label, style, action) in buttons) actionRow.addView(pill(label, style, action))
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
