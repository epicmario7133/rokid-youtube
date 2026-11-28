package it.rokidyoutube.remote

import it.rokidyoutube.tr
import it.rokidyoutube.youtube.Links
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class HttpRequest(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    /** Lowercase names. */
    val headers: Map<String, String>,
    val body: ByteArray,
) {
    val text get() = body.toString(Charsets.UTF_8)
}

class HttpResponse(
    val status: Int,
    val contentType: String,
    val body: ByteArray,
    val headers: Map<String, String> = emptyMap(),
) {
    companion object {
        fun json(status: Int, json: String) = HttpResponse(status, "application/json; charset=utf-8", json.toByteArray())
        fun text(status: Int, text: String) = HttpResponse(status, "text/plain; charset=utf-8", text.toByteArray())
        fun html(body: ByteArray) = HttpResponse(200, "text/html; charset=utf-8", body, mapOf("Cache-Control" to "no-cache"))
    }
}

/** HTTP/1.1 stripped to the bone: one request per connection. Pure logic, tested on the PC. */
object HttpParser {
    const val MAX_HEADER = 16 * 1024
    const val MAX_BODY = 64 * 1024

    class BadRequest(message: String) : Exception(message)

    /** null: connection closed before a request. */
    fun parse(input: InputStream): HttpRequest? {
        val head = readHead(input) ?: return null
        val lines = head.split("\r\n")
        val parts = lines[0].split(' ')
        if (parts.size < 2) throw BadRequest("Invalid request line")
        val method = parts[0].uppercase()
        val target = parts[1]
        val headers = HashMap<String, String>()
        for (line in lines.drop(1)) {
            val i = line.indexOf(':')
            if (i <= 0) continue
            headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length < 0 || length > MAX_BODY) throw BadRequest("Body too large")
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) throw BadRequest("Incomplete body")
            read += n
        }
        val path = Links.decode(target.substringBefore('?').replace("+", "%2B"))
        val query = Links.parseQuery(target.substringAfter('?', ""))
        return HttpRequest(method, path, query, headers, body)
    }

    /** Up to the empty line; byte by byte, so the body stays in the stream. */
    private fun readHead(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        var last4 = 0
        while (true) {
            val b = input.read()
            if (b < 0) {
                if (buf.size() == 0) return null
                throw BadRequest("Incomplete header")
            }
            buf.write(b)
            last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) break
            if (buf.size() > MAX_HEADER) throw BadRequest("Header too large")
        }
        val s = buf.toString("UTF-8")
        return s.substring(0, s.length - 4)
    }

    fun write(r: HttpResponse, out: OutputStream) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(r.status).append(' ').append(reason(r.status)).append("\r\n")
        sb.append("Content-Type: ").append(r.contentType).append("\r\n")
        sb.append("Content-Length: ").append(r.body.size).append("\r\n")
        sb.append("Connection: close\r\n")
        for ((k, v) in r.headers) sb.append(k).append(": ").append(v).append("\r\n")
        sb.append("\r\n")
        out.write(sb.toString().toByteArray())
        out.write(r.body)
        out.flush()
    }

    private fun reason(status: Int) = when (status) {
        200 -> "OK"
        204 -> "No Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        500 -> "Internal Server Error"
        503 -> "Service Unavailable"
        else -> "Status"
    }
}

/**
 * The small server for the phone, on the local network. No libraries: a ServerSocket and a few
 * threads. If the port is taken it tries the next ones.
 */
class HttpServer(private val handler: (HttpRequest) -> HttpResponse) {
    @Volatile private var socket: ServerSocket? = null
    private var pool: ExecutorService? = null
    private var acceptThread: Thread? = null

    val port: Int get() = socket?.localPort ?: 0
    val running get() = socket != null

    /** Returns the port in use. */
    @Synchronized
    fun start(preferredPort: Int, attempts: Int = 10): Int {
        socket?.let { return it.localPort }
        var last: Exception? = null
        for (p in preferredPort until preferredPort + attempts) {
            try {
                val s = ServerSocket()
                s.reuseAddress = true
                s.bind(InetSocketAddress(p))
                socket = s
                break
            } catch (e: Exception) {
                last = e
            }
        }
        val s = socket ?: throw last ?: IllegalStateException("No free port")
        val workers = Executors.newFixedThreadPool(4)
        pool = workers
        acceptThread = Thread({
            while (!s.isClosed) {
                val client = try {
                    s.accept()
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    continue
                }
                try {
                    workers.execute { serve(client) }
                } catch (_: Exception) {
                    runCatching { client.close() }
                }
            }
        }, "phone-server").apply {
            isDaemon = true
            start()
        }
        return s.localPort
    }

    private fun serve(client: Socket) {
        client.use { c ->
            try {
                c.soTimeout = 10_000
                c.tcpNoDelay = true
                val req = HttpParser.parse(c.getInputStream().buffered()) ?: return
                // Any error (even a Java Error) becomes a response: never an app crash.
                val resp = try {
                    handler(req)
                } catch (e: Throwable) {
                    android.util.Log.w("YTLite", "Error in request ${req.path}", e)
                    val message = tr("Error on the glasses: ", "Errore sugli occhiali: ") + (e.message ?: e.javaClass.simpleName)
                    HttpResponse.json(500, org.json.JSONObject().put("ok", false).put("error", message).toString())
                }
                HttpParser.write(resp, BufferedOutputStream(c.getOutputStream()))
            } catch (e: HttpParser.BadRequest) {
                runCatching { HttpParser.write(HttpResponse.text(400, e.message ?: "Invalid request"), c.getOutputStream()) }
            } catch (_: Throwable) {
            }
        }
    }

    @Synchronized
    fun stop() {
        runCatching { socket?.close() }
        socket = null
        pool?.shutdownNow()
        pool = null
        acceptThread = null
    }
}
