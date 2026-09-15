package com.moonvpn.freedom.feature.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class LibXrayContractTest {
    @Test
    fun `bundled v26 contract uses supported invoke fields`() {
        assertEquals(1, LibXrayContract.API_VERSION)
        assertEquals("runXrayFromJson", LibXrayContract.RUN_JSON_METHOD)
        assertEquals("configJSON", LibXrayContract.CONFIG_JSON_KEY)
        assertEquals("configPath", LibXrayContract.CONFIG_PATH_KEY)
    }
}
