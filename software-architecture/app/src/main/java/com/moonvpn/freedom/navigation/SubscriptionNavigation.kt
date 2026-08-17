package com.moonvpn.freedom.navigation

object SubscriptionNavigation {

    fun routeFor(
        destination: SubscriptionDestination
    ): String {
        return when (destination) {
            SubscriptionDestination.PLUS_PAYMENT ->
                SubscriptionRoutes.PLUS_PAYMENT

            SubscriptionDestination.PLUS_STATUS ->
                SubscriptionRoutes.PLUS_STATUS

            SubscriptionDestination.LICENSE_STATUS ->
                SubscriptionRoutes.LICENSE_STATUS
        }
    }
}