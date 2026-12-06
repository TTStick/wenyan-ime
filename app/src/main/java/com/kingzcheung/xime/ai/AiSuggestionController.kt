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
    enum class Kind { None, Predict, Rewrite, Nudge }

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
        // 这句话明显不像她？先给「要不要这样说」，比接着联想有用。
        if (StyleNudge.shouldNudge(lastSentence(trimmed), cards())) {
            android.util.Log.d("WenyanAI", "偏离风格，提醒一下：${trimmed.takeLast(16)}")
            main.postDelayed({ request(trimmed, rewrite = true, nudge = true) }, NUDGE_DELAY_MS)
            return
        }
        val sentenceEnd = trimmed.lastOrNull() in SENTENCE_ENDS
        main.postDelayed({ request(trimmed, rewrite = sentenceEnd) }, if (sentenceEnd) REWRITE_DELAY_MS else PREDICT_DELAY_MS)
    }

    /** 光标前最后一句（含结尾标点），提醒时判断的是这一句。 */
    private fun lastSentence(text: String): String {
        val t = text.trimEnd()
        var end = t.length
        while (end > 0 && t[end - 1] in SENTENCE_ENDS) end--
        val head = t.substring(0, end)
        val start = head.indexOfLast { it in SENTENCE_ENDS } + 1
        return t.substring(start)
    }

    fun dismiss() {
        cancelInFlight()
        main.removeCallbacksAndMessages(null)
        _state.value = AiSuggestionState()
    }

    private fun request(context: String, rewrite: Boolean, nudge: Boolean = false) {
        val engine = client() ?: run {
            android.util.Log.d("WenyanAI", "建议跳过：引擎没连接")
            return
        }
        val card = cards()
        // 力度：温和只轻轻托一下，明显按需提醒，激进就大胆带着走。
        val strength = when (card.intensity) {
            "gentle" -> "light"
            "bold" -> "strong"
            else -> "medium"
        }
        val bold = card.intensity == "bold"
        android.util.Log.d("WenyanAI", "建议请求 ${if (rewrite) "rewrite" else "predict"} style=${card.id} " +
            "强度=$strength${if (nudge) "（提醒）" else ""} text=${context.takeLast(12)}")
        val mySeq = ++seq
        val kind = when {
            nudge -> AiSuggestionState.Kind.Nudge
            rewrite -> AiSuggestionState.Kind.Rewrite
            else -> AiSuggestionState.Kind.Predict
        }
        _state.value = AiSuggestionState(visible = true, kind = kind, loading = true)
        val task = if (rewrite) "rewrite_last" else "predict"
        inFlight = engine.run(
            task = task,
            style = card.id,
            text = context,
            n = if (rewrite) (if (bold) 3 else 2) else 3,
            strength = strength,
            maxTokens = if (rewrite) (if (bold) 48 else 32) else (if (bold) 16 else 10),
            callback = object : AiEngineClient.Callback {
                override fun onDone(items: List<Item>, usage: EngineProtocol.Usage?) {
                    if (mySeq != seq) return
                    inFlight = null
                    // 照抄示例、"改了跟没改一样"、以及弄丢了数字/时间的（unsafe）都不摆出来：
                    // 宁可这次没有建议，也不能给一个把 18:30 说成三点的候选。
                    var usable = items.filter {
                        !it.banned && !it.copied && !it.unchanged && !it.unsafe && it.text.isNotBlank()
                    }
                    // 有像样的候选时，把「呀」「～」这种一个字的丢掉，别占着位置。
                    if (usable.any { it.text.length >= 3 }) {
                        usable = usable.filter { it.text.length >= 2 }
                    }
                    val mapped = usable.map { AiSuggestionState.AiSuggestion(it.text, it.unsafe) }
                    android.util.Log.d("WenyanAI", "建议回来 ${items.size} 条，可用 ${mapped.size} 条：${mapped.joinToString(" / ") { it.text }}")
                    _state.value = AiSuggestionState(
                        visible = mapped.isNotEmpty(),
                        kind = kind,
                        items = mapped,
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
        const val NUDGE_DELAY_MS = 250L
        val SENTENCE_ENDS = setOf('。', '！', '？', '!', '?', '～', '~', '…')
    }
}
