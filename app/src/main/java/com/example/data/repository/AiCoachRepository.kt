package com.example.data.repository

import com.example.data.model.DailyMetrics
import com.example.data.model.ScheduleBlock
import com.example.data.model.minsToHHMM

data class AiCoachContext(
    val metrics: DailyMetrics,
    val amBlocks: List<ScheduleBlock>,
    val pmBlocks: List<ScheduleBlock>,
    val nowMins24: Int
)

interface AiCoachRepository {
    val isLiveGeminiEnabled: Boolean
    suspend fun reply(prompt: String, context: AiCoachContext): String
}

/**
 * Placeholder implementation used when Firebase AI Logic is not enabled.
 * Clearly labeled as sample placeholder output grounded in the user's current local schedule.
 */
class PlaceholderAiCoachRepository : AiCoachRepository {
    override val isLiveGeminiEnabled: Boolean = false

    override suspend fun reply(prompt: String, context: AiCoachContext): String {
        val q = prompt.lowercase()
        val allBlocks = (context.amBlocks + context.pmBlocks).sortedBy { it.startMins }
        val bedtimeStr = minsToHHMM(context.metrics.bedtimeMins)

        val body = when {
            "water" in q || "caffeine" in q || "cig" in q || "hydrat" in q -> {
                val m = context.metrics
                "Sample Summary: You've logged ${m.waterLiters}/${m.waterMaxLiters}L water, " +
                    "${m.caffeineCount}/${m.caffeineMax} coffee, and ${m.cigCount}/${m.cigMax} cigarettes today."
            }
            "next" in q || "clock" in q || "upcoming" in q -> {
                val next = allBlocks.firstOrNull { it.startMins > context.nowMins24 }
                if (next != null) {
                    "Sample Schedule Lookup: Next up is ${next.label} from ${next.start} to ${next.end}."
                } else {
                    "Sample Schedule Lookup: No remaining blocks before your $bedtimeStr bedtime."
                }
            }
            "summar" in q || "day" in q || "plan" in q -> {
                "Sample Day Overview: ${context.amBlocks.size} morning and ${context.pmBlocks.size} " +
                    "afternoon/evening blocks are scheduled before $bedtimeStr, with ${context.metrics.calories} kcal " +
                    "and ${context.metrics.proteinGrams}g protein logged."
            }
            else -> {
                "Sample Assistant Note: Drag any wedge on the analog clock to test ripple-push " +
                    "scheduling before $bedtimeStr, or tap the weather halo to inspect hourly forecasts."
            }
        }
        return "[Placeholder Response — Firebase Required for Live Gemini]\n$body"
    }
}
