package com.menure.app.data.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun `isNewerVersion detects minor and major increments`() {
        assertTrue(AppUpdateChecker.isNewerVersion("v0.2.0", "0.1.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("0.1.1", "0.1.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.0.0", "0.9.9"))
        assertTrue(AppUpdateChecker.isNewerVersion("0.2", "0.1.5"))
    }

    @Test
    fun `isNewerVersion returns false when equal or older`() {
        assertFalse(AppUpdateChecker.isNewerVersion("v0.1.0", "0.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("0.1.0", "v0.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("0.0.9", "0.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("0.1.0-beta", "0.1.0"))
    }
}
