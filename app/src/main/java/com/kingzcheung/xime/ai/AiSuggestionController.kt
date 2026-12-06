package com.kingzcheung.xime.ai

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import android.os.Handler
import android.os.Looper
import com.kingzcheung.xime.ai.EngineProtocol.Item

/**
 * 键盘上方的 AI 建议条的状态。
 * kind 只用来决定条的标题和点按后的行为：联想是接着写，改写是替换刚打的这句。
 */
data class AiSuggestionState(
    val visible: Boolean = false,
    val kind: Kind = Kind.None,
    val items: List<AiSuggestion> = emptyList(),
    val loading: Boolean = false,
) {
    enum class Kind { None, Predict, Rewrite }

    data class AiSuggestion(val text: String, val unsafe: Boolean = false)
}

/**
 * 建议条的控制器：上屏后停顿一下要联想，句末标点后要改写建议。
 * 请求代际号防止迟到的结果覆盖新的。
 */
class AiSuggestionController(
    private val cards: () -> StyleCard,
    private val client: () -> AiEngineClient?,
) {
    private val main = Handler(Looper.getMainLooper())
    private val _state = mutableStateOf(AiSuggestionState())
    private var seq = 0L
    private var inFlight: Long? = null

    fun state(): State<AiSuggestionState> = _state

    /** 用户在打字：收起建议，取消在途请求。 */
    fun onUserTyping() {
        if (!_state.value.visible && inFlight == null) return
        cancelInFlight()
        main.removeCallbacksAndMessages(null)
        _state.value = AiSuggestionState()
    }

    /** 刚上屏了一段文字。context 是光标前的整段上下文（越短越好，几十字足够）。 */
    fun onCommit(context: String) {
        if (context.isBlank()) return
        cancelInFlight()
        main.removeCallbacksAndMessages(null)
        val trimmed = context.takeLast(CONTEXT_CHARS)
        val sentenceEnd = trimmed.lastOrNull() in SENTENCE_ENDS
        main.postDelayed({ request(trimmed, rewrite = sentenceEnd) }, if (sentenceEnd) REWRITE_DELAY_MS else PREDICT_DELAY_MS)
    }

    fun dismiss() {
        cancelInFlight()
        main.removeCallbacksAndMessages(null)
        _state.value = AiSuggestionState()
    }

    private fun request(context: String, rewrite: Boolean) {
        val engine = client() ?: run {
            android.util.Log.d("WenyanAI", "建议跳过：引擎没连接")
            return
        }
        val card = cards()
        android.util.Log.d("WenyanAI", "建议请求 ${if (rewrite) "rewrite" else "predict"} style=${card.id} text=${context.takeLast(12)}")
        val mySeq = ++seq
        _state.value = AiSuggestionState(visible = true, kind = if (rewrite) AiSuggestionState.Kind.Rewrite else AiSuggestionState.Kind.Predict, loading = true)
        val task = if (rewrite) "rewrite_last" else "predict"
        inFlight = engine.run(
            task = task,
            style = card.id,
            text = context,
            n = if (rewrite) 2 else 3,
            maxTokens = if (rewrite) 32 else 10,
            callback = object : AiEngineClient.Callback {
                override fun onDone(items: List<Item>, usage: EngineProtocol.Usage?) {
                    if (mySeq != seq) return
                    inFlight = null
                    // 照抄示例、"改了跟没改一样"、以及弄丢了数字/时间的（unsafe）都不摆出来：
                    // 宁可这次没有建议，也不能给一个把 18:30 说成三点的候选。
                    val usable = items.filter {
                        !it.banned && !it.copied && !it.unchanged && !it.unsafe && it.text.isNotBlank()
                    }
                        .map { AiSuggestionState.AiSuggestion(it.text, it.unsafe) }
                    android.util.Log.d("WenyanAI", "建议回来 ${items.size} 条，可用 ${usable.size} 条：${usable.joinToString(" / ") { it.text }}")
                    _state.value = AiSuggestionState(
                        visible = usable.isNotEmpty(),
                        kind = if (rewrite) AiSuggestionState.Kind.Rewrite else AiSuggestionState.Kind.Predict,
                        items = usable,
                    )
                }

                override fun onError(message: String) {
                    if (mySeq != seq) return
                    inFlight = null
                    _state.value = AiSuggestionState()
                }
            },
        )
    }

    private fun cancelInFlight() {
        inFlight?.let { client()?.cancel(it) }
        inFlight = null
    }

    internal companion object {
        /** 排查用：打印键盘上报的可触摸范围。平时关掉。 */
        const val debugTouch = false
        const val CONTEXT_CHARS = 40
        const val PREDICT_DELAY_MS = 350L
        const val REWRITE_DELAY_MS = 600L
        val SENTENCE_ENDS = setOf('。', '！', '？', '!', '?', '～', '~', '…')
    }
}
