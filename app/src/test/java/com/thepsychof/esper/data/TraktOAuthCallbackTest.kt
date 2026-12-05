package com.thepsychof.esper.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
}
