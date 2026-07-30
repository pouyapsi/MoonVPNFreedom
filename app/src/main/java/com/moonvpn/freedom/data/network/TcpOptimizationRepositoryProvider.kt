package com.moonvpn.freedom.data.network

object TcpOptimizationRepositoryProvider {

    val repository: TcpOptimizationRepository by lazy {
        TcpOptimizationRepositoryImpl()
    }
}