package com.interbus.ondaplayer.playback

import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RouteRecoveryTest {
    private class Port:RoutePlayer {
        var value:RouteSnapshot?=RouteSnapshot("same-song-occurrence-2",12345,true)
        var closes=0;val prepared=mutableListOf<Pair<RouteSnapshot,Boolean>>()
        override fun snapshot()=value
        override fun suspendOutput(){closes++;value=value?.copy(wasPlaying=false)}
        override fun matches(snapshot:RouteSnapshot)=value?.key==snapshot.key
        override fun prepareRoute(snapshot:RouteSnapshot,resume:Boolean){check(closes>prepared.size);prepared+=snapshot to resume;value=snapshot.copy(wasPlaying=resume)}
    }
    @Test fun connectPreservesPositionAndIntentAfterClosingOldOutput()=runTest {
        val port=Port();val recovery=RouteRecovery(this,port,{true},{true},nowMs={testScheduler.currentTime})
        recovery.request(RouteChange.CONNECTED);assertEquals(1,port.closes);assertTrue(port.prepared.isEmpty())
        advanceUntilIdle();assertEquals(listOf(RouteSnapshot("same-song-occurrence-2",12345,true) to true),port.prepared)
    }
    @Test fun disconnectCoalescesWithAddedEventWithoutLosingPlayIntent()=runTest {
        val port=Port();var wired=false;val recovery=RouteRecovery(this,port,{wired},{true},nowMs={testScheduler.currentTime})
        recovery.request(RouteChange.DISCONNECTED);advanceTimeBy(100);wired=true;recovery.request(RouteChange.CONNECTED)
        advanceUntilIdle();assertEquals(1,port.prepared.size);assertTrue(port.prepared.single().second);assertEquals(12345L,port.prepared.single().first.positionMs)
    }
    @Test fun lateWiredAdditionCanResumeButDoesNotResumeOnSpeaker()=runTest {
        val port=Port();var wired=false;val recovery=RouteRecovery(this,port,{wired},{true},nowMs={testScheduler.currentTime})
        recovery.request(RouteChange.DISCONNECTED);advanceUntilIdle();assertFalse(port.prepared.last().second)
        advanceTimeBy(400);wired=true;recovery.request(RouteChange.CONNECTED);advanceUntilIdle();assertTrue(port.prepared.last().second)
    }
    @Test fun removingHeadsetAlwaysPausesEvenIfDeviceEnumerationIsLate()=runTest {
        val port=Port();val recovery=RouteRecovery(this,port,{true},{true})
        recovery.request(RouteChange.REMOVED);recovery.request(RouteChange.DISCONNECTED);advanceUntilIdle()
        assertFalse(port.prepared.single().second)
    }
    @Test fun userPreferenceAndPreviouslyPausedStateNeverAutoplay()=runTest {
        val port=Port();val recovery=RouteRecovery(this,port,{true},{false})
        recovery.request(RouteChange.CONNECTED);advanceUntilIdle();assertFalse(port.prepared.single().second)
        port.prepared.clear();port.value=port.value!!.copy(wasPlaying=false)
        RouteRecovery(this,port,{true},{true}).request(RouteChange.CONNECTED);advanceUntilIdle();assertFalse(port.prepared.single().second)
    }
    @Test fun explicitUserActionCancelsDelayedRestoreAndDeferredResume()=runTest {
        val port=Port();val recovery=RouteRecovery(this,port,{true},{true})
        recovery.request(RouteChange.CONNECTED);advanceTimeBy(100);recovery.cancel();advanceUntilIdle();assertTrue(port.prepared.isEmpty())
    }
    @Test fun changedCurrentOccurrenceIsNotOverwrittenWithOldSnapshot()=runTest {
        val port=Port();val recovery=RouteRecovery(this,port,{true},{true})
        recovery.request(RouteChange.CONNECTED);port.value=RouteSnapshot("same-song-occurrence-3",5,true)
        advanceUntilIdle();assertTrue(port.prepared.isEmpty())
    }
    @Test fun repeatedNativeFaultsAreBoundedAndCannotCreateRetryLoop()=runTest {
        val port=Port();val recovery=RouteRecovery(this,port,{true},{true})
        repeat(2){assertTrue(recovery.request(RouteChange.DISCONNECTED));advanceUntilIdle()}
        assertFalse(recovery.request(RouteChange.DISCONNECTED));assertEquals(2,port.prepared.size)
    }
    @Test fun expiredDeferredIntentDoesNotAutoplayOnMuchLaterConnection()=runTest {
        val port=Port();var wired=false;val recovery=RouteRecovery(this,port,{wired},{true},nowMs={testScheduler.currentTime})
        recovery.request(RouteChange.DISCONNECTED);advanceUntilIdle();advanceTimeBy(3000);wired=true
        recovery.request(RouteChange.CONNECTED);advanceUntilIdle();assertFalse(port.prepared.last().second)
    }
    @Test fun aFreshFaultDoesNotInheritThePreviousCompletedRouteEvent()=runTest {
        val port=Port();var wired=true;val recovery=RouteRecovery(this,port,{wired},{true},nowMs={testScheduler.currentTime})
        recovery.request(RouteChange.CONNECTED);advanceUntilIdle();assertTrue(port.prepared.last().second)
        wired=false;recovery.request(RouteChange.DISCONNECTED);advanceUntilIdle();assertFalse(port.prepared.last().second)
        wired=true;recovery.request(RouteChange.CONNECTED);advanceUntilIdle();assertTrue(port.prepared.last().second)
    }
}
