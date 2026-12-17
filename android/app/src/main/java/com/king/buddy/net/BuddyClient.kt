package com.king.buddy.net

import com.king.buddy.core.pairing.PcProfile
import com.king.buddy.core.protocol.Cmd
import com.king.buddy.core.protocol.Incoming
import com.king.buddy.core.protocol.Protocol
import com.king.buddy.core.security.CertificateChangedException
import com.king.buddy.core.security.PinTrustManager
import com.king.buddy.core.security.Pins
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext

enum class Link { OFFLINE, CONNECTING, ONLINE }

data class PcState(
    val app: String = "",
    val cpu: Float = 0f,          // smoothed CPU %
    val idle: Int = 0,
    val nowPlaying: String? = null,
    val typingCpm: Int = 0,
    val battery: Incoming.Battery? = null,
    val temps: Incoming.Temps? = null,
    val micMuted: Boolean? = null,
)

/** Where the PC mouse is, -1..1 on both axes. */
data class Gaze(val x: Float, val y: Float)

/**
 * Keeps one WebSocket to the active PC alive (wss:// with a pinned certificate, or ws://
 * for the old companion) and turns its messages into state the UI can watch.
 */
class BuddyClient(private val onPinLearned: (pcId: String, pin: String) -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var target: PcProfile? = null
    @Volatile private var learnedPin: String? = null
    @Volatile private var socket: WebSocket? = null
    @Volatile private var topics: Set<String> = emptySet()
    @Volatile private var smart = false
    private var cpuEma = 0f

    private val _link = MutableStateFlow(Link.OFFLINE)
    val link: StateFlow<Link> = _link.asStateFlow()
    private val _state = MutableStateFlow(PcState())
    val state: StateFlow<PcState> = _state.asStateFlow()
    private val _hello = MutableStateFlow<Incoming.Hello?>(null)
    val hello: StateFlow<Incoming.Hello?> = _hello.asStateFlow()
    private val _macros = MutableStateFlow<Incoming.Macros?>(null)
    val macros: StateFlow<Incoming.Macros?> = _macros.asStateFlow()
    private val _cursor = MutableStateFlow<Gaze?>(null)
    val cursor: StateFlow<Gaze?> = _cursor.asStateFlow()
    private val _audio = MutableStateFlow(0f)
    val audio: StateFlow<Float> = _audio.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _events = MutableSharedFlow<Incoming>(extraBufferCapacity = 32)
    /** One-shot things: build results, downloads, smart comments. */
    val events: SharedFlow<Incoming> = _events.asSharedFlow()

    val current: PcProfile? get() = target

    private fun sameTarget(a: PcProfile, b: PcProfile): Boolean =
        a.id == b.id && a.host == b.host && a.port == b.port && a.token == b.token && a.tls == b.tls &&
            (a.pin == b.pin || (a.pin == null && b.pin != null && b.pin == learnedPin))

    fun connect(pc: PcProfile) {
        val cur = target
        if (cur != null && job?.isActive == true && sameTarget(cur, pc)) {
            target = pc
            return
        }
        disconnect()
        target = pc
        learnedPin = null
        _error.value = null
        job = scope.launch { loop(pc) }
    }

    fun disconnect() {
        job?.cancel()
        job = null
        socket?.cancel()
        socket = null
        target = null
        reset()
        _link.value = Link.OFFLINE
    }

    private fun reset() {
        cpuEma = 0f
        _state.value = PcState()
        _cursor.value = null
        _audio.value = 0f
        _macros.value = null
        _hello.value = null
    }

    private fun httpFor(pc: PcProfile): OkHttpClient {
        val b = OkHttpClient.Builder()
            .pingInterval(15, TimeUnit.SECONDS)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
        if (pc.tls) {
            val tm = PinTrustManager(pc.pin) { fp -> learnedPin = fp }
            val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
            b.sslSocketFactory(ctx.socketFactory, tm)
            // The certificate is identified by its pin, not by a hostname (PCs are reached by IP),
            // so check that the session's certificate is the one the trust manager just verified.
            b.hostnameVerifier(HostnameVerifier { _, session ->
                val leaf = session.peerCertificates.firstOrNull() ?: return@HostnameVerifier false
                Pins.sha256Hex(leaf.encoded) == tm.seen
            })
        }
        return b.build()
    }

    private suspend fun loop(pc: PcProfile) {
        var backoff = 2_000L
        val http = httpFor(pc)
        while (scope.isActive && target?.id == pc.id) {
            _link.value = Link.CONNECTING
            val request = try {
                Request.Builder().url(pc.url).build()
            } catch (e: IllegalArgumentException) {
                _error.value = "That PC address doesn't look right"
                _link.value = Link.OFFLINE
                return
            }
            val closed = CompletableDeferred<Unit>()
            socket = http.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(Protocol.auth(pc.token))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    for (m in Protocol.parse(text)) handle(pc, webSocket, m)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    if (code == 4001) _error.value = "Wrong pairing code. Check the code your PC shows."
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    closed.complete(Unit)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    var cause: Throwable? = t
                    while (cause != null && cause !is CertificateChangedException) cause = cause.cause
                    if (cause != null) {
                        _error.value = "This PC's security certificate changed. Re-pair it (scan the QR again)."
                    } else if (pc.tls && t is javax.net.ssl.SSLException && _link.value != Link.ONLINE) {
                        _error.value = "Secure connection failed. Is the PC companion v2 running? (old one: turn off 'Secure')"
                    }
                    closed.complete(Unit)
                }
            })
            closed.await()
            socket = null
            val wasOnline = _link.value == Link.ONLINE
            _link.value = Link.OFFLINE
            reset()
            if (wasOnline) backoff = 2_000L
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(15_000L)
        }
    }

    private fun handle(pc: PcProfile, ws: WebSocket, m: Incoming) {
        when (m) {
            is Incoming.Hello -> {
                _hello.value = m
                _link.value = Link.ONLINE
                _error.value = null
                if (pc.tls && pc.pin == null) learnedPin?.let { onPinLearned(pc.id, it) }
                if (m.version >= 2) {
                    ws.send(Protocol.subscribe(topics))
                    if (smart) ws.send(Protocol.cmd(Cmd.SMART, "on"))
                }
            }
            is Incoming.State -> {
                cpuEma = if (cpuEma == 0f) m.cpu else cpuEma * 0.6f + m.cpu * 0.4f
                _state.value = _state.value.copy(app = m.app, cpu = cpuEma, idle = m.idle)
            }
            is Incoming.NowPlaying -> _state.value = _state.value.copy(nowPlaying = m.title)
            is Incoming.Typing -> _state.value = _state.value.copy(typingCpm = m.cpm)
            is Incoming.Battery -> _state.value = _state.value.copy(battery = m)
            is Incoming.Temps -> _state.value = _state.value.copy(temps = m)
            is Incoming.Mic -> _state.value = _state.value.copy(micMuted = m.muted)
            is Incoming.Cursor -> _cursor.value = Gaze(m.x, m.y)
            is Incoming.Audio -> _audio.value = m.level
            is Incoming.Macros -> _macros.value = m
            is Incoming.Download, is Incoming.Hook, is Incoming.Smart, is Incoming.Diary -> _events.tryEmit(m)
            is Incoming.Unknown -> Unit // a newer PC; nothing to do in this build
        }
    }

    fun send(name: String, arg: String? = null) {
        socket?.send(Protocol.cmd(name, arg))
    }

    /** Asks the PC for its diary (answered with a `diary/days` event, to us only). */
    fun requestDiary(since: String?, limit: Int) {
        if (_link.value == Link.ONLINE) socket?.send(Protocol.diaryRequest(since, limit))
    }

    fun setTopics(t: Set<String>) {
        if (t == topics) return
        topics = t
        if (_link.value == Link.ONLINE && (_hello.value?.version ?: 1) >= 2) socket?.send(Protocol.subscribe(t))
    }

    fun setSmart(on: Boolean) {
        if (on == smart) return
        smart = on
        if (_link.value == Link.ONLINE) send(Cmd.SMART, if (on) "on" else "off")
    }
}
