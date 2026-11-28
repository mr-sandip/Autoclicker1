package com.example.autoclicker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.random.Random

class ClickService : AccessibilityService() {
    companion object { var instance: ClickService? = null }

    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val targets = mutableListOf<TextView>()
    private val targetLp = mutableListOf<WindowManager.LayoutParams>()
    private var panel: View? = null
    private var playBtn: TextView? = null

    private var running = false
    private var index = 0
    private var rounds = 0
    private var startTime = 0L
    private var interval = 500; private var delayJitter = 0; private var posJitter = 0
    private var hold = 20; private var maxLoops = 0; private var maxMs = 0L

    private val dp get() = resources.displayMetrics.density
    private val size get() = (52 * dp).toInt()

    override fun onServiceConnected() {
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        showPanel()
    }

    private fun lp(w: Int, h: Int, touchable: Boolean) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun drag(handle: View, p: WindowManager.LayoutParams, v: View) {
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = p.x; sy = p.y; tx = e.rawX; ty = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    p.x = sx + (e.rawX - tx).toInt(); p.y = sy + (e.rawY - ty).toInt()
                    wm.updateViewLayout(v, p)
                }
            }
            true
        }
    }

    fun showPanel() {
        if (panel != null) return
        fun btn(t: String, click: (() -> Unit)?) = TextView(this).apply {
            text = t; textSize = 22f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            val h = (12 * dp).toInt(); val v = (8 * dp).toInt(); setPadding(h, v, h, v)
            if (click != null) setOnClickListener { click() }
        }
        val handle = btn("⠿", null)
        val play = btn("▶") { if (running) stop() else start() }
        playBtn = play
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply { setColor(0xE6222222.toInt()); cornerRadius = 30 * dp }
            addView(handle); addView(play)
            addView(btn("＋") { addTarget() })
            addView(btn("－") { removeTarget() })
            addView(btn("⚙") {
                startActivity(Intent(this@ClickService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            })
            addView(btn("✕") { hidePanel() })
        }
        val p = lp(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, true)
        p.x = (16 * dp).toInt(); p.y = (160 * dp).toInt()
        drag(handle, p, row)
        wm.addView(row, p)
        panel = row
    }

    private fun hidePanel() {
        stop()
        targets.forEach { runCatching { wm.removeView(it) } }
        targets.clear(); targetLp.clear()
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
    }

    private fun addTarget() {
        if (running) return
        val n = targets.size + 1
        val v = TextView(this).apply {
            text = n.toString(); textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(0x99FF5252.toInt()); setStroke((3 * dp).toInt(), Color.WHITE)
            }
        }
        val p = lp(size, size, true)
        val m = resources.displayMetrics
        p.x = m.widthPixels / 2 - size / 2 + n * 12
        p.y = m.heightPixels / 2 - size / 2 + n * 12
        drag(v, p, v)
        wm.addView(v, p)
        targets.add(v); targetLp.add(p)
    }

    private fun removeTarget() {
        if (running || targets.isEmpty()) return
        runCatching { wm.removeView(targets.removeAt(targets.lastIndex)) }
        targetLp.removeAt(targetLp.lastIndex)
    }

    private fun setTouchable(on: Boolean) {
        targets.forEachIndexed { i, v ->
            val p = targetLp[i]
            p.flags = if (on) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            else p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            wm.updateViewLayout(v, p)
        }
    }

    private fun start() {
        if (targets.isEmpty()) { toast("Tap ＋ to add a target first"); return }
        val c = getSharedPreferences("cfg", MODE_PRIVATE)
        interval = c.getInt("interval", 500).coerceAtLeast(10)
        delayJitter = c.getInt("delayJitter", 0); posJitter = c.getInt("posJitter", 0)
        hold = c.getInt("hold", 20).coerceAtLeast(1)
        maxLoops = c.getInt("loops", 0); maxMs = c.getInt("minutes", 0) * 60_000L
        val countdown = c.getInt("startDelay", 0) * 1000L
        running = true; index = 0; rounds = 0
        setTouchable(false)
        playBtn?.text = "⏸"
        startTime = SystemClock.elapsedRealtime() + countdown
        handler.postDelayed({ step() }, countdown)
    }

    private fun stop() {
        running = false
        handler.removeCallbacksAndMessages(null)
        if (targets.isNotEmpty()) setTouchable(true)
        playBtn?.text = "▶"
    }

    private fun jitter(n: Int) = if (n <= 0) 0 else Random.nextInt(-n, n + 1)

    private fun step() {
        if (!running) return
        if (maxMs > 0 && SystemClock.elapsedRealtime() - startTime > maxMs) { stop(); return }
        val p = targetLp[index]
        val x = (p.x + size / 2 + jitter(posJitter)).toFloat().coerceAtLeast(0f)
        val y = (p.y + size / 2 + jitter(posJitter)).toFloat().coerceAtLeast(0f)
        val path = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, hold.toLong())).build()
        val cb = object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) = next()
            override fun onCancelled(d: GestureDescription?) = next()
        }
        if (!dispatchGesture(g, cb, null)) next()
    }

    private fun next() {
        if (!running) return
        index++
        if (index >= targets.size) {
            index = 0; rounds++
            if (maxLoops > 0 && rounds >= maxLoops) { stop(); return }
        }
        handler.postDelayed({ step() }, (interval + jitter(delayJitter)).coerceAtLeast(10).toLong())
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() { stop() }
    override fun onUnbind(i: Intent?): Boolean { hidePanel(); instance = null; return super.onUnbind(i) }
}
