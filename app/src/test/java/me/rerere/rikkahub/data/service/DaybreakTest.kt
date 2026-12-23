package me.rerere.rikkahub.data.service

import java.time.LocalDate
import org.junit.Test

class DaybreakTest {
    @Test fun toolPolicy() {
        check(DaybreakArgs.validate("read_note", "{}").isEmpty())
        DaybreakArgs.validate("stage_note", """{"text":"abc"}""")
        check(runCatching { DaybreakArgs.validate("other", "{}") }.isFailure)
        for (invalid in listOf("{}", "[]", "bad", """{"text":12}""", """{"text":"${"x".repeat(801)}"}""")) {
            check(runCatching { DaybreakArgs.validate("stage_note", invalid) }.isFailure)
        }
    }
    private val day = LocalDate.of(2026, 12, 20)
    private val start = 1_800_000_000_000L
    private val budget = AutonomousWorkBudget(day)
    private fun attempt(b: AutonomousWorkBudget = budget, minutes: Int = 0, failures: Int = 0) =
        b.reserve(day, 12, 50, start + minutes * 60_000L, failures)

    @Test fun quietHoursAndBattery() {
        for (hour in 0..23) for (battery in listOf(-1, 0, 19, 20, 100, 101)) {
            check((budget.reserve(day, hour, battery, start, 0) != null) == (hour in 8..22 && battery in 20..100))
        }
    }

    @Test fun reserveBeforeCalling() {
        val first = checkNotNull(attempt())
        check(first.count == 1 && attempt(first) == null && attempt(first, 11) == null)
        check(attempt(first, 12)?.count == 2)
    }

    @Test fun quotaAndRollover() {
        var b = budget
        repeat(8) { b = checkNotNull(attempt(b, it * 15)) }
        check(attempt(b, 120) == null)
        check(b.reserve(day.plusDays(1), 8, 50, start + 86_400_000, 0)?.count == 1)
        check(b.reserve(day.minusDays(1), 8, 50, start, 0) == null)
    }

    @Test fun failureDelayAndStop() {
        val first = checkNotNull(attempt())
        check(attempt(first, 44, 1) == null && attempt(first, 45, 1) != null)
        check(attempt(first, 120, 2) == null)
    }

    @Test fun twoStepsCarryResult() {
        val one = WorkStep.parse("""{"status":"active","result":"标题：月亮","next":"补副标题"}""", "", "写标题")
        val two = WorkStep.parse("""{"status":"done","result":"标题：月亮；副标题：海潮","next":""}""", one.result, one.next)
        check(two.result.startsWith(one.result) && two.next.isEmpty() && two.status == "done")
    }

    @Test fun failClosed() {
        listOf("[PASS]", "{}", """{"status":"done","next":"","result":true}""",
            """{"status":"active","result":"A","next":"C"}""",
            """{"status":"active","result":"C","next":"B"}""",
            """{"status":"done","result":"C","next":"","tool":"notify"}""",
            """{"status":"done","result":"C","next":"B"}""").forEach {
            check(runCatching { WorkStep.parse(it, "A", "B") }.isFailure)
        }
    }
}
