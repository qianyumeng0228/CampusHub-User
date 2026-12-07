package com.jmdx.campus.ui.schedule

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jmdx.campus.core.model.TimeSlot
import com.jmdx.campus.core.model.Timetable
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary

private val fieldGray = Color(0xFFF3F4F6)

/**
 * 点课表左侧时间后弹出：改这一节的起止时间。
 * 和小爱课程表一样按大节改，改完课表格子和首页「下一节课」都跟着变。
 */
@Composable
fun TimeEditDialog(
    session: TimeSlot,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onResetAll: () -> Unit
) {
    var start by remember { mutableStateOf(session.start) }
    var end by remember { mutableStateOf(session.end) }
    val valid = Timetable.isValidTime(start) && Timetable.isValidTime(end) && start < end

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = Color.White) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    "第 ${session.index} 节作息",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text(
                    "覆盖第 ${session.slots.first}-${session.slots.last} 小节",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    textAlign = TextAlign.Center,
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TimeField("开始", start, Modifier.weight(1f)) { start = it }
                    TimeField("结束", end, Modifier.weight(1f)) { end = it }
                }
                if (!valid) {
                    Text(
                        "请填 24 小时制 HH:mm，且结束要晚于开始",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        fontSize = 11.sp,
                        color = Color(0xFFC0392B),
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "恢复学校默认作息",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onResetAll() }
                        .padding(vertical = 8.dp),
                    textAlign = TextAlign.Center,
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = fieldGray,
                        onClick = onDismiss
                    ) { Box(contentAlignment = Alignment.Center) { Text("取消", color = TextPrimary) } }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = if (valid) HuebBlue else HuebBlue.copy(alpha = 0.4f),
                        enabled = valid,
                        onClick = { onSave(start.trim(), end.trim()) }
                    ) { Box(contentAlignment = Alignment.Center) { Text("保存", color = Color.White) } }
                }
            }
        }
    }
}

@Composable
private fun TimeField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    val focusManager = LocalFocusManager.current
    Surface(modifier = modifier, shape = RoundedCornerShape(14.dp), color = fieldGray) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(label, fontSize = 11.sp, color = TextSecondary)
            BasicTextField(
                value = value,
                onValueChange = { input ->
                    onChange(input.filter { it.isDigit() || it == ':' }.take(5))
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                textStyle = TextStyle(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    textAlign = TextAlign.Start
                )
            )
        }
    }
}
