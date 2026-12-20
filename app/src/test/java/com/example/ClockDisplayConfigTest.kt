package com.example

import com.example.data.model.BlockIcon
import com.example.data.model.ClockPeriod
import com.example.data.model.ScheduleBlock
import com.example.data.repository.WellnessRepository
import com.example.ui.components.buildClockDisplayConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockDisplayConfigTest {

    private val allBlocks = WellnessRepository.defaultBlocks()
    private val amBlocks = allBlocks.filter { it.period == ClockPeriod.AM }
    private val pmBlocks = allBlocks.filter { it.period == ClockPeriod.PM }
    private val amWeather = listOf(
        com.example.data.model.WeatherSlot("00:00", "02:00", com.example.data.model.WeatherCondition.SNOW, "Snow", "4°C", 0xFF8DA4D0),
        com.example.data.model.WeatherSlot("02:00", "04:00", com.example.data.model.WeatherCondition.SNOW, "Snow", "3°C", 0xFF8DA4D0),
        com.example.data.model.WeatherSlot("04:00", "06:00", com.example.data.model.WeatherCondition.CLOUDY, "Cloudy", "6°C", 0xFF9CC3E6),
        com.example.data.model.WeatherSlot("06:00", "08:00", com.example.data.model.WeatherCondition.PARTLY, "Partly", "10°C", 0xFFE5BC63),
        com.example.data.model.WeatherSlot("08:00", "10:00", com.example.data.model.WeatherCondition.SUNNY, "Sunny", "14°C", 0xFFE5BC63),
        com.example.data.model.WeatherSlot("10:00", "12:00", com.example.data.model.WeatherCondition.SUNNY, "Sunny", "17°C", 0xFFE5BC63)
    )
    private val pmWeather = listOf(
        com.example.data.model.WeatherSlot("12:00", "14:00", com.example.data.model.WeatherCondition.SUNNY, "Sunny", "19°C", 0xFFE5BC63),
        com.example.data.model.WeatherSlot("14:00", "16:00", com.example.data.model.WeatherCondition.PARTLY, "Partly", "18°C", 0xFFE5BC63),
        com.example.data.model.WeatherSlot("16:00", "18:00", com.example.data.model.WeatherCondition.RAIN, "Rain", "15°C", 0xFF8ABCE2),
        com.example.data.model.WeatherSlot("18:00", "20:00", com.example.data.model.WeatherCondition.RAIN, "Rain", "12°C", 0xFF8DA4D0),
        com.example.data.model.WeatherSlot("20:00", "22:00", com.example.data.model.WeatherCondition.SNOW, "Sleet", "8°C", 0xFF8DA4D0),
        com.example.data.model.WeatherSlot("22:00", "24:00", com.example.data.model.WeatherCondition.SNOW, "Snow", "5°C", 0xFF9CC3E6)
    )

    @Test
    fun morningWindow060000To120000_leftIsAmAndRightIsPm() {
        listOf(
            Triple(6, 0, 0),
            Triple(9, 15, 30),
            Triple(12, 0, 0)
        ).forEach { (h, m, s) ->
            val primaryMorning = buildClockDisplayConfig(
                facePeriod = ClockPeriod.AM,
                nowHours24 = h,
                nowMins24 = h * 60 + m,
                amBlocks = amBlocks,
                pmBlocks = pmBlocks,
                amWeather = amWeather,
                pmWeather = pmWeather,
                nowMinutes = m,
                nowSeconds = s
            )
            assertTrue("Morning split at $h:$m:$s must show hands", primaryMorning.showHands)
            assertEquals("AM", primaryMorning.leftLabel)
            assertEquals("PM", primaryMorning.rightLabel)
            assertEquals("AM 06–12 • PM 12–18", primaryMorning.pillLabel)
            assertTrue(primaryMorning.wedges.any { it.block.id == "am-2" }) // 06:45-07:45 AM on left
            assertTrue(primaryMorning.wedges.any { it.block.id == "pm-3" }) // 13:00-13:50 PM on right
            assertFalse(primaryMorning.wedges.any { it.block.id == "am-1" })
            assertEquals(
                listOf("06:00", "08:00", "10:00", "12:00", "14:00", "16:00"),
                primaryMorning.weatherSlots.map { it.startTime }
            )

            val secondaryNight = buildClockDisplayConfig(
                facePeriod = ClockPeriod.PM,
                nowHours24 = h,
                nowMins24 = h * 60 + m,
                amBlocks = amBlocks,
                pmBlocks = pmBlocks,
                amWeather = amWeather,
                pmWeather = pmWeather,
                nowMinutes = m,
                nowSeconds = s
            )
            assertFalse(secondaryNight.showHands)
            assertEquals("PM", secondaryNight.leftLabel)
            assertEquals("AM", secondaryNight.rightLabel)
            assertEquals("PM 18–24 • AM 00–06", secondaryNight.pillLabel)
            assertTrue(secondaryNight.wedges.any { it.block.id == "am-1" })
            assertTrue(secondaryNight.wedges.any { it.block.id == "pm-8" })
        }
    }

    @Test
    fun afterNoon120001Through235959_bothHalvesDisplayPm() {
        listOf(
            Triple(12, 0, 1),
            Triple(14, 30, 0),
            Triple(15, 0, 0),
            Triple(19, 45, 0),
            Triple(23, 59, 59)
        ).forEach { (h, m, s) ->
            val pmConfig = buildClockDisplayConfig(
                facePeriod = ClockPeriod.PM,
                nowHours24 = h,
                nowMins24 = h * 60 + m,
                amBlocks = amBlocks,
                pmBlocks = pmBlocks,
                amWeather = amWeather,
                pmWeather = pmWeather,
                nowMinutes = m,
                nowSeconds = s
            )
            assertTrue("PM face at $h:$m:$s must show hands", pmConfig.showHands)
            assertEquals("PM", pmConfig.leftLabel)
            assertEquals("PM", pmConfig.rightLabel)
            assertEquals(ClockPeriod.PM.pillLabel, pmConfig.pillLabel)
            assertTrue(pmConfig.wedges.any { it.block.id == "pm-3" }) // 13:00-13:50 on right half
            assertTrue(pmConfig.wedges.any { it.block.id == "pm-8" }) // 19:30-20:20 on left half
            assertFalse(pmConfig.wedges.any { it.block.id == "am-2" })
            assertEquals(
                listOf("12:00", "14:00", "16:00", "18:00", "20:00", "22:00"),
                pmConfig.weatherSlots.map { it.startTime }
            )

            val flippedAmConfig = buildClockDisplayConfig(
                facePeriod = ClockPeriod.AM,
                nowHours24 = h,
                nowMins24 = h * 60 + m,
                amBlocks = amBlocks,
                pmBlocks = pmBlocks,
                amWeather = amWeather,
                pmWeather = pmWeather,
                nowMinutes = m,
                nowSeconds = s
            )
            assertFalse(flippedAmConfig.showHands)
            assertEquals("AM", flippedAmConfig.leftLabel)
            assertEquals("AM", flippedAmConfig.rightLabel)
            assertTrue(flippedAmConfig.wedges.any { it.block.id == "am-1" })
            assertTrue(flippedAmConfig.wedges.any { it.block.id == "am-2" })
            assertFalse(flippedAmConfig.wedges.any { it.block.id == "pm-8" })
        }
    }

    @Test
    fun afterMidnight000000To055959_bothHalvesDisplayPm() {
        listOf(
            Triple(0, 0, 0),
            Triple(1, 28, 0),
            Triple(3, 30, 0),
            Triple(5, 59, 59)
        ).forEach { (h, m, s) ->
            val pmConfig = buildClockDisplayConfig(
                facePeriod = ClockPeriod.PM,
                nowHours24 = h,
                nowMins24 = h * 60 + m,
                amBlocks = amBlocks,
                pmBlocks = pmBlocks,
                amWeather = amWeather,
                pmWeather = pmWeather,
                nowMinutes = m,
                nowSeconds = s
            )
            assertFalse("PM face at $h:$m:$s must not show hands during AM", pmConfig.showHands)
            assertEquals("PM", pmConfig.leftLabel)
            assertEquals("PM", pmConfig.rightLabel)
            assertEquals(pmBlocks.size, pmConfig.wedges.size)

            val amConfig = buildClockDisplayConfig(
                facePeriod = ClockPeriod.AM,
                nowHours24 = h,
                nowMins24 = h * 60 + m,
                amBlocks = amBlocks,
                pmBlocks = pmBlocks,
                amWeather = amWeather,
                pmWeather = pmWeather,
                nowMinutes = m,
                nowSeconds = s
            )
            assertTrue("AM face at $h:$m:$s must show the current-time hands", amConfig.showHands)
            assertEquals("AM", amConfig.leftLabel)
            assertEquals("AM", amConfig.rightLabel)
            assertEquals(amBlocks.size, amConfig.wedges.size)
        }
    }

    @Test
    fun exactSecondBoundariesAndFocusModeResolution_matchTwoRules() {
        assertFalse(com.example.ui.components.isMorningSplitAmPmLayout(0, 0, 0))
        assertFalse(com.example.ui.components.isMorningSplitAmPmLayout(5, 59, 59))
        assertTrue(com.example.ui.components.isMorningSplitAmPmLayout(6, 0, 0))
        assertTrue(com.example.ui.components.isMorningSplitAmPmLayout(12, 0, 0))
        assertFalse(com.example.ui.components.isMorningSplitAmPmLayout(12, 0, 1))
        assertFalse(com.example.ui.components.isMorningSplitAmPmLayout(23, 59, 59))

        val crossNoon = ScheduleBlock(
            id = "cross-12",
            period = ClockPeriod.AM,
            start = "11:30",
            end = "12:30",
            label = "Midday Prep",
            fillHex = 0xFF8ABCE2,
            icon = BlockIcon.BOOK
        )
        // At 12:00:00 -> morning AM/PM split face (ClockPeriod.AM)
        assertEquals(
            ClockPeriod.AM,
            com.example.ui.components.resolveClockFacePeriodForBlock(
                crossNoon, nowHours24 = 12, nowMins24 = 12 * 60, nowMinutes = 0, nowSeconds = 0
            )
        )
        // At 12:00:01 -> full PM face (ClockPeriod.PM)
        assertEquals(
            ClockPeriod.PM,
            com.example.ui.components.resolveClockFacePeriodForBlock(
                crossNoon, nowHours24 = 12, nowMins24 = 12 * 60, nowMinutes = 0, nowSeconds = 1
            )
        )

        val afternoonBlock = ScheduleBlock(
            id = "aft",
            period = ClockPeriod.PM,
            start = "14:00",
            end = "15:00",
            label = "Deep Work",
            fillHex = 0xFF8ABCE2,
            icon = BlockIcon.CODE
        )
        // At 14:30:00 -> Focus Mode renders full PM face (left=PM, right=PM)
        assertEquals(
            ClockPeriod.PM,
            com.example.ui.components.resolveClockFacePeriodForBlock(
                afternoonBlock, nowHours24 = 14, nowMins24 = 14 * 60 + 30, nowMinutes = 30, nowSeconds = 0
            )
        )
    }

    @Test
    fun nonCurrentDay_neverShowsClockHands_acrossAllTimeWindowsAndFaces() {
        val sampleTimes = listOf(
            Triple(0, 0, 0),
            Triple(3, 15, 0),
            Triple(5, 59, 59),
            Triple(6, 0, 0),
            Triple(9, 30, 0),
            Triple(12, 0, 0),
            Triple(12, 0, 1),
            Triple(15, 45, 0),
            Triple(21, 10, 0),
            Triple(23, 59, 59)
        )
        sampleTimes.forEach { (h, m, s) ->
            ClockPeriod.entries.forEach { period ->
                val pastConfig = buildClockDisplayConfig(
                    facePeriod = period,
                    nowHours24 = h,
                    nowMins24 = h * 60 + m,
                    amBlocks = amBlocks,
                    pmBlocks = pmBlocks,
                    amWeather = amWeather,
                    pmWeather = pmWeather,
                    nowMinutes = m,
                    nowSeconds = s,
                    isCurrentDay = false
                )
                assertFalse(
                    "Past day on $period face at $h:$m:$s must never show clock hands",
                    pastConfig.showHands
                )
            }
        }
    }
}
