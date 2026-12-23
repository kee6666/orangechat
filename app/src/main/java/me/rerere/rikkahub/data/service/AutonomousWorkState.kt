/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.service

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * 一个与聊天数据库隔离的、可跨唤醒恢复的当前工作状态。
 * 这是连续性的最小闭环，不承担聊天记录和长期记忆的职责。
 */
object AutonomousWorkState {
    private const val FILE_PREFIX = "autonomous_work_state_"
    private const val MAX_FILE_BYTES = 32 * 1024
    private const val MAX_FIELD_LENGTH = 2_000
    private const val MAX_NOTES = 8

    data class Snapshot(
        val title: String = "",
        val objective: String = "",
        val completed: String = "",
        val nextStep: String = "",
        val status: String = "idle",
        val notes: List<String> = emptyList(),
        val updatedAt: Long = 0L,
        // Non-empty only for a user-confirmed Daybreak item, including finished drafts.
        val runId: String = "",
        val failures: Int = 0,
        val notebook: String = "",
        val toolsEnabled: Boolean = false,
    ) {
        val managed: Boolean get() = runId.isNotEmpty()
        val runnable: Boolean get() = managed && isActive() && nextStep.isNotBlank() && failures in 0..1
        fun isActive(): Boolean = title.isNotBlank() && status == "active"

        fun asPrompt(): String = buildString {
            appendLine("当前事项：${title.ifBlank { "无" }}")
            if (objective.isNotBlank()) appendLine("目标：$objective")
            if (completed.isNotBlank()) appendLine("已经完成：$completed")
            if (nextStep.isNotBlank()) appendLine("下一步：$nextStep")
            appendLine("状态：$status")
            notes.takeLast(MAX_NOTES).forEach { appendLine("备注：$it") }
            if (updatedAt > 0) appendLine("最近更新：$updatedAt")
        }
    }

    @Synchronized
    fun read(context: Context, assistantId: String): Snapshot {
        val file = stateFile(context, assistantId)
        if (!file.exists()) return Snapshot()
        if (file.length() > MAX_FILE_BYTES) {
            return Snapshot(status = "paused", notes = listOf("状态文件过大，等待人工检查"))
        }
        return runCatching {
            val json = JSONObject(file.readText())
            Snapshot(
                title = json.optString("title"),
                objective = json.optString("objective"),
                completed = json.optString("completed"),
                nextStep = json.optString("nextStep"),
                status = json.optString("status", "idle").let { if (it in setOf("active", "paused", "done", "idle")) it else "idle" },
                notes = json.optJSONArray("notes")?.let { array ->
                    (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }.takeLast(MAX_NOTES)
                } ?: emptyList(),
                updatedAt = json.optLong("updatedAt", 0L),
                runId = json.optString("runId"),
                notebook = json.optString("notebook"),
                toolsEnabled = json.optBoolean("toolsEnabled", false),
                failures = json.optInt("failures", 0),
            )
        }.getOrElse {
            Snapshot(status = "paused", notes = listOf("状态文件读取失败，等待人工检查"))
        }
    }

    @Synchronized
    fun update(
        context: Context,
        assistantId: String,
        title: String? = null,
        objective: String? = null,
        completed: String? = null,
        nextStep: String? = null,
        status: String? = null,
        note: String? = null,
        expected: Snapshot? = null,
        runId: String? = null,
        failures: Int? = null,
        notebook: String? = null,
        toolsEnabled: Boolean? = null,
    ): Snapshot {
        val old = read(context, assistantId)
        check(if (expected == null) !old.managed else old == expected) { "stale work checkpoint" }
        require(old.notes.none { it == "状态文件读取失败，等待人工检查" || it == "状态文件过大，等待人工检查" }) {
            "autonomous work state requires manual recovery"
        }
        val nextStatus = status?.lowercase()?.takeIf { it in setOf("active", "paused", "done", "idle") } ?: old.status
        val snapshot = old.copy(
            title = title?.trim()?.take(MAX_FIELD_LENGTH) ?: old.title,
            objective = objective?.trim()?.take(MAX_FIELD_LENGTH) ?: old.objective,
            completed = completed?.trim()?.take(MAX_FIELD_LENGTH) ?: old.completed,
            nextStep = nextStep?.trim()?.take(MAX_FIELD_LENGTH) ?: old.nextStep,
            status = nextStatus,
            runId = runId ?: old.runId,
            failures = failures ?: old.failures,
            notebook = notebook ?: old.notebook,
            toolsEnabled = toolsEnabled ?: old.toolsEnabled,
            notes = (old.notes + listOfNotNull(note?.trim()?.take(320)?.takeIf { it.isNotBlank() })).takeLast(MAX_NOTES),
            updatedAt = System.currentTimeMillis(),
        )
        require(snapshot.status != "active" || (snapshot.title.isNotBlank() && snapshot.nextStep.isNotBlank()))
        val json = JSONObject().apply {
            put("title", snapshot.title)
            put("objective", snapshot.objective)
            put("completed", snapshot.completed)
            put("nextStep", snapshot.nextStep)
            put("status", snapshot.status)
            put("updatedAt", snapshot.updatedAt)
            put("notes", org.json.JSONArray(snapshot.notes))
            put("runId", snapshot.runId)
            put("failures", snapshot.failures)
            put("notebook", snapshot.notebook)
            put("toolsEnabled", snapshot.toolsEnabled)
        }
        val file = stateFile(context, assistantId)
        val encoded = json.toString()
        require(encoded.toByteArray(Charsets.UTF_8).size <= MAX_FILE_BYTES)
        val temp = File.createTempFile("${file.name}.", ".tmp", context.filesDir)
        try {
            temp.writeText(encoded)
            check(temp.renameTo(file)) { "cannot replace autonomous work state" }
        } finally {
            if (temp.exists()) temp.delete()
        }
        return snapshot
    }

    @Synchronized
    internal fun clear(context: Context, assistantId: String, expected: Snapshot) {
        check(expected.title.isNotBlank() && !expected.runnable && read(context, assistantId) == expected)
        check(stateFile(context, assistantId).delete())
    }

    private fun stateFile(context: Context, assistantId: String): File {
        val safeId = assistantId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        require(safeId.isNotBlank() && safeId.length <= 100)
        return File(context.filesDir, "$FILE_PREFIX$safeId.json")
    }
}
