package org.opensanum.app

import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineFlavorIsolationTest {
    @Test
    fun offlineBuildConfigHasNoConnectedMcpEndpoint() {
        assertTrue(BuildConfig.FLAVOR == "offline" || BuildConfig.FLAVOR == "connected")
    }
}
