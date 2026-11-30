package com.jmdx.campus.core.model

data class CampusNetworkProfile(
    val authUrl: String,
    val portalIp: String,
    val ssids: List<String>
)

/**
 * 一所学校的接入配置。新增学校时只增加一个 Profile，不改业务代码。
 */
data class SchoolProfile(
    val id: String,
    val displayName: String,
    val casUrl: String,
    val jwxtBaseUrl: String,
    val jwxtLoginPath: String,
    val jwxtHomePath: String,
    val courseApiPath: String,
    val examApiPath: String,
    val gradeApiPath: String,
    val emptyRoomPath: String,
    val campusNetwork: CampusNetworkProfile,
    val timeSlots: List<TimeSlot>,
    val semesterStart: String
) {
    val jwxtLoginUrl: String get() = jwxtBaseUrl + jwxtLoginPath
    val jwxtHomeUrl: String get() = jwxtBaseUrl + jwxtHomePath
    val gradeUrl: String get() = jwxtBaseUrl + gradeApiPath
    val examUrl: String get() = jwxtBaseUrl + examApiPath
    val emptyRoomUrl: String get() = jwxtBaseUrl + emptyRoomPath
}
