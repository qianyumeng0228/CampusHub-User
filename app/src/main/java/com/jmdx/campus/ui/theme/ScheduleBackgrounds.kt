package com.jmdx.campus.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** 课程表可选背景，对应设置页「设置课程背景」。 */
object ScheduleBackgrounds {

    data class Theme(val name: String, val colors: List<Color>)

    val all: List<Theme> = listOf(
        Theme("默认", listOf(Color.White, Color.White)),
        Theme("薄荷", listOf(Color(0xFFEAF7F0), Color(0xFFFCFEFC))),
        Theme("晨曦", listOf(Color(0xFFFFF3E2), Color(0xFFFFFCF6))),
        Theme("樱粉", listOf(Color(0xFFFDEEF3), Color(0xFFFFFBFD))),
        Theme("晴空", listOf(Color(0xFFE9F2FF), Color(0xFFFBFDFF))),
        Theme("奶咖", listOf(Color(0xFFF6F0E8), Color(0xFFFFFDF9)))
    )

    fun brush(index: Int): Brush {
        val theme = all.getOrElse(index) { all[0] }
        return Brush.verticalGradient(theme.colors)
    }

    fun name(index: Int): String = all.getOrElse(index) { all[0] }.name
}
