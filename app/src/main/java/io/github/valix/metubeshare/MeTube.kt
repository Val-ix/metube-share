package io.github.valix.metubeshare

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Sending links to MeTube's /add API, plus the offline queue and a short history. */
object MeTube {
    const val DEFAULT_SERVER = ""
    private const val JOB_ID = 1
    private const val HISTORY_MAX = 30
    private val urlRegex = Regex("""https?://\S+""")
    private val lock = Any()

    sealed class Result {
        object Sent : Result()
        class Rejected(val msg: String) : Result()   // MeTube answered with an error; queueing won't help
        class Unreachable(val msg: String) : Result() // not home / server down; keep in queue
    }

    fun server(ctx: Context): String =
        prefs(ctx).getString("server", DEFAULT_SERVER)!!.trimEnd('/')

    fun setServer(ctx: Context, s: String) =
        prefs(ctx).edit().putString("server", s.trim().trimEnd('/')).apply()

    /** First URL in shared text (X shares can include the tweet text), tidied like the old Termux script. */
    fun extractUrl(text: CharSequence?): String? {
        val raw = text?.let { urlRegex.find(it)?.value } ?: return null
        var u = raw.trimEnd('.', ',', ')', '"', '\'')
        u = u.replace("://twitter.com/", "://x.com/")
            .replace("://www.twitter.com/", "://x.com/")
            .replace("://mobile.twitter.com/", "://x.com/")
            .replace("://mobile.x.com/", "://x.com/")
        // X adds tracking params (?s=20&t=...); other sites (YouTube ?v=) need their query
        if (u.contains("://x.com/")) u = u.substringBefore('?')
        return u
    }

    fun send(ctx: Context, url: String): Result {
        if (server(ctx).isBlank()) return Result.Unreachable("no MeTube address set")
        val conn = (URL(server(ctx) + "/add").openConnection() as HttpURLConnection)
        return try {
            conn.connectTimeout = 5000
            conn.readTimeout = 10000
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("url", url).put("quality", "best").put("format", "any")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code < 400) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            val json = runCatching { JSONObject(text) }.getOrNull()
            when {
                json?.optString("status") == "ok" -> Result.Sent
                code in 200..499 -> Result.Rejected(json?.optString("msg")?.ifEmpty { null } ?: "HTTP $code")
                else -> Result.Unreachable("HTTP $code")
            }
        } catch (e: Exception) {
            Result.Unreachable(e.javaClass.simpleName)
        } finally {
            conn.disconnect()
        }
    }

    /** Send one link; on failure keep it queued and schedule a retry. Also flushes older queued links. */
    fun submit(ctx: Context, url: String): String {
        if (server(ctx).isBlank()) return "Set your MeTube address in the app first"
        val r = send(ctx, url)
        val msg = when (r) {
            is Result.Sent -> { log(ctx, "sent", url); "Sent to MeTube" }
            is Result.Rejected -> { log(ctx, "rejected: ${r.msg}", url); "MeTube refused it: ${r.msg}" }
            is Result.Unreachable -> {
                enqueue(ctx, url); scheduleRetry(ctx)
                "Not home? Saved, will send when back on Wi-Fi (${queue(ctx).size} queued)"
            }
        }
        if (r is Result.Sent && queue(ctx).isNotEmpty()) {
            val n = flushQueue(ctx)
            if (n > 0) return "$msg (+$n queued)"
        }
        return msg
    }

    /** Try every queued link; returns how many went through. Unsent ones stay queued. */
    fun flushQueue(ctx: Context): Int {
        var sent = 0
        for (u in queue(ctx)) {
            when (val r = send(ctx, u)) {
                is Result.Sent -> { dequeue(ctx, u); log(ctx, "sent (queued)", u); sent++ }
                is Result.Rejected -> { dequeue(ctx, u); log(ctx, "rejected: ${r.msg}", u) }
                is Result.Unreachable -> return sent // server not reachable, stop trying the rest
            }
        }
        return sent
    }

    fun scheduleRetry(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java)
        if (js.getPendingJob(JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(ctx, RetryJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED) // home Wi-Fi, not mobile data
                .setBackoffCriteria(5 * 60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .setPersisted(true)
                .build()
        )
    }

    fun queue(ctx: Context): List<String> = synchronized(lock) {
        qFile(ctx).takeIf { it.exists() }?.readLines()?.filter { it.isNotBlank() }?.distinct() ?: emptyList()
    }

    private fun enqueue(ctx: Context, url: String) = synchronized(lock) {
        if (url !in queue(ctx)) qFile(ctx).appendText(url + "\n")
    }

    private fun dequeue(ctx: Context, url: String) = synchronized(lock) {
        qFile(ctx).writeText(queue(ctx).filter { it != url }.joinToString("") { it + "\n" })
    }

    fun history(ctx: Context): List<String> = synchronized(lock) {
        hFile(ctx).takeIf { it.exists() }?.readLines()?.filter { it.isNotBlank() } ?: emptyList()
    }

    fun wasSent(ctx: Context, url: String) = history(ctx).any { it.endsWith(" $url") }

    private fun log(ctx: Context, what: String, url: String) = synchronized(lock) {
        val ts = SimpleDateFormat("dd MMM HH:mm", Locale.UK).format(Date())
        val lines = (listOf("$ts  $what  $url") + history(ctx)).take(HISTORY_MAX)
        hFile(ctx).writeText(lines.joinToString("") { it + "\n" })
    }

    class ServerHistory(val queue: List<JSONObject>, val pending: List<JSONObject>, val done: List<JSONObject>)

    /** GET /history: what the server is downloading, waiting on, and has finished or failed. Throws if unreachable. */
    fun serverHistory(ctx: Context): ServerHistory {
        val json = JSONObject(call(ctx, "GET", "/history", null))
        fun list(k: String) = json.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
        return ServerHistory(list("queue"), list("pending"), list("done"))
    }

    /** Re-queue a failed download, then drop its failed entry (as MeTube's own UI does). Null = ok, else the error. */
    fun retryFailed(ctx: Context, url: String): String? {
        val r = runCatching { JSONObject(call(ctx, "POST", "/retry", JSONObject().put("id", url).toString())) }
            .getOrElse { return it.javaClass.simpleName }
        if (r.optString("status") != "ok") return r.optString("msg").ifBlank { "retry refused" }
        removeDone(ctx, url)
        return null
    }

    /** Remove a finished/failed entry from the server's list (the file, if any, is kept). */
    fun removeDone(ctx: Context, url: String): String? = runCatching {
        call(ctx, "POST", "/delete", JSONObject().put("ids", org.json.JSONArray().put(url)).put("where", "done").toString()); null
    }.getOrElse { it.javaClass.simpleName }

    private fun call(ctx: Context, method: String, path: String, body: String?): String {
        val conn = (URL(server(ctx) + path).openConnection() as HttpURLConnection)
        try {
            conn.connectTimeout = 5000
            conn.readTimeout = 30000
            conn.requestMethod = method
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            val text = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code >= 400) throw java.io.IOException("HTTP $code $text".take(200))
            return text
        } finally {
            conn.disconnect()
        }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("metube", Context.MODE_PRIVATE)
    private fun qFile(ctx: Context) = File(ctx.filesDir, "queue.txt")
    private fun hFile(ctx: Context) = File(ctx.filesDir, "history.txt")
}
