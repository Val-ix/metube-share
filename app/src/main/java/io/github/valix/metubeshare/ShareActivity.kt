package io.github.valix.metubeshare

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Invisible share target: send the shared link, toast the result, close. */
class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = MeTube.extractUrl(intent?.getStringExtra(Intent.EXTRA_TEXT))
        if (url == null) {
            Toast.makeText(this, "No link found in what was shared", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val app = applicationContext
        Thread {
            val msg = MeTube.submit(app, url)
            runOnUiThread {
                Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
                finish()
            }
        }.start()
    }
}
