package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class NetworkQualityRepositoryImpl(
    private val tester: NetworkQualityTester =
        NetworkQualityTester()
) : NetworkQualityRepository {

    private val scope =
        CoroutineScope(Dispatchers.IO)

    private val _state =
        MutableStateFlow(NetworkQualityState())

    override val state: StateFlow<NetworkQualityState> =
        _state.asStateFlow()

    private var job: Job? = null

    override fun test(
        server: ServerConnectionInfo
    ) {
        job?.cancel()

        job = scope.launch {

            _state.value =
                NetworkQualityState(
                    running = true
                )

            try {

                val result =
                    tester.test(
                        host = server.host,
                        port = server.port
                    )

                _state.value =
                    NetworkQualityState(
                        running = false,
                        result = result
                    )

            } catch (e: Exception) {

                _state.value =
                    NetworkQualityState(
                        running = false,
                        error =
                            e.message
                                ?: "Network quality test failed."
                    )
            }
        }
    }

    override fun clear() {
        job?.cancel()

        _state.value =
            NetworkQualityState()
    }
}