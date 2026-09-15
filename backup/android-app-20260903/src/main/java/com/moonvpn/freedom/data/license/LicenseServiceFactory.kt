package com.moonvpn.freedom.data.license

import com.moonvpn.freedom.data.remote.HttpMoonVpnApi

object LicenseServiceFactory {

    private val api = HttpMoonVpnApi()

    private val remoteRepository = LicenseRemoteRepository(
        api = api
    )

    val service = LicenseService(
        remoteRepository = remoteRepository
    )
}
