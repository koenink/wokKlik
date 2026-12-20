package dev.freedive

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.io.IOException
import java.util.UUID
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response

private const val CHANNEL = "pip_live"
private const val NOTIFICATION = 51
private const val START_TIMEOUT = 25_000L
private const val LIMIT = 600_000L
private const val END = "dev.freedive.control.END_LIVE"

class LiveCallService : Service() {
    // Never put the model key or screen permission in an intent or saved state.
    private class Grant(val model: ModelSession, val controls: ControlService, val permission: Intent) {
        val id = UUID.randomUUID().toString()
        val access = model.access
        val quick = controls.quickNavigation
        fun valid() = ModelSession.current === model && model.config.supportsLiveVideo &&
            model.access == access && access != ScreenAccess.GOAL && controls.quickNavigation == quick &&
            controls === ControlService.connected && controls.showing &&
            !controls.getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
            controls.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    internal companion object {
        @Volatile private var grant: Grant? = null
        private var running: LiveCallService? = null
        val active get() = grant != null
        var onStateChanged: (() -> Unit)? = null

        fun start(activity: Activity, model: ModelSession, permission: Intent): Boolean {
            if (active || activity.isFinishing || activity.isDestroyed) return false
            val controls = ControlService.connected ?: return false
            if (!model.config.supportsLiveVideo || model !== ModelSession.current ||
                model.access == ScreenAccess.GOAL || !controls.showHandle()) return false
            val next = Grant(model, controls, permission)
            if (!next.valid()) return false
            grant = next
            return try {
                checkNotNull(activity.startForegroundService(Intent(activity, LiveCallService::class.java).setAction(next.id)))
                onStateChanged?.invoke()
                true
            } catch (_: RuntimeException) {
                grant = null
                false
            }
        }

        fun revoke(model: ModelSession) {
            val selected = grant ?: return
            if (selected.model !== model) return
            if (Looper.myLooper() == Looper.getMainLooper()) stop()
            else Handler(Looper.getMainLooper()).post { if (grant === selected) stop() }
        }

        fun displayChanged() {
            val service = running ?: return
            service.conversation?.displayChanged(service.started)
        }

        fun stop() {
            if (grant == null) return
            val service = running
            if (service != null) service.end(R.string.call_ended)
            else {
                grant = null
                onStateChanged?.invoke()
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var peer: LivePeer? = null
    private var conversation: LiveConversation? = null
    private var handshake: Call? = null
    private var sessionId: String? = null
    private var started = false
    private val timeout = Runnable { end(R.string.call_unavailable) }
    private val watch = object : Runnable {
        override fun run() {
            if (running !== this@LiveCallService) return
            if (grant?.valid() != true) return end(R.string.call_ended)
            main.postDelayed(this, 500)
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val selected = grant
        if (intent?.action == END) {
            if (selected != null && selected.id == intent.getStringExtra("id")) stop()
            if (!active) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (selected == null || intent?.action != selected.id || running != null) {
            if (running == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        running = this
        try {
            require(selected.valid())
            foreground(selected)
            val chat = LiveConversation(selected.controls, selected.model, { peer?.send(it) == true }, ::end)
            conversation = chat
            chat.connecting()
            main.postDelayed(timeout, START_TIMEOUT)
            main.postDelayed({ end(R.string.call_expired) }, LIMIT)
            main.post(watch)
            peer = LivePeer(this, selected.permission,
                onOffer = { offer -> if (grant === selected) connect(selected, offer) },
                onEvent = { event -> if (grant === selected) receive(selected, event) },
                onFailure = { if (grant === selected) end(if (started) R.string.call_lost else R.string.call_unavailable) },
                onVideoStopped = { if (grant === selected) end(R.string.call_ended) }
            ).also { it.start() }
        } catch (_: RuntimeException) {
            end(R.string.call_unavailable)
        }
        return START_NOT_STICKY
    }

    private fun foreground(selected: Grant) {
        val title = getString(R.string.call_title)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, title, NotificationManager.IMPORTANCE_LOW)
        )
        val stop = Intent(this, LiveCallService::class.java).setAction(END).putExtra("id", selected.id)
        val cancel = PendingIntent.getService(this, 0, stop, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(this, CHANNEL)
            .setContentTitle(title).setContentText(getString(R.string.call_active))
            .setSmallIcon(R.drawable.quick_tile).setOngoing(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(null, getString(R.string.stop), cancel).build())
            .build()
        startForeground(NOTIFICATION, notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    }

    private fun connect(selected: Grant, offer: String) {
        if (!selected.valid()) return end(R.string.call_ended)
        try {
            val request = selected.model.liveRequest(offer)
            handshake = request
            request.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = reject(R.string.model_connection)

                private fun reject(reason: Int) {
                    main.post { if (grant === selected) end(reason) }
                }

                override fun onResponse(call: Call, response: Response) {
                    val answer = try {
                        response.use {
                            if (!it.isSuccessful) return reject(when (it.code) {
                                401 -> R.string.model_key_invalid
                                403, 404 -> R.string.call_access
                                402, 429 -> R.string.sign_in_limit
                                else -> R.string.call_unavailable
                            })
                            val bytes = requireNotNull(it.body.byteStream().boundedBytes(128 * 1024))
                            LiveAnswer.parse(bytes.decodeToString(throwOnInvalidSequence = true))
                        }
                    } catch (_: Exception) {
                        return reject(R.string.call_unavailable)
                    }
                    main.post {
                        if (grant !== selected) return@post
                        handshake = null
                        if (!selected.valid()) return@post end(R.string.call_ended)
                        sessionId = answer.id
                        peer?.answer(answer.sdp)
                    }
                }
            })
        } catch (_: RuntimeException) {
            end(R.string.call_unavailable)
        }
    }

    private fun receive(selected: Grant, text: String) {
        try {
            if (!selected.valid()) return end(R.string.call_ended)
            val event = checkedObject(text)
            when (event.get("type") as String) {
                "session.started" -> {
                    require(!started && sessionId != null && event.getJSONObject("session").get("id") == sessionId)
                    started = true
                    main.removeCallbacks(timeout)
                    peer?.enableMedia()
                    conversation?.connected()
                }
                "session.closed", "error" -> end(R.string.call_lost)
                else -> if (started) conversation?.event(event)
            }
        } catch (_: Exception) {
            end(R.string.call_lost)
        }
    }

    private fun end(reason: Int, keepResult: Boolean = false) {
        if (running !== this) return
        running = null
        grant = null
        main.removeCallbacksAndMessages(null)
        peer?.close()
        peer = null
        handshake?.cancel()
        handshake = null
        started = false
        sessionId = null
        conversation?.close(keepResult)
        conversation = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        onStateChanged?.invoke()
        Toast.makeText(this, reason, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        end(R.string.call_ended)
        super.onDestroy()
    }
}
