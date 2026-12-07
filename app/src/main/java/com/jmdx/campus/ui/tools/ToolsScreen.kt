package com.jmdx.campus.ui.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.HuebBlueLight
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary

/**
 * 底部「工具」Tab：先放图书资源入口，后续再往里加校园工具。
 */
@Composable
fun ToolsScreen(onOpenLibrary: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(start = 18.dp, end = 18.dp, top = 22.dp)
    ) {
        Text("工具", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        Text("校内资源入口", fontSize = 12.sp, color = TextSecondary)
        Spacer(Modifier.padding(top = 14.dp))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenLibrary)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = RoundedCornerShape(10.dp), color = HuebBlueLight) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = HuebBlue,
                        modifier = Modifier.padding(9.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("图书资源", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    Text("知网、万方、读秀、超星等 WebVPN 入口", fontSize = 11.sp, color = TextSecondary)
                }
                Text("打开", fontSize = 12.sp, color = HuebBlue)
            }
        }

        Spacer(Modifier.padding(top = 12.dp))
        Text("更多工具会在后续接入。", fontSize = 11.sp, color = TextSecondary)
    }
}
