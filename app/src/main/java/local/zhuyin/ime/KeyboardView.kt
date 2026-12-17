package local.zhuyin.ime

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/** Draws the keys with Canvas. Handles taps, long presses and backspace repeat. */
class KeyboardView(context: Context) : View(context) {
    interface Listener {
        fun onKey(key: Key)

        /** Return true when the long press did something. Then the key is not sent on release. */
        fun onKeyLongPress(key: Key): Boolean
    }

    var listener: Listener? = null

    var layout: Layout = Layouts.dachen
        set(value) {
            if (field === value) {
                logKeysSoon() // same layout: keep the key log fresh for the tests, change nothing else
                return
            }
            field = value
            cancelTimers()
            order.clear()
            requestLayout()
            invalidate()
            logKeysSoon()
        }

    /** Label of the Enter key ("搜尋", "傳送", "換行" ...). */
    var enterLabel: String = "換行"
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    /** False in password fields: the keys that go back to Zhuyin (and the 中/英 key) are dimmed and do nothing. */
    var zhuyinEnabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val density = resources.displayMetrics.density
    private val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    private val keyHeight = (if (landscape) 40 else 52) * density
    private val gap = (if (landscape) 3 else 4) * density
    private val radius = 6 * density
    private val palette = Palette(context)
    private val handler = Handler(Looper.getMainLooper())

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val tonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val langPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }

    private class Placed(val key: Key, val rect: RectF)

    private var placed: List<Placed> = emptyList()
    private var placedWidth = -1
    private var placedLayout: Layout? = null

    private class Press(val id: Int, val placed: Placed) {
        var longRunnable: Runnable? = null
        var repeatRunnable: Runnable? = null
    }

    // Keys that are down, in the order the fingers came down. Decides what is sent and when.
    private val order = PressOrder<Press>()

    init {
        isHapticFeedbackEnabled = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val rows = layout.rows.size
        val h = (rows * keyHeight + (rows + 1) * gap).toInt()
        setMeasuredDimension(w, h)
    }

    private fun place() {
        val w = width
        if (placedLayout === layout && placedWidth == w) return
        val out = ArrayList<Placed>()
        var y = gap
        for (row in layout.rows) {
            val total = row.sumOf { it.weight.toDouble() }.toFloat()
            val avail = w - gap * (row.size + 1)
            var x = gap
            for (key in row) {
                val kw = avail * key.weight / total
                out.add(Placed(key, RectF(x, y, x + kw, y + keyHeight)))
                x += kw + gap
            }
            y += keyHeight + gap
        }
        placed = out
        placedLayout = layout
        placedWidth = w
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        logKeysSoon()
    }

    private fun findKey(x: Float, y: Float): Placed? {
        place()
        // The gap belongs to the nearest key, so there are no dead zones between keys.
        val half = gap / 2
        var best: Placed? = null
        var bestDist = Float.MAX_VALUE
        for (p in placed) {
            val r = p.rect
            if (x >= r.left - half && x <= r.right + half && y >= r.top - half && y <= r.bottom + half) {
                val dx = x - r.centerX()
                val dy = y - r.centerY()
                val dist = dx * dx + dy * dy
                if (dist < bestDist) {
                    best = p
                    bestDist = dist
                }
            }
        }
        return best
    }

    private fun usable(key: Key): Boolean = when (key.kind) {
        KeyKind.NONE -> false
        KeyKind.ZHUYIN_PAGE, KeyKind.LANG -> zhuyinEnabled
        else -> true
    }

    private fun cancelTimers() {
        for (p in order.items()) stopTimers(p)
    }

    private fun stopTimers(p: Press) {
        p.longRunnable?.let { handler.removeCallbacks(it) }
        p.repeatRunnable?.let { handler.removeCallbacks(it) }
        p.longRunnable = null
        p.repeatRunnable = null
    }

    private fun startPress(id: Int, target: Placed) {
        val press = Press(id, target)
        // A new finger: the keys still held are sent first, in press order. Their timers stop.
        for (held in order.down(id, press)) {
            stopTimers(held)
            if (usable(held.placed.key)) listener?.onKey(held.placed.key)
        }
        if (!usable(target.key)) return
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        val key = target.key
        val wantsLong = key.kind == KeyKind.BACKSPACE || key.longText != null || key.kind == KeyKind.GLOBE
        if (wantsLong) {
            val r = Runnable {
                press.longRunnable = null
                if (key.kind == KeyKind.BACKSPACE) {
                    order.markDone(id) // the repeat sends it; not again on release
                    val repeat = object : Runnable {
                        override fun run() {
                            listener?.onKey(key)
                            press.repeatRunnable = this
                            handler.postDelayed(this, REPEAT_MS)
                        }
                    }
                    repeat.run()
                } else if (listener?.onKeyLongPress(key) == true) {
                    order.markDone(id)
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
            }
            press.longRunnable = r
            handler.postDelayed(r, LONG_PRESS_MS)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                val target = findKey(event.getX(i), event.getY(i))
                if (target != null) startPress(event.getPointerId(i), target)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val id = event.getPointerId(i)
                    val press = order[id] ?: continue
                    val now = findKey(event.getX(i), event.getY(i))
                    // A key that was sent already (or did its long press) does not move with the finger.
                    if (now != null && now !== press.placed && !order.isDone(id)) {
                        // Finger slid to another key: the press moves with it.
                        stopTimers(press)
                        order.drop(id)
                        startPress(id, now)
                        invalidate()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = event.getPointerId(event.actionIndex)
                order[id]?.let { stopTimers(it) }
                // Null when the key was sent already (by a later finger) or did its long press.
                val send = order.up(id)
                if (send != null && usable(send.placed.key)) listener?.onKey(send.placed.key)
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelTimers()
                order.clear()
                invalidate()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelTimers()
        order.clear()
    }

    override fun onDraw(canvas: Canvas) {
        place()
        canvas.drawColor(palette.background)
        val pressedKeys = order.items().map { it.placed.key }
        for (p in placed) {
            val key = p.key
            val isPressed = pressedKeys.any { it === key }
            val special = key.kind != KeyKind.ZHUYIN && key.kind != KeyKind.TEXT
            fill.color = when {
                isPressed && usable(key) -> palette.keyPressed
                special -> palette.keySpecial
                else -> palette.key
            }
            if (key.kind == KeyKind.NONE) fill.color = palette.keySpecial
            // Shift that is on (ONCE or LOCK) gets the color of the first candidate, so it stands out.
            if (key.kind == KeyKind.SHIFT && key.label != "⇧" && !isPressed) fill.color = palette.firstCandidate
            canvas.drawRoundRect(p.rect, radius, radius, fill)
            drawLabel(canvas, p)
        }
    }

    /** The text size (dp) a key starts with. Long labels are made smaller to fit (see fitText). */
    private fun baseSize(key: Key): Float = when {
        key.size > 0f -> key.size
        key.kind == KeyKind.ZHUYIN && key.sub != null -> 20f // Hsu: Zhuyin hint is the main text
        key.kind == KeyKind.ZHUYIN -> 22f
        key.kind == KeyKind.TEXT -> 20f
        else -> 15f
    }

    /** True when the label does not fit the key even at the smallest size (debug log only). */
    private fun labelClipped(p: Placed): Boolean {
        val key = p.key
        val label = if (key.kind == KeyKind.ENTER) enterLabel else key.label
        if (label.isEmpty() || (key.kind == KeyKind.ZHUYIN && label.any { it in TONES })) return false
        val maxWidth = p.rect.width() - LABEL_PAD * density
        fitText(textPaint, label, maxWidth, baseSize(key) * density, 10 * density)
        return textPaint.measureText(label) > maxWidth + 0.5f
    }

    private fun drawLabel(canvas: Canvas, p: Placed) {
        val key = p.key
        val rect = p.rect
        if (key.kind == KeyKind.LANG) {
            drawLang(canvas, p)
            return
        }
        val dimmed = !usable(key)
        val textColor = if (dimmed) palette.textDim else palette.text
        val label = if (key.kind == KeyKind.ENTER) enterLabel else key.label
        val base = baseSize(key)
        val shift = if (key.sub != null) 2 * density else 0f
        if (label.isNotEmpty() && key.kind == KeyKind.ZHUYIN && label.any { it in TONES }) {
            drawWithTone(canvas, rect.centerX(), rect.centerY() + shift, rect.width() - LABEL_PAD * density, label, base * density, textColor)
        } else if (label.isNotEmpty()) {
            textPaint.color = textColor
            fitText(textPaint, label, rect.width() - LABEL_PAD * density, base * density, 10 * density)
            val y = rect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2 + shift
            canvas.drawText(label, rect.centerX(), y, textPaint)
        }
        if (key.sub != null) {
            subPaint.color = if (key.kind == KeyKind.NONE) palette.textDim else palette.textSub
            subPaint.textSize = 10 * density
            canvas.drawText(key.sub, rect.left + 4 * density, rect.top + 12 * density, subPaint)
        }
        if (key.longText != null) {
            subPaint.color = palette.textSub
            subPaint.textSize = 11 * density
            canvas.drawText(key.longText, rect.right - 15 * density, rect.top + 14 * density, subPaint)
        }
    }

    /**
     * The 中/英 key: both characters side by side. The language that is on now ([Key.label]) is big, bold
     * and in the accent color; the other one is small and gray. Dimmed in password fields.
     */
    private fun drawLang(canvas: Canvas, p: Placed) {
        val rect = p.rect
        val zhOn = p.key.label == Layouts.LANG_ZH
        val dimmed = !usable(p.key)
        val on = if (dimmed) palette.textDim else palette.accent
        val off = if (dimmed) palette.textDim else palette.textSub
        val big = 18 * density
        val small = 12 * density
        val gap = 2 * density
        langPaint.isFakeBoldText = zhOn
        langPaint.textSize = if (zhOn) big else small
        val zhW = langPaint.measureText(Layouts.LANG_ZH)
        langPaint.isFakeBoldText = !zhOn
        langPaint.textSize = if (zhOn) small else big
        val enW = langPaint.measureText(Layouts.LANG_EN)
        val total = zhW + gap + enW
        val f = minOf(1f, (rect.width() - LABEL_PAD * density) / total)
        // Both characters stand on the baseline of the big one, which is centered on the key.
        langPaint.textSize = big * f
        val baseline = rect.centerY() - (langPaint.ascent() + langPaint.descent()) / 2
        var x = rect.centerX() - total * f / 2
        for ((text, isOn) in listOf(Layouts.LANG_ZH to zhOn, Layouts.LANG_EN to !zhOn)) {
            langPaint.textSize = (if (isOn) big else small) * f
            langPaint.isFakeBoldText = isOn
            langPaint.color = if (isOn) on else off
            canvas.drawText(text, x, baseline, langPaint)
            x += langPaint.measureText(text) + gap * f
        }
        // A thin line under the language that is on.
        if (!dimmed) {
            val w = (if (zhOn) zhW else enW) * f
            val x0 = if (zhOn) rect.centerX() - total * f / 2 else rect.centerX() + total * f / 2 - w
            langPaint.color = on
            val y = rect.bottom - 8 * density
            canvas.drawRect(x0, y, x0 + w, y + 2 * density, langPaint)
        }
    }

    /**
     * A Zhuyin label with a tone mark (one tone key, or Hsu symbols like "ㄈˇ"). The tone mark is drawn
     * [TONE_SCALE] times bigger than the symbols and centered on the key (by its ink box, not by
     * ascent/descent: a tone mark sits high in its em box). If the label is too wide, the whole label is
     * scaled down together, so the symbols keep their size relative to the tone mark.
     */
    private fun drawWithTone(canvas: Canvas, cx: Float, cy: Float, maxWidth: Float, label: String, baseSize: Float, color: Int) {
        val head = label.filter { it !in TONES }
        val tone = label.filter { it in TONES }
        val gap = if (head.isEmpty()) 0f else 1 * density
        val box = Rect()
        // Measure at the full size.
        tonePaint.textSize = baseSize * TONE_SCALE
        tonePaint.getTextBounds(tone, 0, tone.length, box)
        val toneW = box.width().toFloat()
        headPaint.textSize = baseSize
        val headW = if (head.isEmpty()) 0f else headPaint.measureText(head)
        val total = headW + gap + toneW
        // Never below 10 dp for the symbols.
        val f = minOf(1f, maxWidth / total).coerceAtLeast(10 * density / baseSize)
        val x0 = cx - total * f / 2
        tonePaint.color = color
        headPaint.color = color
        if (head.isNotEmpty()) {
            headPaint.textSize = baseSize * f
            val y = cy - (headPaint.ascent() + headPaint.descent()) / 2
            canvas.drawText(head, x0, y, headPaint)
        }
        tonePaint.textSize = baseSize * TONE_SCALE * f
        tonePaint.getTextBounds(tone, 0, tone.length, box)
        val tx = x0 + (headW + gap) * f - box.left
        val ty = cy - (box.top + box.bottom) / 2f
        canvas.drawText(tone, tx, ty, tonePaint)
    }

    /** Set the paint size so that [text] fits in [maxWidth]; never below [minSize]. */
    private fun fitText(paint: Paint, text: String, maxWidth: Float, size: Float, minSize: Float) {
        paint.textSize = size
        val w = paint.measureText(text)
        if (w > maxWidth) paint.textSize = maxOf(minSize, size * maxWidth / w)
    }

    private fun isDebuggable() = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private fun logKeysSoon() {
        if (!isDebuggable()) return
        post {
            if (width == 0) return@post
            place()
            val loc = IntArray(2)
            getLocationOnScreen(loc)
            // Debug build only. Key names and screen coordinates, never typed text.
            Log.d(TAG, "layout begin")
            for (p in placed) {
                Log.d(TAG, "key ${p.key.name} ${(loc[0] + p.rect.centerX()).toInt()} ${(loc[1] + p.rect.centerY()).toInt()}")
            }
            // Names of the keys whose label is cut off (a label that is too wide even at the smallest size).
            for (p in placed) if (labelClipped(p)) Log.d(TAG, "clip ${p.key.name} w=${p.rect.width().toInt()}")
            Log.d(TAG, "layout end")
        }
    }

    companion object {
        const val TAG = "ZhuyinKeys"
        const val LONG_PRESS_MS = 450L
        const val REPEAT_MS = 55L

        /** Space (dp, both sides together) kept free at the sides of a label. */
        private const val LABEL_PAD = 4f

        /** Tone marks. They are drawn bigger than the Zhuyin symbols, or they are hard to see. */
        private const val TONES = "ˊˇˋ˙"
        private const val TONE_SCALE = 1.6f
    }
}
