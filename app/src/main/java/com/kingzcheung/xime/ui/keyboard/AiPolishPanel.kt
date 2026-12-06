package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingzcheung.xime.ai.AiPolishState

/** 面板总高度（dp）。键盘那边上报可触摸范围时用的是同一个数，两边必须一致。 */
internal const val AI_POLISH_PANEL_DP = 190

/**
 * 全文润色面板：贴在候选栏上方，显示润色后的整段文字。
 * 只有用户点了「润色」才出现；结果可以整体替换原文，也可以先关掉。
 */
@Composable
internal fun AiPolishPanel(
    state: AiPolishState,
    textColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onReplace: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!state.visible) return
    val shown = when {
        state.result.isNotBlank() -> state.result
        state.streaming.isNotBlank() -> state.streaming
        state.loading -> "润色中…"
        else -> state.error
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(AI_POLISH_PANEL_DP.dp)
            .background(textColor.copy(alpha = 0.06f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("润色", color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Text(
                text = state.original,
                color = textColor.copy(alpha = 0.45f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
            )
            Text(
                text = "×",
                color = textColor.copy(alpha = 0.45f),
                fontSize = 15.sp,
                modifier = Modifier
                    .clickable { onDismiss() }
                    .padding(horizontal = 6.dp),
            )
        }
        Text(
            text = shown,
            color = if (state.error.isNotBlank() && state.result.isBlank()) {
                textColor.copy(alpha = 0.55f)
            } else {
                textColor.copy(alpha = 0.92f)
            },
            fontSize = 14.sp,
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        )
        if (state.result.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "替换原文",
                    color = textColor,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .background(accentColor.copy(alpha = 0.18f), RoundedCornerShape(50))
                        .clickable { onReplace(state.result) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text(
                    text = "收起",
                    color = textColor.copy(alpha = 0.6f),
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clickable { onDismiss() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }
    }
}
