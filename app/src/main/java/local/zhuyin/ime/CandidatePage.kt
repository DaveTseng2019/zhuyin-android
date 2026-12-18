package local.zhuyin.ime

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.OverScroller

/**
 * All candidates in a grid, in place of the keys. Scrolls up and down.
 * A single character takes one column. A word takes as many columns as it needs (see PageGrid).
 */
class CandidatePage(context: Context) : View(context) {
    var onPick: ((Int) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val rowHeight = 52 * density
    private val cellPad = 10 * density
    private val baseTextSize = 26 * density
    private val palette = Palette(context)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = baseTextSize
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint().apply { strokeWidth = density }

    private var candidates: List<String> = emptyList()
    private var highlightFirst = true
    private var scrollPos = 0f
    private val scroller = OverScroller(context)

    // Grid of the current list and width. Built again when either changes.
    private var placed: List<Placed> = emptyList()
    private var scales = FloatArray(0) // text size factor of each item (below 1: the word is wider than the row)
    private var layoutWidth = -1
    private var layoutDirty = true

    private fun columns(): Int = maxOf(1, (width / (48 * density)).toInt())

    private fun ensureLayout() {
        if (!layoutDirty && layoutWidth == width) return
        layoutDirty = false
        layoutWidth = width
        val cols = columns()
        val colW = if (width > 0) width.toFloat() / cols else 0f
        val spans = IntArray(candidates.size)
        scales = FloatArray(candidates.size) { 1f }
        textPaint.textSize = baseTextSize
        for (i in candidates.indices) {
            val c = candidates[i]
            // A single character always takes one column: the grid of characters stays as it was.
            if (c.codePointCount(0, c.length) <= 1) {
                spans[i] = 1
                continue
            }
            val w = textPaint.measureText(c)
            spans[i] = PageGrid.spanFor(w, cellPad, colW)
            // Wider than the whole row: make the text smaller.
            val room = width - 2 * cellPad
            if (spans[i] >= cols && w > room && room > 0) scales[i] = room / w
        }
        placed = PageGrid.place(spans, cols)
    }

    private fun maxScroll(): Float {
        ensureLayout()
        return maxOf(0f, PageGrid.rowCount(placed) * rowHeight - height)
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            scroller.forceFinished(true)
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            ensureLayout()
            val cols = columns()
            val col = (e.x / (width.toFloat() / cols)).toInt().coerceIn(0, cols - 1)
            val row = ((e.y + scrollPos) / rowHeight).toInt()
            val index = PageGrid.indexAt(placed, row, col)
            if (index in candidates.indices) onPick?.invoke(index)
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            setScroll(scrollPos + dy)
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            scroller.fling(0, scrollPos.toInt(), 0, (-vy).toInt(), 0, 0, 0, maxScroll().toInt())
            postInvalidateOnAnimation()
            return true
        }
    }).also {
        // Turn double-tap detection off: with it on, the second of two quick taps becomes onDoubleTap
        // and onSingleTapUp is never called, so that tap picks nothing.
        it.setOnDoubleTapListener(null)
    }

    private fun setScroll(v: Float) {
        scrollPos = v.coerceIn(0f, maxScroll())
        invalidate()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            setScroll(scroller.currY.toFloat())
            postInvalidateOnAnimation()
        }
    }

    /** [highlightFirst]: the first item gets the background (Space sends it). False for associated words. */
    fun setCandidates(list: List<String>, highlightFirst: Boolean) {
        if (this.highlightFirst != highlightFirst) {
            this.highlightFirst = highlightFirst
            invalidate()
        }
        if (candidates != list) {
            candidates = list
            layoutDirty = true
            scroller.forceFinished(true)
            scrollPos = 0f
            invalidate()
        }
    }

    // Height is set from outside (the height of the keys). Without it, take no space.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = layoutParams?.height ?: 0
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), if (h > 0) h else 0)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = gestures.onTouchEvent(event)

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(palette.background)
        ensureLayout()
        val cols = columns()
        val cellW = width.toFloat() / cols
        val rows = PageGrid.rowCount(placed)
        val first = (scrollPos / rowHeight).toInt()
        val last = minOf(rows - 1, ((scrollPos + height) / rowHeight).toInt())
        textPaint.color = palette.text
        line.color = palette.divider
        for (p in placed) {
            if (p.row < first || p.row > last) continue
            val top = p.row * rowHeight - scrollPos
            val x0 = p.col * cellW
            val x1 = (p.col + p.span) * cellW
            if (p.index == 0 && highlightFirst) {
                fill.color = palette.firstCandidate
                canvas.drawRoundRect(RectF(x0 + 2 * density, top + 4 * density, x1 - 2 * density, top + rowHeight - 4 * density), 8 * density, 8 * density, fill)
            }
            textPaint.textSize = baseTextSize * scales[p.index]
            val textY = rowHeight / 2 - (textPaint.ascent() + textPaint.descent()) / 2
            canvas.drawText(candidates[p.index], (x0 + x1) / 2, top + textY, textPaint)
        }
        for (r in first..last) {
            val top = r * rowHeight - scrollPos
            canvas.drawLine(0f, top + rowHeight, width.toFloat(), top + rowHeight, line)
        }
        textPaint.textSize = baseTextSize
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            post {
                if (width == 0) return@post
                ensureLayout()
                val loc = IntArray(2)
                getLocationOnScreen(loc)
                // Debug build only. Coordinates of the cells of the page; never the characters.
                val cellW = width / columns()
                Log.d(KeyboardView.TAG, "page cell0 ${loc[0] + cellW / 2} ${loc[1] + (rowHeight / 2).toInt()} cols=${columns()} cellW=$cellW rowH=${rowHeight.toInt()}")
                for (p in placed.take(40)) {
                    val cx = loc[0] + ((p.col + p.span / 2f) * cellW).toInt()
                    val cy = loc[1] + ((p.row + 0.5f) * rowHeight - scrollPos).toInt()
                    Log.d(KeyboardView.TAG, "pitem ${p.index} $cx $cy span=${p.span}")
                }
            }
        }
    }
}
