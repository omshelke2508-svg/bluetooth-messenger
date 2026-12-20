package com.bluechat.app.bluetooth

import java.util.UUID

object BluetoothConstants {
    const val SERVICE_NAME = "BlueChat"

    /**
     * Dedicated RFCOMM service UUID shared by all BlueChat Android devices.
     */
    val APP_UUID: UUID = UUID.fromString("d4f6a1e2-8b3c-4f9e-a72d-5c1e9f0b3a84")

    const val DISCOVERABLE_DURATION_SECONDS = 300
}
