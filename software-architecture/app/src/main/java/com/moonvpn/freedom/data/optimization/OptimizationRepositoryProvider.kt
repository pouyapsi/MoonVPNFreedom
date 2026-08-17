package com.moonvpn.freedom.data.optimization

object OptimizationRepositoryProvider {

    val repository: OptimizationRepository by lazy {
        OptimizationRepositoryImpl()
    }
}