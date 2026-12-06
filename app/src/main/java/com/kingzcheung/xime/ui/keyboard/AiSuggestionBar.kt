package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.ai.AiSuggestionState

/**
 * 候选栏上方的一条 AI 建议。
 * 左端是「温言」小标，中间是可横滑的候选，右端是收起。
 * 建议只是建议：点一下才上屏，不点就什么都不发生。
 */
@Composable
internal fun AiSuggestionBar(
    state: AiSuggestionState,
    textColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    onPolish: (() -> Unit)? = null,
) {
    if (!state.visible) return
    val scroll = rememberScrollState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = when (state.kind) {
                AiSuggestionState.Kind.Rewrite -> "改写"
                AiSuggestionState.Kind.Nudge -> "这么说？"
                AiSuggestionState.Kind.Praise -> "温言"
                else -> "温言"
            },
            color = accentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.loading && state.items.isEmpty()) {
                Text("…", color = textColor.copy(alpha = 0.5f), fontSize = 13.sp)
            }
            state.items.forEach { item ->
                Box(
                    modifier = Modifier
                        .background(textColor.copy(alpha = 0.08f), RoundedCornerShape(50))
                        .clickable { onPick(item.text) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = item.text,
                        color = textColor.copy(alpha = if (item.unsafe) 0.55f else 0.92f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        // 「像你了」只是肯定，不需要润色入口。
        if (onPolish != null && state.kind != AiSuggestionState.Kind.Praise) {
            Text(
                text = "润色",
                color = accentColor.copy(alpha = 0.8f),
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable { onPolish() }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
        Text(
            text = "×",
            color = textColor.copy(alpha = 0.45f),
            fontSize = 15.sp,
            modifier = Modifier
                .clickable { onDismiss() }
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
