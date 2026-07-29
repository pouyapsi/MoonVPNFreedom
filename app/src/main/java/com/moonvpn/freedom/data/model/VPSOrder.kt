package com.moonvpn.freedom.data.model

data class VPSOrder(
    val userEmail: String = "",
    val tonTxHash: String = "",
    val status: OrderStatus = OrderStatus.PENDING,
    val timestamp: Long = System.currentTimeMillis()
)

enum class OrderStatus(val title: String) {
    PENDING("در حال بررسی و ساخت سرور"),
    PROCESSING("در حال کانفیگ و تحویل"),
    DELIVERED("تحویل داده شد"),
    FAILED("خطا در پرداخت یا صدور")
}