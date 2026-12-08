package com.example.dyparser

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme { Surface(Modifier.fillMaxSize()) { Screen() } }
        }
    }
}

@Composable
fun Screen() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var input by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("粘贴抖音分享链接后点“解析”") }
    var info by remember { mutableStateOf<VideoInfo?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("抖音视频解析", style = MaterialTheme.typography.headlineSmall)

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("分享链接或文案") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3
        )

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = {
                clipboard.getText()?.text?.let { input = it }
            }) { Text("粘贴") }

            Button(enabled = !busy && input.isNotBlank(), onClick = {
                scope.launch {
                    busy = true
                    info = null
                    status = "解析中…"
                    status = try {
                        info = DouyinParser.parse(input)
                        "解析成功：${info!!.title}"
                    } catch (e: Exception) {
                        "解析失败：${e.message}"
                    }
                    busy = false
                }
            }) { Text("解析") }

            Button(enabled = !busy && info != null, onClick = {
                scope.launch {
                    busy = true
                    status = "下载中…"
                    status = try {
                        DouyinParser.download(context, info!!)
                        "已保存到相册（Movies/DyParser）"
                    } catch (e: Exception) {
                        "下载失败：${e.message}"
                    }
                    busy = false
                }
            }) { Text("下载") }
        }

        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(status)
    }
}
