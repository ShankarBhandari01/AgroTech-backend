package com.farmerxential.agri.audit

import com.farmerxential.agri.core.observability.DefaultObservationPolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

/**
 * Task 2 of the activity-audit-capture plan: UserAgentParser is pure substring matching, no
 * dependency. Real UA strings for the browsers that matter, plus the fallbacks the plan calls
 * out explicitly — a common browser silently resolving to "unknown" is the failure that matters.
 */
class ObservationPolicyUserAgentTest {

    @ParameterizedTest(name = "{0} -> {1}/{2}/{3}")
    @MethodSource("userAgents")
    fun `parses device, os and browser`(
        userAgent: String?,
        expectedDevice: String,
        expectedOs: String,
        expectedBrowser: String
    ) {
        val info = DefaultObservationPolicy().describeClient(userAgent)
        assertEquals(expectedDevice, info.deviceType)
        assertEquals(expectedOs, info.osName)
        assertEquals(expectedBrowser, info.browserName)
    }

    companion object {
        @JvmStatic
        fun userAgents(): Stream<Arguments> = Stream.of(
            // Current Chrome on Android
            Arguments.of(
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
                    "Chrome/126.0.0.0 Mobile Safari/537.36",
                "mobile", "Android", "Chrome"
            ),
            // Safari on iOS
            Arguments.of(
                "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 " +
                    "(KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1",
                "mobile", "iOS", "Safari"
            ),
            // Desktop Firefox
            Arguments.of(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:127.0) Gecko/20100101 Firefox/127.0",
                "desktop", "Windows", "Firefox"
            ),
            // A bot
            Arguments.of(
                "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)",
                "bot", "unknown", "bot"
            ),
            // Empty string
            Arguments.of("", "unknown", "unknown", "unknown"),
            // Garbage string
            Arguments.of("asdkjhasdkjh12312", "unknown", "unknown", "unknown"),
            // Null
            Arguments.of(null, "unknown", "unknown", "unknown")
        )
    }
}
