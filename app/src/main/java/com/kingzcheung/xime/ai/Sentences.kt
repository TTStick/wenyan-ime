package com.kingzcheung.xime.ai

/**
 * 句子的边界。建议条、整句替换、抄写示例的判断都要用，放一处免得各写一份、行为慢慢分叉。
 */
object Sentences {
    /** 句末标点（含换行）。 */
    val ENDS: Set<Char> = setOf('。', '！', '？', '!', '?', '～', '~', '…', '\n')

    /** 句子内部的分句停顿。 */
    private val CLAUSE_BREAKS: Set<Char> = ENDS + setOf('，', ',', '；', ';', '：', ':')

    /** 第一个分句：「先不着急，我们慢慢想」→「先不着急」。 */
    fun firstClause(text: String): String = text.takeWhile { it !in CLAUSE_BREAKS }.trim()

    /**
     * 光标前最后一句的起点（在原字符串里的下标）。
     * 结尾的句末标点算这一句的，比如「你好。今天累。」最后一句从「今」开始。
     */
    fun lastStart(text: String): Int {
        val t = text.trimEnd()
        if (t.isEmpty()) return 0
        var end = t.length
        while (end > 0 && t[end - 1] in ENDS) end--
        val head = t.substring(0, end)
        return head.indexOfLast { it in ENDS } + 1
    }

    /** 最后一句（含结尾的句末标点）。 */
    fun last(text: String): String {
        val t = text.trimEnd()
        if (t.isEmpty()) return ""
        return t.substring(lastStart(t))
    }
}
