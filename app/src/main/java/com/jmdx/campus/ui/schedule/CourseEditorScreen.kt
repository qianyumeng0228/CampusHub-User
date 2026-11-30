package com.jmdx.campus.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.window.DialogProperties
import com.jmdx.campus.core.model.Course
import com.jmdx.campus.core.model.TimeSlot
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import com.jmdx.campus.ui.theme.coursePalette

private val fieldGray = Color(0xFFF3F4F6)
private val chipGray = Color(0xFFF0F1F3)

data class CourseDraft(
    val id: String? = null,
    /** 从教务课程改过来时，保存后要把原始那门隐藏掉。 */
    val syncedOriginId: String? = null,
    val name: String = "",
    val teacher: String = "",
    val location: String = "",
    val dayOfWeek: Int = 1,
    val startSlot: Int = 1,
    val endSlot: Int = 2,
    val weeks: Set<Int> = (1..18).toSet(),
    val colorIndex: Int = 0
)

@Composable
fun CourseEditorScreen(
    draft: CourseDraft,
    timetableSessions: List<TimeSlot>,
    onDismiss: () -> Unit,
    onSave: (Course, String?) -> Unit,
    onDelete: (CourseDraft) -> Unit
) {
    var name by remember { mutableStateOf(draft.name) }
    var teacher by remember { mutableStateOf(draft.teacher) }
    var location by remember { mutableStateOf(draft.location) }
    var day by remember { mutableIntStateOf(draft.dayOfWeek) }
    var startSlot by remember { mutableIntStateOf(draft.startSlot) }
    var endSlot by remember { mutableIntStateOf(draft.endSlot) }
    var weeks by remember { mutableStateOf(draft.weeks) }
    var colorIndex by remember { mutableIntStateOf(draft.colorIndex) }
    var showPeriodPicker by remember { mutableStateOf(false) }

    val canSave = name.isNotBlank() && weeks.isNotEmpty()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = Color.White) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clickable { onDismiss() },
                        contentAlignment = Alignment.Center
                    ) { Text("←", fontSize = 22.sp, color = TextPrimary) }
                    Text(
                        text = if (draft.id == null && draft.syncedOriginId == null) "添加课程" else "编辑课程",
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Box(
                        Modifier
                            .size(44.dp)
                            .clickable(enabled = canSave) {
                                val fixedStart = minOf(startSlot, endSlot)
                                val fixedEnd = maxOf(startSlot, endSlot)
                                val newId = draft.id ?: "c_" + System.currentTimeMillis()
                                onSave(
                                    Course(
                                        id = newId,
                                        name = name.trim(),
                                        teacher = teacher.trim(),
                                        location = location.trim(),
                                        dayOfWeek = day,
                                        startSlot = fixedStart,
                                        endSlot = fixedEnd,
                                        weeks = weeks,
                                        colorIndex = colorIndex
                                    ),
                                    draft.syncedOriginId
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "✓",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (canSave) HuebBlue else TextSecondary.copy(alpha = 0.4f)
                        )
                    }
                }

                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 18.dp, end = 18.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    EditorField("课程名", name, "如：形势与政策", { name = it })
                    EditorField("教室", location, "如：北三教C122", { location = it })
                    EditorField("老师", teacher, "选填", { teacher = it })

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("上课时间", fontSize = 14.sp, color = TextPrimary)
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "第 $startSlot-$endSlot 节  ›",
                            fontSize = 14.sp,
                            color = HuebBlue,
                            modifier = Modifier
                                .clickable { showPeriodPicker = true }
                                .padding(vertical = 6.dp)
                        )
                    }

                    DayRow(day) { day = it }

                    Text("上课周数", fontSize = 14.sp, color = TextPrimary, modifier = Modifier.padding(top = 4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        QuickToggle("单周") { weeks = (1..18).filter { it % 2 == 1 }.toSet() }
                        QuickToggle("双周") { weeks = (1..18).filter { it % 2 == 0 }.toSet() }
                        QuickToggle("全选") { weeks = (1..18).toSet() }
                    }
                    WeekGrid(weeks) { week ->
                        weeks = if (week in weeks) weeks - week else weeks + week
                    }

                    Text("颜色", fontSize = 14.sp, color = TextPrimary, modifier = Modifier.padding(top = 4.dp))
                    ColorGrid(colorIndex) { colorIndex = it }

                    if (draft.id != null || draft.syncedOriginId != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 24.dp)
                                .height(48.dp),
                            shape = RoundedCornerShape(24.dp),
                            color = HuebBlue,
                            onClick = { onDelete(draft) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("删除课程", fontSize = 15.sp, color = Color.White)
                            }
                        }
                    } else {
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }

    if (showPeriodPicker) {
        PeriodPickerDialog(
            startSlot = startSlot,
            endSlot = endSlot,
            sessions = timetableSessions,
            onDismiss = { showPeriodPicker = false },
            onConfirm = { s, e ->
                startSlot = s
                endSlot = e
                showPeriodPicker = false
            }
        )
    }
}

@Composable
private fun EditorField(
    label: String,
    value: String,
    hint: String,
    onValueChange: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    Surface(color = fieldGray, shape = RoundedCornerShape(14.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 15.sp, color = TextPrimary, modifier = Modifier.width(72.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        hint,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.End,
                        fontSize = 15.sp,
                        color = TextSecondary.copy(alpha = 0.55f)
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    textStyle = TextStyle(
                        fontSize = 15.sp,
                        color = TextPrimary,
                        textAlign = TextAlign.End
                    )
                )
            }
        }
    }
}

@Composable
private fun DayRow(day: Int, onSelect: (Int) -> Unit) {
    val names = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEachIndexed { index, name ->
            val selected = day == index + 1
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp),
                shape = RoundedCornerShape(10.dp),
                color = if (selected) HuebBlue else chipGray,
                onClick = { onSelect(index + 1) }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        name.removePrefix("周"),
                        fontSize = 14.sp,
                        color = if (selected) Color.White else TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickToggle(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        fontSize = 13.sp,
        color = HuebBlue,
        modifier = Modifier
            .clickable { onClick() }
            .padding(vertical = 4.dp)
    )
}

@Composable
private fun WeekGrid(weeks: Set<Int>, onToggle: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (1..18).chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { week ->
                    val selected = week in weeks
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) HuebBlue else chipGray,
                        onClick = { onToggle(week) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                "$week",
                                fontSize = 13.sp,
                                color = if (selected) Color.White else TextPrimary
                            )
                        }
                    }
                }
                repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ColorGrid(selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        coursePalette.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { color ->
                    val index = coursePalette.indexOf(color)
                    Box(
                        Modifier
                            .size(40.dp)
                            .background(color.bg, CircleShape)
                            .border(
                                width = if (selected == index) 2.dp else 0.dp,
                                color = if (selected == index) HuebBlue else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { onSelect(index) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodPickerDialog(
    startSlot: Int,
    endSlot: Int,
    sessions: List<TimeSlot>,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    var start by remember { mutableIntStateOf(startSlot) }
    var end by remember { mutableIntStateOf(endSlot) }
    val labels = sessions.map { it.index }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = Color.White) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    "选择节数",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Spacer(Modifier.height(16.dp))
                Text("开始", fontSize = 12.sp, color = TextSecondary)
                Spacer(Modifier.height(6.dp))
                SlotChips(labels, start) { start = it }
                Spacer(Modifier.height(14.dp))
                Text("结束", fontSize = 12.sp, color = TextSecondary)
                Spacer(Modifier.height(6.dp))
                SlotChips(labels, end) { end = it }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = chipGray,
                        onClick = onDismiss
                    ) { Box(contentAlignment = Alignment.Center) { Text("取消", color = TextPrimary) } }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = HuebBlue,
                        onClick = { onConfirm(minOf(start, end), maxOf(start, end)) }
                    ) { Box(contentAlignment = Alignment.Center) { Text("确定", color = Color.White) } }
                }
            }
        }
    }
}

@Composable
private fun SlotChips(labels: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Column(
        Modifier
            .heightIn(max = 200.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        labels.chunked(7).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { index ->
                    val isSelected = index == selected
                    Surface(
                        modifier = Modifier
                            .size(38.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) HuebBlue else chipGray,
                        onClick = { onSelect(index) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                "$index",
                                fontSize = 13.sp,
                                color = if (isSelected) Color.White else TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}
