/* OrangeChat · Daybreak · AGPL-3.0 */
package me.rerere.rikkahub.data.service

import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** All attempts, including failed/cancelled requests, consume a slot before the network call. */
internal data class AutonomousWorkBudget(val day: LocalDate, val count: Int = 0, val lastMs: Long = 0L) {
    init { require(count in 0..8 && lastMs >= 0 && (count == 0) == (lastMs == 0L)) }

    fun reserve(today: LocalDate, hour: Int, battery: Int, now: Long, failures: Int): AutonomousWorkBudget? {
        if (hour !in 8..22 || battery !in 20..100 || failures !in 0..1 || today < day) return null
        val used = if (today == day) count else 0
        val waitMs = if (failures == 0) 12 * 60_000L else 45 * 60_000L
        if (used >= 8 || (lastMs > 0 && now - lastMs < waitMs)) return null
        return AutonomousWorkBudget(today, used + 1, now)
    }
}

internal object DaybreakArgs {
    fun validate(name: String, raw: String): kotlinx.serialization.json.JsonObject {
        require(raw.length <= 5000)
        val args = Json.parseToJsonElement(raw.ifBlank { "{}" }).jsonObject
        when (name) {
            "get_time_info", "read_note" -> require(args.isEmpty())
            "stage_note" -> {
                require(args.keys == setOf("text"))
                val value = args.getValue("text") as JsonPrimitive
                require(value.isString && value.content.isNotBlank() && value.content.length <= 800)
            }
            else -> error("unsupported tool")
        }
        return args
    }
}

internal class StepError(val explanation: String) : IllegalArgumentException(explanation)

/** Final checkpoint only. */
internal data class WorkStep(val status: String, val result: String, val next: String) {
    companion object {
        fun parse(raw: String, completed: String, previous: String): WorkStep {
            require(raw.length <= 8192)
            val obj = Json.parseToJsonElement(raw.trim()).jsonObject
            if (obj.keys != setOf("status", "result", "next")) throw StepError("字段不符")
            fun field(key: String): String {
                val value = obj.getValue(key) as JsonPrimitive
                require(value.isString)
                return value.content.trim().also { require(it.length <= 2000) }
            }
            val step = WorkStep(field("status"), field("result"), field("next"))
            if (step.result.isBlank() || step.result == completed.trim()) throw StepError("成果为空或重复")
            when (step.status) {
                "active" -> if (step.next.isBlank() || step.next == previous.trim()) throw StepError("下一步为空或重复")
                "paused", "done" -> if (step.next.isNotEmpty()) throw StepError("结束时下一步应为空")
                else -> error("invalid step status")
            }
            return step
        }
    }
}
