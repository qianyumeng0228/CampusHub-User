package com.jmdx.campus.ui.about

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.R
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary

private enum class PolicyTab(val label: String) {
    AGREEMENT("用户协议"),
    PRIVACY("隐私政策")
}

class PolicyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CampusTheme { PolicyScreen(onBack = { finish() }) } }
    }
}

@Composable
private fun PolicyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(PolicyTab.AGREEMENT) }
    val text = remember(tab) {
        val resId = if (tab == PolicyTab.AGREEMENT) R.raw.user_agreement else R.raw.privacy_policy
        context.resources.openRawResource(resId).bufferedReader().use { it.readText() }
    }
    val lines = remember(text) { text.split("\n") }

    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
            Text("使用须知", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PolicyTab.entries.forEach { item ->
                Text(
                    item.label,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { tab = item }
                        .background(
                            if (tab == item) HuebBlue else HuebBlueLight,
                            RoundedCornerShape(12.dp)
                        )
                        .padding(vertical = 10.dp),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (tab == item) Color.White else HuebBlue,
                    textAlign = TextAlign.Center
                )
            }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(lines) { line ->
                when {
                    line.isBlank() -> Spacer(Modifier.height(6.dp))
                    line.matches(Regex("^[一二三四五六七八九十]+、.*")) -> Text(
                        line,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    line == "经贸校园通用户协议" || line == "经贸校园通隐私政策" -> Text(
                        line,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    else -> Text(line, fontSize = 13.sp, color = TextSecondary, lineHeight = 21.sp)
                }
            }
        }
    }
}
