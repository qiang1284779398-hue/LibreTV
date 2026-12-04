package com.gravitypocket

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val MODEL = "gemini-4-hydrogen"
private const val API_BASE = "https://generativelanguage.googleapis.com/v1beta/models/"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GravityPocketScreen() }
    }
}

private data class ChatLine(val user: Boolean, val text: String)

@Composable
private fun GravityPocketScreen() {
    var apiKey by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val lines = remember { mutableStateListOf<ChatLine>() }
    val scope = rememberCoroutineScope()

    MaterialTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().imePadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("GRAVITY POCKET FREE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text("手机 AI 编程助手", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("手机直接连接 Google Gemini API 免费层；不需要电脑、远程桌面、自建服务器或中转。它是独立移动助手，不冒充官方 Antigravity Remote Agents。", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = apiKey, onValueChange = { apiKey = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Google AI Studio API Key") },
                    visualTransformation = PasswordVisualTransformation()
                )
                TextButton(onClick = {
                    lines.clear(); error = ""; prompt = ""
                }) { Text("清空对话") }
                HorizontalDivider()
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(lines) { line ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(if (line.user) "你" else "Gemini 4 Hydrogen", fontWeight = FontWeight.Bold)
                                Text(line.text)
                            }
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                OutlinedTextField(
                    value = prompt, onValueChange = { prompt = it },
                    modifier = Modifier.fillMaxWidth(), minLines = 2,
                    label = { Text("输入问题或编程任务") }
                )
                Button(
                    enabled = !busy && apiKey.isNotBlank() && prompt.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val question = prompt.trim()
                        val key = apiKey.trim()
                        prompt = ""
                        lines.add(ChatLine(true, question))
                        error = ""
                        busy = true
                        scope.launch {
                            try {
                                val answer = withContext(Dispatchers.IO) {
                                    callGemini(key, lines.filter { !it.user || it.text != question }.toList(), question)
                                }
                                lines.add(ChatLine(false, answer))
                            } catch (e: Exception) {
                                error = e.message ?: "请求失败，请检查网络、API Key 和免费额度。"
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text(if (busy) "正在请求…" else "发送") }
                Text("免费额度有速率/用量限制。免费 API 请求内容可能用于改进 Google 产品；不要提交密码、密钥或敏感代码。", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private fun callGemini(key: String, history: List<ChatLine>, latest: String): String {
    val contents = JSONArray()
    history.forEach { line ->
        val text = line.text
        if (text.isNotBlank()) {
            contents.put(JSONObject()
                .put("role", if (line.user) "user" else "model")
                .put("parts", JSONArray().put(JSONObject().put("text", text))))
        }
    }
    contents.put(JSONObject().put("role", "user")
        .put("parts", JSONArray().put(JSONObject().put("text", latest))))
    val body = JSONObject().put("contents", contents)
        .put("generationConfig", JSONObject().put("temperature", 0.4).put("maxOutputTokens", 4096))
    val url = URL("${API_BASE}${MODEL}:generateContent?key=${key}")
    val conn = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20000
        readTimeout = 90000
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
    }
    try {
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val status = conn.responseCode
        val stream = if (status in 200..299) conn.inputStream else conn.errorStream
        val raw = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        if (status !in 200..299) {
            val message = try { JSONObject(raw).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
            throw IllegalStateException("Gemini API HTTP $status: ${message ?: raw.take(500)}")
        }
        val json = JSONObject(raw)
        val candidates = json.optJSONArray("candidates") ?: throw IllegalStateException("模型没有返回内容：$raw")
        val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IllegalStateException("模型返回为空或被安全策略拦截。")
        val result = StringBuilder()
        for (i in 0 until parts.length()) result.append(parts.optJSONObject(i)?.optString("text").orEmpty())
        result.toString().ifBlank { "模型返回了空内容。" }
    } finally {
        conn.disconnect()
    }
}
