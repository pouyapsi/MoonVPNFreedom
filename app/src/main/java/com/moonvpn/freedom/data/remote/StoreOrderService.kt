package com.moonvpn.freedom.data.remote

import com.moonvpn.freedom.data.model.Constants
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray

data class ServerPlan(
    val sku: String,
    val provider: String,
    val name: String,
    val cpu: Int,
    val memoryGb: Double,
    val diskGb: Int,
    val traffic: String,
    val locations: List<String>,
    val recommendedForIran: Boolean,
    val providerUsdPrice: Double,
    val serviceFeeUsd: Double,
    val usdPrice: Double
)

data class StoreOrder(
    val id: String,
    val product: String,
    val usdPrice: Double,
    val tonUsd: Double,
    val amountTon: Double,
    val amountNanoTon: Long,
    val wallet: String,
    val memo: String,
    val status: String,
    val expiresAt: String
)

object StaticServerCatalogue {
    val plans: List<ServerPlan> = listOf(
        plan("provm-p1", "ProVM", "P1", 1, 1.0, 20, "Free", listOf("Germany", "France", "United Kingdom", "Poland", "Canada"), 795),
        plan("provm-p2", "ProVM", "P2", 1, 2.0, 30, "Free", listOf("Germany", "France", "United Kingdom", "Poland", "Canada"), 1295),
        plan("provm-p3", "ProVM", "P3", 2, 4.0, 50, "Free", listOf("Germany", "France", "United Kingdom", "Poland", "Canada"), 1895),
        plan("provm-p4", "ProVM", "P4", 4, 8.0, 64, "Free", listOf("Germany", "France", "United Kingdom", "Poland", "Canada"), 2995),
        plan("provm-p5", "ProVM", "P5", 8, 16.0, 80, "Free", listOf("Germany", "France", "United Kingdom", "Poland", "Canada"), 5295),
        plan("ovh-d2-2", "OVH", "D2-2", 1, 2.0, 25, "Free", listOf("Germany - Frankfurt", "France", "United Kingdom - London", "Italy - Milan", "Poland - Warsaw", "Canada - Montreal"), 1460),
        plan("ovh-d2-4", "OVH", "D2-4", 2, 4.0, 50, "Free", listOf("Germany - Frankfurt", "France", "United Kingdom - London", "Italy - Milan", "Poland - Warsaw", "Canada - Montreal"), 2190),
        plan("ovh-d2-8", "OVH", "D2-8", 4, 8.0, 50, "Free", listOf("Germany - Frankfurt", "France", "United Kingdom - London", "Italy - Milan", "Poland - Warsaw", "Canada - Montreal"), 4380),
        plan("vultr-vc2-1c-1gb", "Vultr", "VC2-1C-1GB", 1, 1.0, 25, "1 TB", listOf("Germany - Frankfurt", "Netherlands", "Poland", "Sweden", "India", "Singapore", "Israel", "United States"), 804),
        plan("vultr-vc2-1c-2gb", "Vultr", "VC2-1C-2GB", 1, 2.0, 55, "2 TB", listOf("Germany - Frankfurt", "Netherlands", "Poland", "Sweden", "India", "Singapore", "Israel", "United States"), 1512),
        plan("vultr-vc2-2c-2gb", "Vultr", "VC2-2C-2GB", 2, 2.0, 65, "3 TB", listOf("Germany - Frankfurt", "Netherlands", "Poland", "Sweden", "India", "Singapore", "Israel", "United States"), 2268),
        plan("vultr-vc2-2c-4gb", "Vultr", "VC2-2C-4GB", 2, 4.0, 80, "3 TB", listOf("Germany - Frankfurt", "Netherlands", "Poland", "Sweden", "India", "Singapore", "Israel", "United States"), 2916),
        plan("vultr-vc2-4c-8gb", "Vultr", "VC2-4C-8GB", 4, 8.0, 160, "4 TB", listOf("Germany - Frankfurt", "Netherlands", "Poland", "Sweden", "India", "Singapore", "Israel", "United States"), 5940),
        plan("vultr-vc2-6c-16gb", "Vultr", "VC2-6C-16GB", 6, 16.0, 320, "5 TB", listOf("Germany - Frankfurt", "Netherlands", "Poland", "Sweden", "India", "Singapore", "Israel", "United States"), 11880),
        plan("digitalocean-s-1vcpu-512mb", "DigitalOcean", "S-1VCPU-512MB-10GB", 1, 0.5, 10, "0.5 TB", listOf("Germany - Frankfurt", "United Kingdom", "Netherlands", "India", "Singapore", "United States"), 728),
        plan("digitalocean-s-1vcpu-1gb", "DigitalOcean", "S-1VCPU-1GB", 1, 1.0, 25, "1 TB", listOf("Germany - Frankfurt", "United Kingdom", "Netherlands", "India", "Singapore", "United States"), 965),
        plan("digitalocean-s-1vcpu-1gb-amd", "DigitalOcean", "S-1VCPU-1GB-AMD", 1, 1.0, 25, "1 TB", listOf("Germany - Frankfurt", "United Kingdom", "Netherlands", "India", "Singapore", "United States"), 1125),
        plan("digitalocean-s-1vcpu-1gb-intel", "DigitalOcean", "S-1VCPU-1GB-INTEL", 1, 1.0, 25, "1 TB", listOf("Germany - Frankfurt", "United Kingdom", "Netherlands", "India", "Singapore", "United States"), 1125),
        plan("digitalocean-s-1vcpu-1gb-35gb-intel", "DigitalOcean", "S-1VCPU-1GB-35GB-INTEL", 1, 1.0, 35, "1 TB", listOf("Germany - Frankfurt", "United Kingdom", "Netherlands", "India", "Singapore", "United States"), 1286),
        plan("digitalocean-s-1vcpu-2gb", "DigitalOcean", "S-1VCPU-2GB", 1, 2.0, 50, "2 TB", listOf("Germany - Frankfurt", "United Kingdom", "Netherlands", "India", "Singapore", "United States"), 1929),
        plan("digitalocean-s-1vcpu-2gb-amd", "DigitalOcean", "S-1VCPU-2GB-AMD", 1, 2.0, 50, "2 TB", listOf("Germany - Frankfurt", "United Kingdom", "Netherlands", "India", "Singapore", "United States"), 2250),
        plan("digitalocean-s-1vcpu-2gb-intel", "DigitalOcean", "S-1VCPU-2GB-INTEL", 1, 2.0, 50, "2 TB", listOf("Germany - Frankfurt", "United Kingdom", "Netherlands", "India", "Singapore", "United States"), 2250),
        plan("hetzner-cx23-eu", "Hetzner", "CX23 (EU)", 2, 4.0, 40, "20 TB", listOf("Germany - Falkenstein", "Germany - Nuremberg", "Finland - Helsinki", "Singapore", "United States"), 1193),
        plan("hetzner-cpx22-eu", "Hetzner", "CPX22 (EU)", 2, 4.0, 80, "20 TB", listOf("Germany - Falkenstein", "Germany - Nuremberg", "Finland - Helsinki", "Singapore", "United States"), 3975),
        plan("hetzner-cpx32-eu", "Hetzner", "CPX32 (EU)", 4, 8.0, 160, "20 TB", listOf("Germany - Falkenstein", "Germany - Nuremberg", "Finland - Helsinki", "Singapore", "United States"), 7167),
        plan("hetzner-cpx42-eu", "Hetzner", "CPX42 (EU)", 8, 16.0, 320, "20 TB", listOf("Germany - Falkenstein", "Germany - Nuremberg", "Finland - Helsinki", "Singapore", "United States"), 13935),
        plan("scaleway-dev1-s", "Scaleway", "DEV1-S", 2, 2.0, 19, "Free", listOf("France - Paris", "Netherlands - Amsterdam", "Poland - Warsaw"), 1696),
        plan("scaleway-play2-pico", "Scaleway", "PLAY2-PICO", 1, 2.0, 10, "Free", listOf("France - Paris", "Netherlands - Amsterdam", "Poland - Warsaw"), 2541),
        plan("scaleway-dev1-m", "Scaleway", "DEV1-M", 3, 4.0, 37, "Free", listOf("France - Paris", "Netherlands - Amsterdam", "Poland - Warsaw"), 3154),
        plan("scaleway-play2-nano", "Scaleway", "PLAY2-NANO", 2, 4.0, 10, "Free", listOf("France - Paris", "Netherlands - Amsterdam", "Poland - Warsaw"), 4264),
        plan("scaleway-dev1-l", "Scaleway", "DEV1-L", 4, 8.0, 75, "Free", listOf("France - Paris", "Netherlands - Amsterdam", "Poland - Warsaw"), 6095),
        plan("gcore-g0-standard-1-2-istanbul", "Gcore", "g0-standard-1-2 (Istanbul)", 1, 2.0, 20, "Free", listOf("Turkey - Istanbul"), 2871),
        plan("gcore-g2-standard-1-2-istanbul", "Gcore", "g2-standard-1-2 (Istanbul)", 1, 2.0, 20, "Free", listOf("Turkey - Istanbul"), 3890),
        plan("gcore-g0-standard-2-4-istanbul", "Gcore", "g0-standard-2-4 (Istanbul)", 2, 4.0, 20, "Free", listOf("Turkey - Istanbul"), 5069),
        plan("gcore-g2-standard-2-4-istanbul", "Gcore", "g2-standard-2-4 (Istanbul)", 2, 4.0, 20, "Free", listOf("Turkey - Istanbul"), 7138)
    ).sortedWith(compareByDescending<ServerPlan> { it.recommendedForIran }.thenBy { it.usdPrice })

    private fun plan(
        sku: String,
        provider: String,
        name: String,
        cpu: Int,
        memoryGb: Double,
        diskGb: Int,
        traffic: String,
        locations: List<String>,
        baseCents: Int
    ) = ServerPlan(
        sku = sku,
        provider = provider,
        name = name,
        cpu = cpu,
        memoryGb = memoryGb,
        diskGb = diskGb,
        traffic = traffic,
        locations = locations,
        recommendedForIran = locations.any { location ->
            listOf("Turkey", "Istanbul", "Germany", "Finland", "Poland").any(location::contains)
        },
        providerUsdPrice = baseCents / 100.0,
        serviceFeeUsd = (((baseCents * 120 + 99) / 100) - baseCents) / 100.0,
        usdPrice = ((baseCents * 120 + 99) / 100) / 100.0
    )
}

class StoreOrderService {
    suspend fun serverPlans(): List<ServerPlan> = withContext(Dispatchers.IO) {
        val connection =
            (URL(Constants.BACKEND_BASE_URL + "/v1/store/server-plans").openConnection()
                as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
            }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                error("Server catalogue returned HTTP $status.")
            }
            val array = JSONArray(text)
            buildList {
                for (index in 0 until array.length()) {
                    val json = array.getJSONObject(index)
                    val locations = json.getJSONArray("locations")
                    val plan = ServerPlan(
                        sku = json.getString("sku"),
                        provider = json.getString("provider"),
                        name = json.getString("name"),
                        cpu = json.getInt("cpu"),
                        memoryGb = json.getDouble("memory_gb"),
                        diskGb = json.getInt("disk_gb"),
                        traffic = json.getString("traffic"),
                        locations = buildList {
                            for (locationIndex in 0 until locations.length()) {
                                add(locations.getString(locationIndex))
                            }
                        },
                        recommendedForIran = json.getBoolean("recommended_for_iran"),
                        providerUsdPrice = json.getDouble("provider_usd_price"),
                        serviceFeeUsd = json.getDouble("service_fee_usd"),
                        usdPrice = json.getDouble("usd_price")
                    )
                    check(StorePriceContract.acceptsServerPlan(plan)) {
                        "The server catalogue price does not match the current service fee."
                    }
                    add(plan)
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun create(product: String, email: String, note: String, sku: String? = null,
                       domainName: String? = null): StoreOrder =
        request(
            path = "/v1/store/orders",
            body = JSONObject()
                .put("product", product)
                .put("email", email)
                .put("note", note)
                .apply {
                    if (!sku.isNullOrBlank()) put("sku", sku)
                    if (!domainName.isNullOrBlank()) put("domain_name", domainName)
                }
                .toString()
        )

    suspend fun verify(orderId: String): StoreOrder =
        request("/v1/store/orders/$orderId/verify", "{}")

    private suspend fun request(path: String, body: String): StoreOrder =
        withContext(Dispatchers.IO) {
            val connection =
                (URL(Constants.BACKEND_BASE_URL + path).openConnection() as HttpURLConnection)
                    .apply {
                        requestMethod = "POST"
                        connectTimeout = 12_000
                        readTimeout = 20_000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Accept", "application/json")
                    }
            try {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream =
                    if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) {
                    val detail = runCatching { JSONObject(text).optString("detail") }.getOrNull()
                    error(detail?.takeIf(String::isNotBlank) ?: "Store API returned HTTP $status.")
                }
                parse(JSONObject(text))
            } finally {
                connection.disconnect()
            }
        }

    private fun parse(json: JSONObject) = StoreOrder(
        id = json.getString("id"),
        product = json.getString("product"),
        usdPrice = json.getDouble("usd_price"),
        tonUsd = json.getDouble("ton_usd"),
        amountTon = json.getDouble("amount_ton"),
        amountNanoTon = json.getLong("amount_nano_ton"),
        wallet = json.getString("wallet"),
        memo = json.getString("memo"),
        status = json.getString("status"),
        expiresAt = json.getString("expires_at")
    )
}
