package com.theblankstate.preamble.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcrastinationScorerTest {

    @Test
    fun zeroDelayedTasksProducesZeroClearScore() {
        val summary = ProcrastinationScorer.score(
            ProcrastinationSnapshot(
                activeCount = 8,
                delayedCount = 0,
                chronicCount = 0,
                totalDelayDays = 0,
                maxDelayDays = 0,
            )
        )
        assertEquals(0, summary.score)
        assertEquals(ProcrastinationLevel.CLEAR, summary.level)
    }

    @Test
    fun singleOneDayDelayProducesLightScore() {
        val summary = ProcrastinationScorer.score(
            ProcrastinationSnapshot(
                activeCount = 5,
                delayedCount = 1,
                chronicCount = 0,
                totalDelayDays = 1,
                maxDelayDays = 1,
            )
        )
        assertEquals(12, summary.score)
        assertEquals(ProcrastinationLevel.LIGHT, summary.level)
    }

    @Test
    fun chronicTaskMovesIntoModerateTier() {
        val summary = ProcrastinationScorer.score(
            ProcrastinationSnapshot(
                activeCount = 4,
                delayedCount = 1,
                chronicCount = 1,
                totalDelayDays = 5,
                maxDelayDays = 5,
            )
        )
        assertTrue("Expected score in 30..59, was ${summary.score}", summary.score in 30..59)
        assertEquals(ProcrastinationLevel.MODERATE, summary.level)
    }

    @Test
    fun multipleChronicTasksReachHighAndCapAtHundred() {
        val multi = ProcrastinationScorer.score(
            ProcrastinationSnapshot(
                activeCount = 6,
                delayedCount = 3,
                chronicCount = 3,
                totalDelayDays = 24,
                maxDelayDays = 12,
            )
        )
        assertEquals(ProcrastinationLevel.HIGH, multi.level)
        assertTrue(multi.score in 60..100)

        val extreme = ProcrastinationScorer.score(
            ProcrastinationSnapshot(
                activeCount = 20,
                delayedCount = 20,
                chronicCount = 20,
                totalDelayDays = 400,
                maxDelayDays = 60,
            )
        )
        assertEquals(100, extreme.score)
        assertEquals(ProcrastinationLevel.HIGH, extreme.level)
    }
}
