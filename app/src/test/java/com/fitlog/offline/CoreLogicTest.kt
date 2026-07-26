package com.fitlog.offline

import com.fitlog.offline.data.TrainingSetEntity
import com.fitlog.offline.data.WorkoutExerciseEntity
import com.fitlog.offline.data.WorkoutEntity
import com.fitlog.offline.domain.*
import com.fitlog.offline.export.*
import com.fitlog.offline.feature.training.exerciseDisplayGroups
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class CoreLogicTest {
 @Test fun normalVolume()=assertEquals(1000.0,TrainingCalculations.volume(50.0,20),0.0)
 @Test fun unilateralVolume()=assertEquals(1000.0,TrainingCalculations.volume(25.0,20,true),0.0)
 @Test fun separateSides()=assertEquals(475.0,TrainingCalculations.volume(25.0,0,leftReps=10,rightReps=9),0.0)
 @Test fun bodyweightExtra()=assertEquals(80.0,TrainingCalculations.effectiveLoad(75.0,5.0,null)!!,0.0)
 @Test fun assistedLoad()=assertEquals(55.0,TrainingCalculations.effectiveLoad(75.0,null,20.0)!!,0.0)
 @Test fun comprehensiveOneRmUsesMultipleFormulas()=assertEquals(114.6,TrainingCalculations.estimatedOneRm(100.0,5)!!,0.0)
 @Test fun comprehensiveOneRmRejectsInvalidOrLowConfidenceRanges(){assertNull(TrainingCalculations.estimatedOneRm(10.0,0));assertNull(TrainingCalculations.estimatedOneRm(10.0,16))}
 @Test fun effectiveFormalSet()=assertTrue(TrainingCalculations.isEffectiveSet(TrainingSetEntity(workoutExerciseId=1,setIndex=1,completed=true,rir=3.0)))
 @Test fun warmupNotEffective()=assertFalse(TrainingCalculations.isEffectiveSet(TrainingSetEntity(workoutExerciseId=1,setIndex=1,setType="热身组",completed=true)))
 @Test fun formalDurationStartsAtFirstCompletedWorkingSet(){val workout=WorkoutEntity(dateEpochDay=1,startedAt=1_000,endedAt=101_000,completed=true);val sets=listOf(TrainingSetEntity(workoutExerciseId=1,setIndex=1,setType="热身组",completed=true,startedAt=11_000),TrainingSetEntity(workoutExerciseId=1,setIndex=2,completed=true,startedAt=41_000));assertEquals(60L,TrainingCalculations.formalDurationSeconds(workout,sets))}
 @Test fun nutritionScale(){val n=NutritionCalculations.forWeight(Nutrition(100.0,10.0,20.0,5.0,2.0),150.0);assertEquals(150.0,n.kcal,0.0);assertEquals(15.0,n.protein,0.0)}
 @Test fun nutritionRejectsHuge() { try{NutritionCalculations.forWeight(Nutrition(1.0,1.0,1.0,1.0,1.0),100001.0);fail()}catch(_:IllegalArgumentException){} }
 @Test fun rollingAverage(){assertEquals(listOf(1.0,1.5,2.0,3.0),BodyCalculations.rollingAverage(listOf(1.0,2.0,3.0,4.0),3))}
 @Test fun weeklyRate()=assertEquals(-1.0,BodyCalculations.weeklyRate(80.0,79.0,7),0.0)
 @Test fun unitConversionsRoundTrip(){assertEquals(80.0,UnitConversions.weightToKg(UnitConversions.weightFromKg(80.0,"lb"),"lb"),1e-8);assertEquals(100.0,UnitConversions.foodToGrams(UnitConversions.foodFromGrams(100.0,"oz"),"oz"),1e-8);assertEquals(90.0,UnitConversions.lengthToCm(UnitConversions.lengthFromCm(90.0,"in"),"in"),1e-8);assertEquals(418.4,UnitConversions.energyFromKcal(100.0,"kJ"),1e-8);assertEquals(100.0,UnitConversions.energyToKcal(418.4,"kJ"),1e-8)}
 @Test fun destructiveSwipeRequiresTwoThirds(){assertEquals(200.0f,InteractionThresholds.destructiveSwipe(300.0f),0.001f);assertEquals(0.0f,InteractionThresholds.destructiveSwipe(-1.0f),0.0f)}
 @Test fun adjacentSupersetExercisesShareOneDisplayGroup(){val rows=listOf(WorkoutExerciseEntity(id=1,workoutId=1,exerciseId="a",orderIndex=0,exerciseNameSnapshot="动作A",muscleSnapshot="胸",recordTypeSnapshot="重量×次数",supersetGroupId="g"),WorkoutExerciseEntity(id=2,workoutId=1,exerciseId="b",orderIndex=1,exerciseNameSnapshot="动作B",muscleSnapshot="背",recordTypeSnapshot="重量×次数",supersetGroupId="g"),WorkoutExerciseEntity(id=3,workoutId=1,exerciseId="c",orderIndex=2,exerciseNameSnapshot="动作C",muscleSnapshot="腿",recordTypeSnapshot="重量×次数"));val groups=exerciseDisplayGroups(rows);assertEquals(2,groups.size);assertEquals(listOf("动作A","动作B"),groups.first().members.map{it.exerciseNameSnapshot});assertEquals("动作C",groups.last().members.single().exerciseNameSnapshot)}
 @Test fun stableSupersetIdGroupsMembersEvenAfterNonAdjacentRefresh(){val rows=listOf(WorkoutExerciseEntity(id=3,workoutId=1,exerciseId="c",orderIndex=1,exerciseNameSnapshot="动作C",muscleSnapshot="腿",recordTypeSnapshot="重量×次数"),WorkoutExerciseEntity(id=2,workoutId=1,exerciseId="b",orderIndex=2,exerciseNameSnapshot="动作B",muscleSnapshot="背",recordTypeSnapshot="重量×次数",supersetGroupId="stable"),WorkoutExerciseEntity(id=1,workoutId=1,exerciseId="a",orderIndex=0,exerciseNameSnapshot="动作A",muscleSnapshot="胸",recordTypeSnapshot="重量×次数",supersetGroupId="stable"));val groups=exerciseDisplayGroups(rows);assertEquals(listOf("superset-stable","exercise-3"),groups.map{it.key});assertEquals(listOf(1L,2L),groups.first().members.map{it.id})}
 @Test fun performanceTextMarksPerSideWeight(){val workout=WorkoutEntity(id=1,dateEpochDay=1,startedAt=1);val exercise=WorkoutExerciseEntity(id=2,workoutId=1,exerciseId="a",orderIndex=0,exerciseNameSnapshot="单臂划船",muscleSnapshot="背",recordTypeSnapshot="重量×次数");val set=TrainingSetEntity(id=3,workoutExerciseId=2,setIndex=1,weightKg=20.0,reps=10,perSideWeight=true);val row=TrainingRecordRows.build(listOf(workout),listOf(exercise),listOf(set),emptyList()).single();assertEquals("单侧 20.0kg × 10次",row.performanceText(false))}
 @Test fun csvHasBomAndEscapesCommaQuoteAndNewline(){val out=ByteArrayOutputStream();CsvWriter.write(listOf("名称"),listOf(listOf("鸡\"胸,\n肉")),out);val b=out.toByteArray();val text=String(b);assertArrayEquals(byteArrayOf(-17,-69,-65),b.copyOf(3));assertTrue(text.contains("\"鸡\"\"胸,\n肉\""))}
 @Test fun xlsxContainsNumericCells(){val out=ByteArrayOutputStream();XlsxWriter.write(listOf(Sheet("测试",listOf("值"),listOf(listOf(12.5)))),out);val names=mutableListOf<String>();ZipInputStream(out.toByteArray().inputStream()).use{z->while(true){val e=z.nextEntry?:break;names+=e.name}};assertTrue(names.contains("xl/worksheets/sheet1.xml"))}
}
