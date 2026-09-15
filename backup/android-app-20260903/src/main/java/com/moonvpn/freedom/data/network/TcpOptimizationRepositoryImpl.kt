package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TcpOptimizationRepositoryImpl(
    private val executor: TcpTuningExecutor =
        TcpTuningExecutor()
) : TcpOptimizationRepository {

    private val scope =
        CoroutineScope(Dispatchers.IO)

    private val _state =
        MutableStateFlow(TcpOptimizationState())

    override val state: StateFlow<TcpOptimizationState> =
        _state.asStateFlow()

    private var job: Job? = null

    override fun apply(
        server: ServerConnectionInfo,
        action: OptimizationAction
    ) {
        job?.cancel()

        job = scope.launch {

            _state.value =
                TcpOptimizationState(
                    running = true,
                    message = "Applying TCP optimization..."
                )

            try {

                val result =
                    executor.execute(
                        server = server,
                        action = action
                    )

                _state.value =
                    TcpOptimizationState(
                        running = false,
                        message = result.message,
                        result = result
                    )

            } catch (e: Exception) {

                _state.value =
                    TcpOptimizationState(
                        running = false,
                        error = e.message
                            ?: "TCP optimization failed."
                    )
            }
        }
    }

    override fun clear() {
        job?.cancel()

        _state.value =
            TcpOptimizationState()
    }
}