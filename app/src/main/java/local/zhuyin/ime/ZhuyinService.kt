package local.zhuyin.ime

import android.inputmethodservice.InputMethodService
import android.view.View
import android.widget.Button

// Experiment: one key that commits the Bopomofo letter "ㄅ".
class ZhuyinService : InputMethodService() {
    override fun onCreateInputView(): View {
        val b = Button(this)
        b.text = "ㄅ"
        b.textSize = 26f
        b.setOnClickListener { currentInputConnection?.commitText("ㄅ", 1) }
        return b
    }
}