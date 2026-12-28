package dev.itszain.termuxfilemanager.features

internal class AgentEffort(val minutes: Int, started: Long) {
    private val deadline = started + minutes * 60_000L
    private var round = 0
    private val reviews = listOf(
        "Audit the draft against every requirement. Identify missing work and complete it.",
        "Test the riskiest assumption with independent evidence or a targeted check. Repair any failure.",
        "Check edge cases, regressions and failure recovery. Improve concrete weaknesses.",
        "Review the actual deliverables as a user would. Confirm integration and report remaining limitations."
    )
    val depth = when {
        minutes >= 120 -> 4
        minutes >= 60 -> 3
        minutes >= 15 -> 2
        minutes > 0 -> 1
        else -> 0
    }

    fun remaining(now: Long) = (deadline - now).coerceAtLeast(0)
    fun next(now: Long): String? {
        if (round >= depth || remaining(now) < 30_000) return null
        return reviews[round++] + " Skip redundant actions. Never repeat external side effects."
    }
}
