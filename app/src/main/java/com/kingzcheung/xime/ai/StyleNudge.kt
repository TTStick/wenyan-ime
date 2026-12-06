package com.kingzcheung.xime.ai

/**
 * 风格偏离检测：不看模型，用几条规则就能看出这句话「不像她」。
 *
 * 命中以后建议条不再做联想，而是直接给「要不要这样说」——这就是潜移默化里
 * 「提醒」的那一半：不是等她主动点润色，而是在她说得有点硬的时候轻轻托一下。
 */
object StyleNudge {
    /** 明显强硬的说法，任何力度都提醒。 */
    private val blunt = listOf("给我", "快点", "赶紧", "必须", "马上", "立刻", "凭什么", "闭嘴", "少废话", "别废话")

    /** 明显的负面/敷衍。 */
    private val negative = listOf("烦死了", "真烦", "受不了", "无语", "呵呵", "随便你", "你开心就好", "行吧")

    /** 连续道歉。 */
    private val apology = Regex("(对不起|不好意思|抱歉)[^。！？]{0,20}(对不起|不好意思|抱歉)")

    /** 「不要这样」里比较常见的几条，按关键词判断。 */
    private val avoidRules: Map<String, List<String>> = mapOf(
        "命令句" to blunt,
        "阴阳怪气" to listOf("呵呵", "随便你", "你开心就好", "行吧"),
        "反复道歉" to listOf("对不起", "不好意思", "抱歉"),
        "讨好" to listOf("都行", "都可以", "都听你的", "不好意思打扰"),
        "过度客气" to listOf("麻烦您", "打扰您"),
    )

    /**
     * 这句话要不要提醒。
     * gentle 从不提醒；clear 只在明显偏离时提醒；bold 连强烈的情绪词也提醒。
     */
    fun shouldNudge(text: String, card: StyleCard): Boolean {
        val s = text.trim()
        if (s.isEmpty()) return false
        if (card.intensity == "gentle") return false

        // 禁词永远提醒。
        if (card.banned.any { it.isNotBlank() && s.contains(it) }) return true

        // 卡里写了「不要这样」的条目，按常见说法判断。
        for (avoid in card.avoid) {
            val words = avoidRules[avoid] ?: continue
            // 「反复道歉」这种要看是不是真的重复了，只出现一次不算。
            if (avoid == "反复道歉") {
                if (apology.containsMatchIn(s)) return true
                continue
            }
            if (words.any { s.contains(it) }) return true
        }

        if (blunt.any { s.contains(it) }) return true
        if (negative.any { s.contains(it) }) return true
        if (apology.containsMatchIn(s)) return true

        if (card.intensity == "bold") {
            // 连用感叹号也算「在气头上」。
            if (s.count { it == '!' || it == '！' } >= 2) return true
        }
        return false
    }
}
