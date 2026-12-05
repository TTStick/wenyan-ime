package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.ai.AiEngineClient
import com.kingzcheung.xime.ai.EngineProtocol
import com.kingzcheung.xime.ai.StyleCardStore
import com.kingzcheung.xime.ai.WenyanEngine

/**
 * 试运行页：一句话、四种任务，看引擎现在会给出什么。
 * 调风格卡、换模型、改提示词的时候都靠它。
 */
@Composable
fun WenyanPlaygroundContent(onBack: () -> Unit) {
    val context = LocalContext.current
    var cards by remember { mutableStateOf(StyleCardStore.load(context)) }
    var selectedId by remember { mutableStateOf(StyleCardStore.selectedId(context)) }
    var text by remember { mutableStateOf("今天有点累") }
    var status by remember { mutableStateOf("未连接") }
    var busy by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(listOf<String>()) }

    LaunchedEffect(Unit) {
        WenyanEngine.connectAsync(context) { ok ->
            status = if (ok) "已连接" else "未连接（引擎没起来？）"
        }
    }

    fun submit(task: String, action: String? = null) {
        val client = WenyanEngine.client(context)
        if (client == null) {
            status = "引擎没有连接：先把引擎起起来"
            return
        }
        busy = true
        val start = System.currentTimeMillis()
        client.run(
            task = task, style = selectedId, text = text, action = action,
            callback = object : AiEngineClient.Callback {
                override fun onDone(items: List<EngineProtocol.Item>, usage: EngineProtocol.Usage?) {
                    busy = false
                    val cost = System.currentTimeMillis() - start
                    val body = if (items.isEmpty()) "（没有候选）" else items.joinToString("\n") { item ->
                        val marks = buildList {
                            if (item.unsafe) add("记号丢失")
                            if (item.banned) add("含禁词")
                            if (item.copied) add("照抄示例")
                            if (item.unchanged) add("与原句相同")
                        }
                        item.text + if (marks.isEmpty()) "" else "  [" + marks.joinToString("、") + "]"
                    }
                    val timing = usage?.let {
                        "输入 ${it.promptTokens} token ${it.prefillMs.toInt()} ms，输出 ${it.generatedTokens} token ${it.decodeMs.toInt()} ms"
                    } ?: ""
                    results = listOf("$task · $cost ms$timing".trim()) + body.lines() + results
                }

                override fun onError(message: String) {
                    busy = false
                    status = message
                }
            },
        )
    }

    @OptIn(ExperimentalLayoutApi::class)
    KeyboardSettingsScaffold(title = "试运行", onBack = onBack, preview = false) { modifier ->
        LazyColumn(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("引擎状态：$status", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        WenyanEngine.reset()
                        WenyanEngine.connectAsync(context) { ok ->
                            status = if (ok) "已连接 ${WenyanEngine.socketPath(context)}" else "连不上 ${WenyanEngine.socketPath(context)}"
                        }
                    }) { Text("连接引擎") }
                    TextButton(onClick = { status = "套接字：${WenyanEngine.socketPath(context)}" }) { Text("看路径") }
                }
            }
            item {
                Text("风格卡", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cards.forEach { card ->
                        FilterChip(
                            selected = card.id == selectedId,
                            onClick = {
                                selectedId = card.id
                                StyleCardStore.select(context, card.id)
                            },
                            label = { Text(card.name.ifEmpty { card.id }) },
                        )
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("试一试") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { submit("predict") }, enabled = !busy) { Text("联想") }
                    Button(onClick = { submit("complete") }, enabled = !busy) { Text("补全") }
                    Button(onClick = { submit("rewrite_last") }, enabled = !busy) { Text("改写") }
                    Button(onClick = { submit("action", "更温柔") }, enabled = !busy) { Text("更温柔") }
                }
            }
            if (busy) {
                item { Row { CircularProgressIndicator(modifier = Modifier.padding(8.dp)) } }
            }
            item {
                Row {
                    Text("结果", style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { results = emptyList() }) { Text("清空") }
                }
            }
            items(results) { line ->
                Text(line, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
