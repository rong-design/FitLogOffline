package com.fitlog.offline

import com.fitlog.offline.domain.*
import com.fitlog.offline.data.BodyRecordEntity
import org.junit.Assert.*
import org.junit.Test

class IntervalClockTest {
    @Test fun unknownBootIdentityUsesWallTimeInsteadOfUnrelatedElapsedClock(){
        assertEquals(20L,IntervalClock.read(IntervalAnchor(100_000,90_000,-1),120_000,999_000,-1).seconds)
    }
    @Test fun noAnchorShowsNoInventedTime() {
        assertNull(IntervalClock.read(null,1000,1000,1).seconds)
        assertEquals("—",IntervalClock.format(null))
    }
    @Test fun sameBootUsesMonotonicTimeDespiteWallClockAdjustment() {
        val anchor=IntervalAnchor(100_000,10_000,1)
        val reading=IntervalClock.read(anchor,1,112_000,1)
        assertEquals(102L,reading.seconds)
        assertFalse(reading.clockChanged)
    }
    @Test fun rebootUsesPersistedWallTimeAndRejectsNegativeIntervals() {
        val anchor=IntervalAnchor(100_000,10_000,1)
        assertEquals(3601L,IntervalClock.read(anchor,3_701_000,100,2).seconds)
        val invalid=IntervalClock.read(anchor,99_000,100,2)
        assertNull(invalid.seconds)
        assertTrue(invalid.clockChanged)
    }
    @Test fun longIntervalsAreNotSilentlyCappedAtAnHour() {
        assertEquals("61:42",IntervalClock.format(3702))
    }
    @Test fun recentWeekMeansCalendarDaysNotLastSevenMeasurements() {
        val records=listOf(1L,20L,21L,24L,27L,29L,30L,31L).map {
            BodyRecordEntity(dateEpochDay=it,weightKg=80.0)
        }
        assertEquals(listOf(24L,27L,29L,30L),BodyTrends.recentWeek(records,30).map{it.dateEpochDay})
    }
}
