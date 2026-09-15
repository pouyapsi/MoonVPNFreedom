package com.moonvpn.freedom.feature.mirza

import org.junit.Assert.*
import org.junit.Test

class MirzaValidationTest {
    private val token = "123456789:" + "x".repeat(35)
    private fun input(host: String = "203.0.113.5", port: String = "22", password: String = "example",
                      domain: String = "bot.example.com", botToken: String = token, admin: String = "1234567") =
        MirzaSetup(host, port, password, domain, botToken, admin)

    @Test fun acceptsValidFormWithoutPrintingSecrets() {
        val form = input()
        assertNull(MirzaValidation.error(form))
        assertFalse(form.toString().contains(token))
        assertFalse(form.toString().contains(form.password))
        assertEquals("root", form.connection().username)
    }

    @Test fun rejectsInvalidInputsAndShellInjection() {
        assertEquals("SERVER_IP", MirzaValidation.error(input(host = "127.0.0.1")))
        assertEquals("SERVER_IP", MirzaValidation.error(input(host = "1.2.3.999")))
        assertEquals("SSH_PORT", MirzaValidation.error(input(port = "65536")))
        assertEquals("SSH_PASSWORD", MirzaValidation.error(input(password = "")))
        assertEquals("DOMAIN", MirzaValidation.error(input(domain = "bot.example.com;id")))
        assertEquals("DOMAIN", MirzaValidation.error(input(domain = "203.0.113.5")))
        assertEquals("TOKEN_FORMAT", MirzaValidation.error(input(botToken = "invalid")))
        assertEquals("ADMIN_ID", MirzaValidation.error(input(admin = "-100123")))
    }

    @Test fun onlySafeTelegramNamesProduceLinks() {
        assertEquals("https://t.me/ExampleTestBot", MirzaResult("complete", bot = "ExampleTestBot").botUrl)
        assertNull(MirzaResult("complete", bot = "example.com/path").botUrl)
        assertNull(MirzaResult("failed", bot = token).botUrl)
    }

    @Test fun arbitraryRemoteErrorsAreNeverDisplayed() {
        assertFalse(mirzaMessage(MirzaResult("failed", "failed token=$token")).contains(token))
    }
}
