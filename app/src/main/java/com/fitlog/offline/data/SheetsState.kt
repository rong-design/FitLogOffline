package com.fitlog.offline.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** No OAuth credentials live in the database. epoch invalidates scheduled work. */
@Entity(tableName="sheets_link")
data class SheetsLink(@PrimaryKey val id:Int=1,val target:String,val epoch:String,val enabled:Boolean=true,
    val problem:String="",val lastSuccess:Long?=null,val pausedForAuth:Boolean=false,
    val height:Double=175.0,val weightUnit:String="kg",val foodUnit:String="g",val lengthUnit:String="cm",val energyUnit:String="kcal")

@Entity(tableName="sheets_versions")
data class SheetsVersion(@PrimaryKey(autoGenerate=true) val sequence:Long=0,val version:String,
    val day:Long,val event:String,val created:Long,val due:Long,val mergeKey:String,
    val digest:String,val payload:String,val sent:Long?=null,val started:Boolean=false)

@Entity(tableName="edit_baselines")
data class EditBaseline(@PrimaryKey val workoutId:Long,val day:Long,val snapshot:String)
