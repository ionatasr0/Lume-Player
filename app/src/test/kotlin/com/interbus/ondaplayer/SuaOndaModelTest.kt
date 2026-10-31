package com.interbus.ondaplayer

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlinx.coroutines.*

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk=[28])
class SuaOndaModelTest {
    @Test fun listeningLabelsMatchExistingPage(){
        assertEquals("0 minutos",SuaOndaFormat.listening(0))
        assertEquals("menos de 1 minuto",SuaOndaFormat.listening(1))
        assertEquals("1 hora",SuaOndaFormat.listening(3_600_000))
        assertEquals("42 horas e 18 minutos",SuaOndaFormat.listening((42*60+18)*60_000L))
        assertEquals("3 h 05 min",SuaOndaFormat.short(185*60_000L))
        assertEquals("1 reprodução",SuaOndaFormat.plays(1))
        assertEquals("1.234 reproduções",SuaOndaFormat.plays(1234))
        assertEquals("month",SuaOndaFormat.period("invalid"))
    }
    @Test fun chartsKeepLocalCalendarWeekMonthYearAndAllBuckets(){
        val now=LocalDate.of(2026,10,31)
        val week=SuaOndaFormat.bars(SuaOndaReport(period="week",from=20261026,series=mapOf(20261026 to 2000L,20261031 to 1000L)),now)
        assertEquals(7,week.size);assertEquals("S",week.first().label);assertEquals(1f,week.first().height,.0001f)
        assertEquals(1,week.count{it.current});assertEquals(.5f,week[5].height,.0001f)
        val month=SuaOndaFormat.bars(SuaOndaReport(series=mapOf(20261031 to 9000L)),now)
        assertEquals(31,month.size);assertTrue(month.last().current)
        val year=SuaOndaFormat.bars(SuaOndaReport(period="year",series=mapOf(20260101 to 100L,20260102 to 200L,20261031 to 300L,20251031 to 500L)),now)
        assertEquals(10,year.size);assertEquals(300L,year.first().ms);assertEquals(300L,year.last().ms)
        val all=SuaOndaFormat.bars(SuaOndaReport(period="all",series=mapOf(202511 to 100L,202610 to 200L)),now)
        assertEquals(12,all.size);assertEquals(100L,all.first().ms);assertEquals(200L,all.last().ms)
        assertTrue(SuaOndaFormat.bars(SuaOndaReport(period="today"),now).isEmpty())
    }
    @Test fun aLatePlayerFinishCannotRevealHotbarUnderANewerPlayer(){
        val first=Any();val second=Any()
        SmoothPlayerHandoff.showPlayer(first);SmoothPlayerHandoff.showPlayer(second)
        assertFalse(SmoothPlayerHandoff.hidePlayer(first));assertTrue(SmoothPlayerHandoff.playerVisible)
        assertTrue(SmoothPlayerHandoff.hidePlayer(second));assertFalse(SmoothPlayerHandoff.playerVisible)
    }
    @Test fun playbackChangesWakeObserversWithoutAnArtificialPollingDelay()=runBlocking {
        val seen=PlaybackSignal.version.value
        val waiter=async(start=CoroutineStart.UNDISPATCHED){PlaybackSignal.await(seen,2000)}
        PlaybackSignal.bump()
        withTimeout(500){waiter.await()}
        val before=PlaybackSignal.version.value
        coroutineScope{repeat(100){launch(Dispatchers.Default){PlaybackSignal.bump()}}}
        assertEquals(before+100,PlaybackSignal.version.value)
    }
}
