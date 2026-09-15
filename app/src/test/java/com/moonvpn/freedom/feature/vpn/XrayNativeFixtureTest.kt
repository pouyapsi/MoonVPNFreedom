package com.moonvpn.freedom.feature.vpn

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Test

class XrayNativeFixtureTest {
    @Test fun normalizeOfficialConverterFixturesForNativeValidation() {
        val directory = System.getenv("MOONGATE_NATIVE_FIXTURES")
        assumeTrue("Optional native-engine integration fixtures", directory != null)
        File(directory!!).listFiles { file -> file.name.endsWith("-input.json") }!!.forEach { input ->
            val fixture = JSONObject(input.readText())
            val config = fixture.getJSONObject("config")
            XrayShareMetadata.detachNames(config, fixture.getString("source"))
            val outbounds = config.getJSONArray("outbounds")
            for (index in 0 until outbounds.length()) {
                assertFalse(outbounds.getJSONObject(index).has("sendThrough"))
                outbounds.getJSONObject(index).put("tag", "proxy-$index")
            }
            val candidate = XrayCandidate("fixture", "fixture", config.toString(), "proxy-0")
            File(input.parentFile, input.name.replace("-input", "-output"))
                .writeText(XrayTunConfigFactory.create(candidate, 42))
        }
    }
}
