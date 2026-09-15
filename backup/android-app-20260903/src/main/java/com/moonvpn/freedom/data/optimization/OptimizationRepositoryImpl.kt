package com.moonvpn.freedom.data.optimization

import com.moonvpn.freedom.data.server.RelayConnectionInfo
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class OptimizationRepositoryImpl(
    private val pipeline: OptimizationPipeline =
        OptimizationPipeline()
) : OptimizationRepository {

    private val scope =
        CoroutineScope(Dispatchers.IO)

    private val _state =
        MutableStateFlow(OptimizationState())

    override val state: StateFlow<OptimizationState> =
        _state.asStateFlow()

    private var job: Job? = null

    override fun start(
        server: ServerConnectionInfo,
        relay: RelayConnectionInfo?
    ) {
        job?.cancel()

        job = scope.launch {

            _state.value =
                OptimizationState(
                    running = true,
                    message = "Starting optimization..."
                )

            try {

                pipeline.run(
                    server = server,
                    relay = relay
                ).collect { progress ->

                    _state.value =
                        OptimizationState(
                            running = !progress.completed,
                            stage = progress.stage,
                            message = progress.message,
                            completed = progress.completed
                        )
                }

            } catch (e: Exception) {

                _state.value =
                    OptimizationState(
                        running = false,
                        completed = false,
                        error = e.message
                            ?: "Optimization failed."
                    )
            }
        }
    }

    override fun clear() {
        job?.cancel()

        _state.value =
            OptimizationState()
    }
}