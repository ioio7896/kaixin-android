package com.example.offlineime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PadRulesTest {
    @Test fun paneTransitions() {
        assertEquals(listOf(1,2,2,3), listOf(599,600,1099,1100).map(PadRules::panes))
    }
    @Test fun gridsRespectAvailableWidth() {
        assertEquals(listOf(2,2,3,3,4),listOf(600,759,760,1023,1024).map(PadRules::columns))
    }
    @Test fun snapNeverMovesOutsideWindow() {
        assertEquals(0,PadRules.snap(16,600,20))
        assertEquals(600,PadRules.snap(587,600,20))
        assertEquals(450,PadRules.snap(450,600,20))
        assertEquals(0,PadRules.snap(12,-10,20))
        for (x in -20..500) assertTrue(PadRules.snap(x,400,20) in 0..400)
    }
    @Test fun sizesFitShortWindows() {
        for(width in listOf(600,720,840,1024,1200)) {
            val landscape=PadRules.height(width,true)
            assertTrue(landscape<PadRules.height(width,false))
            assertTrue(KeyboardSizing.panelHeight(400,landscape,true)<=240)
        }
    }
}
