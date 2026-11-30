package com.jmdx.campus.ui.theme

import androidx.compose.ui.graphics.Color

/** 课程卡片配色：浅底 + 深字，接近小爱课程表的观感。 */
data class CourseColor(val bg: Color, val fg: Color)

val coursePalette: List<CourseColor> = listOf(
    CourseColor(Color(0xFFDCEBFF), Color(0xFF1B4F9C)),
    CourseColor(Color(0xFFDFF3EA), Color(0xFF25614A)),
    CourseColor(Color(0xFFFCEFD6), Color(0xFF865713)),
    CourseColor(Color(0xFFECE4F8), Color(0xFF54397E)),
    CourseColor(Color(0xFFFBE2E6), Color(0xFF8C3A4B)),
    CourseColor(Color(0xFFDCF1F4), Color(0xFF2A6370)),
    CourseColor(Color(0xFFE4F0D8), Color(0xFF436B27)),
    CourseColor(Color(0xFFF3E7DC), Color(0xFF7A4A2C))
)

fun courseColorOf(index: Int): CourseColor = coursePalette[Math.floorMod(index, coursePalette.size)]
