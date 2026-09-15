package com.moonvpn.freedom.data.network

class SshProbeOutputParser {

    fun parse(
        host: String,
        port: Int,
        output: String
    ): NetworkProbeResult {

        val packetLoss =
            Regex("""([\d.]+)%\s*packet loss""")
                .find(output)
                ?.groupValues
                ?.getOrNull(1)
                ?.toDoubleOrNull()

        val rttLine =
            Regex(
                """rtt .* = ([\d.]+)/([\d.]+)/([\d.]+)/([\d.]+)"""
            )
                .find(output)

        val average =
            rttLine
                ?.groupValues
                ?.getOrNull(2)
                ?.toDoubleOrNull()

        val min =
            rttLine
                ?.groupValues
                ?.getOrNull(1)
                ?.toDoubleOrNull()

        val max =
            rttLine
                ?.groupValues
                ?.getOrNull(3)
                ?.toDoubleOrNull()

        val jitter =
            if (min != null && max != null) {
                (max - min) / 2.0
            } else {
                null
            }

        val loss =
            packetLoss ?: 100.0

        return NetworkProbeResult(
            host = host,
            port = port,
            reachable = average != null,
            latencyMs = average,
            jitterMs = jitter,
            packetLossPercent = loss,
            samples = 5,
            error =
                if (average == null) {
                    "Unable to parse ping result."
                } else {
                    null
                }
        )
    }
}