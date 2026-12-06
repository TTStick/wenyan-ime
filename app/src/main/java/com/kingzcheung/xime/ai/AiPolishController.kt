package com.kingzcheung.xime.ai

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf

/**
 * 全文润色的状态：一段原文 + 润色后的结果。
 * 面板只在用户主动点「润色」时出现，不会自己冒出来。
 */
data class AiPolishState(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val original: String = "",
    val result: String = "",
    val error: String = "",
    /** 流式进来的一小段，面板上边收边显示。 */
    val streaming: String = "",
)

/**
 * 润色控制器：把编辑框里光标前的一段（或选中的文字）交给引擎，
 * 用 `rewrite_paragraph` 任务整段重写，结果流式显示。
 */
class AiPolishController(
    private val card: () -> StyleCard,
    private val client: () -> AiEngineClient?,
) {
    private val main = Handler(Looper.getMainLooper())
    private val _state = mutableStateOf(AiPolishState())
    private var inFlight: Long? = null

    fun state(): State<AiPolishState> = _state

    /** 开始润色一段文字。 */
    fun polish(text: String) {
        android.util.Log.d("WenyanAI", "润色请求：${text.takeLast(20)}（${text.length} 字）")
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            _state.value = AiPolishState(visible = true, error = "编辑框里没有可以润色的文字")
            return
        }
        val engine = client() ?: run {
            _state.value = AiPolishState(visible = true, original = trimmed, error = "引擎没有连接")
            return
        }
        cancelInFlight()
        _state.value = AiPolishState(visible = true, loading = true, original = trimmed)
        val myCard = card()
        inFlight = engine.run(
            task = "rewrite_paragraph",
            style = myCard.id,
            text = trimmed.take(MAX_CHARS),
            n = 1,
            maxTokens = 512,
            callback = object : AiEngineClient.Callback {
                override fun onDelta(alt: Int, text: String) {
                    val s = _state.value
                    _state.value = s.copy(streaming = s.streaming + text)
                }

                override fun onDone(items: List<EngineProtocol.Item>, usage: EngineProtocol.Usage?) {
                    inFlight = null
                    android.util.Log.d("WenyanAI", "润色回来 ${items.size} 条：${items.firstOrNull()?.text?.take(40)}")
                    val text = items.firstOrNull()?.text?.takeIf { it.isNotBlank() }
                    _state.value = if (text == null) {
                        _state.value.copy(loading = false, error = "这段没润出结果，再试一次？")
                    } else {
                        _state.value.copy(loading = false, result = text, streaming = "")
                    }
                }

                override fun onError(message: String) {
                    inFlight = null
                    _state.value = _state.value.copy(loading = false, error = message)
                }
            },
        )
    }

    fun dismiss() {
        cancelInFlight()
        _state.value = AiPolishState()
    }

    private fun cancelInFlight() {
        inFlight?.let { client()?.cancel(it) }
        inFlight = null
    }

    private companion object {
        /** 一整段最长这么多字：再长前缀加输出会超出单条序列的位置数。 */
        const val MAX_CHARS = 600
    }
}
