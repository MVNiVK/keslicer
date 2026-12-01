package cz.keslicer.printer

import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Uploads G-code to a Klipper printer through the Moonraker API
 * (Ender 3 V3 KE with Moonraker + Fluidd/Mainsail, e.g. installed by the Creality Helper Script).
 */
object Moonraker {

    /** host may be "192.168.1.42", "192.168.1.42:7125" or a full http:// URL. */
    fun baseUrl(host: String): String {
        var h = host.trim().trimEnd('/')
        if (!h.startsWith("http://") && !h.startsWith("https://")) h = "http://$h"
        val afterScheme = h.substringAfter("://")
        if (!afterScheme.contains(':')) h += ":7125"
        return h
    }

    /** Returns null on success, otherwise an error message. */
    fun upload(host: String, file: File, startPrint: Boolean): String? {
        val boundary = "----KESlicer${System.currentTimeMillis()}"
        val conn = URL("${baseUrl(host)}/server/files/upload").openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 5000
            conn.readTimeout = 60000
            conn.doOutput = true
            conn.requestMethod = "POST"
            conn.setChunkedStreamingMode(64 * 1024)
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            DataOutputStream(conn.outputStream).use { out ->
                fun field(name: String, value: String) {
                    out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
                }
                if (startPrint) field("print", "true")
                out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"${file.name}\"\r\n")
                out.writeBytes("Content-Type: application/octet-stream\r\n\r\n")
                file.inputStream().use { it.copyTo(out, 64 * 1024) }
                out.writeBytes("\r\n--$boundary--\r\n")
            }
            val code = conn.responseCode
            if (code in 200..299) null else "Tiskárna odpověděla chybou HTTP $code"
        } catch (e: Exception) {
            "Nepodařilo se spojit s tiskárnou (${e.message ?: e.javaClass.simpleName}). Zkontroluj IP adresu a že běží Moonraker."
        } finally {
            conn.disconnect()
        }
    }
}
