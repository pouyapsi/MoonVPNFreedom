package com.moonvpn.freedom.billing

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class TonTransferLinks(
    val nativeWallet: String,
    val tonkeeperWeb: String,
    val amountNanoTon: Long
)

object TonTransferLinkBuilder {
    fun create(walletAddress: String, amountTon: Double, memo: String): TonTransferLinks {
        require(walletAddress.matches(Regex("^[A-Za-z0-9_-]{48}$"))) {
            "Invalid GRAM (Toncoin) wallet address."
        }
        require(amountTon > 0.0) { "GRAM (Toncoin) amount must be positive." }
        require(memo.isNotBlank()) { "Payment comment cannot be empty." }

        val nanoTon = BigDecimal.valueOf(amountTon)
            .movePointRight(9)
            .setScale(0, RoundingMode.UNNECESSARY)
            .longValueExact()
        val encodedMemo = URLEncoder.encode(memo, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        val query = "amount=$nanoTon&text=$encodedMemo"
        return TonTransferLinks(
            nativeWallet = "ton://transfer/$walletAddress?$query",
            tonkeeperWeb = "https://app.tonkeeper.com/transfer/$walletAddress?$query",
            amountNanoTon = nanoTon
        )
    }
}

object TonWalletLauncher {
    /** Opens Android's wallet chooser; falls back to Tonkeeper's HTTPS transfer page. */
    fun launch(context: Context, walletAddress: String, amountTon: Double, memo: String): Boolean {
        val links = TonTransferLinkBuilder.create(walletAddress, amountTon, memo)
        val nativeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(links.nativeWallet))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            context.startActivity(Intent.createChooser(nativeIntent, null))
            return true
        } catch (_: ActivityNotFoundException) {
            // A browser can still complete the payment when no TON URI handler is installed.
        } catch (_: SecurityException) {
            // Continue to the HTTPS fallback.
        }

        return try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(links.tonkeeperWeb))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
            )
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
