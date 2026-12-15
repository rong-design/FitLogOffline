package com.fitlog.offline.feature.nutrition

import androidx.lifecycle.*
import androidx.lifecycle.viewmodel.CreationExtras
import com.fitlog.offline.data.*
import com.fitlog.offline.session.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
internal class NutritionWorkbenchViewModel(private val repo:FitLogRepository,private val writer:SessionWriteQueue,val undo:SessionUndoHistory,private val saved:SavedStateHandle=SavedStateHandle()):ViewModel() {
    val day=saved.getStateFlow("nutrition.day",LocalDate.now().toEpochDay())
    val meal=saved.getStateFlow("nutrition.meal","早餐")
    val entries=day.flatMapLatest{repo.dao.foodEntries(it)}.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),emptyList())
    val pending=writer.pending;val error=writer.error
    private val _editRevision=MutableStateFlow(0L)
    val editRevision=_editRevision.asStateFlow()
    fun followToday(today:Long){
        val previous=saved.get<Long>("nutrition.today")?:today
        if(day.value==previous&&previous!=today)selectDay(today)
        saved["nutrition.today"]=today
    }
    fun selectDay(value:Long){saved["nutrition.day"]=value}
    fun selectMeal(value:String){saved["nutrition.meal"]=value}
    private class Batch(val id:Long?,var time:Long,var after:List<FoodEntryEntity>)
    private var recent:Batch?=null
    fun change(day:Long= this.day.value,mergeId:Long?=null,action:suspend ()->Unit)=writer.submit {
        val result=repo.changeFoodDay(day,action)
        if(result.before==result.after)return@submit
        val now=android.os.SystemClock.elapsedRealtime()
        val prior=recent
        if(mergeId!=null&&prior!=null&&prior.id==mergeId&&now-prior.time<3000&&prior.after==result.before){
            prior.after=result.after
            prior.time=now
        }else{
            val batch=Batch(mergeId,now,result.after)
            recent=batch
            undo.record(SessionUndoEntry(
                {repo.restoreFoodDay(day,batch.after,result.before)},
                {repo.restoreFoodDay(day,result.before,batch.after)},"饮食记录"))
        }
    }
    fun add(food:FoodIngredientEntity,day:Long=this.day.value,meal:String=this.meal.value)=change(day){repo.addFood(day,meal,food,food.defaultGrams)}
    fun grams(entry:FoodEntryEntity,grams:Double)=change(entry.dateEpochDay,entry.id){repo.editFoodEntry(entry.id,grams=grams)}
    fun adjust(entry:FoodEntryEntity,delta:Double)=change(entry.dateEpochDay,entry.id){repo.editFoodEntry(entry.id,delta=delta)}
    fun remove(entry:FoodEntryEntity)=change(entry.dateEpochDay){repo.deleteFoodEntry(entry)}
    fun edit(entry:FoodEntryEntity)=change(entry.dateEpochDay){repo.editFoodEntry(entry.id,entry.grams,meal=entry.meal,notes=entry.notes);_editRevision.update{it+1}}
    fun undo(){writer.submit{recent=null;if(undo.undo())_editRevision.update{it+1}}}
    fun redo(){writer.submit{recent=null;if(undo.redo())_editRevision.update{it+1}}}
    fun retry()=writer.retry()
    class Factory(private val repo:FitLogRepository,private val queue:SessionWriteQueue,private val undo:SessionUndoHistory):ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST") override fun <T:ViewModel> create(modelClass:Class<T>,extras:CreationExtras):T=NutritionWorkbenchViewModel(repo,queue,undo,extras.createSavedStateHandle()) as T
    }
}
