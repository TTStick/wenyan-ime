package com.kingzcheung.xime.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.ai.EngineManager
import com.kingzcheung.xime.ai.StyleCard
import com.kingzcheung.xime.ai.StyleCardStore
import com.kingzcheung.xime.ai.WenyanEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun queryDisplayName(context: android.content.Context, uri: android.net.Uri): String? =
    runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

/**
 * 温言主页：挑一张风格卡，或者去写一张新的。
 * 「试着说一句」是给开发和调参用的试运行页。
 */
@Composable
fun WenyanSettingsContent(
    onBack: () -> Unit,
    onEditCard: (String) -> Unit,
    onOpenPlayground: () -> Unit,
) {
    val context = LocalContext.current
    var cards by remember { mutableStateOf(StyleCardStore.load(context)) }
    var selectedId by remember { mutableStateOf(StyleCardStore.selectedId(context)) }
    var status by remember { mutableStateOf("未连接") }
    var model by remember { mutableStateOf(EngineManager.model(context)) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var growth by remember { mutableStateOf(com.kingzcheung.xime.ai.WenyanStats.summary(context)) }
    val scope = rememberCoroutineScope()

    // 选一个 .gguf 模型导进 App 私有目录（Android 上不能直接读 /data/local/tmp）。
    val pickModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        note = "正在导入模型…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val name = queryDisplayName(context, uri) ?: "model.gguf"
                    val target = File(EngineManager.modelDir(context), name)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                    target
                }
            }
            busy = false
            result.onSuccess {
                model = EngineManager.model(context)
                note = "模型已导入：${it.name}"
            }.onFailure {
                note = "导入失败：${it.message}"
            }
        }
    }

    // 进页面就连一次；连上了再把当前这张卡热起来。
    LaunchedEffect(Unit) {
        WenyanEngine.connectAsync(context) { ok ->
            status = if (ok) "已连接" else "未连接（引擎没起来？）"
            if (ok) {
                // 学到的说法攒在本地，进这一页时一次性推给引擎。
                WenyanEngine.syncStyles(context)
                StyleCardStore.markLearnedSynced(context)
                WenyanEngine.client(context)?.warmup(StyleCardStore.selectedId(context))
            }
        }
    }

    fun pick(card: StyleCard) {
        selectedId = card.id
        StyleCardStore.select(context, card.id)
        // 选完就把这张卡热起来，等下打字不用等前缀。
        WenyanEngine.client(context)?.warmup(card.id)
    }

    KeyboardSettingsScaffold(title = "温言", onBack = onBack, preview = false) { modifier ->
        LazyColumn(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("引擎：$status", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "模型：" + (model?.let { "${it.name}（${it.length() / 1024 / 1024} MB）" } ?: "还没有导入"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (note.isNotBlank()) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch {
                            busy = true
                            note = "正在启动引擎…"
                            val err = withContext(Dispatchers.IO) { EngineManager.start(context) }
                            busy = false
                            note = err ?: "引擎已启动"
                            if (err == null) {
                                WenyanEngine.reset()
                                WenyanEngine.connectAsync(context) { ok ->
                                    status = if (ok) "已连接" else "启动后连不上"
                                }
                            }
                        }
                    }, enabled = !busy) { Text("启动引擎") }
                    TextButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { EngineManager.stop() }
                            WenyanEngine.reset()
                            status = "已停止"
                        }
                    }) { Text("停止") }
                    TextButton(onClick = { pickModel.launch(arrayOf("*/*")) }) {
                        Text(if (model == null) "导入模型" else "换模型")
                    }
                }
            }
            if (growth.accepted > 0) {
                item {
                    Text("你在慢慢变成你想说的样子", style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 8.dp))
                    Text(
                        "采纳过 ${growth.accepted} 次建议，其中 ${growth.rewritten} 次是整句改写；" +
                            "学会了 ${growth.learned} 种新说法。" +
                            if (growth.nudgeShown > 0) {
                                "提醒过 ${growth.nudgeShown} 次，你采纳了 ${growth.nudgeAccepted} 次。"
                            } else ""
                        ,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (growth.days > 1) {
                        Text("第 ${growth.days} 天", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Text("你说话的样子", style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 8.dp))
                Text("挑一张，键盘就照着它给建议。", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(cards.size) { index ->
                val card = cards[index]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { pick(card) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = card.id == selectedId, onClick = { pick(card) })
                    Column(modifier = Modifier.weight(1f)) {
                        Text(card.name.ifEmpty { card.id }, style = MaterialTheme.typography.bodyLarge)
                        if (card.description.isNotBlank()) {
                            Text(
                                card.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                    }
                    TextButton(onClick = { onEditCard(card.id) }) { Text("编辑") }
                }
            }
            item {
                TextButton(onClick = {
                    val card = StyleCardStore.newCard()
                    StyleCardStore.upsert(context, card)
                    cards = StyleCardStore.load(context)
                    onEditCard(card.id)
                }) { Text("再写一张") }
            }
            item {
                TextButton(onClick = onOpenPlayground) { Text("试着说一句（试运行）") }
            }
        }
    }
}
