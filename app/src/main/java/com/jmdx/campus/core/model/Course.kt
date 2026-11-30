package com.jmdx.campus.core.model

/**
 * 一门课在某一周的一次安排。
 * dayOfWeek: 1=周一 ... 7=周日；slot 从 1 开始，对应 SchoolProfile.timeSlots。
 */
data class Course(
    val id: String,
    val name: String,
    val teacher: String = "",
    val location: String = "",
    val dayOfWeek: Int,
    val startSlot: Int,
    val endSlot: Int,
    val weeks: Set<Int>,
    val colorIndex: Int = 0
) {
    fun isActive(week: Int): Boolean = week in weeks

    fun slotText(): String = if (startSlot == endSlot) "第${startSlot}节" else "第${startSlot}-${endSlot}节"
}
