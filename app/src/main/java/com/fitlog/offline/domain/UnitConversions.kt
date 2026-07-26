package com.fitlog.offline.domain

import kotlin.math.round

object UnitConversions {
    private const val LB_PER_KG=2.2046226218
    private const val GRAMS_PER_OZ=28.349523125
    private const val CM_PER_INCH=2.54
    private const val KJ_PER_KCAL=4.184
    fun weightFromKg(value:Double,unit:String)=if(unit=="lb")value*LB_PER_KG else value
    fun weightToKg(value:Double,unit:String)=if(unit=="lb")value/LB_PER_KG else value
    fun foodFromGrams(value:Double,unit:String)=if(unit=="oz")value/GRAMS_PER_OZ else value
    fun foodToGrams(value:Double,unit:String)=if(unit=="oz")value*GRAMS_PER_OZ else value
    fun lengthFromCm(value:Double,unit:String)=if(unit=="in")value/CM_PER_INCH else value
    fun lengthToCm(value:Double,unit:String)=if(unit=="in")value*CM_PER_INCH else value
    fun energyFromKcal(value:Double,unit:String)=if(unit=="kJ")value*KJ_PER_KCAL else value
    fun energyToKcal(value:Double,unit:String)=if(unit=="kJ")value/KJ_PER_KCAL else value
    fun oneDecimal(value:Double)=round(value*10.0)/10.0
}
