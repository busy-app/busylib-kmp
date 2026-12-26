package net.flipper.bridge.connection.transport.common.api.serial

/**
 * Some requests can be executed only by specific transport. For example:
 * - WiFi connect can be executed only by BLE
 */
enum class FHTTPTransportCapability {
    /**
     * Capability indicates transport is capable of using websocket connection
     */
    BB_WEBSOCKET_SUPPORTED,

    /**
     * Download update onto application and upload it on BusyBar
     */
    BB_DOWNLOAD_UPDATE_SUPPORTED,

    /**
     * The application talks to BusyBar itself, over BLE or LAN, and not through the cloud
     *
     * ### Example:
     * We can disconnect Wi-Fi only if there is a direct connection.
     * Otherwise, if the device is connected only via the cloud,
     * disconnecting Wi-Fi would result in losing the connection to BusyBar
     */
    BB_DIRECT_CONNECTION
}
