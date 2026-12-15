@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
package com.fitlog.offline

import com.fitlog.offline.session.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.Assert.*

class SessionStateTest {
    @Test fun backgroundFileOperationReportsFailureAndExplicitRetry()=runTest {
        val operations=LocalDataOperations(backgroundScope);var fail=true;var done=false
        operations.run("导出"){check(!fail){"写入失败"};done=true}
        val failed=operations.state.first{!it.busy};assertEquals("写入失败",failed.error);assertFalse(done)
        fail=false;operations.retry()
        val success=operations.state.first{!it.busy&&it.error==null};assertNotNull(success.succeededAt);assertTrue(done)
    }
    @Test fun failureRetainsUndoAndNewEditInvalidatesRedo()=runTest {
        val history=SessionUndoHistory();var fail=true;var value=1
        history.record(SessionUndoEntry({check(!fail){"失败"};value=0},{value=1}))
        assertFalse(history.undo());assertEquals(1,history.state.value.undoCount)
        fail=false;assertTrue(history.undo());assertEquals(0,value)
        assertTrue(history.redo());assertEquals(1,value)
        history.undo();history.record(SessionUndoEntry({},{}));assertEquals(0,history.state.value.redoCount)
    }
    @Test fun concurrentUndoIsSerializedAndStoreSurvivesNavigation()=runTest {
        val store=SessionUndoStore();val history=store.history("body");val result=mutableListOf<Int>()
        repeat(2){n->history.record(SessionUndoEntry({delay(1);result+=n},{}))}
        coroutineScope{repeat(2){launch{history.undo()}}}
        assertEquals(listOf(1,0),result);assertSame(history,store.history("body"))
        store.clearAll();assertEquals(0,history.state.value.redoCount)
    }
    @Test fun writesStayOrderedThroughFailureAndRetry()=runTest {
        val queue=SessionWriteQueue(backgroundScope,UnconfinedTestDispatcher(testScheduler))
        val result=mutableListOf<Int>();var fail=true
        queue.submit{check(!fail){"磁盘忙"};result+=1};queue.submit{result+=2}
        assertTrue(runCatching{queue.flush()}.isFailure);assertTrue(result.isEmpty())
        fail=false;queue.retry();queue.flush()
        assertEquals(listOf(1,2),result);assertNull(queue.error.value)
        queue.close()
    }
}
