package local.zhuyin.ime

import android.app.Activity
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout

class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val edit = EditText(this)
        edit.hint = "試打框"
        edit.contentDescription = "trial"
        root.addView(edit)
        setContentView(root)
    }
}