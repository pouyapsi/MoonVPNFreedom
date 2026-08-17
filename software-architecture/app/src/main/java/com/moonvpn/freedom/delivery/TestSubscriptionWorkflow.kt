package com.moonvpn.freedom.delivery

data class TestSubscription(
    val username: String,
    val subscriptionUrl: String
)

data class SubscriptionTestResult(
    val success: Boolean,
    val subscriptionFetched: Boolean,
    val endpointReachable: Boolean,
    val deleted: Boolean,
    val message: String
)

interface TestSubscriptionAdapter {
    suspend fun create(validitySeconds: Int = 600): TestSubscription
    suspend fun fetch(subscription: TestSubscription): Boolean
    suspend fun probe(subscription: TestSubscription): Boolean
    suspend fun delete(subscription: TestSubscription): Boolean
}

class TestSubscriptionWorkflow {
    suspend fun execute(adapter: TestSubscriptionAdapter): SubscriptionTestResult {
        var subscription: TestSubscription? = null
        var fetched = false
        var reachable = false
        var deleted = false
        val result = try {
            subscription = adapter.create()
            fetched = adapter.fetch(subscription)
            reachable = fetched && adapter.probe(subscription)
            SubscriptionTestResult(
                fetched && reachable, fetched, reachable, false,
                if (reachable) "Test subscription passed." else "Test subscription could not connect."
            )
        } catch (error: Exception) {
            SubscriptionTestResult(false, fetched, reachable, false,
                error.message ?: "Subscription test failed.")
        } finally {
            subscription?.let { deleted = runCatching { adapter.delete(it) }.getOrDefault(false) }
        }
        return result.copy(deleted = deleted)
    }
}
