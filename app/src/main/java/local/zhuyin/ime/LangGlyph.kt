package local.zhuyin.ime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/**
 * The 中/英 mark: both characters side by side. The language that is on now is big, bold and in the
 * accent color, with a thin line under it; the other one is small and gray. Dimmed (no line) when the
 * key cannot be used, for example in a password field.
 */
object LangGlyph {
    /** [paint] is the caller's paint (left aligned). Its color, size and bold flag are changed here. */
    fun draw(canvas: Canvas, paint: Paint, rect: RectF, zhOn: Boolean, dimmed: Boolean, palette: Palette, density: Float) {
        val on = if (dimmed) palette.textDim else palette.accent
        val off = if (dimmed) palette.textDim else palette.textSub
        val big = 18 * density
        val small = 12 * density
        val gap = 2 * density
        paint.textAlign = Paint.Align.LEFT
        paint.isFakeBoldText = zhOn
        paint.textSize = if (zhOn) big else small
        val zhW = paint.measureText(Layouts.LANG_ZH)
        paint.isFakeBoldText = !zhOn
        paint.textSize = if (zhOn) small else big
        val enW = paint.measureText(Layouts.LANG_EN)
        val total = zhW + gap + enW
        val f = minOf(1f, (rect.width() - 8 * density) / total)
        // Both characters stand on the baseline of the big one, which is centered on the rect.
        paint.textSize = big * f
        val baseline = rect.centerY() - (paint.ascent() + paint.descent()) / 2
        var x = rect.centerX() - total * f / 2
        for ((text, isOn) in listOf(Layouts.LANG_ZH to zhOn, Layouts.LANG_EN to !zhOn)) {
            paint.textSize = (if (isOn) big else small) * f
            paint.isFakeBoldText = isOn
            paint.color = if (isOn) on else off
            canvas.drawText(text, x, baseline, paint)
            x += paint.measureText(text) + gap * f
        }
        // A thin line under the language that is on.
        if (!dimmed) {
            val w = (if (zhOn) zhW else enW) * f
            val x0 = if (zhOn) rect.centerX() - total * f / 2 else rect.centerX() + total * f / 2 - w
            paint.color = on
            val y = rect.bottom - 8 * density
            canvas.drawRect(x0, y, x0 + w, y + 2 * density, paint)
        }
        paint.isFakeBoldText = false
    }
}
