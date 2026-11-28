package com.example.autoclicker

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val dp = resources.displayMetrics.density
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * dp).toInt(); setPadding(p, p, p, p)
        }
        fun text(t: String, size: Float, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = size; if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        root.addView(text("Easy Auto Clicker", 26f, true))
        status = text("", 15f); root.addView(status)

        fun button(t: String, onClick: () -> Unit) = Button(this).apply {
            text = t; setOnClickListener { onClick() }
        }
        root.addView(button("1. Enable service (Accessibility)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "Find \"Easy Auto Clicker\" and turn it on", Toast.LENGTH_LONG).show()
        })
        root.addView(button("2. Show floating panel") {
            val s = ClickService.instance
            if (s == null) Toast.makeText(this, "Enable the service first", Toast.LENGTH_SHORT).show()
            else { s.showPanel(); moveTaskToBack(true) }
        })

        root.addView(text("\nSettings (saved automatically)", 18f, true))
        fun field(label: String, key: String, def: Int) {
            root.addView(text(label, 14f))
            root.addView(EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(prefs.getInt(key, def).toString())
                addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) {
                        prefs.edit().putInt(key, s.toString().toIntOrNull() ?: def).apply()
                    }
                    override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
                    override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
                })
            })
        }
        field("Interval between taps (ms)", "interval", 500)
        field("Random delay ± (ms) – looks more human", "delayJitter", 0)
        field("Random position ± (px)", "posJitter", 0)
        field("Tap hold time (ms) – raise for long-press", "hold", 20)
        field("Repeat full sequence N times (0 = forever)", "loops", 0)
        field("Auto-stop after N minutes (0 = never)", "minutes", 0)
        field("Start countdown (seconds)", "startDelay", 0)

        root.addView(text(
            "\nHow to use: show the panel, tap + to add a target, drag it over what you want tapped, " +
            "then press ▶. Several targets are tapped in order. Press ⏸ to stop.", 14f))

        setContentView(ScrollView(this).apply {
            addView(root, ViewGroup.LayoutParams(-1, -2))
        })
    }

    override fun onResume() {
        super.onResume()
        status.text = if (ClickService.instance != null) "● Service is ON" else "○ Service is OFF"
    }
}
