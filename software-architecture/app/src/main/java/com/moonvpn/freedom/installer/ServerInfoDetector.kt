package com.moonvpn.freedom.installer

data class LinuxServerInfo(

    val os: String,

    val version: String,

    val kernel: String,

    val architecture: String,

    val memoryMb: Int,

    val cpuCores: Int

)