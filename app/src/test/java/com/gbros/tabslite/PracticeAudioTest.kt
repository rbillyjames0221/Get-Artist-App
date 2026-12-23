package com.gbros.tabslite

import com.gbros.tabslite.ui.practice.ChordRecognition
import com.gbros.tabslite.ui.practice.estimateChord
import org.junit.Assert.assertEquals
import org.junit.Test

class PracticeAudioTest {
    @Test fun majorChord() {
        val chroma = DoubleArray(12)
        listOf(0, 4, 7).forEach { chroma[it] = 1.0 }
        assertEquals("C", ChordRecognition.classify(chroma).label)
    }
    @Test fun minorChord() {
        val chroma = DoubleArray(12)
        listOf(9, 0, 4).forEach { chroma[it] = 1.0 }
        assertEquals("Am", ChordRecognition.classify(chroma).label)
    }
    @Test fun silence() {
        assertEquals("N", estimateChord(ShortArray(4096), 44100).label)
    }
}
