package com.arizerner.followingonly

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        findViewById<Button>(R.id.turn_on).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.app_info).setOnClickListener {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    override fun onResume() {
        super.onResume()
        val on = isOn()
        findViewById<TextView>(R.id.status).text = getString(if (on) R.string.status_on else R.string.status_off)
        findViewById<TextView>(R.id.steps).visibility = if (on) TextView.GONE else TextView.VISIBLE
        findViewById<Button>(R.id.turn_on).text = getString(if (on) R.string.settings else R.string.turn_on)
        findViewById<Button>(R.id.app_info).visibility = if (on) Button.GONE else Button.VISIBLE
        val n = AppLog.switches(this)
        findViewById<TextView>(R.id.count).text = resources.getQuantityString(R.plurals.switches, n, n)
        val log = AppLog.recent(this, 40)
        findViewById<TextView>(R.id.log).text = if (log.isEmpty()) getString(R.string.log_empty) else log.joinToString("\n")
    }

    private fun isOn(): Boolean {
        val me = ComponentName(this, FollowingService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }
}
