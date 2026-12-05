package com.kingzcheung.xime.ai

import android.os.Handler
import android.os.Looper
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 温言引擎的客户端：一条 Unix 域套接字，一行一个 JSON。
 *
 * 引擎是单线程处理的，所以请求按发送顺序逐个完成；这里只负责收发与分发，
 * 取消是另一条 {@code {"op":"cancel","id":…}} 请求，引擎在处理每条请求的每个 token 之间检查。
 */
class AiEngineClient(private val socketPath: String) {
    private val tag = "WenyanEngine"

    interface Callback {
        /** 引擎开始处理，带前缀 token 数等元信息。 */
        fun onMeta(prefixTokens: Int, protectedSpans: Int) {}
        /** 流式文本，alt 是第几个候选。 */
        fun onDelta(alt: Int, text: String) {}
        /** 完成。items 里每条都带 unsafe / banned / copied 标记。 */
        fun onDone(items: List<EngineProtocol.Item>, usage: EngineProtocol.Usage?)
        fun onError(message: String)
    }

    private val main = Handler(Looper.getMainLooper())
    /** 所有写操作都排在这条线程上：Android 不允许在主线程碰网络。 */
    private val sender = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "wenyan-engine-sender").apply { isDaemon = true }
    }
    private val nextId = AtomicLong(1)
    private val running = AtomicBoolean(false)

    /** 连接目标：`tcp:8799` 走本机回环，其余按 Unix 域套接字路径处理。 */
    private val tcpPort: Int? = socketPath.removePrefix("tcp:").takeIf { socketPath.startsWith("tcp:") }?.toIntOrNull()
    @Volatile private var socket: java.io.Closeable? = null
    @Volatile private var writer: BufferedWriter? = null
    @Volatile private var reader: BufferedReader? = null
    @Volatile private var readerThread: Thread? = null

    private val pending = java.util.concurrent.ConcurrentHashMap<Long, Callback>()

    val isConnected: Boolean get() = running.get() && socket != null

    /** 连接引擎并同步风格卡。成功返回 true。 */
    fun connect(cards: List<StyleCard>): Boolean {
        if (isConnected) return true
        closeQuietly()
        return runCatching {
            android.util.Log.d(tag, "连接 $socketPath（线程 ${Thread.currentThread().name}）")
            val s: java.io.Closeable = if (tcpPort != null) {
                java.net.Socket("127.0.0.1", tcpPort).also { it.tcpNoDelay = true }
            } else {
                android.net.LocalSocket().also { local ->
                    local.connect(android.net.LocalSocketAddress(socketPath, android.net.LocalSocketAddress.Namespace.FILESYSTEM))
                }
            }
            socket = s
            val input = when (s) {
                is java.net.Socket -> s.getInputStream()
                is android.net.LocalSocket -> s.inputStream
                else -> error("未知套接字")
            }
            val output = when (s) {
                is java.net.Socket -> s.getOutputStream()
                is android.net.LocalSocket -> s.outputStream
                else -> error("未知套接字")
            }
            writer = BufferedWriter(OutputStreamWriter(output, Charsets.UTF_8))
            reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
            running.set(true)
            readerThread = Thread({ readLoop() }, "wenyan-engine-reader").apply {
                isDaemon = true
                start()
            }
            // 把整份风格卡推给引擎；引擎里多出来的会被删掉。
            sender.execute { write(EngineProtocol.encodeStyles(cards)) }
            android.util.Log.d(tag, "连接成功，风格卡 ${cards.size} 张")
            true
        }.getOrElse {
            android.util.Log.w(tag, "连接失败", it)
            closeQuietly()
            false
        }
    }

    fun close() {
        closeQuietly()
    }

    private fun closeQuietly() {
        running.set(false)
        runCatching { writer?.close() }
        runCatching { reader?.close() }
        runCatching { socket?.close() }
        writer = null
        reader = null
        socket = null
        readerThread = null
        pending.clear()
    }

    /** 发一条生成请求，返回请求号（可以用来取消）。 */
    fun run(
        task: String,
        style: String,
        text: String,
        n: Int? = null,
        strength: String? = null,
        action: String? = null,
        maxTokens: Int? = null,
        temperature: Float? = null,
        mask: Boolean? = null,
        callback: Callback,
    ): Long {
        val id = nextId.getAndIncrement()
        if (!isConnected) {
            main.post { callback.onError("引擎没有连接") }
            return id
        }
        pending[id] = callback
        val request = EngineProtocol.Request(
            id = id, task = task, style = style, text = text, n = n, strength = strength,
            action = action, maxTokens = maxTokens, temperature = temperature, mask = mask,
        )
        val line = EngineProtocol.encode(request)
        sender.execute {
            if (!write(line)) {
                pending.remove(id)
                main.post { callback.onError("发不出去：套接字已断开") }
            }
        }
        return id
    }

    /**
     * 让引擎在后台把这张卡的前缀（联想 / 改写 / 润色 / 动作条）先算好。
     * 第一次用一张卡时前缀要算一两秒，预热过就不用等。
     */
    fun warmup(style: String) {
        if (!isConnected) return
        val id = style.replace("\\", "\\\\").replace("\"", "\\\"")
        val line = """{"op":"warmup","styles":["$id"]}"""
        sender.execute { write(line) }
    }

    /** 把整份风格卡推给引擎：不在列表里的会被删掉，已有的按 id 替换。 */
    fun setStyles(cards: List<StyleCard>) {
        val line = EngineProtocol.encodeStyles(cards)
        android.util.Log.d(tag, "同步 ${cards.size} 张风格卡（${line.length} 字节）")
        sender.execute { if (!write(line)) android.util.Log.w(tag, "风格卡同步发送失败") }
    }

    /** 把一张风格卡推给引擎（同 id 会替换；引擎会顺带丢掉这张卡的提示词缓存）。 */
    fun pushStyle(card: StyleCard) {
        val line = EngineProtocol.encodeStyle(card)
        android.util.Log.d(tag, "推风格卡 ${card.id}（${line.length} 字节）")
        sender.execute {
            if (!write(line)) android.util.Log.w(tag, "风格卡 ${card.id} 发送失败")
        }
    }

    fun cancel(id: Long) {
        pending.remove(id)
        sender.execute { write("""{"op":"cancel","id":$id}""") }
    }

    /** 只在发送线程上调用。 */
    private fun write(line: String): Boolean {
        val w = writer ?: return false
        return runCatching {
            w.write(line)
            w.write("\n")
            w.flush()
            true
        }.getOrElse {
            android.util.Log.w(tag, "发送失败", it)
            false
        }
    }

    private fun readLoop() {
        val r = reader ?: return
        try {
            while (running.get()) {
                val line = r.readLine() ?: break
                if (line.isBlank()) continue
                val event = EngineProtocol.decodeEvent(line) ?: continue
                dispatch(event)
            }
        } catch (e: Exception) {
            android.util.Log.w(tag, "读循环结束", e)
        } finally {
            android.util.Log.d(tag, "读循环退出，running=${running.get()}")
            running.set(false)
            val snapshot = pending.toMap()
            pending.clear()
            if (snapshot.isNotEmpty()) {
                main.post { snapshot.values.forEach { it.onError("引擎断开了") } }
            }
        }
    }

    private fun dispatch(event: EngineProtocol.Event) {
        val callback = pending[event.id] ?: return
        when (event.type) {
            "meta" -> main.post { callback.onMeta(event.prefixTokens, event.protectedSpans) }
            "delta" -> {
                val text = event.text ?: return
                main.post { callback.onDelta(event.alt, text) }
            }
            "done" -> {
                pending.remove(event.id)
                main.post { callback.onDone(event.items, event.usage) }
            }
            "error" -> {
                pending.remove(event.id)
                val message = event.message ?: "引擎报错"
                main.post { callback.onError(message) }
            }
            "style_loaded", "style_dropped", "warmup_started" -> Unit
            else -> android.util.Log.d(tag, "收到没人认领的事件：${event.type} id=${event.id}")
        }
    }
}
