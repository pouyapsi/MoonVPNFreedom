package com.moonvpn.freedom.provisioning

import java.security.SecureRandom

object SecurePortAllocator {
    private val blocked = setOf(
        20, 21, 22, 23, 25, 53, 67, 68, 80, 110, 123, 143, 443,
        465, 587, 993, 995, 3306, 5432, 6379, 8000
    )

    fun allocate(
        count: Int,
        occupied: Set<Int>,
        random: SecureRandom = SecureRandom()
    ): List<Int> {
        require(count in 1..20)
        val unavailable = occupied + blocked
        val result = linkedSetOf<Int>()
        repeat(20_000) {
            if (result.size == count) return result.toList()
            val candidate = 20_000 + random.nextInt(40_001)
            if (candidate !in unavailable) result += candidate
        }
        error("Could not allocate $count unused ports.")
    }
}
