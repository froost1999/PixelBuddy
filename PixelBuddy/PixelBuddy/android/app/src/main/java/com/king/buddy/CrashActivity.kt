package com.king.buddy

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Process
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Shows the last crash report. Plain Android views on purpose (no Compose, no app state),
 * so it still opens when the part that crashed is Compose or the buddy itself.
 */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val report = CrashLog.read(this).ifBlank { "No crash report was saved." }
        val pad = (16 * resources.displayMetrics.density).toInt()

        val title = TextView(this).apply {
            text = "😿 Pixel Buddy crashed"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.rgb(0x33, 0x2B, 0x30))
        }
        val hint = TextView(this).apply {
            text = "Tap Copy (or Share) and paste the report to Claude so it can be fixed. " +
                "Then tap Clear and close, and open the app again."
            textSize = 14f
            setTextColor(Color.rgb(0x66, 0x66, 0x66))
            setPadding(0, pad / 2, 0, pad / 2)
        }
        fun button(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            addView(button("Copy") {
                getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Pixel Buddy crash", report))
                Toast.makeText(this@CrashActivity, "Copied", Toast.LENGTH_SHORT).show()
            })
            addView(button("Share") {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                startActivity(Intent.createChooser(send, "Share the crash report"))
            })
            addView(button("Clear and close") {
                CrashLog.clear(this@CrashActivity)
                finishAffinity()
                Process.killProcess(Process.myPid()) // start fresh next time, with the buddy fully set up
            })
        }
        val body = TextView(this).apply {
            text = report
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setTextColor(Color.rgb(0x22, 0x22, 0x22))
            setPadding(0, pad / 2, 0, pad)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
            addView(title)
            addView(hint)
            addView(buttons)
            addView(body)
        }
        setContentView(
            ScrollView(this).apply {
                setBackgroundColor(Color.rgb(0xFF, 0xF8, 0xF3))
                isFillViewport = true
                addView(column, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            },
        )
    }
}
