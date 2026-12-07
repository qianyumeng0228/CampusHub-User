package com.jmdx.campus.data.profile

import com.jmdx.campus.core.model.CampusNetworkProfile
import com.jmdx.campus.core.model.HuebTimeTable
import com.jmdx.campus.core.model.SchoolProfile

object HuebProfile {

    const val SEMESTER_START = "2026-09-01"

    /** 统一身份认证入口：会 302 到 cas.hueb.edu.cn，学生用学号 + 统一门户密码登录。 */
    const val SSO_LOGIN_PATH = "/sso/jziotlogin"

    val profile: SchoolProfile = SchoolProfile(
        id = "hueb",
        displayName = "河北经贸大学",
        casUrl = "https://cas.hueb.edu.cn",
        jwxtBaseUrl = "https://jwxt.hueb.edu.cn",
        jwxtLoginPath = "/jwglxt/xtgl/login_slogin.html",
        jwxtHomePath = "/jwglxt/xtgl/index_initMenu.html",
        courseApiPath = "/jwglxt/kbcx/xskbcx_cxXsgrkb.html",
        examApiPath = "/jwglxt/kwgl/kscx_cxXsksxxIndex.html",
        gradeApiPath = "/jwglxt/cjcx/cjcxMobile_cxDgXscj.html",
        emptyRoomPath = "/jwglxt/cdjy/cdjy_cxKxcdlb.html",
        campusNetwork = CampusNetworkProfile(
            authUrl = "http://202.206.192.121/",
            portalIp = "202.206.192.121",
            ssids = listOf(
                "经贸无线校园",
                "经贸公寓无线",
                "经贸教室无线",
                "经贸无线",
                "经贸无线网"
            )
        ),
        timeSlots = HuebTimeTable.DEFAULT.sessions,
        semesterStart = SEMESTER_START
    )
}
