package local.zhuyin.ime

import android.app.Activity
import android.app.AlertDialog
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
        // The Hsu key face choice only means something for the Hsu keyboard: gray it out for Dachen.
        val hsuGroup = findViewById<RadioGroup>(R.id.rg_hsu_view)
        val hsuTitle = findViewById<TextView>(R.id.hsu_view_title)
        findViewById<RadioButton>(
            if (Prefs.hsuLetters(this)) R.id.rb_hsu_letters else R.id.rb_hsu_zhuyin
        ).isChecked = true
        fun showHsuChoice(hsu: Boolean) {
            hsuGroup.isEnabled = hsu
            for (i in 0 until hsuGroup.childCount) hsuGroup.getChildAt(i).isEnabled = hsu
            hsuTitle.alpha = if (hsu) 1f else 0.4f
        }
        showHsuChoice(current == KeyboardType.HSU)
        group.setOnCheckedChangeListener { _, id ->
            Prefs.setKeyboard(this, if (id == R.id.rb_hsu) KeyboardType.HSU else KeyboardType.DACHEN)
            showHsuChoice(id == R.id.rb_hsu)
        }
        hsuGroup.setOnCheckedChangeListener { _, id ->
            Prefs.setHsuLetters(this, id == R.id.rb_hsu_letters)
        }

        // Associated words (default on). The keyboard reads the setting when it opens next.
        val assocBox = findViewById<CheckBox>(R.id.cb_assoc)
        assocBox.isChecked = Prefs.assocEnabled(this)
        assocBox.setOnCheckedChangeListener { _, on -> Prefs.setAssocEnabled(this, on) }

        // Frequently used characters first (default on). The keyboard reads the setting when it opens next.
        val learnBox = findViewById<CheckBox>(R.id.cb_learn)
        learnBox.isChecked = Prefs.learnEnabled(this)
        learnBox.setOnCheckedChangeListener { _, on -> Prefs.setLearnEnabled(this, on) }

        // Show which Enter action the keyboard ran. Lets you check "Search" on the search box.
        val result = findViewById<TextView>(R.id.result)
        findViewById<Button>(R.id.btn_clear_learn).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.clear_learn_title)
                .setMessage(R.string.clear_learn_message)
                .setPositiveButton(R.string.clear_learn_yes) { _, _ ->
                    UserFreqStore.clear(this)
                    result.text = getString(R.string.result_cleared)
                }
                .setNegativeButton(R.string.clear_learn_no, null)
                .show()
        }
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
