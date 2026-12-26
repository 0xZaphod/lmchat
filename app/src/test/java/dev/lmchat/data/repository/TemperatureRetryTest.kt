package dev.lmchat.data.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemperatureRetryTest {
    @Test fun detectsTemperatureOneRestrictions() {
        assertTrue(
            requiresTemperatureOne(
                RuntimeException(
                    "Upstream request failed: [invalid_request_error] invalid temperature: only 1 is allowed for this model (HTTP 400)",
                ),
            ),
        )
        assertTrue(requiresTemperatureOne(RuntimeException("temperature must be 1 for this model")))
        assertFalse(requiresTemperatureOne(RuntimeException("invalid temperature: expected 0-2")))
        assertFalse(requiresTemperatureOne(RuntimeException("rate limited")))
    }
}
