package com.moonvpn.freedom.data.network

data class VpnTransferBudget(val downloadBytes: Int, val uploadBytes: Int) {
    init {
        require(downloadBytes >= 32 * 1024)
        require(uploadBytes >= 16 * 1024)
    }

    companion object {
        val STANDARD = VpnTransferBudget(4 * 1024 * 1024, 1024 * 1024)
        // Five short independent rounds provide robust mobile evidence within the data cap.
        val LOW_DATA = VpnTransferBudget(64 * 1024, 16 * 1024)
    }
}
