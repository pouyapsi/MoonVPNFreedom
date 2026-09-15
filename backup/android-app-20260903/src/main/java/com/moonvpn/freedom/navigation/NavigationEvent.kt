package com.moonvpn.freedom.navigation

sealed interface NavigationEvent {

    data class Navigate(
        val route: String
    ) : NavigationEvent

    data object Back : NavigationEvent
}