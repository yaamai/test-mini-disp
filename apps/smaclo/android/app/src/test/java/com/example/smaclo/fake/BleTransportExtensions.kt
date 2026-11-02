package com.example.smaclo.fake

import com.example.smaclo.TimeSyncManager
import com.example.smaclo.WeatherManager

/**
 * Extension to make FakeBleTransport work with TimeSyncManager.
 */
fun FakeBleTransport.asBleTransport(): TimeSyncManager.BleTransport {
    val fakeTransport = this
    return object : TimeSyncManager.BleTransport {
        override suspend fun writeData(payload: ByteArray) {
            fakeTransport.writeData(payload)
        }
    }
}

/**
 * Extension to make FakeBleTransport work with WeatherManager.
 */
fun FakeBleTransport.asWeatherTransport(): WeatherManager.BleTransport {
    val fakeTransport = this
    return object : WeatherManager.BleTransport {
        override suspend fun writeData(payload: ByteArray) {
            fakeTransport.writeData(payload)
        }
    }
}
