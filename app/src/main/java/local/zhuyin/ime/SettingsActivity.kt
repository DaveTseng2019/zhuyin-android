package local.zhuyin.ime

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView

/** Setup page: enable the keyboard, switch to it, choose Dachen or Hsu, and try it. */
class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        // Edge to edge (targetSdk 36): keep the content out of the system bars.
        val root = findViewById<View>(R.id.root)
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                v.setPadding(i.left, i.top, i.right, maxOf(i.bottom, ime.bottom))
            }
            insets
        }

        findViewById<Button>(R.id.btn_enable).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<Button>(R.id.btn_switch).setOnClickListener {
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
        }

        val group = findViewById<RadioGroup>(R.id.rg_keyboard)
        val current = Prefs.keyboard(this)
        findViewById<RadioButton>(if (current == KeyboardType.HSU) R.id.rb_hsu else R.id.rb_dachen).isChecked = true
        group.setOnCheckedChangeListener { _, id ->
            Prefs.setKeyboard(this, if (id == R.id.rb_hsu) KeyboardType.HSU else KeyboardType.DACHEN)
        }

        // Show which Enter action the keyboard ran. Lets you check "Search" on the search box.
        val result = findViewById<TextView>(R.id.result)
        val listener = TextView.OnEditorActionListener { _, actionId, _ ->
            result.text = "Enter 動作：$actionId"
            true
        }
        findViewById<EditText>(R.id.trial_search).setOnEditorActionListener(listener)
        findViewById<EditText>(R.id.trial_password).setOnEditorActionListener(listener)
        findViewById<EditText>(R.id.trial_number).setOnEditorActionListener(listener)

        // Debug build only: restart the input connection after every text change, like some apps
        // and web views do. The release build never shows this option.
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            val box = findViewById<CheckBox>(R.id.dbg_restart)
            box.visibility = View.VISIBLE
            box.isChecked = intent.getBooleanExtra(EXTRA_RESTART, false)
            val trial = findViewById<EditText>(R.id.trial)
            trial.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (box.isChecked) {
                        getSystemService(InputMethodManager::class.java).restartInput(trial)
                    }
                }
            })
        }
    }

    companion object {
        const val EXTRA_RESTART = "restart_input"
    }
}
