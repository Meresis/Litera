package com.litera.app.domain.util

import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleAuthErrorFormatterTest {
    @Test fun unavailableServicesNeverExposeRawMessage() {
        for (code in listOf(17, 16, 3, 2)) {
            val text = GoogleAuthErrorFormatter.formatStatusCode(code, "Auth.Api.Identity ConnectionResult{SERVICE_INVALID}")
            assertTrue(text.isNotBlank() && "Auth.Api.Identity" !in text && "ConnectionResult{" !in text)
        }
        assertTrue(GoogleAuthErrorFormatter.playServicesError(null, "SERVICE_MISSING"))
    }


    @Test
    fun `formats developer error 10 with package and sha1 hint`() {
        val ex = ApiException(Status(CommonStatusCodes.DEVELOPER_ERROR, "Unknown"))
        val msg = GoogleAuthErrorFormatter.formatThrowable(ex, "F2:9A:28")
        assertTrue(msg.contains("code 10"))
        assertTrue(msg.contains("DEVELOPER_ERROR"))
        assertTrue(msg.contains("com.litera.app"))
        assertTrue(msg.contains("F2:9A:28"))
    }

    @Test
    fun `formats network error 7 and sign in failed 12500`() {
        val netMsg = GoogleAuthErrorFormatter.formatStatusCode(CommonStatusCodes.NETWORK_ERROR)
        assertTrue(netMsg.contains("code 7"))
        assertTrue(netMsg.contains("NETWORK_ERROR"))

        val failedMsg = GoogleAuthErrorFormatter.formatStatusCode(12500, sha1Hint = "F2:9A")
        assertTrue(failedMsg.contains("12500"))
        assertTrue(failedMsg.contains("F2:9A"))
    }

    @Test
    fun `formats timeout cancellation exception cleanly`() {
        var timeoutMsg = ""
        try {
            runBlocking {
                withTimeout(1L) {
                    kotlinx.coroutines.delay(50L)
                }
            }
        } catch (t: TimeoutCancellationException) {
            timeoutMsg = GoogleAuthErrorFormatter.formatThrowable(t)
        }
        assertTrue(timeoutMsg.contains("15 s"))
    }
}
