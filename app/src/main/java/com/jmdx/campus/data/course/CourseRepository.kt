package com.jmdx.campus.data.course

import com.jmdx.campus.core.model.Course

interface CourseSource {
    suspend fun load(week: Int): List<Course>
}

class CourseRepository(
    private val store: CourseStore,
    private val fallback: CourseSource = DemoCourseSource()
) {

    /** 返回全部课程（教务 + 用户自建），由页面按周过滤；否则课表页切到其它周就会是空的。 */
    suspend fun allCourses(): List<Course> {
        val synced = store.load().filterNot { it.id in store.loadHidden() }
        val custom = store.loadCustom()
        val base = when {
            synced.isNotEmpty() || custom.isNotEmpty() -> synced
            else -> fallback.load(0)
        }
        return (base + custom).sortedWith(compareBy({ it.dayOfWeek }, { it.startSlot }))
    }

    fun hasSyncedData(): Boolean = store.load().isNotEmpty()

    fun courseCount(): Int = store.load().filterNot { it.id in store.loadHidden() }.size

    fun customCourses(): List<Course> = store.loadCustom()

    /** 新增或更新一门自建课程（id 以 c_ 开头）。 */
    fun upsertCustom(course: Course) {
        val list = store.loadCustom().toMutableList()
        val index = list.indexOfFirst { it.id == course.id }
        if (index >= 0) list[index] = course else list.add(course)
        store.saveCustom(list)
    }

    fun deleteCustom(id: String) {
        store.saveCustom(store.loadCustom().filterNot { it.id == id })
    }

    /** 隐藏一门教务课程（用户删掉/改成自建后不再显示）。 */
    fun hideSynced(id: String) {
        if (id.isBlank()) return
        store.addHidden(id)
    }
}

private val allWeeks = (1..18).toSet()

/**
 * 未登录教务时用于打通界面的示例课表，登录并同步后会被真实数据替换。
 */
class DemoCourseSource : CourseSource {
    override suspend fun load(week: Int): List<Course> = demoCourses
}

val demoCourses: List<Course> = listOf(
    Course("c1", "高等数学 A（一）", "王老师", "三教 A305", 1, 1, 2, allWeeks, 0),
    Course("c2", "大学英语（三）", "李老师", "二教 B201", 1, 3, 4, allWeeks, 1),
    Course("c3", "管理学原理", "张老师", "一教 101", 2, 1, 2, allWeeks, 2),
    Course("c4", "数据结构", "刘老师", "实验楼 302", 2, 5, 6, allWeeks, 3),
    Course("c5", "体育（三）", "赵老师", "田径场", 3, 3, 4, allWeeks, 4),
    Course("c6", "毛泽东思想和中国特色社会主义理论体系概论", "陈老师", "三教 401", 3, 7, 8, allWeeks, 5),
    Course("c7", "微观经济学", "孙老师", "二教 305", 4, 1, 2, allWeeks, 1),
    Course("c8", "大学计算机基础", "周老师", "机房 5", 4, 9, 10, allWeeks, 0),
    Course("c9", "会计学基础", "吴老师", "一教 203", 5, 3, 4, allWeeks, 2)
)
