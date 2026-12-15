package com.fitlog.offline

import com.fitlog.offline.data.*
import com.fitlog.offline.domain.*
import org.junit.Test
import org.junit.Assert.*

class RecordPatchesTest {
    @Test fun absentFieldsPreserveAndNullExplicitlyClears() {
        val old=BodyRecordEntity(id=3,dateEpochDay=100,weightKg=75.0,bodyFatPercent=18.0,waistCm=80.0,notes="备注",photoPath="photo")
        val updated=RecordPatches.body(old,100,BodyPatch(mapOf(BodyMetric.WEIGHT to 74.0,BodyMetric.FAT to null)))
        assertEquals(74.0,updated.weightKg,0.0);assertNull(updated.bodyFatPercent)
        assertEquals(80.0,updated.waistCm!!,0.0);assertEquals(old.id,updated.id)
        assertEquals(old.notes,updated.notes);assertEquals(old.photoPath,updated.photoPath)
    }
    @Test fun firstWeightAndFiniteRangesAreRequired() {
        assertTrue(runCatching{RecordPatches.body(null,100,BodyPatch(mapOf(BodyMetric.FAT to 20.0)))}.isFailure)
        listOf(Double.NaN,Double.POSITIVE_INFINITY,19.9,501.0).forEach{value->
            assertTrue(runCatching{RecordPatches.body(null,100,BodyPatch(mapOf(BodyMetric.WEIGHT to value)))}.isFailure)
        }
    }
    @Test fun recoveryValidatesAndPreservesIndependentFields() {
        val old=RecoveryRecordEntity(dateEpochDay=100,sleepHours=8.0,fatigue=3,notes="a")
        val updated=RecordPatches.recovery(old,100,RecoveryPatch(mapOf(RecoveryMetric.HEART_RATE to 60.0)))
        assertEquals(8.0,updated.sleepHours!!,0.0);assertEquals(3,updated.fatigue);assertEquals(60,updated.restingHeartRate)
        assertTrue(runCatching{RecordPatches.recovery(old,100,RecoveryPatch(mapOf(RecoveryMetric.HEART_RATE to 60.5)))}.isFailure)
        assertTrue(runCatching{RecordPatches.recovery(old,100,RecoveryPatch(scores=mapOf(RecoveryScore.STRESS to 6)))}.isFailure)
        assertTrue(runCatching{RecordPatches.recovery(old,101,RecoveryPatch())}.isFailure)
    }
}
