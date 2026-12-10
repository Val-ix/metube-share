package io.github.valix.metubeshare

import android.app.Activity
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast

/**
 * Home-screen icon: on open, sends the link on the clipboard (unless it was already sent),
 * then shows the queue, recent sends and the server address.
 */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private var checkedClipboard = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        UpdateCheck.ensure(this)
        status = findViewById(R.id.status)
        val server = findViewById<EditText>(R.id.server)
        server.setText(MeTube.server(this))
        findViewById<Button>(R.id.save).setOnClickListener {
            MeTube.setServer(this, server.text.toString())
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.about).setOnClickListener {
            startActivity(android.content.Intent(this, AboutActivity::class.java))
        }
        findViewById<Button>(R.id.serverView).setOnClickListener {
            startActivity(android.content.Intent(this, ServerActivity::class.java))
        }
        findViewById<Button>(R.id.sendClip).setOnClickListener { sendClipboard(force = true) }
        findViewById<Button>(R.id.retry).setOnClickListener {
            status.text = "Resending…"
            background {
                val n = MeTube.flushQueue(applicationContext)
                val left = MeTube.queue(applicationContext).size
                if (left == 0) "Queue empty ($n sent)" else "$n sent, $left still queued (MeTube not reachable)"
            }
        }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        checkedClipboard = false
        refresh()
    }

    // Android only lets the focused app read the clipboard, so wait for focus
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !checkedClipboard) {
            checkedClipboard = true
            sendClipboard(force = false)
        }
    }

    private fun sendClipboard(force: Boolean) {
        val cm = getSystemService(ClipboardManager::class.java)
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)
        val url = MeTube.extractUrl(text)
        when {
            url == null -> status.text = if (force) "No link on the clipboard" else "Copy a link, then open this app or tap Send"
            !force && (MeTube.wasSent(this, url) || url in MeTube.queue(this)) ->
                status.text = "Clipboard link already sent:\n$url"
            else -> {
                status.text = "Sending…\n$url"
                background { MeTube.submit(applicationContext, url) + "\n" + url }
            }
        }
    }

    private fun background(work: () -> String) {
        Thread {
            val msg = work()
            runOnUiThread { status.text = msg; refresh() }
        }.start()
    }

    private fun refresh() {
        val q = MeTube.queue(this)
        findViewById<TextView>(R.id.queue).text = if (q.isEmpty()) "None" else q.joinToString("\n")
        val h = MeTube.history(this)
        findViewById<TextView>(R.id.history).text = if (h.isEmpty()) "Nothing yet" else h.joinToString("\n")
        if (q.isNotEmpty()) MeTube.scheduleRetry(this)
    }
}
