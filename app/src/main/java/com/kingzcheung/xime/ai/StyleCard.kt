package com.kingzcheung.xime.ai

import kotlinx.serialization.Serializable

/**
 * 一张风格卡："我想怎么说话"。
 * 字段与 engine/src/style.h、docs/01-产品构想.md 里的一致；引擎按同一份 JSON 解析。
 */
@Serializable
data class StyleCard(
    val id: String,
    val name: String = "",
    val description: String = "",
    /** 她自己喜欢的说法，联想和补全会照着这个语气往下写。 */
    val examples: List<String> = emptyList(),
    /** 改写示例（原句 → 想说的样子）。 */
    val pairs: List<ExamplePair> = emptyList(),
    val prefer: List<String> = emptyList(),
    val avoid: List<String> = emptyList(),
    /** 绝对不能出现的词。 */
    val banned: List<String> = emptyList(),
    /**
     * 改变力度：gentle 只轻轻托一下；clear 该提醒的时候提醒；bold 大胆带着你往这个风格走。
     * 对应引擎请求里的 strength（light / medium / strong）。
     */
    val intensity: String = "clear",
    /** 用户采纳过的改写：「原来是这么说的 → 后来这么说了」。慢慢变成它模仿的对象。 */
    val learned: List<ExamplePair> = emptyList(),
    val dials: Dials = Dials(),
    val addressing: Addressing = Addressing(),
) {
    @Serializable
    data class ExamplePair(val from: String = "", val to: String = "")

    @Serializable
    data class Dials(
        /** 温柔度，0 到 1。 */
        val gentle: Float = 0.6f,
        val formal: Float = 0.3f,
        val intimate: Float = 0.5f,
        val lively: Float = 0.5f,
        /** 语气词密度。 */
        val particles: Float = 0.5f,
        val emoji: Float = 0.2f,
        /** short | medium | long */
        val length: String = "medium",
    )

    @Serializable
    data class Addressing(
        val self: String = "我",
        val partner: String = "",
        val others: List<Person> = emptyList(),
    )

    @Serializable
    data class Person(val name: String = "", val pronoun: String = "")
}
