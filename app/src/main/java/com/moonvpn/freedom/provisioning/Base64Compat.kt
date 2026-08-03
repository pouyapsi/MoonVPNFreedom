package com.moonvpn.freedom.provisioning

/** Small API-23/JVM compatible encoder used before Android framework code is available. */
internal object Base64Compat {
    private const val STANDARD =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val URL_SAFE =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun encode(bytes: ByteArray, urlSafe: Boolean = false, padding: Boolean = true): String {
        val alphabet = if (urlSafe) URL_SAFE else STANDARD
        val output = StringBuilder((bytes.size + 2) / 3 * 4)
        var index = 0
        while (index < bytes.size) {
            val first = bytes[index++].toInt() and 0xff
            val hasSecond = index < bytes.size
            val second = if (hasSecond) bytes[index++].toInt() and 0xff else 0
            val hasThird = index < bytes.size
            val third = if (hasThird) bytes[index++].toInt() and 0xff else 0

            output.append(alphabet[first ushr 2])
            output.append(alphabet[((first and 0x03) shl 4) or (second ushr 4)])
            if (hasSecond) {
                output.append(alphabet[((second and 0x0f) shl 2) or (third ushr 6)])
            } else if (padding) {
                output.append('=')
            }
            if (hasThird) output.append(alphabet[third and 0x3f])
            else if (padding) output.append('=')
        }
        return output.toString()
    }
}
