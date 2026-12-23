/* OrangeChat · Daybreak · AGPL-3.0 */
package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.service.AutonomousWorkState
import me.rerere.rikkahub.data.service.DaybreakWorker

@Composable
internal fun DaybreakPanel(id: String) = key(id) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var item by remember { mutableStateOf<AutonomousWorkState.Snapshot?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(id) {
        while (true) {
            if (!busy) {
                val latest = withContext(Dispatchers.IO) { runCatching { AutonomousWorkState.read(ctx, id) }.getOrNull() }
                if (!busy) item = latest
            }
            delay(5000)
        }
    }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("破晓 · 独立工作", style = MaterialTheme.typography.titleMedium)
        Text("默认仅处理文字草稿，不读聊天、不操作手机。开始后会将事项交给当前助手的模型，可能计费。每日全机最多 8 轮，23:00 至 8:00 或低电量时暂停。", style = MaterialTheme.typography.bodySmall)
        val old = item ?: return@Column
        val status = when {
            old.runnable -> "进行中 · 后台约每 15 分钟检查一次，系统可能延后"
            old.status == "done" -> "已完成"
            old.status == "paused" -> "已暂停"
            old.title.isNotBlank() -> "等待确认"
            else -> "尚无事项"
        }
        Text(status, color = MaterialTheme.colorScheme.primary)
        if (old.updatedAt > 0) Text("上次保存：" + DateFormat.getDateTimeInstance().format(Date(old.updatedAt)))
        if (old.objective.isNotBlank()) Text("目标：${old.objective}")
        if (old.completed.isNotBlank()) SelectionContainer { Text(old.completed) }
        if (old.notebook.isNotBlank()) SelectionContainer { Text("事项笔记：${old.notebook}") }
        old.notes.takeLast(3).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        val empty = old.status == "idle" && !old.managed
        var title by remember(old) { mutableStateOf(if (empty) "" else old.title) }
        var step by remember(old) { mutableStateOf(if (empty) "" else old.nextStep) }
        var tools by remember(old) { mutableStateOf(false) }
        var confirm by remember(old) { mutableStateOf(false) }
        fun submit(start: Boolean, clear: Boolean = false) {
            if (busy) return
            busy = true
            error = ""
            val text = title.trim()
            val instruction = step.trim()
            scope.launch {
                try {
                    item = withContext(Dispatchers.IO) {
                        DaybreakWorker.change(ctx, id, old, start, text, instruction, clear, tools)
                        AutonomousWorkState.read(ctx, id)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = "未能更新。请核对最新进度和系统后台任务设置。"
                } finally { busy = false }
            }
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        if (old.runnable) {
            if (old.toolsEnabled) Text("工具已授权：本地时间、事项笔记。暂停即停止后续调用。")
            Text("${old.title} · 下一步：${old.nextStep}")
            var queued by remember(old) { mutableStateOf(false) }
            Text("测试会实际推进任务并计费，连续两次失败会暂停。可跳过45分钟退避，仍需间隔12分钟且有剩余额度。", style = MaterialTheme.typography.bodySmall)
            TextButton(enabled = !busy, onClick = {
                busy = true
                error = ""
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { DaybreakWorker.test(ctx, id, old) }
                        queued = true
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "未能提交测试，检查任务状态" }
                    finally { busy = false }
                }
            }) { Text("立即测试一次") }
            if (queued) Text("已提交。若时间、间隔、电量或额度不符，本次会跳过。")
            Button(onClick = { submit(false) }, enabled = !busy) { Text("暂停工作") }
        } else if (old.title.isNotBlank() || old.status == "idle") {
            if (old.status != "done") {
                OutlinedTextField(value = title, onValueChange = { title = it.take(200) },
                    label = { Text("事项标题") }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = step, onValueChange = { step = it.take(2000) },
                    label = { Text("下一步 · 把要处理的文字也放在这里") }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { tools = !tools }, enabled = !busy) {
                    Text(if (tools) "☑ 本次允许工具" else "☐ 本次允许工具")
                }
                Text("可读本机时间和时区、读写本事项笔记。工具结果发给当前模型，每轮最多 3 次模型请求，可能增加费用。暂停后继续需重新授权。", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { submit(true) }, enabled = !busy && title.isNotBlank() && step.isNotBlank()) {
                    Text(if (old.managed) "继续工作" else "开始独立工作")
                }
            } else Text(old.title)
            if (old.managed || old.title.isNotEmpty()) {
                if (!confirm) {
                    TextButton(onClick = { confirm = true }, enabled = !busy) { Text("另开一项") }
                } else {
                    Text("当前草稿、笔记和进度将被清空，请先复制需要保留的内容。")
                    TextButton(onClick = { submit(false, true) }, enabled = !busy) { Text("确认清空") }
                    TextButton(onClick = { confirm = false }) { Text("取消") }
                }
            }
        }
    }
}
