package com.kingzcheung.xime.ai

import android.content.Context
import android.util.Log
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/**
 * 引擎进程管理：把引擎当成本机的一个后台进程来起停。
 *
 * 引擎编成 `libwenyan_engine.so` 打进安装包的 jniLibs，Android 会把它解压到 nativeLibraryDir，
 * 那里是可执行的（Android 10 之后 App 私有目录里不许 exec）。模型和风格卡放在 App 私有目录：
 * 模型放 `files/models/` 下的 .gguf，风格卡写成 `files/styles/` 下的 .json。
 *
 * 开发期也可以照旧用 adb 起的引擎占着 8799 端口，这里发现端口有人监听就不再启动。
 */
object EngineManager {
    private const val TAG = "WenyanEngine"
    const val PORT = 8799

    fun exeFile(context: Context): File =
        File(context.applicationInfo.nativeLibraryDir, "libwenyan_engine.so")

    fun modelDir(context: Context): File = File(context.filesDir, "models").apply { mkdirs() }

    fun stylesDir(context: Context): File = File(context.filesDir, "styles").apply { mkdirs() }

    fun logFile(context: Context): File = File(context.filesDir, "engine.log")

    fun model(context: Context): File? =
        modelDir(context).listFiles()?.filter { it.isFile && it.name.endsWith(".gguf", ignoreCase = true) }
            ?.maxByOrNull { it.length() }

    fun isRunning(): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", PORT), 300) }
        true
    }.getOrDefault(false)

    /**
     * 把当前风格卡写进 styles 目录，引擎启动时就能直接载入。
     * 选中的卡排第一：引擎启动只预热第一张，正好是用户正在用的那张。
     */
    fun writeStyles(context: Context) {
        val dir = stylesDir(context)
        dir.listFiles()?.forEach { it.delete() }
        val selected = StyleCardStore.selectedId(context)
        StyleCardStore.load(context)
            .sortedByDescending { it.id == selected }
            .forEachIndexed { index, card ->
                // 文件名带序号，保证目录里的先后顺序就是我们要的顺序。
                File(dir, "%02d-%s.json".format(index, card.id)).writeText(EngineProtocol.cardJson(card))
            }
    }

    /** 起引擎。成功返回 null，失败返回原因。 */
    fun start(context: Context): String? {
        if (isRunning()) return null
        val exe = exeFile(context)
        if (!exe.isFile || !exe.canExecute()) {
            return "安装包里没有引擎（${exe.name}）"
        }
        val model = model(context) ?: return "还没有模型文件"
        writeStyles(context)
        val log = logFile(context)
        return runCatching {
            ProcessBuilder(
                exe.absolutePath,
                "--model", model.absolutePath,
                "--styles", stylesDir(context).absolutePath,
                "--tcp", PORT.toString(),
                "--threads", "6",
            )
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log))
                .start()
            Log.d(TAG, "引擎已启动：${model.name}")
            // 等它把端口监听起来（模型加载 0.8B 大约几秒）。
            repeat(120) {
                if (isRunning()) return null
                Thread.sleep(250)
            }
            "引擎启动后 30 秒还没监听端口，看看日志"
        }.getOrElse {
            Log.w(TAG, "引擎启动失败", it)
            "启动失败：${it.message}"
        }
    }

    /** 让引擎自己退出（发一条 shutdown 请求）。 */
    fun stop() {
        runCatching {
            Socket("127.0.0.1", PORT).use { s ->
                s.getOutputStream().write("{\"op\":\"shutdown\"}\n".toByteArray())
                s.getOutputStream().flush()
            }
        }
        repeat(40) {
            if (!isRunning()) return
            Thread.sleep(100)
        }
    }

    fun logTail(context: Context, lines: Int = 20): String = runCatching {
        logFile(context).readLines().takeLast(lines).joinToString("\n")
    }.getOrDefault("")
}
