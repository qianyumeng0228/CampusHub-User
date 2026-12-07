package com.jmdx.campus.core.model

import org.json.JSONArray
import org.json.JSONObject

/** 一个大节（含 1 或 2 个小节）。index 是大节序号，slots 是教务 jcs 里的小节号。 */
data class TimeSlot(
    val index: Int,
    val start: String,
    val end: String,
    val slots: IntRange
)

/**
 * 全校通用的作息表。默认是河北经贸的真实时间，用户可以在课表页点时间自行改。
 */
class Timetable(val sessions: List<TimeSlot>) {

    /** 小节号落在哪个大节；越界时取最近的一个。 */
    fun sessionOf(smallSlot: Int): TimeSlot = sessions.firstOrNull { smallSlot in it.slots }
        ?: if (smallSlot < 1) sessions.first() else sessions.last()

    fun sessionRange(startSlot: Int, endSlot: Int): IntRange {
        val start = sessionOf(startSlot).index
        val end = sessionOf(endSlot).index
        return start..maxOf(start, end)
    }

    fun startOf(startSlot: Int): String = sessionOf(startSlot).start

    fun endOf(endSlot: Int): String = sessionOf(endSlot).end

    fun timeRange(startSlot: Int, endSlot: Int): String = "${startOf(startSlot)}–${endOf(endSlot)}"

    fun withStart(index: Int, value: String): Timetable =
        Timetable(sessions.map { if (it.index == index) it.copy(start = value) else it })

    fun withEnd(index: Int, value: String): Timetable =
        Timetable(sessions.map { if (it.index == index) it.copy(end = value) else it })

    fun resetToDefault(): Timetable = HUEB_DEFAULT

    fun toJson(): String {
        val array = JSONArray()
        sessions.forEach { slot ->
            array.put(
                JSONObject().apply {
                    put("index", slot.index)
                    put("start", slot.start)
                    put("end", slot.end)
                    put("from", slot.slots.first)
                    put("to", slot.slots.last)
                }
            )
        }
        return array.toString()
    }

    companion object {
        val HUEB_DEFAULT: Timetable = Timetable(
            listOf(
                TimeSlot(1, "08:00", "09:30", 1..2),
                TimeSlot(2, "09:45", "11:15", 3..4),
                TimeSlot(3, "11:25", "12:10", 5..5),
                TimeSlot(4, "14:00", "15:30", 6..7),
                TimeSlot(5, "15:45", "17:15", 8..9),
                TimeSlot(6, "17:25", "18:10", 10..10),
                TimeSlot(7, "19:00", "20:30", 11..12),
                TimeSlot(8, "20:45", "21:25", 13..13)
            )
        )

        fun fromJson(raw: String?): Timetable? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val array = JSONArray(raw)
                if (array.length() == 0) return null
                val list = buildList {
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val start = item.optString("start")
                        val end = item.optString("end")
                        if (!isValidTime(start) || !isValidTime(end)) continue
                        add(
                            TimeSlot(
                                index = item.optInt("index"),
                                start = start,
                                end = end,
                                slots = item.optInt("from")..item.optInt("to")
                            )
                        )
                    }
                }
                if (list.size != HUEB_DEFAULT.sessions.size) null else Timetable(list)
            }.getOrNull()
        }

        fun isValidTime(text: String): Boolean =
            Regex("^([01]?\\d|2[0-3]):[0-5]\\d$").matches(text.trim())
    }
}

object HuebTimeTable {
    val DEFAULT: Timetable get() = Timetable.HUEB_DEFAULT
}
