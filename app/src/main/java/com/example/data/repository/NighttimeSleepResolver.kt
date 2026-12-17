package com.example.data.repository

import com.example.data.model.BlockIcon
import com.example.data.model.ScheduleBlock
import com.example.icons.PersianTextNormalizer

const val NIGHTTIME_WINDOW_START_MINS = 18 * 60 // 18:00
const val NIGHTTIME_WINDOW_END_MINS = 6 * 60    // 06:00

enum class SleepSemanticRole(val priority: Int) {
    NONE(0),
    REST_OR_NAP(1),
    PRIMARY_SLEEP(2)
}

data class SleepBoundaryResolution(
    val primaryNighttimeBlock: ScheduleBlock? = null,
    val sleepBoundaryMins24: Int? = null,
    val pmScheduleWallMins: Int = 1440,
    val isEveningBedtime: Boolean = false
)

object NighttimeSleepResolver {

    private val napEnglishRegex = Regex(
        """\b(nap|naps|napping|catnap|power\s*nap|siesta|doze)\b""",
        RegexOption.IGNORE_CASE
    )
    private val sleepEnglishRegex = Regex(
        """\b(sleep|sleeping|sleeps|bedtime|slumber|overnight|lights?\s*out|go\s+to\s+bed|bed)\b""",
        RegexOption.IGNORE_CASE
    )
    private val restEnglishRegex = Regex(
        """\b(rest|resting|relax|relaxation|unwind|snooze|recovery)\b""",
        RegexOption.IGNORE_CASE
    )

    private val persianNapTerms = setOf(
        "چرت", "چرت نیمروزی", "خواب نیمروزی", "خواب عصر", "قیلوله"
    )
    private val persianSleepTerms = setOf(
        "خواب", "خوابیدن", "خواب شب", "خواب شبانه", "لالا", "تخت", "تختخواب", "رختخواب", "بستر"
    )
    private val persianRestTerms = setOf(
        "استراحت", "استراحت شب", "استراحت شبانه", "ارامش", "ریلکس"
    )

    private val sleepIconTokens = setOf(
        "sleep", "bed", "bedtime", "slumber", "snooze", "moon", "night", "nightlight", "alarm"
    )

    /**
     * Classifies whether a scheduled activity represents a Sleep/Rest role based on its
     * icon and multilingual (English/Persian) label.
     */
    fun classifySleepRole(label: String, icon: BlockIcon): SleepSemanticRole {
        val normalized = PersianTextNormalizer.normalize(label)
        val tokens = PersianTextNormalizer.tokenizeWithCompounds(normalized).toSet()
        val hasSleepIcon = isSleepOrRestIcon(icon)

        if (napEnglishRegex.containsMatchIn(normalized) || tokens.any { it in persianNapTerms }) {
            return SleepSemanticRole.REST_OR_NAP
        }
        if (sleepEnglishRegex.containsMatchIn(normalized) || tokens.any { it in persianSleepTerms }) {
            return SleepSemanticRole.PRIMARY_SLEEP
        }
        if (restEnglishRegex.containsMatchIn(normalized) || tokens.any { it in persianRestTerms }) {
            return if (hasSleepIcon) SleepSemanticRole.PRIMARY_SLEEP else SleepSemanticRole.REST_OR_NAP
        }
        if (hasSleepIcon) {
            return SleepSemanticRole.PRIMARY_SLEEP
        }
        return SleepSemanticRole.NONE
    }

    fun isSleepOrRestIcon(icon: BlockIcon): Boolean {
        if (icon == BlockIcon.SLEEP) return true
        val rawId = icon.iconifyId ?: return false
        val namePart = rawId.substringAfter(':').lowercase()
        if (namePart == "cloud-moon" || namePart == "alarm-clock") return true
        val parts = namePart.split('-', '_', ':').filter { it.isNotBlank() }
        return parts.any { it in sleepIconTokens }
    }

    /**
     * Default nighttime window is 18:00 to 06:00:
     * - Evening onset: 18:00..23:59 (1080..1439 mins)
     * - Early morning continuation: 00:00..05:59 (0..359 mins)
     * Daytime activities (06:00..17:59, e.g. 13:00 afternoon nap) are excluded.
     */
    fun isInNighttimeWindow(startMins24: Int): Boolean {
        return startMins24 in NIGHTTIME_WINDOW_START_MINS..1439 ||
            startMins24 in 0 until NIGHTTIME_WINDOW_END_MINS
    }

    fun isNighttimeSleepCandidate(block: ScheduleBlock): Boolean {
        if (block.isManualFocus) return false
        return classifySleepRole(block.label, block.icon) != SleepSemanticRole.NONE &&
            isInNighttimeWindow(block.startMins)
    }

    /**
     * Identifies the primary nighttime sleep activity and derives the clock Sleep boundary
     * from its exact scheduled start time, while ignoring daytime naps/rests outside 18:00–06:00.
     *
     * Priority among qualifying nighttime candidates:
     * 1. Evening bedtime onset (18:00–23:59) before post-midnight sleep (00:00–05:59), because
     *    tonight's Sleep boundary marks when evening sleep starts.
     * 2. Explicit Sleep role (PRIMARY_SLEEP) before generic Rest/Nap (REST_OR_NAP).
     * 3. Longest scheduled duration (main sleep episode over brief evening breaks).
     * 4. Earliest start time on equal duration.
     */
    fun resolve(blocks: List<ScheduleBlock>): SleepBoundaryResolution {
        val candidates = blocks.mapNotNull { block ->
            if (block.isManualFocus) return@mapNotNull null
            val role = classifySleepRole(block.label, block.icon)
            if (role != SleepSemanticRole.NONE && isInNighttimeWindow(block.startMins)) {
                block to role
            } else {
                null
            }
        }
        if (candidates.isEmpty()) {
            return SleepBoundaryResolution()
        }

        val eveningPool = candidates.filter { (blk, _) -> blk.startMins >= NIGHTTIME_WINDOW_START_MINS }
        val chosenPool = if (eveningPool.isNotEmpty()) eveningPool else candidates

        val primaryPair = chosenPool.sortedWith(
            compareByDescending<Pair<ScheduleBlock, SleepSemanticRole>> { it.second.priority }
                .thenByDescending { it.first.durationMins }
                .thenBy { it.first.startMins }
        ).first()

        val primaryBlock = primaryPair.first
        val isEvening = primaryBlock.startMins >= NIGHTTIME_WINDOW_START_MINS
        val pmWall = if (isEvening) {
            primaryBlock.startMins.coerceIn(720 + MIN_DRAG_BLOCK_MINS, 1440)
        } else {
            1440
        }

        return SleepBoundaryResolution(
            primaryNighttimeBlock = primaryBlock,
            sleepBoundaryMins24 = primaryBlock.startMins,
            pmScheduleWallMins = pmWall,
            isEveningBedtime = isEvening
        )
    }
}
