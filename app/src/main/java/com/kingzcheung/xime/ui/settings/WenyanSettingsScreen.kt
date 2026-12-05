package com.kingzcheung.xime.ui.settings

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.ai.StyleCard
import com.kingzcheung.xime.ai.StyleCardStore
import com.kingzcheung.xime.ai.WenyanEngine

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

    // 进页面就连一次；连上了再把当前这张卡热起来。
    LaunchedEffect(Unit) {
        WenyanEngine.connectAsync(context) { ok ->
            status = if (ok) "已连接" else "未连接（引擎没起来？）"
            if (ok) WenyanEngine.client(context)?.warmup(StyleCardStore.selectedId(context))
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
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        WenyanEngine.reset()
                        WenyanEngine.connectAsync(context) { ok ->
                            status = if (ok) "已连接" else "连不上 ${WenyanEngine.socketPath(context)}"
                        }
                    }) { Text("连接引擎") }
                    TextButton(onClick = {
                        status = if (WenyanEngine.client(context) != null) "已连接" else "连不上"
                    }) { Text("检查连接") }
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
