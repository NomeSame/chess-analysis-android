package com.example.chessanalysis.engine

import org.junit.Assert.*
import org.junit.Test

class GameClockTest {
    @Test fun elapsedTimeAndIncrementBelongToTheMover() {
        var now = 0L
        val clock = GameClock { now }
        clock.start(60_000, true)
        now = 5_000
        assertEquals(55_000, clock.remaining(true))
        clock.movePlayed(false, 2_000)
        clock.movePlayed(false, 2_000)
        now = 8_000
        assertEquals(57_000, clock.remaining(true))
        assertEquals(57_000, clock.remaining(false))
    }
    @Test fun expiredClockCannotBeRevivedByIncrement() {
        var now = 0L
        val clock = GameClock { now }
        clock.start(1_000, true)
        now = 1_001
        clock.movePlayed(false, 10_000)
        assertEquals(true, clock.expiredSide())
    }
    @Test fun stoppingAndResettingHaveDistinctEffects() {
        var now = 0L
        val clock = GameClock { now }
        clock.start(60_000, false)
        now = 1_500
        clock.stop()
        now = 10_000
        assertEquals(58_500, clock.remaining(false))
        assertTrue(clock.active)
        clock.reset()
        assertFalse(clock.active)
        assertNull(clock.expiredSide())
    }
}
