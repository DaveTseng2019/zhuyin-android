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

/** All candidates in a grid, in place of the keys. Scrolls up and down. */
class CandidatePage(context: Context) : View(context) {
    var onPick: ((Int) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val rowHeight = 52 * density
    private val palette = Palette(context)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 26 * density
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint().apply { strokeWidth = density }

    private var candidates: List<String> = emptyList()
    private var scrollPos = 0f
    private val scroller = OverScroller(context)

    private fun columns(): Int = maxOf(1, (width / (48 * density)).toInt())
    private fun rows(): Int = (candidates.size + columns() - 1) / columns()
    private fun maxScroll(): Float = maxOf(0f, rows() * rowHeight - height)

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            scroller.forceFinished(true)
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val cols = columns()
            val col = (e.x / (width.toFloat() / cols)).toInt().coerceIn(0, cols - 1)
            val row = ((e.y + scrollPos) / rowHeight).toInt()
            val index = row * cols + col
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
    })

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

    fun setCandidates(list: List<String>) {
        if (candidates != list) {
            candidates = list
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
        val cols = columns()
        val cellW = width.toFloat() / cols
        val first = (scrollPos / rowHeight).toInt()
        val last = minOf(rows() - 1, ((scrollPos + height) / rowHeight).toInt())
        textPaint.color = palette.text
        val textY = rowHeight / 2 - (textPaint.ascent() + textPaint.descent()) / 2
        line.color = palette.divider
        for (r in first..last) {
            val top = r * rowHeight - scrollPos
            for (c in 0 until cols) {
                val i = r * cols + c
                if (i >= candidates.size) break
                if (i == 0) {
                    fill.color = palette.firstCandidate
                    canvas.drawRoundRect(RectF(c * cellW + 2 * density, top + 4 * density, (c + 1) * cellW - 2 * density, top + rowHeight - 4 * density), 8 * density, 8 * density, fill)
                }
                canvas.drawText(candidates[i], c * cellW + cellW / 2, top + textY, textPaint)
            }
            canvas.drawLine(0f, top + rowHeight, width.toFloat(), top + rowHeight, line)
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            post {
                val loc = IntArray(2)
                getLocationOnScreen(loc)
                // Debug build only. Coordinates of the first cell of the page.
                val cellW = width / columns()
                Log.d(KeyboardView.TAG, "page cell0 ${loc[0] + cellW / 2} ${loc[1] + (rowHeight / 2).toInt()} cols=${columns()} cellW=$cellW rowH=${rowHeight.toInt()}")
            }
        }
    }
}
