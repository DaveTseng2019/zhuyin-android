package local.zhuyin.ime

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.Log
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.OverScroller

/**
 * The row above the keys. Far left: the 中/英 key (always there). Then the Zhuyin typed so far and the
 * candidates, one row that scrolls sideways. Right: a button that opens the full page of candidates.
 * With nothing to show, the gear stands right of the 中/英 key.
 */
class CandidateBar(context: Context) : View(context) {
    interface Listener {
        fun onPick(index: Int)
        fun onToggleExpand()
        /** The gear at the left end of an empty bar was tapped. */
        fun onSettings()
        /** The 中/英 key at the left end of the bar was tapped (only called when it is enabled). */
        fun onLang()
        /** The 中/英 key was pressed long (also called when it is dimmed): open the input method picker. */
        fun onLangLongPress()
    }

    var listener: Listener? = null

    private val density = resources.displayMetrics.density
    private val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    private val barHeight = ((if (landscape) 44 else 52) * density).toInt()
    private val textSize = (if (landscape) 22 else 26) * density
    private val minCell = 48 * density
    private val cellPad = 10 * density
    private val buttonWidth = 48 * density
    private val gearWidth = 52 * density
    private val langWidth = 52 * density
    private val palette = Palette(context)

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        this.textSize = this@CandidateBar.textSize
    }
    private val preeditPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        textSize = 18 * density
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint().apply { strokeWidth = density }
    private val arrow = Path()
    private val gear = Path()
    private var gearPressed = false
    private var langPressed = false
    private val langPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }

    /** The language of the page now (the big one of the 中/英 mark). */
    var lang: Lang = Lang.ZH
        set(value) {
            field = value
            invalidate()
        }

    /** False in fields where Zhuyin is off (password): the mark is dimmed and a tap does nothing. */
    var langEnabled: Boolean = true
        set(value) {
            field = value
            if (!value) langPressed = false
            invalidate()
        }

    private var preedit: String = ""
    private var highlightFirst = true
    private var candidates: List<String> = emptyList()
    private var cellWidths = FloatArray(0)
    private var cellStarts = FloatArray(0)
    private var contentWidth = 0f
    private var scrollPos = 0f
    var expanded = false
        set(value) {
            field = value
            invalidate()
        }

    private val scroller = OverScroller(context)

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            scroller.forceFinished(true)
            if (e.x < langWidth) {
                if (langEnabled) {
                    langPressed = true
                    invalidate()
                }
            } else if (showGear() && e.x < langWidth + gearWidth) {
                gearPressed = true
                invalidate()
            }
            return true
        }

        // GestureDetector does not call onSingleTapUp after a long press, so the release sends no onLang.
        override fun onLongPress(e: MotionEvent) {
            if (e.x >= langWidth) return
            langPressed = false
            invalidate()
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            listener?.onLangLongPress()
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (e.x < langWidth) {
                if (langEnabled) listener?.onLang()
                return true
            }
            if (showGear()) {
                if (e.x < langWidth + gearWidth) listener?.onSettings()
                return true
            }
            if (candidates.isEmpty()) return false
            if (e.x >= width - buttonWidth) {
                listener?.onToggleExpand()
                return true
            }
            val index = indexAt(e.x)
            if (index >= 0) listener?.onPick(index)
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            setScroll(scrollPos + dx)
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            scroller.fling(scrollPos.toInt(), 0, (-vx).toInt(), 0, 0, maxScroll().toInt(), 0, 0)
            postInvalidateOnAnimation()
            return true
        }
    }).also {
        // Turn double-tap detection off: with it on, the second of two quick taps (40-300 ms apart, same place)
        // becomes onDoubleTap and onSingleTapUp is never called, so that tap picks nothing.
        it.setOnDoubleTapListener(null)
    }

    /** The gear shows only when the bar has nothing else: no Zhuyin and no candidates or associated words. */
    private fun showGear(): Boolean = preedit.isEmpty() && candidates.isEmpty()

    private fun areaLeft(): Float = langWidth + (if (preedit.isEmpty()) 0f else preeditPaint.measureText(preedit) + 2 * cellPad)
    private fun areaRight(): Float = width - buttonWidth
    private fun maxScroll(): Float = maxOf(0f, contentWidth - (areaRight() - areaLeft()))

    private fun setScroll(v: Float) {
        scrollPos = v.coerceIn(0f, maxScroll())
        invalidate()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            setScroll(scroller.currX.toFloat())
            postInvalidateOnAnimation()
        }
    }

    /** Index of the candidate at screen x, or -1. */
    private fun indexAt(x: Float): Int {
        if (x < areaLeft() || x >= areaRight()) return -1
        val pos = x - areaLeft() + scrollPos
        var lo = 0
        var hi = candidates.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            when {
                pos < cellStarts[mid] -> hi = mid - 1
                pos >= cellStarts[mid] + cellWidths[mid] -> lo = mid + 1
                else -> return mid
            }
        }
        return -1
    }

    /**
     * [highlightFirst]: the first item gets the background, because Space sends it. True for the
     * characters of a Zhuyin that is being typed. False for associated words (Space types a space then).
     */
    fun setState(preedit: String, candidates: List<String>, highlightFirst: Boolean) {
        this.highlightFirst = highlightFirst
        this.preedit = preedit
        if (this.candidates != candidates) {
            this.candidates = candidates
            cellWidths = FloatArray(candidates.size)
            cellStarts = FloatArray(candidates.size)
            var x = 0f
            for ((i, c) in candidates.withIndex()) {
                cellWidths[i] = maxOf(minCell, textPaint.measureText(c) + 2 * cellPad)
                cellStarts[i] = x
                x += cellWidths[i]
            }
            contentWidth = x
            scroller.forceFinished(true)
            scrollPos = 0f
        }
        if (candidates.isEmpty()) expanded = false
        if (!showGear()) gearPressed = false
        invalidate()
        logCandidatesSoon()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // The first log of a new bar comes before it has a width: write it again now.
        logCandidatesSoon()
    }

    /** An 8-tooth gear: outer radius [r] (the tooth tips), a hole in the middle. Even-odd fill. */
    private fun buildGear(cx: Float, cy: Float, r: Float) {
        val root = r * 0.77f
        gear.reset()
        gear.fillType = Path.FillType.EVEN_ODD
        for (i in 0 until 8) {
            val a = i * Math.PI / 4
            // Each tooth: a trapezoid from the root circle out to the tip circle.
            val pts = arrayOf(
                doubleArrayOf(root.toDouble(), a - Math.toRadians(16.0)),
                doubleArrayOf(r.toDouble(), a - Math.toRadians(10.0)),
                doubleArrayOf(r.toDouble(), a + Math.toRadians(10.0)),
                doubleArrayOf(root.toDouble(), a + Math.toRadians(16.0)),
            )
            for ((j, p) in pts.withIndex()) {
                val x = cx + (p[0] * Math.cos(p[1])).toFloat()
                val y = cy + (p[0] * Math.sin(p[1])).toFloat()
                if (i == 0 && j == 0) gear.moveTo(x, y) else gear.lineTo(x, y)
            }
        }
        gear.close()
        gear.addCircle(cx, cy, r * 0.32f, Path.Direction.CW)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), barHeight)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handled = gestures.onTouchEvent(event)
        if ((event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) && (gearPressed || langPressed)) {
            gearPressed = false
            langPressed = false
            invalidate()
        }
        return handled
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(palette.background)
        val h = height.toFloat()
        val left = areaLeft()
        val right = areaRight()
        // The 中/英 key: always there, with a line on its right.
        if (langPressed) {
            // Same pressed look as a candidate that Space would send.
            fill.color = palette.firstCandidate
            canvas.drawRoundRect(RectF(2 * density, 4 * density, langWidth - 2 * density, h - 4 * density), 8 * density, 8 * density, fill)
        }
        LangGlyph.draw(canvas, langPaint, RectF(0f, 0f, langWidth, h), lang == Lang.ZH, !langEnabled, palette, density)
        line.color = palette.divider
        canvas.drawLine(langWidth, 8 * density, langWidth, h - 8 * density, line)
        if (showGear()) {
            if (gearPressed) {
                fill.color = palette.firstCandidate
                canvas.drawRoundRect(RectF(langWidth + 2 * density, 4 * density, langWidth + gearWidth - 2 * density, h - 4 * density), 8 * density, 8 * density, fill)
            }
            fill.color = palette.textSub
            buildGear(langWidth + gearWidth / 2, h / 2, 11 * density)
            canvas.drawPath(gear, fill)
        }
        if (preedit.isNotEmpty()) {
            preeditPaint.color = palette.accent
            val y = h / 2 - (preeditPaint.ascent() + preeditPaint.descent()) / 2
            canvas.drawText(preedit, langWidth + cellPad, y, preeditPaint)
        }
        if (candidates.isNotEmpty()) {
            canvas.save()
            canvas.clipRect(left, 0f, right, h)
            textPaint.color = palette.text
            val y = h / 2 - (textPaint.ascent() + textPaint.descent()) / 2
            for (i in candidates.indices) {
                val x0 = left + cellStarts[i] - scrollPos
                val x1 = x0 + cellWidths[i]
                if (x1 < left || x0 > right) continue
                if (i == 0 && highlightFirst) {
                    // The first candidate is what Space sends.
                    fill.color = palette.firstCandidate
                    canvas.drawRoundRect(RectF(x0 + 2 * density, 4 * density, x1 - 2 * density, h - 4 * density), 8 * density, 8 * density, fill)
                }
                canvas.drawText(candidates[i], (x0 + x1) / 2, y, textPaint)
            }
            canvas.restore()
            // Expand / collapse button.
            line.color = palette.divider
            canvas.drawLine(right, 8 * density, right, h - 8 * density, line)
            fill.color = palette.textSub
            val cx = right + buttonWidth / 2
            val cy = h / 2
            val s = 7 * density
            arrow.reset()
            if (expanded) {
                arrow.moveTo(cx - s, cy + s / 2); arrow.lineTo(cx + s, cy + s / 2); arrow.lineTo(cx, cy - s / 2)
            } else {
                arrow.moveTo(cx - s, cy - s / 2); arrow.lineTo(cx + s, cy - s / 2); arrow.lineTo(cx, cy + s / 2)
            }
            arrow.close()
            canvas.drawPath(arrow, fill)
        }
    }

    private fun isDebuggable() = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private fun logCandidatesSoon() {
        if (!isDebuggable()) return
        post {
            if (width == 0) return@post
            val loc = IntArray(2)
            getLocationOnScreen(loc)
            // Where the gear is (screen pixels), or -1,-1 when the bar does not show it.
            val gearAt = if (showGear()) "${loc[0] + (langWidth + gearWidth / 2).toInt()},${loc[1] + height / 2}" else "-1,-1"
            // Where the 中/英 key is (screen pixels). It is always there.
            val langAt = "${loc[0] + (langWidth / 2).toInt()},${loc[1] + height / 2}"
            if (candidates.isEmpty()) {
                Log.d(KeyboardView.TAG, "cands count=0 shown=0 expand=0,0 assoc=0 gear=$gearAt lang=$langAt")
                return@post
            }
            // Debug build only. Index, coordinates and count; never the characters.
            val cy = loc[1] + height / 2
            val shown = candidates.indices.filter {
                val x = areaLeft() + cellStarts[it] - scrollPos
                x >= areaLeft() && x + cellWidths[it] <= areaRight()
            }
            Log.d(KeyboardView.TAG, "cands count=${candidates.size} shown=${shown.size} expand=${loc[0] + (width - buttonWidth / 2).toInt()},$cy assoc=${if (highlightFirst) 0 else 1} gear=$gearAt lang=$langAt")
            for (i in shown.take(12)) {
                val cx = loc[0] + (areaLeft() + cellStarts[i] + cellWidths[i] / 2 - scrollPos).toInt()
                Log.d(KeyboardView.TAG, "cand $i $cx $cy")
            }
        }
    }
}
