package com.gravitypocket

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private const val AGENT_URL = "https://antigravity.google.com"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GravityPocketScreen() }
    }
}

@Composable
private fun GravityPocketScreen() {
    val context = LocalContext.current
    MaterialTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text("GRAVITY POCKET", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text("Antigravity 手机入口", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("手机直接连接 Google 官方 Remote Agents。无需美国电脑、远程桌面或自建中转服务器。")
                Button(
                    onClick = {
                        val uri = Uri.parse(AGENT_URL)
                        try {
                            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri)
                        } catch (_: Exception) {
                            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("打开 Antigravity Remote Agents") }
                HorizontalDivider()
                Text("使用说明", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("1. 使用 Chrome 打开的 Google 账号登录。")
                Text("2. 在网页中创建 Remote Project。")
                Text("3. 连接 GitHub 仓库，或上传要处理的文件。")
                Text("4. 输入任务，等待云端 Agent 执行；手机可以随时离开页面。")
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("账号要求", fontWeight = FontWeight.Bold)
                        Text("Google 官方当前要求个人 Google AI Pro 或 Ultra，且 Remote Agents 正在逐步开放。免费账户暂不支持该功能。")
                    }
                }
                Text("连接方式：手机 → Google 官方服务（HTTPS）。本应用不收集账号密码、不保存 Google 凭证，也不经过第三方代理。")
                Text("注意：这是官方移动网页的原生 Android 启动客户端，不是把 Windows 桌面程序反编译后移植。")
            }
        }
    }
}
