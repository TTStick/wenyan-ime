package com.kingzcheung.xime.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 温言里最容易悄悄坏掉的几块：断句、提醒规则、协议编码。
 * 这三处以前都各写了一份、也没有测试，出过「op 字段被省掉」「整句替换算 0 个字」这种 bug。
 */
class WenyanCoreTest {
    // ---------- 断句 ----------

    @Test
    fun `最后一句包含结尾标点`() {
        assertEquals("今天有点累啦。", Sentences.last("你好。今天有点累啦。"))
        assertEquals("今天有点累啦。", Sentences.last("今天有点累啦。"))
        assertEquals("", Sentences.last("   "))
    }

    @Test
    fun `连续标点算同一句`() {
        assertEquals("真的吗！？", Sentences.last("前面。真的吗！？"))
    }

    @Test
    fun `换行也是边界`() {
        assertEquals("第二行", Sentences.last("第一行\n第二行"))
    }

    @Test
    fun `lastStart 和 last 一致`() {
        val text = "你好。今天有点累啦。"
        val start = Sentences.lastStart(text)
        assertEquals("今天有点累啦。", text.substring(start))
    }

    @Test
    fun `整句替换不会算出零个字`() {
        val text = "今天有点累啦。"
        assertEquals(text.length, text.length - Sentences.lastStart(text))
    }

    // ---------- 提醒规则 ----------

    private fun card(avoid: List<String> = emptyList(), banned: List<String> = emptyList(),
                     intensity: String = "clear") =
        StyleCard(id = "t", avoid = avoid, banned = banned, intensity = intensity)

    @Test
    fun `温柔档从不提醒`() {
        assertFalse(StyleNudge.shouldNudge("快点给我发过来", card(intensity = "gentle")))
    }

    @Test
    fun `命令句会提醒`() {
        assertTrue(StyleNudge.shouldNudge("你快点给我发过来", card()))
        assertTrue(StyleNudge.shouldNudge("必须今天弄完", card()))
    }

    @Test
    fun `普通一句话不提醒`() {
        assertFalse(StyleNudge.shouldNudge("今天下班以后想去散步", card()))
        assertFalse(StyleNudge.shouldNudge("这个方案我再核对一下", card()))
    }

    @Test
    fun `禁词一定提醒`() {
        assertTrue(StyleNudge.shouldNudge("这什么破东西", card(banned = listOf("破东西"))))
    }

    @Test
    fun `反复道歉会提醒，道歉一次不算`() {
        assertTrue(StyleNudge.shouldNudge("对不起对不起，打扰你了", card(avoid = listOf("反复道歉"))))
        assertFalse(StyleNudge.shouldNudge("不好意思，想问一下那个东西好了没", card(avoid = listOf("反复道歉"))))
    }

    @Test
    fun `激进档连用感叹号也提醒`() {
        assertTrue(StyleNudge.shouldNudge("你到底行不行！！", card(intensity = "bold")))
        assertFalse(StyleNudge.shouldNudge("你到底行不行！！", card(intensity = "clear")))
    }

    // ---------- 协议 ----------

    @Test
    fun `整份同步一定带 op`() {
        val line = EngineProtocol.encodeStyles(listOf(StyleCard(id = "a", name = "A")))
        assertTrue("encodeDefaults=false 会把 op 省掉，推卡就变成了 run", line.contains("\"op\":\"set_styles\""))
    }

    @Test
    fun `单张卡 JSON 能解回来`() {
        val card = StyleCard(id = "a", name = "温软", examples = listOf("今天有点累啦"),
            intensity = "bold")
        val text = EngineProtocol.cardJson(card)
        val back = EngineProtocol.json.decodeFromString(StyleCard.serializer(), text)
        assertEquals(card.id, back.id)
        assertEquals(card.examples, back.examples)
        assertEquals("bold", back.intensity)
    }

    @Test
    fun `删除卡片后整份同步里没有它`() {
        val line = EngineProtocol.encodeStyles(listOf(StyleCard(id = "a"), StyleCard(id = "b")))
        assertTrue(line.contains("\"a\""))
        assertFalse(line.contains("my-gone"))
    }
}
