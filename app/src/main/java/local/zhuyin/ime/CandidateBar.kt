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
import android.view.MotionEvent
import android.view.View
import android.widget.OverScroller

/**
 * The row above the keys. Left: the Zhuyin typed so far. Then the candidates, one row that
 * scrolls sideways. Right: a button that opens the full page of candidates.
 */
class CandidateBar(context: Context) : View(context) {
    interface Listener {
        fun onPick(index: Int)
        fun onToggleExpand()
    }

    var listener: Listener? = null

    private val density = resources.displayMetrics.density
    private val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    private val barHeight = ((if (landscape) 44 else 52) * density).toInt()
    private val textSize = (if (landscape) 22 else 26) * density
    private val minCell = 48 * density
    private val cellPad = 10 * density
    private val buttonWidth = 48 * density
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
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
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
    })

    private fun areaLeft(): Float = if (preedit.isEmpty()) 0f else preeditPaint.measureText(preedit) + 2 * cellPad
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
        invalidate()
        logCandidatesSoon()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), barHeight)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = gestures.onTouchEvent(event)

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(palette.background)
        val h = height.toFloat()
        val left = areaLeft()
        val right = areaRight()
        if (preedit.isNotEmpty()) {
            preeditPaint.color = palette.accent
            val y = h / 2 - (preeditPaint.ascent() + preeditPaint.descent()) / 2
            canvas.drawText(preedit, cellPad, y, preeditPaint)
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
            if (candidates.isEmpty()) {
                Log.d(KeyboardView.TAG, "cands count=0 shown=0 expand=0,0 assoc=0")
                return@post
            }
            val loc = IntArray(2)
            getLocationOnScreen(loc)
            // Debug build only. Index, coordinates and count; never the characters.
            val cy = loc[1] + height / 2
            val shown = candidates.indices.filter {
                val x = areaLeft() + cellStarts[it] - scrollPos
                x >= areaLeft() && x + cellWidths[it] <= areaRight()
            }
            Log.d(KeyboardView.TAG, "cands count=${candidates.size} shown=${shown.size} expand=${loc[0] + (width - buttonWidth / 2).toInt()},$cy assoc=${if (highlightFirst) 0 else 1}")
            for (i in shown.take(12)) {
                val cx = loc[0] + (areaLeft() + cellStarts[i] + cellWidths[i] / 2 - scrollPos).toInt()
                Log.d(KeyboardView.TAG, "cand $i $cx $cy")
            }
        }
    }
}
