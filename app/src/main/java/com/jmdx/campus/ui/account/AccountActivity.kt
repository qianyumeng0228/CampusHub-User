package com.jmdx.campus.ui.account

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdx.campus.data.account.AccountApi
import com.jmdx.campus.data.account.AccountStore
import com.jmdx.campus.ui.theme.CampusTheme
import com.jmdx.campus.ui.theme.HuebBlue
import com.jmdx.campus.ui.theme.PageBackground
import com.jmdx.campus.ui.theme.TextPrimary
import com.jmdx.campus.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class AccountActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CampusTheme { AccountScreen(onBack = { finish() }) } }
    }
}

private enum class Mode { LOGIN, REGISTER, VERIFY, FORGOT, RESET }

@Composable
private fun AccountScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(Mode.LOGIN) }
    var email by remember { mutableStateOf(AccountStore.email(context)) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var countdown by remember { mutableIntStateOf(0) }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            kotlinx.coroutines.delay(1000)
            countdown -= 1
        }
    }

    fun runNetwork(block: suspend () -> JSONObject, onOk: (JSONObject) -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { block() } }
            busy = false
            result.onSuccess(onOk).onFailure { message = it.message ?: "网络异常" }
        }
    }

    fun login() {
        if (email.isBlank() || password.isBlank()) {
            message = "请输入邮箱和密码"
            return
        }
        runNetwork({ AccountApi.login(email.trim(), password) }) { result ->
            val token = result.optString("token")
            if (token.isBlank()) message = result.optString("error").ifBlank { "登录失败" }
            else {
                AccountStore.save(
                    context,
                    AccountApi.Session(
                        token,
                        email.trim(),
                        plan = result.optString("plan", "free"),
                        active = result.optBoolean("active", false),
                        expiresAt = result.optLong("expiresAt", 0L),
                    )
                )
                Toast.makeText(context, "登录成功", Toast.LENGTH_SHORT).show()
                onBack()
            }
        }
    }

    fun register() {
        if (email.isBlank() || password.length < 6) {
            message = "请输入邮箱，密码至少 6 位"
            return
        }
        if (password != confirm) {
            message = "两次密码不一致"
            return
        }
        runNetwork({ AccountApi.register(email.trim(), password) }) { result ->
            if (result.optString("status") == "code_sent") {
                mode = Mode.VERIFY
                countdown = 60
                message = "验证码已发到邮箱"
            } else message = result.optString("error").ifBlank { "注册失败" }
        }
    }

    fun verify() {
        runNetwork({ AccountApi.verify(email.trim(), code.trim()) }) { result ->
            val token = result.optString("token")
            if (token.isBlank()) message = result.optString("error").ifBlank { "验证失败" }
            else {
                AccountStore.save(
                    context,
                    AccountApi.Session(
                        token,
                        email.trim(),
                        plan = result.optString("plan", "free"),
                        active = result.optBoolean("active", false),
                        expiresAt = result.optLong("expiresAt", 0L),
                    )
                )
                Toast.makeText(context, "注册成功", Toast.LENGTH_SHORT).show()
                onBack()
            }
        }
    }

    fun forgot() {
        if (email.isBlank()) {
            message = "请输入邮箱"
            return
        }
        runNetwork({ AccountApi.forgot(email.trim()) }) {
            mode = Mode.RESET
            countdown = 60
            message = "如果邮箱已注册，验证码已发送"
        }
    }

    fun resendCode() {
        if (countdown > 0 || busy) return
        if (mode == Mode.VERIFY) {
            runNetwork({ AccountApi.register(email.trim(), password) }) { result ->
                if (result.optString("status") == "code_sent") {
                    countdown = 60
                    message = "验证码已重新发送"
                } else message = result.optString("error").ifBlank { "发送失败" }
            }
        } else if (mode == Mode.RESET) {
            runNetwork({ AccountApi.forgot(email.trim()) }) {
                countdown = 60
                message = "验证码已重新发送"
            }
        }
    }

    fun reset() {
        if (password.length < 6) {
            message = "新密码至少 6 位"
            return
        }
        runNetwork({ AccountApi.reset(email.trim(), code.trim(), password) }) { result ->
            if (result.optString("status") == "ok") {
                mode = Mode.LOGIN
                code = ""
                message = "密码已重置，请登录"
            } else message = result.optString("error").ifBlank { "重置失败" }
        }
    }

    val activeToken = AccountStore.token(context)
    if (activeToken.isNotBlank()) {
        Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
                Text("账号", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            }
            Card(
                Modifier.padding(18.dp),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("已登录校园通账号", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text(AccountStore.email(context), fontSize = 14.sp, color = HuebBlue)
                    Text("用于同步账号设置和后续云端数据。", fontSize = 12.sp, color = TextSecondary)
                    TextButton(
                        onClick = {
                            AccountStore.clear(context)
                            Toast.makeText(context, "已退出账号", Toast.LENGTH_SHORT).show()
                            onBack()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("退出账号", fontSize = 12.sp, color = TextSecondary) }
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().background(PageBackground).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).background(Color.White).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("←", fontSize = 22.sp, color = HuebBlue) }
            Text("账号", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        when (mode) {
                            Mode.LOGIN -> "登录校园通账号"
                            Mode.REGISTER -> "注册账号"
                            Mode.VERIFY -> "验证邮箱"
                            Mode.FORGOT -> "找回密码"
                            Mode.RESET -> "重置密码"
                        },
                        fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary
                    )
                    Text(
                        "邮箱账号用于同步你的校园服务设置，验证码邮件由系统发送。",
                        fontSize = 12.sp, color = TextSecondary
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it.trim() },
                        enabled = mode != Mode.VERIFY && mode != Mode.RESET,
                        singleLine = true,
                        label = { Text("邮箱") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (mode == Mode.REGISTER || mode == Mode.LOGIN || mode == Mode.RESET) {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            singleLine = true,
                            label = { Text(if (mode == Mode.RESET) "新密码" else "密码") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (mode == Mode.REGISTER) {
                        OutlinedTextField(
                            value = confirm,
                            onValueChange = { confirm = it },
                            singleLine = true,
                            label = { Text("确认密码") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (mode == Mode.VERIFY || mode == Mode.RESET) {
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                            singleLine = true,
                            label = { Text("邮箱验证码") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            onClick = { resendCode() },
                            enabled = !busy && countdown == 0,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(
                                if (countdown > 0) "重新发送验证码（${countdown}s）" else "重新发送验证码",
                                fontSize = 12.sp,
                                color = if (busy || countdown > 0) TextSecondary else HuebBlue
                            )
                        }
                    }
                    if (busy) {
                        CircularProgressIndicator(color = HuebBlue, modifier = Modifier.align(Alignment.CenterHorizontally))
                    }
                    Button(
                        onClick = {
                            when (mode) {
                                Mode.LOGIN -> login()
                                Mode.REGISTER -> register()
                                Mode.VERIFY -> verify()
                                Mode.FORGOT -> forgot()
                                Mode.RESET -> reset()
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = HuebBlue)
                    ) {
                        Text(
                            when (mode) {
                                Mode.LOGIN -> "登录"
                                Mode.REGISTER -> "发送注册验证码"
                                Mode.VERIFY -> "完成注册"
                                Mode.FORGOT -> "发送找回验证码"
                                Mode.RESET -> "重置密码"
                            },
                            fontSize = 15.sp
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        if (mode == Mode.LOGIN) {
                            TextButton(onClick = { mode = Mode.REGISTER; message = "" }) { Text("注册账号", fontSize = 12.sp) }
                            TextButton(onClick = { mode = Mode.FORGOT; message = "" }) { Text("忘记密码", fontSize = 12.sp) }
                        } else if (mode != Mode.VERIFY) {
                            TextButton(onClick = { mode = Mode.LOGIN; message = "" }) { Text("返回登录", fontSize = 12.sp) }
                        }
                    }
                    if (message.isNotBlank()) {
                        Text(message, fontSize = 12.sp, color = TextSecondary)
                    }
                }
            }
        }
    }
}
