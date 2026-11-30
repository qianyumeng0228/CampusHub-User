package com.jmdx.campus.ui.library

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.jmdx.campus.data.library.LibraryGroup
import com.jmdx.campus.data.library.LibraryResource
import com.jmdx.campus.data.library.LibraryResources
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.DividerColor
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary

class LibraryActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CampusTheme {
                LibraryScreen(onBack = { finish() })
            }
        }
    }

    companion object {
        fun intent(context: android.content.Context): Intent =
            Intent(context, LibraryActivity::class.java)
    }
}

@Composable
private fun LibraryScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    val openResource: (LibraryResource) -> Unit = { resource ->
        if (resource.name.contains("知网")) {
            // 校园网内直连知网，检索/推荐的所有 XHR 才通；校外再走 WebVPN 映射
            kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val direct = canReach("https://www.cnki.net")
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    if (direct) {
                        context.startActivity(
                            WebVpnWebActivity.intent(context, "https://www.cnki.net", resource.name)
                        )
                    } else {
                        // 校外：WebView 内核跑不通知网检索的 XHR，改用 Chrome Custom Tabs
                        // —— 系统 Chrome 内核 + 应用内覆盖层，不跳桌面浏览器，登录态跟 Chrome 共享
                        runCatching {
                            androidx.browser.customtabs.CustomTabsIntent.Builder()
                                .setShowTitle(true)
                                .setUrlBarHidingEnabled(true)
                                .build()
                                .launchUrl(context, android.net.Uri.parse(resource.url))
                        }.onFailure {
                            context.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(resource.url)
                                )
                            )
                        }
                    }
                }
            }
        } else {
            context.startActivity(
                WebVpnWebActivity.intent(context, resource.url, resource.name)
            )
        }
    }
    val openWebVpn: () -> Unit = {
        context.startActivity(
            WebVpnWebActivity.intent(context, LibraryResources.WEBVPN_HOME, "WebVPN 登录")
        )
    }
    val openOpac: () -> Unit = {
        context.startActivity(
            WebVpnWebActivity.intent(context, LibraryResources.OPAC, "书刊检索")
        )
    }

    Column(Modifier.fillMaxWidth().background(PageBackground)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .background(Color.White)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = HuebBlue)
            }
            Text(
                text = "图书资源",
                modifier = Modifier.weight(1f),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            TextButton(onClick = openOpac) {
                Text("馆藏检索", fontSize = 13.sp, color = HuebBlue)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                WebVpnHeaderCard(
                    onLogin = openWebVpn,
                    onOpac = openOpac
                )
            }

            item {
                OpacCard(onClick = openOpac)
            }

            LibraryResources.groups.forEach { group ->
                item {
                    GroupHeader(group)
                }
                items(groupResources(group).chunked(2)) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { resource ->
                            ResourceCard(
                                resource = resource,
                                modifier = Modifier.weight(1f),
                                onClick = { openResource(resource) }
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            item {
                Text(
                    text = "资源入口来自学校图书馆官方 WebVPN 导航。本应用只做安全容器，不抓取、不转存数据库全文；下载行为由系统下载器完成，请遵守学校数据库使用规定。",
                    fontSize = 10.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

private fun groupResources(group: LibraryGroup): List<LibraryResource> =
    LibraryResources.entries.filter { it.group == group }

@Composable
private fun WebVpnHeaderCard(onLogin: () -> Unit, onOpac: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = HuebBlue,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text(
                    text = "图书馆数字资源",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "校外访问已接入学校 WebVPN。登录统一身份认证后，知网、万方、读秀、超星、EBSCO 等数据库在校园外也能打开。",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.86f),
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onLogin,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = HuebBlue
                    ),
                    shape = RoundedCornerShape(50)
                ) {
                    Text("登录 WebVPN", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Button(
                    onClick = onOpac,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(50)
                ) {
                    Text("书刊检索", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun OpacCard(onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = HuebBlueLight
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = HuebBlue,
                    modifier = Modifier.padding(9.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("书刊检索 OPAC", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                Text(
                    "查馆藏、索书号、在馆状态；进入后可点「我的图书馆」查借阅",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
            Text("进入", fontSize = 12.sp, color = HuebBlue)
        }
    }
}

@Composable
private fun GroupHeader(group: LibraryGroup) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Text(group.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        Spacer(Modifier.width(8.dp))
        Text(group.hint, fontSize = 10.sp, color = TextSecondary)
        Spacer(Modifier.weight(1f))
        Text("${groupResources(group).size} 个", fontSize = 10.sp, color = TextSecondary)
    }
}

@Composable
private fun ResourceCard(
    resource: LibraryResource,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        modifier = modifier
            .clickable(onClick = onClick)
            .height(84.dp)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = resource.name,
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (resource.badge.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = HuebBlueLight
                    ) {
                        Text(
                            text = resource.badge,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            fontSize = 9.sp,
                            color = HuebBlue
                        )
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(
                text = resource.subtitle,
                fontSize = 10.sp,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp
            )
        }
    }
}

/** 2.5 秒内能否直连目标站；能就是校园网。 */
private fun canReach(url: String): Boolean = runCatching {
    val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
    c.connectTimeout = 2500
    c.readTimeout = 2500
    c.instanceFollowRedirects = false
    val code = c.responseCode
    c.disconnect()
    code in 200..399
}.getOrDefault(false)
