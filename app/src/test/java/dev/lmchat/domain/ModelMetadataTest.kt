package dev.lmchat.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelMetadataTest {
    @Test fun mergeKeepsKnownValuesWhenRefreshOmitsThem() {
        val previous = ModelMetadata(supportsImages = true, contextLength = 32768)
        assertEquals(previous, ModelMetadata().mergeWith(previous))
        assertEquals(
            ModelMetadata(supportsImages = false, contextLength = 16384),
            ModelMetadata(supportsImages = false, contextLength = 16384).mergeWith(previous),
        )
    }
}
