package com.jmdx.campus.ui.gpa

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.jmdx.campus.data.webvpn.CampusWebVpn
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import org.json.JSONObject
import org.json.JSONTokener

data class GpaCourse(
    val name: String,
    val code: String,
    val score: Double,
    val credit: Double,
    val gpa: Double,
    val kind: String,
    val year: String,
    val term: String
) {
    val key: String get() = "$code|$year|$term"
}

class GpaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CampusTheme {
                GpaScreen(onBack = { finish() })
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GpaScreen(onBack: () -> Unit) {
    var all by remember { mutableStateOf<List<GpaCourse>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var yearFilter by remember { mutableStateOf("全部") }
    var termFilter by remember { mutableStateOf("全部") }
    var kindFilter by remember { mutableStateOf("全部") }
    var showYear by remember { mutableStateOf(false) }
    var showTerm by remember { mutableStateOf(false) }
    var showKind by remember { mutableStateOf(false) }

    // 数据加载完默认全选，打开就能看到加权平均分和平均绩点。
    androidx.compose.runtime.LaunchedEffect(all) {
        if (all.isNotEmpty() && selected.isEmpty()) selected = all.map { it.key }.toSet()
    }

    Box(Modifier.fillMaxSize().background(PageBackground)) {
        AndroidView(factory = { ctx ->
            WebView(ctx).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    userAgentString = userAgentString.orEmpty().replace("; wv", "")
                }
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        if (url.contains("cjcxMobile_cxDgXscj")) {
                            view.postDelayed({
                                fetchAllTerms(view) { list, err ->
                                    all = list
                                    error = err
                                    loading = false
                                }
                            }, 1200)
                        }
                    }
                }
                loadUrl("${CampusWebVpn.JWXT_BASE}/jwglxt/cjcx/cjcxMobile_cxDgXscj.html?gnmkdm=N305005")
            }
        }, modifier = Modifier.size(1.dp))

        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
                Text("绩点计算", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            }

            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = HuebBlue)
                        Spacer(Modifier.height(8.dp))
                        Text("正在读取成绩…", fontSize = 12.sp, color = TextSecondary)
                    }
                }
                error.isNotBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(error, fontSize = 13.sp, color = TextSecondary)
                }
                else -> {
                    Row(
                        Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GpaChip(yearFilter) { showYear = true }
                        GpaChip(termFilter) { showTerm = true }
                        GpaChip(kindFilter) { showKind = true }
                    }

                    val filtered = all.filter { c ->
                        (yearFilter == "全部" || c.year == yearFilter) &&
                            (termFilter == "全部" || c.term == termFilter) &&
                            (kindFilter == "全部" || c.kind == kindFilter)
                    }
                    val chosen = filtered.filter { selected.contains(it.key) }
                    val sumCredit = chosen.sumOf { it.credit }
                    val weightedScore = if (sumCredit > 0) chosen.sumOf { it.credit * it.score } / sumCredit else 0.0
                    val weightedGpa = if (sumCredit > 0) chosen.sumOf { it.credit * it.gpa } / sumCredit else 0.0

                    LazyColumn(
                        Modifier.weight(1f).padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { selected = filtered.map { it.key }.toSet() }) {
                                    Text("全选", fontSize = 12.sp, color = HuebBlue)
                                }
                                TextButton(onClick = { selected = emptySet() }) {
                                    Text("全不选", fontSize = 12.sp, color = TextSecondary)
                                }
                                Spacer(Modifier.weight(1f))
                                Text("共 ${filtered.size} 门", fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                        items(filtered, key = { it.key }) { c ->
                            Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable { selected = if (selected.contains(c.key)) selected - c.key else selected + c.key }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = selected.contains(c.key),
                                        onCheckedChange = { on ->
                                            selected = if (on) selected + c.key else selected - c.key
                                        }
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text("${c.code}-${c.name}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                                        Text(
                                            "${c.kind} · ${c.year}年${if (c.term == "3") "第1学期" else "第2学期"} · 成绩 ${c.score} · 学分 ${c.credit} · 绩点 ${c.gpa}",
                                            fontSize = 11.sp, color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Card(
                        Modifier.fillMaxWidth().padding(12.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = HuebBlue)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text("加权平均分：%.2f".format(weightedScore), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("平均绩点：%.2f".format(weightedGpa), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("已选 ${chosen.size} / ${filtered.size} 门 · 总学分 ${"%.1f".format(sumCredit)}", fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f))
                        }
                    }

                    if (showYear) {
                        PickerDialog("选择学年", listOf("全部") + all.map { it.year }.filter { it.isNotBlank() }.distinct().sortedDescending(), yearFilter) {
                            yearFilter = it; showYear = false
                        }
                    }
                    if (showTerm) {
                        PickerDialog("选择学期", listOf("全部", "3", "12"), termFilter) {
                            termFilter = it; showTerm = false
                        }
                    }
                    if (showKind) {
                        PickerDialog("课程性质", listOf("全部", "必修", "限选", "选修"), kindFilter) {
                            kindFilter = it; showKind = false
                        }
                    }
                }
            }
        }
    }
}

private fun fetchAllTerms(view: WebView, callback: (List<GpaCourse>, String) -> Unit) {
    val years = listOf(2026, 2025, 2024, 2023)
    val sb = StringBuilder("(function(){var res={};var tasks=[];var ys=[")
    sb.append(years.joinToString(",")).append("];var ts=['3','12'];")
    sb.append("ys.forEach(function(y){ts.forEach(function(t){tasks.push(fetch('/jwglxt/cjcx/cjcxMobile_cxXsgrcj.html?doType=app',{method:'POST',credentials:'include',headers:{'Content-Type':'application/x-www-form-urlencoded;charset=UTF-8','X-Requested-With':'XMLHttpRequest'},body:'xnm='+y+'&xqm='+t}).then(function(r){return r.text();}).then(function(txt){res[y+'-'+t]=txt;}).catch(function(e){res[y+'-'+t]='';}));});});")
    sb.append("Promise.all(tasks).then(function(){window.__gpaResult=JSON.stringify(res);});})();")
    view.evaluateJavascript(sb.toString(), null)
    view.postDelayed({
        view.evaluateJavascript("window.__gpaResult||''") { enc ->
            val raw = runCatching { JSONTokener(enc).nextValue() as String }.getOrElse { "" }
            android.util.Log.d("GpaDebug", "rawLen=${raw.length} head=${raw.take(200)}")
            val (list, err) = parseGpaResult(raw)
            android.util.Log.d("GpaDebug", "parsed=${list.size} err=$err")
            callback(list, err)
        }
    }, 9000)
}

private fun parseGpaResult(raw: String): Pair<List<GpaCourse>, String> {
    if (raw.isBlank()) return emptyList<GpaCourse>() to "没拿到成绩数据"
    val map = runCatching { JSONObject(raw) }.getOrNull()
        ?: return emptyList<GpaCourse>() to "数据格式异常"
    val out = mutableListOf<GpaCourse>()
    var htmlCount = 0
    for (key in map.keys()) {
        val txt = map.optString(key)
        if (txt.isBlank()) continue
        if (txt.trimStart().startsWith("<")) { htmlCount++; continue }
        runCatching {
            val trimmed = txt.trim()
            val arr = if (trimmed.startsWith("[")) {
                org.json.JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                root.optJSONArray("items") ?: return@runCatching
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("kcmc").trim()
                if (name.isEmpty()) continue
                val score = o.optString("cj").toDoubleOrNull() ?: continue
                val credit = o.optString("xf").toDoubleOrNull() ?: continue
                val gpa = o.optString("jd").toDoubleOrNull() ?: 0.0
                val kind = o.optString("kcxzmc").trim().ifBlank { "其他" }
                val year = o.optString("xnm").trim()
                val term = o.optString("xqm").trim()
                out += GpaCourse(name, o.optString("kch").trim(), score, credit, gpa, kind, year, term)
            }
        }
    }
    val distinct = out.distinctBy { it.key }
    return if (distinct.isEmpty()) {
        distinct to if (htmlCount > 0) "登录态已失效，请先在「我的」里重新登录教务" else "没有查询到成绩"
    } else {
        distinct to ""
    }
}

@Composable
private fun GpaChip(text: String, onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = HuebBlueLight),
        modifier = Modifier.clickable { onClick() }
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, fontSize = 12.sp, color = HuebBlue)
            Text(" ▼", fontSize = 9.sp, color = HuebBlue)
        }
    }
}

@Composable
private fun PickerDialog(title: String, options: List<String>, current: String, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text(title, fontSize = 16.sp) },
        text = {
            LazyColumn {
                items(options) { opt ->
                    val label = when (opt) {
                        "3" -> "第1学期"
                        "12" -> "第2学期"
                        else -> opt
                    }
                    Text(
                        label + if (opt == current) "  ✓" else "",
                        Modifier.fillMaxWidth().clickable { onPick(opt) }.padding(vertical = 10.dp),
                        fontSize = 14.sp,
                        color = if (opt == current) HuebBlue else TextPrimary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(current) }) { Text("取消", color = TextSecondary) }
        }
    )
}
