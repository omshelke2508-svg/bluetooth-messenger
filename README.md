# BlueChat — Offline Bluetooth Messaging for Android

BlueChat is a native **Kotlin + Jetpack Compose** (Material 3) Android app for offline peer-to-peer text messaging over **Bluetooth Classic (RFCOMM)**. No Wi-Fi, mobile data, or backend server is required.

## Features

- **Offline peer-to-peer messaging** over a dedicated RFCOMM service UUID (`d4f6a1e2-8b3c-4f9e-a72d-5c1e9f0b3a84`)
- **Device discovery & pairing support**: displays paired devices and scans for nearby discoverable Android phones with signal strength labels
- **One-tap Discoverable mode** so another phone can find your device quickly
- **Auto-listen server mode** so peers can initiate a chat anytime BlueChat is open
- **Delivery confirmations**: message status ticks (`SENDING` → `SENT` → `DELIVERED` / `FAILED`) via protocol `ack` packets
- **Live typing indicators** with automatic debounce
- **Local chat history persistence** stored per peer in app-private storage (`chat_history.json`)
- **Custom display name** exchanged automatically on connect via `hello` handshake
- **Modern Material 3 UI** with light and dark mode support, edge-to-edge layout, and quick-reply chips
- **Android 7.0 – 15 ready** (`minSdk = 24`, `targetSdk = 35`) with proper runtime Bluetooth permissions for both Android 12+ (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`) and Android 11 and below (`BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_FINE_LOCATION`)

## Project Structure

```text
bluetooth-messenger/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/gradle-wrapper.properties
└── app/
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── java/com/bluechat/app/
        │   │   ├── MainActivity.kt
        │   │   ├── bluetooth/
        │   │   │   ├── BluetoothConstants.kt
        │   │   │   ├── BluetoothPermissionHelper.kt
        │   │   │   ├── BluetoothDeviceDiscovery.kt
        │   │   │   └── BluetoothChatService.kt
        │   │   ├── data/
        │   │   │   ├── Models.kt
        │   │   │   ├── MessageProtocol.kt
        │   │   │   └── ChatStore.kt
        │   │   └── ui/
        │   │       ├── BlueChatApp.kt
        │   │       ├── ChatViewModel.kt
        │   │       ├── components/
        │   │       │   ├── CommonComponents.kt
        │   │       │   └── SettingsDialog.kt
        │   │       ├── screens/
        │   │       │   ├── DevicesScreen.kt
        │   │       │   └── ChatScreen.kt
        │   │       └── theme/
        │   │           ├── Color.kt
        │   │           ├── Theme.kt
        │   │           └── Type.kt
        │   └── res/
        └── test/java/com/bluechat/app/
            └── MessageProtocolTest.kt
```

## How to Build & Run

1. Open `/home/.gemini/antigravity/scratch/bluetooth-messenger` in **Android Studio** (Ladybug or newer recommended).
2. Let Android Studio sync Gradle (it uses AGP `8.7.3`, Kotlin `2.0.21`, and Gradle `8.9`).
3. Install the app on **two physical Android devices** (Bluetooth Classic RFCOMM requires real Bluetooth hardware — emulators cannot talk over RFCOMM).
4. On both devices:
   - Grant the requested Bluetooth permissions.
   - Ensure Bluetooth is turned on.
   - Optionally open **Settings** (gear icon) to set a friendly display name.
5. On Device A, tap **Discoverable**.
6. On Device B, tap **Scan Nearby** and tap Device A from the list (or select it under **Paired Devices** if already paired).
7. Both phones automatically open the chat screen once connected.

## Running Unit Tests

In Android Studio, run `MessageProtocolTest`, or from a machine with JDK 17 + Gradle/Android SDK configured:

```bash
gradle testDebugUnitTest
```

## Wire Protocol

Messages are framed as newline-delimited UTF-8 JSON objects (64 KB max per frame):

| `type`    | Fields                                    | Purpose                              |
| --------- | ----------------------------------------- | ------------------------------------ |
| `hello`   | `name`, `v`                               | Share display name on connect        |
| `message` | `id`, `name`, `text`, `ts`                | Chat message payload                 |
| `ack`     | `id`                                      | Confirm message delivery             |
| `typing`  | `typing`                                  | Live typing status indicator         |
| `bye`     | —                                         | Graceful disconnect notification     |

## Notes

- BlueChat uses `listenUsingRfcommWithServiceRecord` (secure authenticated RFCOMM socket), so Android handles Bluetooth link pairing and encryption at the OS layer.
- Connection state is 1-to-1 (one active chat socket at a time). When a peer disconnects, BlueChat automatically returns to **Listening** mode when *Auto-listen for chats* is enabled.
