package io.github.valix.metubeshare

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.TextView

/** Version, how to use it, and what changed in each version. */
class AboutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_about)
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        findViewById<TextView>(R.id.version).text = "Version $version"
        UpdateCheck.attach(this, findViewById(R.id.checkUpdates), findViewById(R.id.updateResult), findViewById(R.id.download))
        findViewById<android.widget.Switch>(R.id.notifyUpdates).apply {
            isChecked = UpdateCheck.notifyOn(this@AboutActivity)
            setOnCheckedChangeListener { _, on -> UpdateCheck.setNotify(this@AboutActivity, on) }
        }
        if (intent.getBooleanExtra(UpdateCheck.EXTRA_CHECK, false)) findViewById<Button>(R.id.checkUpdates).performClick()
        val (latest, items) = CHANGES.first()
        findViewById<TextView>(R.id.latestTitle).text = "What's new in $latest"
        findViewById<TextView>(R.id.latest).text = items.joinToString("\n") { "• $it" }
        findViewById<TextView>(R.id.earlier).text = CHANGES.drop(1).joinToString("\n\n") { (v, list) ->
            "$v\n" + list.joinToString("\n") { "• $it" }
        }
    }

    companion object {
        /** Newest first. Add a line here with every version. */
        val CHANGES = listOf(
            "1.5" to listOf("Tells you when a new version is out: a notification after a weekly check with GitHub. Switch it off on the About page"),
            "1.4" to listOf("About: Check for updates asks GitHub for the newest version and offers a Download button"),
            "1.3" to listOf(
                "Server page: see what MeTube is downloading now, with progress and speed",
                "Failed downloads listed with the reason, plus Retry, Remove and Retry all",
                "Recently finished downloads"),
            "1.2" to listOf("About page with the version and what changed", "Original red icon back"),
            "1.1" to listOf("Icon matched to Clean phone"),
            "1.0" to listOf(
                "Send to MeTube from the share menu",
                "Opening the app sends a link copied to the clipboard",
                "Links that can't be sent wait in a queue and go when the phone is back on Wi-Fi",
                "List of recent links"),
        )
    }
}
