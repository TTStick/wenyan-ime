package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.ai.StyleCard
import com.kingzcheung.xime.ai.StyleCardStore
import com.kingzcheung.xime.ai.WenyanEngine

/**
 * 风格卡编辑页：把「我想怎么说话」写成几张纸片，引擎照着这些提示词写建议。
 *
 * 每改一次保存，就把整张卡推给引擎（同 id 替换，引擎会丢掉这张卡的提示词缓存，
 * 下次用到时重新算一遍前缀）。
 */
@Composable
fun WenyanStyleEditorContent(cardId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val existing = remember(cardId) {
        StyleCardStore.load(context).firstOrNull { it.id == cardId } ?: StyleCardStore.newCard()
    }
    val isNew = remember(cardId) { StyleCardStore.load(context).none { it.id == cardId } }

    var name by rememberSaveable { mutableStateOf(existing.name) }
    var description by rememberSaveable { mutableStateOf(existing.description) }
    var examples by rememberSaveable { mutableStateOf(existing.examples.joinToString("\n")) }
    var prefer by rememberSaveable { mutableStateOf(existing.prefer.joinToString("\n")) }
    var avoid by rememberSaveable { mutableStateOf(existing.avoid.joinToString("\n")) }
    var banned by rememberSaveable { mutableStateOf(existing.banned.joinToString("\n")) }
    var self by rememberSaveable { mutableStateOf(existing.addressing.self) }
    var partner by rememberSaveable { mutableStateOf(existing.addressing.partner) }
    var length by rememberSaveable { mutableStateOf(existing.dials.length) }
    var intensity by rememberSaveable { mutableStateOf(existing.intensity) }
    var pairs by remember { mutableStateOf(existing.pairs) }

    var gentle by rememberSaveable { mutableStateOf(existing.dials.gentle) }
    var formal by rememberSaveable { mutableStateOf(existing.dials.formal) }
    var intimate by rememberSaveable { mutableStateOf(existing.dials.intimate) }
    var lively by rememberSaveable { mutableStateOf(existing.dials.lively) }
    var particles by rememberSaveable { mutableStateOf(existing.dials.particles) }
    var emoji by rememberSaveable { mutableStateOf(existing.dials.emoji) }

    fun lines(text: String): List<String> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    fun build(): StyleCard = existing.copy(
        name = name.trim().ifEmpty { "我的风格" },
        description = description.trim(),
        examples = lines(examples).take(12),
        pairs = pairs.filter { it.from.isNotBlank() && it.to.isNotBlank() }.take(12),
        prefer = lines(prefer),
        avoid = lines(avoid),
        banned = lines(banned),
        intensity = intensity,
        dials = existing.dials.copy(
            gentle = gentle, formal = formal, intimate = intimate,
            lively = lively, particles = particles, emoji = emoji, length = length,
        ),
        addressing = existing.addressing.copy(self = self.trim(), partner = partner.trim()),
    )

    fun save() {
        val card = build()
        StyleCardStore.upsert(context, card)
        if (isNew) StyleCardStore.select(context, card.id)
        WenyanEngine.syncStyles(context)
        WenyanEngine.client(context)?.warmup(card.id)
        onBack()
    }

    KeyboardSettingsScaffold(
        title = if (isNew) "新建风格卡" else "编辑风格卡",
        onBack = onBack,
        preview = false,
        actions = { TextButton(onClick = { save() }) { Text("保存") } },
    ) { modifier ->
        LazyColumn(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名字") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("你想怎么说") },
                    placeholder = { Text("例如：轻轻的，先照顾对方的感受，不着急") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    value = examples,
                    onValueChange = { examples = it },
                    label = { Text("听起来像我的句子（一行一句）") },
                    placeholder = { Text("今天有点累啦，我早点睡就好～\n你们别担心，我有好好吃饭") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Text("改写示例：把一句硬邦邦的话改成你的说法", style = MaterialTheme.typography.titleSmall)
            }
            items(pairs.size) { index ->
                val pair = pairs[index]
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = pair.from,
                        onValueChange = { value ->
                            pairs = pairs.toMutableList().also { list -> list[index] = pair.copy(from = value) }
                        },
                        label = { Text("原句") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = pair.to,
                        onValueChange = { value ->
                            pairs = pairs.toMutableList().also { list -> list[index] = pair.copy(to = value) }
                        },
                        label = { Text("改成") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { pairs = pairs.toMutableList().also { list -> list.removeAt(index) } }) {
                        Text("删掉这一组")
                    }
                }
            }
            item {
                TextButton(onClick = { pairs = pairs + StyleCard.ExamplePair() }) { Text("加一组") }
            }
            item {
                OutlinedTextField(
                    value = prefer,
                    onValueChange = { prefer = it },
                    label = { Text("希望你注意的事（一行一条）") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    value = avoid,
                    onValueChange = { avoid = it },
                    label = { Text("不太想要的（一行一条）") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    value = banned,
                    onValueChange = { banned = it },
                    label = { Text("绝对不出现的词（一行一个）") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Text("改变力度", style = MaterialTheme.typography.titleSmall)
                Text(
                    "温和：只换语气词，不动你的话。明显：该提醒的时候提醒。激进：大胆换成她想说的样子。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("gentle" to "温和", "clear" to "明显", "bold" to "激进").forEach { (value, label) ->
                        FilterChip(
                            selected = intensity == value,
                            onClick = { intensity = value },
                            label = { Text(label) },
                        )
                    }
                }
            }
            item {
                Text("语气刻度", style = MaterialTheme.typography.titleSmall)
            }
            item { DialSlider("温柔", gentle) { gentle = it } }
            item { DialSlider("正式", formal) { formal = it } }
            item { DialSlider("亲近", intimate) { intimate = it } }
            item { DialSlider("活泼", lively) { lively = it } }
            item { DialSlider("语气词", particles) { particles = it } }
            item { DialSlider("表情和颜文字", emoji) { emoji = it } }
            item {
                Text("句子长短", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("short" to "短", "medium" to "中", "long" to "长").forEach { (value, label) ->
                        FilterChip(
                            selected = length == value,
                            onClick = { length = value },
                            label = { Text(label) },
                        )
                    }
                }
            }
            item {
                Text("称呼", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = self,
                        onValueChange = { self = it },
                        label = { Text("自称") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = partner,
                        onValueChange = { partner = it },
                        label = { Text("称呼对方") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (!isNew && existing.learned.isNotEmpty()) {
                item {
                    Text("温言学到过的说法（${existing.learned.size} 条）", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "你每次采纳改写，它都会记下来，慢慢更像你自己的说法。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(existing.learned.size) { index ->
                    val pair = existing.learned[index]
                    Text(pair.from, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("→ ${pair.to}", style = MaterialTheme.typography.bodyMedium)
                }
                item {
                    TextButton(onClick = {
                        StyleCardStore.clearLearned(context, existing.id)
                        onBack()
                    }) { Text("忘掉这些", color = MaterialTheme.colorScheme.error) }
                }
            }
            if (!isNew && StyleCardStore.load(context).size > 1) {
                item {
                    TextButton(onClick = {
                        StyleCardStore.delete(context, existing.id)
                        WenyanEngine.syncStyles(context)
                        onBack()
                    }) { Text("删掉这张卡", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

@Composable
private fun DialSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text("${(value * 100).toInt()}%", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = 0f..1f)
    }
}
