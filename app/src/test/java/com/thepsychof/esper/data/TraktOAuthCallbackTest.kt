package com.thepsychof.esper.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class TraktOAuthCallbackTest {
    private val redirectUri = "https://thepsychof.github.io/Esper/doc/"

    @Test
    fun acceptsConfiguredHttpsCallbackWithOAuthParameters() {
        assertTrue(
            isExpectedTraktCallback(
                "$redirectUri?code=one-time-code&state=state-value",
                redirectUri,
            ),
        )
    }

    @Test
    fun acceptsEsperReturnCallback() {
        assertTrue(
            isExpectedTraktCallback(
                "esper://trakt/callback?code=one-time-code&state=state-value",
                redirectUri,
            ),
        )
    }

    @Test
    fun rejectsUnexpectedCallbackAuthoritiesAndPaths() {
        assertFalse(isExpectedTraktCallback("esper://other/callback?state=value", redirectUri))
        assertFalse(isExpectedTraktCallback("esper://trakt/other?state=value", redirectUri))
        assertFalse(isExpectedTraktCallback("$redirectUri#unexpected", redirectUri))
        assertFalse(isExpectedTraktCallback("https://example.com/Esper/doc/?code=value", redirectUri))
    }

    @Test
    fun callbackParametersPreserveDuplicatesAndDecodeValues() {
        val parameters = parseTraktOAuthCallbackParameters(
            "esper://trakt/callback?code=one%2Btime&state=state&state=duplicate&error=access_denied",
        )

        assertEquals(listOf("one+time"), parameters.code)
        assertEquals(listOf("state", "duplicate"), parameters.state)
        assertEquals(listOf("access_denied"), parameters.error)
    }

    @Test
    fun stateValidationRejectsMissingDuplicateAndMismatchedValues() {
        val expected = "0123456789abcdef0123456789abcdef"

        assertTrue(matchesTraktOAuthState(expected, listOf(expected)))
        assertFalse(matchesTraktOAuthState(expected, emptyList()))
        assertFalse(matchesTraktOAuthState(expected, listOf(expected, expected)))
        assertFalse(matchesTraktOAuthState(expected, listOf("different-state")))
    }

    @Test
    fun authorizationGateRejectsConcurrentConnectRequestsAndCanRetry() {
        val gate = TraktAuthorizationGate()

        assertTrue(gate.tryBegin())
        assertFalse(gate.tryBegin())
        gate.finish()
        assertTrue(gate.tryBegin())
    }
}
