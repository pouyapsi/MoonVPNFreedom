package com.moonvpn.freedom.data.model

data class VPSOrder(
    val userEmail: String = "",
    val tonTxHash: String = "",
    val status: OrderStatus = OrderStatus.PENDING,
    val timestamp: Long = System.currentTimeMillis()
)

enum class OrderStatus(val title: String) {
    PENDING("Reviewing and creating the server"),
    PROCESSING("Configuring and preparing delivery"),
    DELIVERED("Delivered"),
    FAILED("Payment or provisioning failed")
}

