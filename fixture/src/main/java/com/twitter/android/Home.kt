package com.twitter.android

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Mimics X's home tab row for the emulator test. Modes (extra "mode"): normal, noselect (tabs never report selected),
 * stuck (pressing Following does nothing), explore (For You / Trending / News, no Following).
 */
class Home : Activity() {
    private lateinit var feed: TextView
    private val tabs = mutableListOf<LinearLayout>()
    private var presses = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = intent.getStringExtra("mode") ?: "normal"
        val labels = if (mode == "explore") listOf("For You", "Trending", "News") else listOf("For you", "Following")
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        feed = TextView(this).apply { textSize = 20f; setPadding(40, 80, 40, 40) }
        for (label in labels) {
            val tab = LinearLayout(this).apply {
                gravity = Gravity.CENTER; isClickable = true; setPadding(0, 40, 0, 40)
                addView(TextView(this@Home).apply { text = label; textSize = 18f })
                setOnClickListener {
                    if (label == "Following") presses++
                    if (!(mode == "stuck" && label == "Following")) select(label, mode)
                    else feed.text = "FEED: ${current()} presses=$presses"
                }
            }
            tabs += tab
            row.addView(tab, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(row); root.addView(feed)
        setContentView(root)
        select(labels[0], mode)
    }

    private var cur = ""
    private fun current() = cur

    private fun select(label: String, mode: String) {
        cur = label
        if (mode != "noselect") tabs.forEach { t -> t.isSelected = (t.getChildAt(0) as TextView).text == label }
        feed.text = "FEED: $label presses=$presses"
    }
}
