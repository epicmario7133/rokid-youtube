package it.rokidyoutube.youtube

import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * NewPipeExtractor's requests (YouTube pages and APIs) with Android's HttpURLConnection:
 * no OkHttp, so the APK stays small.
 */
class HttpDownloader : Downloader() {
    override fun execute(request: Request): Response {
        val conn = URL(request.url()).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = request.httpMethod()
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.instanceFollowRedirects = true
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", USER_AGENT)
            for ((name, values) in request.headers()) {
                if (values.isEmpty()) continue
                conn.setRequestProperty(name, values[0])
                for (v in values.drop(1)) conn.addRequestProperty(name, v)
            }
            val data = request.dataToSend()
            if (data != null) {
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(data.size)
                conn.outputStream.use { it.write(data) }
            }
            val code = conn.responseCode
            if (code == 429) throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            val raw = if (code >= 400) conn.errorStream else conn.inputStream
            val stream = if (raw != null && conn.contentEncoding.equals("gzip", ignoreCase = true)) GZIPInputStream(raw) else raw
            val body = stream?.use { it.readBytes().toString(Charsets.UTF_8) }
            val headers = conn.headerFields.filterKeys { it != null }
            return Response(code, conn.responseMessage, headers, body, conn.url.toString())
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        /** The same as the NewPipe app: YouTube answers as it would to a desktop Firefox. */
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    }
}
