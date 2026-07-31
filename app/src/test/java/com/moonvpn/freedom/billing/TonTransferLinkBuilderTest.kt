package com.moonvpn.freedom.billing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TonTransferLinkBuilderTest {
    @Test fun createsExactFourTonTransferWithEncodedComment() {
        val links = TonTransferLinkBuilder.create(
            TonPaymentManager.RECEIVER_WALLET_ADDRESS,
            4.0,
            "PLUS TEST 42"
        )

        assertEquals(4_000_000_000L, links.amountNanoTon)
        assertTrue(links.nativeWallet.startsWith("ton://transfer/${TonPaymentManager.RECEIVER_WALLET_ADDRESS}"))
        assertTrue(links.nativeWallet.contains("amount=4000000000"))
        assertTrue(links.nativeWallet.endsWith("text=PLUS%20TEST%2042"))
        assertTrue(links.tonkeeperWeb.startsWith("https://app.tonkeeper.com/transfer/"))
    }
}
