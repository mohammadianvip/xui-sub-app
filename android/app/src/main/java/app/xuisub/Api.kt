package app.xuisub

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object Api {
    var base = ""
    var token = ""

    private fun open(m: String, p: String): HttpURLConnection {
        val c = URL(base.trimEnd('/') + p).openConnection() as HttpURLConnection
        c.requestMethod = m; c.connectTimeout = 15000; c.readTimeout = 25000
        if (token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
        return c
    }

    private fun finish(c: HttpURLConnection): ByteArray {
        val ok = c.responseCode in 200..299
        val b = (if (ok) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0)
        if (!ok) throw Exception(runCatching { JSONObject(String(b)).getString("error") }.getOrDefault("خطا ${c.responseCode}"))
        return b
    }

    suspend fun json(m: String, p: String, body: JSONObject? = null): String = withContext(Dispatchers.IO) {
        val c = open(m, p)
        if (body != null) {
            c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        String(finish(c))
    }

    suspend fun bytes(p: String): ByteArray = withContext(Dispatchers.IO) { finish(open("GET", p)) }

    suspend fun multi(m: String, p: String, fields: Map<String, String>, file: ByteArray?, name: String): String =
        withContext(Dispatchers.IO) {
            val bd = "----x${System.nanoTime()}"
            val c = open(m, p); c.doOutput = true
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$bd")
            c.outputStream.use { o ->
                fields.forEach { (k, v) -> o.write("--$bd\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n".toByteArray()) }
                if (file != null) {
                    o.write("--$bd\r\nContent-Disposition: form-data; name=\"$name\"; filename=\"f.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray())
                    o.write(file); o.write("\r\n".toByteArray())
                }
                o.write("--$bd--\r\n".toByteArray())
            }
            String(finish(c))
        }
}
