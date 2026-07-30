package com.moonvpn.freedom.feature.connection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moonvpn.freedom.data.server.ServerRepository
import com.moonvpn.freedom.data.server.ServerRepositoryProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ConnectionCheckViewModel(
    private val repository: ServerRepository =
        ServerRepositoryProvider.repository
) : ViewModel() {

    private val _state =
        MutableStateFlow(ConnectionCheckUiState())

    val state: StateFlow<ConnectionCheckUiState> =
        _state.asStateFlow()

    private val service =
        RouteConnectionService(repository)

    fun checkDirect() {
        viewModelScope.launch {

            _state.value =
                _state.value.copy(
                    checking = true,
                    error = null
                )

            val result =
                service.checkDirect()

            _state.value =
                _state.value.copy(
                    checking = false,
                    directResult = result,
                    error =
                        if (!result.success) {
                            result.message
                        } else {
                            null
                        }
                )
        }
    }

    fun checkRelay() {
        viewModelScope.launch {

            _state.value =
                _state.value.copy(
                    checking = true,
                    error = null
                )

            val result =
                service.checkRelay()

            _state.value =
                _state.value.copy(
                    checking = false,
                    relayResult = result,
                    error =
                        if (!result.success) {
                            result.message
                        } else {
                            null
                        }
                )
        }
    }
}