package com.moonvpn.freedom.data.license

import com.moonvpn.freedom.data.remote.FakeMoonVpnApi

object LicenseServiceFactory {

    private val api = FakeMoonVpnApi()

    private val remoteRepository = LicenseRemoteRepository(
        api = api
    )

    val service = LicenseService(
        remoteRepository = remoteRepository
    )
}