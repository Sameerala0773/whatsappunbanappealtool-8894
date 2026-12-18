package com.dev.waunban

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class GasResponse(
    val ok: Boolean,
    val remainingQuota: Int? = null,
    val sentCount: Int = 0,
    val sentPhones: List<String> = emptyList(),
    val unblockedNumbers: List<String> = emptyList(),
    val error: String? = null
)

class GasSyncClient {

    private val executor = Executors.newSingleThreadExecutor()

    fun syncStats(baseUrl: String, onComplete: (GasResponse) -> Unit) {
        val payload = JSONObject().put("action", "sync")
        postJson(baseUrl, payload, onComplete)
    }

    fun sendBatch(
        baseUrl: String,
        phones: List<String>,
        subject: String,
        templates: List<String>,
        onComplete: (GasResponse) -> Unit
    ) {
        val phonesArr = JSONArray()
        phones.forEach { phonesArr.put(it) }
        val tplArr = JSONArray()
        templates.forEach { tplArr.put(it) }

        val payload = JSONObject()
            .put("action", "sendBatch")
            .put("phones", phonesArr)
            .put("subject", subject)
            .put("templates", tplArr)

        postJson(baseUrl, payload, onComplete)
    }

    fun queryRemote(
        baseUrl: String,
        phones: List<String>,
        onComplete: (GasResponse) -> Unit
    ) {
        val phonesArr = JSONArray()
        phones.forEach { phonesArr.put(it) }

        val payload = JSONObject()
            .put("action", "query")
            .put("phones", phonesArr)

        postJson(baseUrl, payload, onComplete)
    }

    fun shutdown() {
        executor.shutdownNow()
    }

    private fun postJson(
        rawUrl: String,
        payload: JSONObject,
        onComplete: (GasResponse) -> Unit
    ) {
        executor.execute {
            val urlStr = rawUrl.trim()
            if (!urlStr.startsWith("https://")) {
                onComplete(GasResponse(ok = false, error = "يجب أن يبدأ رابط Apps Script بـ https://"))
                return@execute
            }

            var conn: HttpURLConnection? = null
            var finalConn: HttpURLConnection? = null
            try {
                // Disable auto-redirect on POST so Google Apps Script 302 redirects convert cleanly to GET
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 30000
                    instanceFollowRedirects = false
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                }

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }

                val code = conn.responseCode
                finalConn = if (code in listOf(301, 302, 303, 307, 308)) {
                    val redirectUrl = conn.getHeaderField("Location")
                    conn.disconnect()
                    conn = null
                    if (redirectUrl.isNullOrBlank()) {
                        onComplete(GasResponse(ok = false, error = "فشل إعادة التوجيه من Google Apps Script"))
                        return@execute
                    }
                    (URL(redirectUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 20000
                        readTimeout = 30000
                        instanceFollowRedirects = true
                        setRequestProperty("Accept", "application/json")
                    }
                } else {
                    conn
                }

                val statusCode = finalConn.responseCode
                val stream = if (statusCode in 200..299) {
                    finalConn.inputStream
                } else {
                    finalConn.errorStream
                }
                val body = stream?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader ->
                        reader.readText()
                    }
                }.orEmpty().trim()

                if (body.isBlank()) {
                    onComplete(GasResponse(ok = false, error = "استجابة فارغة من الخادم (HTTP $statusCode)"))
                    return@execute
                }

                if (body.startsWith("<!DOCTYPE", ignoreCase = true) || body.startsWith("<html", ignoreCase = true)) {
                    onComplete(
                        GasResponse(
                            ok = false,
                            error = "أعاد Google صفحة HTML بدلاً من JSON. تأكد من نشر Web app بصلاحية: Execute as Me و Who has access: Anyone"
                        )
                    )
                    return@execute
                }

                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) {
                    onComplete(GasResponse(ok = false, error = json.optString("error", "حدث خطأ غير معروف من Apps Script")))
                    return@execute
                }

                val remaining = if (json.has("remainingQuota")) json.optInt("remainingQuota") else null
                val sentCount = json.optInt("sentCount", 0)

                val sentPhones = mutableListOf<String>()
                json.optJSONArray("sentPhones")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i)
                        if (v.isNotEmpty()) sentPhones.add(v)
                    }
                }

                val unblocked = mutableListOf<String>()
                json.optJSONArray("unblockedNumbers")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i)
                        if (v.isNotEmpty()) unblocked.add(v)
                    }
                }

                onComplete(
                    GasResponse(
                        ok = true,
                        remainingQuota = remaining,
                        sentCount = sentCount,
                        sentPhones = sentPhones,
                        unblockedNumbers = unblocked
                    )
                )
            } catch (e: Exception) {
                onComplete(GasResponse(ok = false, error = e.localizedMessage ?: "تعذّر الاتصال بالخادم"))
            } finally {
                conn?.disconnect()
                if (finalConn !== conn) {
                    finalConn?.disconnect()
                }
            }
        }
    }
}
