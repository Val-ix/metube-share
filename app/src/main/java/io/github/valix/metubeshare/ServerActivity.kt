package io.github.valix.metubeshare

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the MeTube server is doing: downloads in progress / waiting, failed ones
 * (with Retry and Remove), and recently finished. Refreshes every 3 seconds while open.
 */
class ServerActivity : Activity() {
    private lateinit var box: LinearLayout
    private lateinit var info: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var busy = false

    private val tick = object : Runnable {
        override fun run() {
            load()
            if (running) handler.postDelayed(this, 3000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_server)
        box = findViewById(R.id.items)
        info = findViewById(R.id.serverInfo)
        findViewById<Button>(R.id.retryAll).setOnClickListener { retryAll() }
    }

    override fun onResume() {
        super.onResume()
        running = true
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        running = false
        handler.removeCallbacks(tick)
    }

    private fun load() {
        if (busy) return
        busy = true
        Thread {
            val r = runCatching { MeTube.serverHistory(applicationContext) }
            runOnUiThread {
                busy = false
                r.onSuccess { show(it) }.onFailure {
                    info.text = "Can't reach MeTube (${it.javaClass.simpleName}).\nAre you on home Wi-Fi?"
                    box.removeAllViews()
                }
            }
        }.start()
    }

    private var failedUrls = emptyList<String>()

    private fun show(h: MeTube.ServerHistory) {
        val active = h.queue + h.pending
        val failed = h.done.filter { it.optString("status") == "error" }.sortedByDescending { it.optLong("timestamp") }
        val finished = h.done.filter { it.optString("status") != "error" }.sortedByDescending { it.optLong("timestamp") }
        failedUrls = failed.map { it.optString("url") }
        findViewById<Button>(R.id.retryAll).visibility = if (failed.size > 1) View.VISIBLE else View.GONE
        info.text = "${active.size} downloading/waiting · ${failed.size} failed · ${finished.size} finished\nUpdated ${time(System.currentTimeMillis())}"

        box.removeAllViews()
        header(if (active.isEmpty()) "Downloading — nothing right now" else "Downloading (${active.size})")
        active.forEach { item(it, progressLine(it), null) }
        header(if (failed.isEmpty()) "Failed — none" else "Failed (${failed.size})")
        failed.forEach { item(it, "⚠ " + errorText(it), Color.parseColor("#E53935"), failed = true) }
        header(if (finished.isEmpty()) "Finished — none" else "Finished (${finished.size}, newest first)")
        finished.take(40).forEach { item(it, "✓ " + time(it.optLong("timestamp") / 1_000_000), null) }
    }

    private fun progressLine(o: JSONObject): String {
        val st = o.optString("status")
        val pct = if (o.isNull("percent")) null else o.optDouble("percent")
        val parts = mutableListOf(
            when (st) {
                "downloading" -> "Downloading"
                "preparing" -> "Preparing"
                "queued", "pending" -> "Waiting"
                else -> st.replaceFirstChar { it.uppercase() }
            }
        )
        if (pct != null && !pct.isNaN()) parts += "%.0f%%".format(pct)
        if (!o.isNull("speed")) parts += human(o.optDouble("speed")) + "/s"
        if (!o.isNull("eta")) { val e = o.optLong("eta"); parts += "%d:%02d left".format(e / 60, e % 60) }
        o.optString("msg").takeIf { it.isNotBlank() && it != "null" }?.let { parts += it }
        return parts.joinToString(" · ")
    }

    private fun errorText(o: JSONObject): String {
        val e = listOf(o.optString("error"), o.optString("msg")).firstOrNull { it.isNotBlank() && it != "null" } ?: "failed"
        return e.removePrefix("ERROR: ")
    }

    private fun header(t: String) {
        box.addView(TextView(this).apply {
            text = t; textSize = 17f; setTypeface(null, Typeface.BOLD); setPadding(0, dp(18), 0, dp(6))
        })
    }

    private fun item(o: JSONObject, line: String, color: Int?, failed: Boolean = false) {
        val url = o.optString("url")
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, dp(8)) }
        col.addView(TextView(this).apply {
            text = o.optString("title").takeIf { it.isNotBlank() && it != url } ?: url
            textSize = 15f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        })
        col.addView(TextView(this).apply {
            text = line; textSize = 13f; color?.let { setTextColor(it) }
            setTextIsSelectable(true)
        })
        col.addView(TextView(this).apply {
            text = url; textSize = 12f; alpha = 0.6f; maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
        })
        if (failed) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(Button(this).apply { text = "Retry"; setOnClickListener { act("Retrying…") { MeTube.retryFailed(applicationContext, url) } } })
            row.addView(Button(this).apply { text = "Remove"; setOnClickListener { act("Removing…") { MeTube.removeDone(applicationContext, url) } } })
            col.addView(row)
        }
        box.addView(col)
    }

    private fun retryAll() {
        val urls = failedUrls
        act("Retrying ${urls.size}…") {
            val bad = urls.map { MeTube.retryFailed(applicationContext, it) }.filter { it != null }
            if (bad.isEmpty()) null else "${urls.size - bad.size} retried, ${bad.size} failed: ${bad.first()}"
        }
    }

    /** Run a server action off the UI thread; work returns null on success or an error message. */
    private fun act(msg: String, work: () -> String?) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        Thread {
            val err = runCatching { work() }.getOrElse { it.javaClass.simpleName }
            runOnUiThread {
                Toast.makeText(this, err ?: "Done", if (err == null) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
                load()
            }
        }.start()
    }

    private fun time(ms: Long) = SimpleDateFormat("dd MMM HH:mm", Locale.UK).format(Date(ms))
    private fun human(b: Double): String = when {
        b >= 1 shl 20 -> "%.1f MB".format(b / (1 shl 20))
        b >= 1024 -> "%.0f KB".format(b / 1024)
        else -> "%.0f B".format(b)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
