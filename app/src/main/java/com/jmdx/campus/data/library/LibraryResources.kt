package com.jmdx.campus.data.library

/**
 * 河北经贸大学图书馆数字资源。
 *
 * 这些地址来自学校图书馆 WebVPN 资源导航（lib-443.webvpn.hueb.edu.cn/szzy/szzydy1.htm）。
 * 页面必须经过学校 WebVPN 登录后才有访问权限，本应用只负责打开官方入口，不抓取全文。
 */
data class LibraryResource(
    val name: String,
    val subtitle: String,
    val group: LibraryGroup,
    val url: String,
    val badge: String = ""
)

enum class LibraryGroup(val title: String, val hint: String) {
    CHINESE("中文资源", "期刊、论文、图书与引文"),
    EBOOK("电子书", "电子书与有声阅读"),
    DATA("数据与法律", "统计、金融、法律、报告"),
    FOREIGN("外文资源", "外文期刊、引文与电子书"),
    STUDY("学习与多媒体", "考试、课程与讲座"),
    LIBRARY("图书馆系统", "馆藏检索与资源导航")
}

object LibraryResources {

    /** WebVPN 登录入口；登录态存在 WebView Cookie 中。 */
    const val WEBVPN_HOME = "https://webvpn.hueb.edu.cn/"

    /** 图书馆官方资源导航，包含完整 60 个数据库入口。 */
    const val RESOURCE_NAV = "https://lib-443.webvpn.hueb.edu.cn/szzy/szzydy1.htm"

    /** 汇文 OPAC 馆藏检索。 */
    const val OPAC = "https://ggjs-443.webvpn.hueb.edu.cn/opac_two/search2/search.jsp"

    val groups: List<LibraryGroup> = listOf(
        LibraryGroup.CHINESE,
        LibraryGroup.EBOOK,
        LibraryGroup.DATA,
        LibraryGroup.FOREIGN,
        LibraryGroup.STUDY,
        LibraryGroup.LIBRARY
    )

    val entries: List<LibraryResource> = listOf(
        LibraryResource(
            "中国知网 CNKI",
            "期刊、学位论文、会议、报纸",
            LibraryGroup.CHINESE,
            // 带 -443 的才是完整代理域名（不含 -443 的只代理主站，检索接口打不通）
            "https://www-cnki-net-443.webvpn.hueb.edu.cn/",
            "最常用"
        ),
        LibraryResource(
            "万方数据",
            "期刊、学位论文与中国地方志",
            LibraryGroup.CHINESE,
            "https://fz-wanfangdata-com-cn-443.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "维普经纶",
            "中文期刊与知识服务",
            LibraryGroup.CHINESE,
            "https://k-vipslib-com-443.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "读秀百链",
            "图书全文、章节检索、文献传递",
            LibraryGroup.CHINESE,
            "https://www-duxiu-com-443.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "超星发现",
            "一站式检索馆藏与电子资源",
            LibraryGroup.CHINESE,
            "https://ss-zhizhen-com.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "CSSCI 中文社科引文",
            "中文社会科学引文索引",
            LibraryGroup.CHINESE,
            "https://cssci-nju-edu-cn.webvpn.hueb.edu.cn/"
        ),

        LibraryResource(
            "畅想之星电子书",
            "中文电子书，支持在线阅读",
            LibraryGroup.EBOOK,
            "https://www-cxstar-com-443.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "超星汇雅电子书",
            "百万册中文电子图书",
            LibraryGroup.EBOOK,
            "https://www-sslibrary-com.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "书香中国",
            "中文电子书与听书",
            LibraryGroup.EBOOK,
            "https://hbjmdx-chineseall-cn.webvpn.hueb.edu.cn/index"
        ),
        LibraryResource(
            "掌阅精选",
            "精品电子书与阅读",
            LibraryGroup.EBOOK,
            "https://lib-443.webvpn.hueb.edu.cn/info/1068/4441.htm"
        ),

        LibraryResource(
            "北大法宝",
            "法律法规、司法案例",
            LibraryGroup.DATA,
            "https://www-pkulaw-com.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "CSMAR 经济金融",
            "中国经济金融研究数据库",
            LibraryGroup.DATA,
            "https://data-csmar-com-443.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "EPS 统计数据",
            "全球统计数据分析平台",
            LibraryGroup.DATA,
            "https://olap-epsnet-com-cn.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "国研网",
            "宏观经济与行业研究报告",
            LibraryGroup.DATA,
            "https://edu-drcnet-com-cn.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "皮书数据库",
            "皮书系列与智库报告",
            LibraryGroup.DATA,
            "https://www-pishu-com-cn.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "人大复印报刊",
            "人文社科报刊全文",
            LibraryGroup.DATA,
            "https://www-rdfybk-com.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "中国共产党思想理论资源",
            "理论文献与党史资料",
            LibraryGroup.DATA,
            "https://data-lilun-cn-443.webvpn.hueb.edu.cn/"
        ),

        LibraryResource(
            "Web of Science",
            "SCI/SSCI 引文索引",
            LibraryGroup.FOREIGN,
            "https://lib-443.webvpn.hueb.edu.cn/info/1069/3147.htm"
        ),
        LibraryResource(
            "EBSCO ASP",
            "综合学科全文数据库",
            LibraryGroup.FOREIGN,
            "https://research-ebsco-com-443.webvpn.hueb.edu.cn/c/qvy36n"
        ),
        LibraryResource(
            "EBSCO BSC",
            "商管财经全文数据库",
            LibraryGroup.FOREIGN,
            "https://research-ebsco-com-443.webvpn.hueb.edu.cn/c/rnvnms"
        ),
        LibraryResource(
            "Emerald",
            "管理与经济外文期刊",
            LibraryGroup.FOREIGN,
            "https://www-emerald-com.webvpn.hueb.edu.cn/insight"
        ),
        LibraryResource(
            "ScienceDirect",
            "Elsevier 外文期刊",
            LibraryGroup.FOREIGN,
            "https://www-sciencedirect-com-443.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "MyElibrary",
            "外文电子图书",
            LibraryGroup.FOREIGN,
            "https://lib-443.webvpn.hueb.edu.cn/info/1069/3408.htm"
        ),

        LibraryResource(
            "新东方多媒体",
            "英语、考试与职业课程",
            LibraryGroup.STUDY,
            "https://lib-443.webvpn.hueb.edu.cn/info/1068/2108.htm"
        ),
        LibraryResource(
            "起点考试与考研",
            "考试题库与考研课程",
            LibraryGroup.STUDY,
            "https://www-qdexam-com-443.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "超星名师讲坛",
            "学术讲座与公开课",
            LibraryGroup.STUDY,
            "https://ssvideo-chaoxing-com.webvpn.hueb.edu.cn/"
        ),
        LibraryResource(
            "杰程公考云课堂",
            "公务员考试课程",
            LibraryGroup.STUDY,
            "https://kg-jiecedu-net-443.webvpn.hueb.edu.cn/"
        ),

        LibraryResource(
            "书刊检索 OPAC",
            "查馆藏、索书号、在馆状态",
            LibraryGroup.LIBRARY,
            OPAC,
            "馆藏"
        ),
        LibraryResource(
            "全部数字资源",
            "官方资源导航，完整 60 个入口",
            LibraryGroup.LIBRARY,
            RESOURCE_NAV
        ),
        LibraryResource(
            "图书馆主页",
            "开放时间、通知与借阅规则",
            LibraryGroup.LIBRARY,
            "https://lib.hueb.edu.cn/"
        )
    )

    fun of(group: LibraryGroup): List<LibraryResource> = entries.filter { it.group == group }
}
