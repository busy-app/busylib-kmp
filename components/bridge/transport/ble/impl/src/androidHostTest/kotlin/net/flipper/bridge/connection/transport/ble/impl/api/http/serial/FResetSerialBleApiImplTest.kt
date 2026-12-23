@file:Suppress("MagicNumber")

package net.flipper.bridge.connection.transport.ble.impl.api.http.serial

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.flipper.bridge.connection.transport.ble.impl.BleConstants.RESET_RECHECK_INTERVAL
import net.flipper.bridge.connection.transport.ble.impl.api.serial.FResetSerialBleApiImpl
import no.nordicsemi.kotlin.ble.client.RemoteCharacteristic
import no.nordicsemi.kotlin.ble.core.WriteType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FResetSerialBleApiImplTest {

    private fun createMockCharacteristic(vararg readValues: ByteArray): RemoteCharacteristic {
        val queue = ArrayDeque(readValues.toList())
        val fallback = readValues.lastOrNull() ?: byteArrayOf(0, 0, 0, 0)
        return mockk(relaxed = true) {
            coEvery { read() } answers {
                queue.removeFirstOrNull() ?: fallback
            }
        }
    }

    @Test
    fun GIVEN_reset_characteristic_available_WHEN_counter_requested_THEN_characteristic_is_read_once() =
        runTest {
            val characteristic = createMockCharacteristic(byteArrayOf(0x03, 0x00, 0x00, 0x00))
            val characteristicFlow = MutableStateFlow<RemoteCharacteristic?>(characteristic)

            val sut = FResetSerialBleApiImpl(
                scope = backgroundScope,
                resetCharacteristicFlow = characteristicFlow,
            )

            runCurrent()
            coVerify(exactly = 0) { characteristic.read() }

            assertEquals(3, sut.getRequestCounter())
            coVerify(exactly = 1) { characteristic.read() }
        }

    @Test
    fun GIVEN_multiple_reset_counter_values_WHEN_counter_requested_THEN_each_request_reads_new_value() =
        runTest {
            val characteristic = createMockCharacteristic(
                byteArrayOf(0x01, 0x00, 0x00, 0x00),
                byteArrayOf(0x02, 0x00, 0x00, 0x00),
                byteArrayOf(0x03, 0x00, 0x00, 0x00),
            )
            val characteristicFlow = MutableStateFlow<RemoteCharacteristic?>(characteristic)

            val sut = FResetSerialBleApiImpl(
                scope = backgroundScope,
                resetCharacteristicFlow = characteristicFlow,
            )

            assertEquals(1, sut.getRequestCounter())
            assertEquals(2, sut.getRequestCounter())
            assertEquals(3, sut.getRequestCounter())
        }

    @Test
    fun GIVEN_characteristic_flow_initially_empty_WHEN_characteristic_is_emitted_THEN_counter_is_read() =
        runTest {
            val characteristicFlow = MutableStateFlow<RemoteCharacteristic?>(null)

            val sut = FResetSerialBleApiImpl(
                scope = backgroundScope,
                resetCharacteristicFlow = characteristicFlow,
            )

            runCurrent()
            val counter = async { sut.getRequestCounter() }
            runCurrent()
            assertFalse(counter.isCompleted)

            val characteristic = createMockCharacteristic(byteArrayOf(0x07, 0x00, 0x00, 0x00))
            characteristicFlow.value = characteristic
            runCurrent()

            assertEquals(7, counter.await())
        }

    @Test
    fun GIVEN_non_zero_counter_WHEN_reset_called_THEN_counter_is_rechecked_without_waiting_for_recheck_interval() =
        runTest {
            val characteristic = createMockCharacteristic(
                byteArrayOf(0x05, 0x00, 0x00, 0x00),
                byteArrayOf(0x00, 0x00, 0x00, 0x00),
            )
            val characteristicFlow = MutableStateFlow<RemoteCharacteristic?>(characteristic)

            val sut = FResetSerialBleApiImpl(
                scope = backgroundScope,
                resetCharacteristicFlow = characteristicFlow,
            )

            assertEquals(5, sut.getRequestCounter())

            val startTime = currentTime
            sut.reset()
            val elapsed = currentTime - startTime

            assertTrue(
                elapsed < RESET_RECHECK_INTERVAL.inWholeMilliseconds,
                "reset() should complete before the recheck interval elapses, but took ${elapsed}ms",
            )
            coVerify { characteristic.write(byteArrayOf(0, 0, 0, 0), WriteType.WITH_RESPONSE) }
            coVerify(atLeast = 2) { characteristic.read() }
        }
}
