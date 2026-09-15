package com.moonvpn.freedom.data.ssh

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SshHostKeyPolicyTest {
    @Test fun acceptsOnlyAnUnknownHostFirstUsePrompt() {
        assertTrue(SshHostKeyPolicy.acceptsPrompt(true,
            "The authenticity of host 'example' can't be established."
        ))
        assertFalse(SshHostKeyPolicy.acceptsPrompt(false,
            "The authenticity of host 'example' can't be established."
        ))
        assertFalse(SshHostKeyPolicy.acceptsPrompt(true,
            "WARNING: REMOTE HOST IDENTIFICATION HAS CHANGED!"
        ))
        assertFalse(SshHostKeyPolicy.acceptsPrompt(true,
            "Do you want to delete the old key and insert the new key?"
        ))
    }
}
