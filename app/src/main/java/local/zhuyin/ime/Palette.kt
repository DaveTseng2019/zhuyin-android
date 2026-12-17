package local.zhuyin.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/** Colors for the keyboard. Light and dark follow the system setting. */
class Palette(context: Context) {
    val dark: Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    val background = if (dark) Color.parseColor("#1F2124") else Color.parseColor("#E4E6EA")
    val key = if (dark) Color.parseColor("#3C4043") else Color.parseColor("#FFFFFF")
    val keySpecial = if (dark) Color.parseColor("#2B2D30") else Color.parseColor("#C9CDD3")
    val keyPressed = if (dark) Color.parseColor("#5F6368") else Color.parseColor("#9AA0A6")
    val text = if (dark) Color.parseColor("#E8EAED") else Color.parseColor("#1F1F1F")
    val textSub = if (dark) Color.parseColor("#9AA0A6") else Color.parseColor("#5F6368")
    val textDim = if (dark) Color.parseColor("#5F6368") else Color.parseColor("#A0A4AA")
    val accent = if (dark) Color.parseColor("#8AB4F8") else Color.parseColor("#1A56C4")
    val firstCandidate = if (dark) Color.parseColor("#2F3B52") else Color.parseColor("#D2E3FC")
    val divider = if (dark) Color.parseColor("#3C4043") else Color.parseColor("#CDD0D5")
}
