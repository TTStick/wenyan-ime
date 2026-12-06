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
    enum class Kind { None, Predict, Rewrite, Nudge, Praise }

    data class AiSuggestion(val text: String, val unsafe: Boolean = false)
}

/**
 * 建议条的控制器：上屏后停顿一下要联想，句末标点后要改写建议。
 * 请求代际号防止迟到的结果覆盖新的。
 */
class AiSuggestionController(
    private val cards: () -> StyleCard,
    private val client: () -> AiEngineClient?,
    /** 提醒出现时告诉外面一声（记录成长数据用）。 */
    private val onNudgeShown: () -> Unit = {},
) {
    private val main = Handler(Looper.getMainLooper())
    private val _state = mutableStateOf(AiSuggestionState())
    private var seq = 0L
    private var inFlight: Long? = null

    // 提醒的节流：同一句不重复提醒，短时间内不连着提醒，被忽略两次就安静十分钟。
    private var lastNudgeText: String? = null
    private var lastNudgeAt = 0L
    private var ignoredNudges = 0
    private var quietUntil = 0L
    private var acceptedPending = false
    private var lastPraiseAt = 0L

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
        val sentence = Sentences.last(trimmed)
        // 她用了自己以前采纳过的说法：轻轻肯定一下，比一直纠错有用。
        if (maybePraise(sentence)) return
        // 这句话明显不像她？先给「要不要这样说」，比接着联想有用。
        // 但要节流：同一句不重复提醒、两分钟内不连着提醒、被忽略两次就安静一段时间。
        val now = System.currentTimeMillis()
        if (StyleNudge.shouldNudge(sentence, cards()) &&
            now >= quietUntil && sentence != lastNudgeText && now - lastNudgeAt > NUDGE_GAP_MS
        ) {
            lastNudgeText = sentence
            lastNudgeAt = now
            android.util.Log.d("WenyanAI", "偏离风格，提醒一下：${sentence.takeLast(16)}")
            onNudgeShown()
            main.postDelayed({ request(trimmed, rewrite = true, nudge = true) }, NUDGE_DELAY_MS)
            return
        }
        val sentenceEnd = trimmed.lastOrNull() in Sentences.ENDS
        // 改写只改最后一句；联想给整段上下文（写一段话时它才知道主题）。
        val target = if (sentenceEnd) sentence else trimmed
        main.postDelayed({ request(target, rewrite = sentenceEnd) }, if (sentenceEnd) REWRITE_DELAY_MS else PREDICT_DELAY_MS)
    }

    /**
     * 「像你了」：这句话里出现了她自己采纳过的说法（或卡片里的句子）。
     * 十分钟最多一次，出现两秒半就自己收起来，不挡着打字。
     */
    private fun maybePraise(sentence: String): Boolean {
        // 正在算建议时别插队；短的句子也可以肯定（「先不着急」就够了）。
        if (sentence.length < 3 || _state.value.loading) return false
        val now = System.currentTimeMillis()
        if (now - lastPraiseAt < PRAISE_GAP_MS) return false
        val card = cards()
        // 用每个说法的第一个分句去比：「先不着急，我们慢慢想」只认「先不着急」。
        val owned = (card.learned.map { it.to } + card.examples).mapNotNull { phrase ->
            Sentences.firstClause(phrase).takeIf { it.length >= 3 }
        }
        val hit = owned.any { clause -> sentence.contains(clause) }
        if (!hit) return false
        lastPraiseAt = now
        android.util.Log.d("WenyanAI", "像你了：${sentence.takeLast(12)}")
        _state.value = AiSuggestionState(
            visible = true,
            kind = AiSuggestionState.Kind.Praise,
            items = listOf(AiSuggestionState.AiSuggestion("像你了 ✓")),
        )
        main.postDelayed({
            if (_state.value.kind == AiSuggestionState.Kind.Praise) _state.value = AiSuggestionState()
        }, PRAISE_HIDE_MS)
        return true
    }

    /** 用户采纳了建议：把节流计数清掉，下次该提醒还提醒。 */
    fun noteAccepted() {
        acceptedPending = true
        ignoredNudges = 0
        quietUntil = 0
    }

    fun dismiss() {
        // 一次提醒被直接关掉，算一次「不需要」。连续两次就先安静十分钟，别烦人。
        if (_state.value.kind == AiSuggestionState.Kind.Nudge && !acceptedPending) {
            ignoredNudges++
            if (ignoredNudges >= 2) {
                quietUntil = System.currentTimeMillis() + NUDGE_QUIET_MS
                ignoredNudges = 0
                android.util.Log.d("WenyanAI", "提醒被忽略两次，安静十分钟")
            }
        }
        acceptedPending = false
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
                    // 去掉重复（学到的那条和示例撞车很常见）。
                    val mapped = usable.map { AiSuggestionState.AiSuggestion(it.text, it.unsafe) }
                        .distinctBy { it.text }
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
        const val CONTEXT_CHARS = 120
        const val PREDICT_DELAY_MS = 350L
        const val REWRITE_DELAY_MS = 600L
        const val NUDGE_DELAY_MS = 250L
        /** 两次提醒至少隔这么久。 */
        const val NUDGE_GAP_MS = 120_000L
        /** 被忽略两次之后安静这么久。 */
        const val NUDGE_QUIET_MS = 10 * 60_000L
        /** 两次「像你了」至少隔这么久。 */
        const val PRAISE_GAP_MS = 10 * 60_000L
        const val PRAISE_HIDE_MS = 2_500L
    }
}
