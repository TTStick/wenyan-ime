package com.kingzcheung.xime.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 温言引擎的线协议：一行一个 JSON 对象，双向。
 * 协议定义在 engine/src/engine.h 里，这里只覆盖 App 用得到的部分。
 */
object EngineProtocol {
    /** 请求。op 缺省是 run；cancel 只需 id。 */
    @Serializable
    data class Request(
        val id: Long,
        val op: String = "run",
        val task: String = "",
        val style: String = "",
        val text: String = "",
        val n: Int? = null,
        val strength: String? = null,
        val action: String? = null,
        @kotlinx.serialization.SerialName("max_tokens") val maxTokens: Int? = null,
        val temperature: Float? = null,
        val mask: Boolean? = null,
    )

    @Serializable
    data class StyleReflection(
        val id: Long = 0,
        // encodeDefaults = false 会把带默认值的字段省掉——op 被省掉，引擎就当成了 run。
        // 这个字段必须显式写上。
        @kotlinx.serialization.EncodeDefault val op: String = "load_style",
        val card: StyleCard? = null,
    )

    /** 整份风格卡同步：引擎会把不在列表里的卡删掉。 */
    @Serializable
    data class StyleSync(
        val id: Long = 0,
        @kotlinx.serialization.EncodeDefault val op: String = "set_styles",
        val cards: List<StyleCard> = emptyList(),
    )

    @Serializable
    data class Item(
        val text: String = "",
        val unsafe: Boolean = false,
        val banned: Boolean = false,
        val copied: Boolean = false,
        val unchanged: Boolean = false,
        val stop: String = "",
    )

    @Serializable
    data class Usage(
        @kotlinx.serialization.SerialName("prompt_tokens") val promptTokens: Int = 0,
        @kotlinx.serialization.SerialName("generated_tokens") val generatedTokens: Int = 0,
        @kotlinx.serialization.SerialName("prefill_ms") val prefillMs: Double = 0.0,
        @kotlinx.serialization.SerialName("decode_ms") val decodeMs: Double = 0.0,
        @kotlinx.serialization.SerialName("total_ms") val totalMs: Double = 0.0,
        val samples: Int = 0,
    )

    /** 事件：meta / delta / done / error / pong / stats / style_loaded。 */
    @Serializable
    data class Event(
        val type: String = "",
        val id: Long = 0,
        val message: String? = null,
        val task: String? = null,
        val style: String? = null,
        val text: String? = null,
        val alt: Int = 0,
        val items: List<Item> = emptyList(),
        val usage: Usage? = null,
        val cancelled: Boolean = false,
        @kotlinx.serialization.SerialName("prefix_tokens") val prefixTokens: Int = 0,
        @kotlinx.serialization.SerialName("protected_spans") val protectedSpans: Int = 0,
        val styles: List<String> = emptyList(),
    )

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    fun encode(request: Request): String = json.encodeToString(Request.serializer(), request)

    fun encodeStyle(card: StyleCard): String =
        json.encodeToString(StyleReflection.serializer(), StyleReflection(card = card))

    fun encodeStyles(cards: List<StyleCard>): String =
        json.encodeToString(StyleSync.serializer(), StyleSync(cards = cards))

    /** 单张卡的 JSON（写进 styles 目录给引擎启动时载入）。 */
    fun cardJson(card: StyleCard): String =
        json.encodeToString(StyleCard.serializer(), card)

    fun decodeEvent(line: String): Event? = runCatching {
        json.decodeFromString(Event.serializer(), line)
    }.getOrNull()
}
