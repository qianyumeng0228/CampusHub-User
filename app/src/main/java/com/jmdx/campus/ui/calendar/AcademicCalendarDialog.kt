package com.jmdx.campus.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jmdx.campus.ui.theme.DividerColor
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val mdFormatter = DateTimeFormatter.ofPattern("M/d", Locale.CHINA)

/**
 * 本地校历：按设置里的开学日期和总周数算，每周一对日期，不依赖学校页面。
 */
@Composable
fun AcademicCalendarDialog(
    semesterStart: LocalDate,
    totalWeeks: Int,
    currentWeek: Int,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentWeek - 6).coerceAtLeast(0)
    )
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 14.dp, bottom = 84.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("校历", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                Text(
                                    "开学 $semesterStart · 共 $totalWeeks 周",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                            TextButton(onClick = onDismiss) {
                                Text("关闭", color = HuebBlue, fontSize = 13.sp)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text("周次", fontSize = 11.sp, color = TextSecondary, modifier = Modifier.width(52.dp))
                            Text("起止日期", fontSize = 11.sp, color = TextSecondary)
                        }
                        HorizontalDivider(color = DividerColor)
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 40.dp)
                    ) {
                        items((1..totalWeeks).toList()) { w ->
                            val start = semesterStart.plusWeeks((w - 1).toLong())
                            val end = start.plusDays(6)
                            val isNow = w == currentWeek
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(if (isNow) HuebBlueLight else Color.Transparent)
                                    .padding(vertical = 10.dp, horizontal = 18.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "第 $w 周",
                                    fontSize = 12.sp,
                                    fontWeight = if (isNow) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isNow) HuebBlue else TextPrimary,
                                    modifier = Modifier.width(52.dp)
                                )
                                Text(
                                    "${start.format(mdFormatter)} – ${end.format(mdFormatter)}",
                                    fontSize = 12.sp,
                                    color = if (isNow) HuebBlue else TextPrimary
                                )
                                if (isNow) {
                                    Spacer(Modifier.weight(1f))
                                    Text("本周", fontSize = 10.sp, color = HuebBlue)
                                }
                            }
                            HorizontalDivider(color = DividerColor)
                        }
                    }
                }
            }
        }
    }
}
