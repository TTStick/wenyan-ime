package com.kingzcheung.xime.ai

import android.content.Context
import com.kingzcheung.xime.settings.SettingsPreferences
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * 风格卡存在 kime_settings 里的一个 JSON 字符串中，和引擎的格式完全一致。
 * 第一次打开时写入三张内置的卡。
 */
object StyleCardStore {
    private const val KEY_CARDS = "wenyan_style_cards"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val listSerializer = ListSerializer(StyleCard.serializer())

    /** 内置三张，和 engine/styles 下的示例一一对应。 */
    fun defaults(): List<StyleCard> = listOf(
        StyleCard(
            id = "wenrou",
            name = "温软",
            description = "说话轻轻的，真心关心对方，不着急，偶尔撒一点娇但不过分。",
            examples = listOf(
                "今天有点累啦，我早点睡就好～",
                "你们别担心，我有好好吃饭",
                "这个我可能不太行，要不你帮帮我？",
                "谢谢你告诉我这些，我认真看啦",
                "先不着急，我们慢慢想",
            ),
            pairs = listOf(
                StyleCard.ExamplePair("不行", "这个我可能做不到诶，抱歉啦"),
                StyleCard.ExamplePair("你怎么又这样", "你这样我有点难过，我们能聊聊吗"),
                StyleCard.ExamplePair("好的", "好呀"),
                StyleCard.ExamplePair("我知道了", "我知道啦，谢谢你"),
                // 命令句 → 先说自己的情况，再提出请求。
                StyleCard.ExamplePair("快点给我发过来", "我这边等着用，方便的话现在发我一下好不好？"),
                StyleCard.ExamplePair("这个你必须今天给我", "这个今天能给我吗？我这边有点赶"),
                StyleCard.ExamplePair("你怎么还不回我", "我有点担心，你看到消息回我一下好不好"),
            ),
            prefer = listOf("先接住对方的情绪，再说事情", "多用「我」开头说自己的感受，少指责对方"),
            avoid = listOf("命令句", "反问句", "阴阳怪气"),
            dials = StyleCard.Dials(gentle = 0.8f, formal = 0.2f, intimate = 0.6f, lively = 0.5f,
                particles = 0.6f, emoji = 0.3f, length = "short"),
        ),
        StyleCard(
            id = "zhichang",
            name = "职场·温和专业",
            description = "对同事和合作方说话：清楚、客气、有分寸，把事情说明白，不带情绪。",
            examples = listOf(
                "这个方案我再核对一下，今天下班前给你回复",
                "辛苦啦，文档我看了，有两处小建议放在评论里",
                "不好意思，周三下午我有个会，换个时间可以吗？",
                "这处改动我理解你的考虑，不过有个风险想先确认一下",
            ),
            pairs = listOf(
                StyleCard.ExamplePair("这不对", "这里好像有点问题，方便的时候我们对一下？"),
                StyleCard.ExamplePair("快点给我", "麻烦今天之内发我一下，我这边等着用"),
            ),
            prefer = listOf("先把结论说清楚，再补一句理由", "提出请求时给对方留出拒绝的余地"),
            avoid = listOf("撒娇", "过多语气词", "表情和颜文字"),
            dials = StyleCard.Dials(gentle = 0.6f, formal = 0.7f, intimate = 0.1f, lively = 0.3f,
                particles = 0.2f, emoji = 0f, length = "medium"),
            addressing = StyleCard.Addressing(self = "我", partner = "你"),
        ),
        StyleCard(
            id = "jianding",
            name = "温柔而坚定",
            description = "立场要说清楚，语气放软。不反复道歉，不含糊其辞，也不讨好。",
            examples = listOf(
                "我理解你的想法，不过这件事我还是想按我们说好的来",
                "这次我不能帮这个忙，希望你别介意",
                "我需要一点时间想一想，晚点回你可以吗",
                "这对我挺重要的，希望你认真考虑一下",
            ),
            pairs = listOf(
                StyleCard.ExamplePair(
                    "对不起对不起真的不好意思打扰你了，就是想问一下那个东西好了没",
                    "想问一下那个东西好了没？不着急，你方便的时候告诉我就好",
                ),
                StyleCard.ExamplePair("算了算了随便你吧", "我还是希望你能告诉我，这对我挺重要的"),
                // 立场不放软，但把「你必须」换成说清楚原因 + 明确的请求。
                StyleCard.ExamplePair("这个你必须今天给我", "这个我今天就要用，麻烦你在下班前给我"),
                StyleCard.ExamplePair("快点", "麻烦尽快一下，我这边在等"),
            ),
            prefer = listOf("把想说的话直接说出来，再配上温和的语气", "拒绝的时候说清楚原因，不用一直道歉"),
            avoid = listOf("反复道歉", "讨好", "含糊其辞"),
            dials = StyleCard.Dials(gentle = 0.6f, formal = 0.4f, intimate = 0.3f, lively = 0.3f,
                particles = 0.3f, emoji = 0f, length = "medium"),
        ),
    )

    fun load(context: Context): List<StyleCard> {
        val raw = SettingsPreferences.getPrefsPublic(context).getString(KEY_CARDS, null)
        if (raw.isNullOrBlank()) {
            return defaults()
        }
        return runCatching { json.decodeFromString(listSerializer, raw) }
            .getOrElse { defaults() }
            .ifEmpty { defaults() }
    }

    fun save(context: Context, cards: List<StyleCard>) {
        val raw = json.encodeToString(listSerializer, cards)
        SettingsPreferences.getPrefsPublic(context).edit().putString(KEY_CARDS, raw).apply()
    }

    /** 当前选中的风格卡 id；没有记录时用第一张。 */
    fun selectedId(context: Context): String {
        val cards = load(context)
        val saved = SettingsPreferences.getPrefsPublic(context).getString(KEY_SELECTED, null)
        return if (saved != null && cards.any { it.id == saved }) saved else cards.first().id
    }

    fun select(context: Context, id: String) {
        SettingsPreferences.getPrefsPublic(context).edit().putString(KEY_SELECTED, id).apply()
    }

    fun selected(context: Context): StyleCard {
        val cards = load(context)
        val id = selectedId(context)
        return cards.firstOrNull { it.id == id } ?: cards.first()
    }

    private const val KEY_SELECTED = "wenyan_selected_style"
    private const val KEY_LEARNED_PENDING = "wenyan_learned_pending"

    /** 新增或替换一张卡（按 id 匹配）。 */
    fun upsert(context: Context, card: StyleCard) {
        val cards = load(context).toMutableList()
        val index = cards.indexOfFirst { it.id == card.id }
        if (index >= 0) cards[index] = card else cards.add(card)
        save(context, cards)
    }

    /** 删掉一张卡；只剩一张时不允许删。返回是否删掉了。 */
    fun delete(context: Context, id: String): Boolean {
        val cards = load(context).toMutableList()
        if (cards.size <= 1) return false
        if (!cards.removeAll { it.id == id }) return false
        save(context, cards)
        if (selectedId(context) == id) select(context, cards.first().id)
        return true
    }

    /** 记一条采纳的改写（同一句子只留最新的一条），最多 20 条。 */
    fun learnPair(context: Context, cardId: String, from: String, to: String) {
        val a = from.trim()
        val b = to.trim()
        if (a.isEmpty() || b.isEmpty() || a == b) return
        val cards = load(context).toMutableList()
        val index = cards.indexOfFirst { it.id == cardId }
        if (index < 0) return
        val card = cards[index]
        val learned = (card.learned.filterNot { it.from == a } + StyleCard.ExamplePair(a, b)).takeLast(20)
        cards[index] = card.copy(learned = learned)
        save(context, cards)
        bumpLearned(context)
    }

    /** 清掉学到的说法。 */
    fun clearLearned(context: Context, cardId: String) {
        val cards = load(context).toMutableList()
        val index = cards.indexOfFirst { it.id == cardId }
        if (index < 0) return
        cards[index] = cards[index].copy(learned = emptyList())
        save(context, cards)
    }

    /** 距上次同步学到的说法，又积累了几条。 */
    fun learnedSinceSync(context: Context): Int =
        SettingsPreferences.getPrefsPublic(context).getInt(KEY_LEARNED_PENDING, 0)

    fun markLearnedSynced(context: Context) {
        SettingsPreferences.getPrefsPublic(context).edit().putInt(KEY_LEARNED_PENDING, 0).apply()
    }

    private fun bumpLearned(context: Context) {
        val n = learnedSinceSync(context) + 1
        SettingsPreferences.getPrefsPublic(context).edit().putInt(KEY_LEARNED_PENDING, n).apply()
    }

    /** 新卡：id 稳定可读，不会和内置的撞。 */
    fun newCard(): StyleCard {
        val id = "my-" + System.currentTimeMillis().toString(36)
        return StyleCard(id = id, name = "我的风格", description = "说说你希望自己说出来的样子")
    }
}
