package dev.freedive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.TimeUnit

internal class LoginCode(val code: String, val client: String?)
private const val CALLBACK_PATH = "/auth/callback"

// Accept exactly one state-bound callback. Never echo the URL or tokens in the page.
internal fun loginCallback(request: String, state: String, route: String = CALLBACK_PATH): LoginCode? {
    val path = request.removePrefix("GET ").substringBefore(' ')
    require(request == "GET $path HTTP/1.1" && path.substringBefore('?') == route && '#' !in path)
    if (route != CALLBACK_PATH && path == route) return null
    require('?' in path)
    val params = mutableMapOf<String, String>()
    for (pair in path.substringAfter('?').split('&')) {
        val name = URLDecoder.decode(pair.substringBefore('='), "UTF-8")
        val value = URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
        require(params.put(name, value) == null)
    }
    // OpenRouter omits state on denial. Only its one-time URL may cancel without state.
    if (route != CALLBACK_PATH && "state" !in params && "code" !in params && params["error"] == "access_denied") return null
    require(params["state"] == state)
    if ("error" in params) return null
    val code = requireNotNull(params["code"])
    require(code.length in 1..4096 && code.all { it in '!'..'~' })
    val client = params["client_id"]
    if (client != null) require(client.matches(Regex("[A-Za-z0-9_-]{1,256}")))
    return LoginCode(code, client)
}

internal class BrowserSignIn(provider: ModelProvider = ModelProvider.CHATGPT) : Closeable {
    private val socket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
    private val route = if (provider == ModelProvider.OPENROUTER) "$CALLBACK_PATH/${UUID.randomUUID()}" else CALLBACK_PATH
    val callback = "http://127.0.0.1:${socket.localPort}$route"

    override fun close() = socket.close()

    fun await(state: String, message: String): LoginCode? {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(140)
        while (!socket.isClosed) {
            val remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
            if (remaining <= 0) throw SocketTimeoutException()
            socket.soTimeout = remaining.toInt()
            socket.accept().use { peer ->
                peer.soTimeout = 1500
                val request = try {
                    val input = peer.getInputStream().buffered()
                    val line = StringBuilder()
                    while (line.length < 8192) {
                        if (System.nanoTime() >= deadline) throw SocketTimeoutException()
                        val value = input.read()
                        if (value == 13) break
                        if (value !in 32..126) return@use
                        line.append(value.toChar())
                    }
                    if (line.length == 8192) return@use
                    loginCallback(line.toString(), state, route)
                } catch (_: IllegalArgumentException) {
                    return@use
                } catch (_: IOException) {
                    return@use
                }
                val body = message.toByteArray()
                val headers = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nCache-Control: no-store\r\n" +
                    "Referrer-Policy: no-referrer\r\nConnection: close\r\nContent-Length: ${body.size}\r\n\r\n"
                try {
                    peer.getOutputStream().write(headers.toByteArray() + body)
                } catch (_: IOException) {
                    // The browser may close as soon as the user returns.
                }
                return request
            }
        }
        return null
    }
}

// Android can freeze a cached app while the browser is in front.
class SignInService : Service() {
    override fun onBind(intent: Intent) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = getString(R.string.sign_in_waiting)
        val channel = NotificationChannel("model_login", title, NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        startForeground(37, Notification.Builder(this, channel.id)
            .setContentTitle(title).setSmallIcon(R.drawable.quick_tile).setOngoing(true).build())
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) = stopSelf()
}
