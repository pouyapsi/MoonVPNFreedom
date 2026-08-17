package com.moonvpn.freedom.data.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object TcpTuningSnapshotStore {

    private val _snapshot =
        MutableStateFlow<TcpTuningSnapshot?>(null)

    val snapshot: StateFlow<TcpTuningSnapshot?> =
        _snapshot.asStateFlow()

    fun save(snapshot: TcpTuningSnapshot) {
        _snapshot.value = snapshot
    }

    fun clear() {
        _snapshot.value = null
    }
}