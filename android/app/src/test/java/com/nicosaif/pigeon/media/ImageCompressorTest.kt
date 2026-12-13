package com.nicosaif.pigeon.media

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageCompressorTest {
    @Test
    fun sampleSize() {
        assertEquals(1, ImageCompressor.sampleSizeFor(1600, 1200, 1600))
        assertEquals(1, ImageCompressor.sampleSizeFor(3000, 2000, 1600))
        assertEquals(2, ImageCompressor.sampleSizeFor(4000, 3000, 1600))
        assertEquals(4, ImageCompressor.sampleSizeFor(8000, 6000, 1600))
    }
}
