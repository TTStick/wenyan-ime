package com.kingzcheung.xime.ai

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * App 里唯一的一份引擎连接。
 *
 * 开发期：引擎是 adb 推到 /data/local/tmp/wenyan/ 的可执行文件，用 --socket 起一个域套接字服务。
 * 以后装进 App：把同一份 C++ 编成库或独立进程，套接字路径换成 App 私有目录，这里的代码不用改。
 */
object WenyanEngine {
    /**
     * 开发期默认走本机 TCP 回环：Android 上 App 访问不到 /data/local/tmp 里的 Unix 套接字
     * （SELinux 把 shell 的目录挡在外面），而 127.0.0.1 的端口两边都通。
     * 以后引擎随 App 分发时，改回 App 私有目录里的 Unix 套接字即可。
     */
    const val DEV_SOCKET = "tcp:8799"

    private val lock = Any()
    private var client: AiEngineClient? = null
    private var connectedPath: String? = null
    private val main = Handler(Looper.getMainLooper())

    fun socketPath(context: Context): String {
        // App 私有目录里如果有套接字，优先用它（将来随 App 分发的引擎）。
        val privateSocket = java.io.File(context.filesDir, "engine.sock")
        return if (privateSocket.exists()) privateSocket.absolutePath else DEV_SOCKET
    }

    /** 拿到连接；没连上就尝试连一次并同步风格卡。失败返回 null。 */
    fun client(context: Context): AiEngineClient? = synchronized(lock) {
        val path = socketPath(context)
        val existing = client
        if (existing != null && existing.isConnected && connectedPath == path) {
            return existing
        }
        existing?.close()
        val fresh = AiEngineClient(path)
        val cards = StyleCardStore.load(context)
        client = if (fresh.connect(cards)) {
            connectedPath = path
            // 连上就把当前这张卡的前缀热起来，第一次打字不用等。
            fresh.warmup(StyleCardStore.selectedId(context))
            fresh
        } else {
            connectedPath = null
            null
        }
        return client
    }

    /** 已经连上就返回客户端，否则返回 null；不会发起连接（主线程可以安全调用）。 */
    fun connected(context: Context): AiEngineClient? = synchronized(lock) {
        val path = socketPath(context)
        client?.takeIf { it.isConnected && connectedPath == path }
    }

    /**
     * 引擎可能还没起来：在后台线程连三次；还连不上、而且已经导入了模型，
     * 就把引擎拉起来再连（键盘第一次弹出时也能自愈）。
     */
    fun connectAsync(context: Context, done: (Boolean) -> Unit) {
        val app = context.applicationContext
        Thread({
            var ok = false
            repeat(3) {
                if (ok) return@repeat
                ok = client(app) != null
                if (!ok) Thread.sleep(250)
            }
            if (!ok && !EngineManager.isRunning() && EngineManager.model(app) != null) {
                android.util.Log.d("WenyanEngine", "引擎没在跑，尝试自己拉起")
                EngineManager.start(app)
                ok = client(app) != null
            }
            val result = ok
            main.post { done(result) }
        }, "wenyan-connect").start()
    }

    /** 风格卡改过以后推给引擎（引擎按 id 替换，并丢掉这张卡的提示词缓存）。 */
    fun syncStyles(context: Context) {
        // 只推给已经连上的那个连接：这里多半在主线程上调用，不能顺手发起连接。
        val c = connected(context) ?: run {
            android.util.Log.w("WenyanEngine", "syncStyles：引擎没连上，稍后连接时再推")
            return
        }
        // 当前选中的卡放第一个：引擎会预热第一张，用户接下来打字用的就是它。
        val selected = StyleCardStore.selectedId(context)
        c.setStyles(StyleCardStore.load(context).sortedByDescending { it.id == selected })
    }

    fun reset() = synchronized(lock) {
        client?.close()
        client = null
        connectedPath = null
    }
}
