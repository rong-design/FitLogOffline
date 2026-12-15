package com.fitlog.offline.data

/** Stable member IDs preserve super-set membership and its canonical last member. */
fun workoutUnitOrder(rows:List<WorkoutExerciseEntity>):List<List<Long>> {
    val sorted=rows.sortedWith(compareBy({it.orderIndex},{it.id}))
    val consumed=mutableSetOf<Long>()
    return buildList {
        sorted.forEach { row ->
            if(row.id !in consumed){
                val members=row.supersetGroupId?.let{group->sorted.filter{it.supersetGroupId==group}}?:listOf(row)
                add(members.map{it.id});consumed.addAll(members.map{it.id})
            }
        }
    }
}
