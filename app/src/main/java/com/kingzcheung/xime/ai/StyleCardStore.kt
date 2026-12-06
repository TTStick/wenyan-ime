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

    /**
     * 内置风格卡：不再写在 Kotlin 里，直接读打进 assets 的 engine/styles 下的 json。
     * 单一来源，改引擎侧那份就等于改这里，两边不会漂。
     */
    fun defaults(context: Context): List<StyleCard> {
        val cards = runCatching {
            context.assets.list("wenyan").orEmpty()
                .filter { it.endsWith(".json") }
                .sorted()
                .mapNotNull { name ->
                    context.assets.open("wenyan/$name").bufferedReader(Charsets.UTF_8).use { reader ->
                        runCatching {
                            json.decodeFromString(StyleCard.serializer(), reader.readText())
                        }.getOrNull()
                    }
                }
        }.getOrDefault(emptyList())
        if (cards.isNotEmpty()) {
            return cards
        }
        // assets 没打进来（比如没编引擎那份目录）：留一张最小的，别让输入法坏掉。
        return listOf(StyleCard(id = "wenrou", name = "温软", description = "说话轻轻的，真心关心对方"))
    }

    fun load(context: Context): List<StyleCard> {
        val raw = SettingsPreferences.getPrefsPublic(context).getString(KEY_CARDS, null)
        if (raw.isNullOrBlank()) {
            return defaults(context)
        }
        return runCatching { json.decodeFromString(listSerializer, raw) }
            .getOrElse { defaults(context) }
            .ifEmpty { defaults(context) }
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
