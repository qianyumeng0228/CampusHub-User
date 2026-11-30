package com.jmdx.campus.data.stailin

/** 斯泰麟运动返回的校园跑用户统计。 */
data class StailinUser(
    val name: String,
    val studentId: String,
    val totalKm: Double,
    val runCount: Int,
    val activeDays: Int,
    val stationName: String
)

/** 今日路线里的一个打卡点。 */
data class StailinPoint(
    val id: Long,
    val pointId: Long,
    val name: String,
    val lat: Double,
    val lng: Double,
    val totalDistance: Double,
    val ble: Int,
    val gps: Int,
    val bsId: String,
    val bsName: String,
    val done: Boolean
)

/** 今日路线。 */
data class StailinLine(
    val id: Long,
    val totalMeters: Double,
    val completedMeters: Double,
    val clockIn: Int,
    val clockInTotal: Int,
    val startTime: String?,
    val state: Int,
    val points: List<StailinPoint>
)

/** 历史跑步记录。 */
data class StailinHistoryItem(
    val id: Long,
    val totalMeters: Double,
    val completedMeters: Double,
    val clockIn: Int,
    val clockInTotal: Int,
    val state: Int,
    val startTime: String?,
    val endTime: String?,
    val createTime: String?
)

data class StailinDashboard(
    val user: StailinUser?,
    val line: StailinLine?,
    val history: List<StailinHistoryItem>,
    val minPace: Double,
    val maxPace: Double,
    val centerLat: Double,
    val centerLng: Double
)
