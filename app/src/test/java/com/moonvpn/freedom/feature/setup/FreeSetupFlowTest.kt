package com.moonvpn.freedom.feature.setup

import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.data.license.PlanType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeSetupFlowTest {
    @Test
    fun freeFlowAlwaysSelectsMarzbanAndOneAutomaticInbound() {
        SetupFlowRepository.startFreeInstall()
        val state = SetupFlowRepository.current()

        assertEquals(SetupMode.FRESH_INSTALL, state.mode)
        assertEquals(PlanType.FREE, state.plan)
        assertEquals(PanelType.MARZBAN, state.targetPanel)
        assertEquals(1, state.inbounds.size)
        assertTrue(state.automaticInbounds)
        assertTrue(state.inbounds.single().port in 1024..65535)
    }

    @Test
    fun plusInstallDoesNotReuseFreePlanState() {
        SetupFlowRepository.startFreeInstall()
        SetupFlowRepository.startFreshInstall()

        val state = SetupFlowRepository.current()
        assertEquals(PlanType.PLUS, state.plan)
        assertTrue(state.inbounds.isEmpty())
        assertTrue(!state.automaticInbounds)
    }
}
