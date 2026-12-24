package net.flipper.tools.oncall.impl.watcher

import com.sun.jna.FunctionMapper
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg.HKEY_CURRENT_USER
import com.sun.jna.ptr.IntByReference
import dev.zacsweers.metro.Inject
import net.flipper.core.busylib.ktx.common.tryCast
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.TaggedLogger
import net.flipper.core.busylib.log.error
import net.flipper.core.busylib.log.warn

@Inject
class JvmMicrophoneUsageDetector : LogTagProvider by TaggedLogger("JvmMicrophoneUsageDetector") {
    private val coreAudio: CoreAudio by lazy {
        val functionMapper = FunctionMapper { _, method -> method.name.replaceFirstChar(Char::uppercase) }
        Native.load(CORE_AUDIO_LIBRARY, CoreAudio::class.java, mapOf(Library.OPTION_FUNCTION_MAPPER to functionMapper))
    }

    private fun findSubkeyPaths(keyPath: String): List<String> {
        return runCatching {
            if (!Advapi32Util.registryKeyExists(HKEY_CURRENT_USER, keyPath)) return emptyList()
            Advapi32Util.registryGetKeys(HKEY_CURRENT_USER, keyPath).map { name -> "$keyPath\\$name" }
        }
            .onFailure { t -> error(t) { "#findSubkeyPaths could not list $keyPath" } }
            .getOrDefault(emptyList())
    }

    private fun readCoreAudioProperty(objectId: Int, selector: Int, scope: Int): Memory? {
        val address = AudioObjectPropertyAddress(selector, scope, MAIN_ELEMENT)
        val dataSize = IntByReference()
        val sizeStatus = coreAudio.audioObjectGetPropertyDataSize(objectId, address, 0, null, dataSize)
        if (sizeStatus != NO_ERROR) {
            warn { "#readCoreAudioProperty size of $selector on $objectId failed: $sizeStatus" }
            return null
        }
        if (dataSize.value == 0) return null
        val data = Memory(dataSize.value.toLong())
        val dataStatus = coreAudio.audioObjectGetPropertyData(objectId, address, 0, null, dataSize, data)
        if (dataStatus != NO_ERROR) {
            warn { "#readCoreAudioProperty $selector on $objectId failed: $dataStatus" }
            return null
        }
        if (dataSize.value == 0) return null
        return data
    }

    fun isMicrophoneInUse(): Boolean {
        if (Platform.isWindows()) {
            val appKeyPaths = findSubkeyPaths(MICROPHONE_KEY_PATH) + findSubkeyPaths(NON_PACKAGED_KEY_PATH)
            return appKeyPaths.any { keyPath ->
                runCatching { Advapi32Util.registryGetValues(HKEY_CURRENT_USER, keyPath) }
                    .onFailure { t -> error(t) { "#isMicrophoneInUse could not read $keyPath" } }
                    .map { values ->
                        val lastUsedStart = values[LAST_USED_TIME_START]?.tryCast<Long>()
                        val lastUsedStop = values[LAST_USED_TIME_STOP]?.tryCast<Long>()
                        lastUsedStart != null && lastUsedStart > 0 && lastUsedStop == 0L
                    }
                    .getOrDefault(false)
            }
        }
        return runCatching {
            val devices = readCoreAudioProperty(SYSTEM_OBJECT, DEVICES_SELECTOR, GLOBAL_SCOPE) ?: return false
            val deviceIds = devices.getIntArray(0, devices.size().div(Int.SIZE_BYTES).toInt())
            deviceIds.any { deviceId ->
                val streams = readCoreAudioProperty(deviceId, STREAM_CONFIGURATION_SELECTOR, INPUT_SCOPE)
                    ?: return@any false
                val channelCount = (0 until streams.getInt(0)).sumOf { index ->
                    streams.getInt(AUDIO_BUFFERS_OFFSET + index * AUDIO_BUFFER_SIZE)
                }
                if (channelCount == 0) return@any false
                val isRunning = readCoreAudioProperty(deviceId, IS_RUNNING_SOMEWHERE_SELECTOR, INPUT_SCOPE)
                    ?: return@any false
                isRunning.getInt(0) != 0
            }
        }
            .onFailure { t -> error(t) { "#isMicrophoneInUse could not read CoreAudio devices" } }
            .getOrDefault(false)
    }

    interface CoreAudio : Library {
        fun audioObjectGetPropertyDataSize(
            objectId: Int,
            address: AudioObjectPropertyAddress,
            qualifierSize: Int,
            qualifierData: Pointer?,
            ioDataSize: IntByReference
        ): Int

        fun audioObjectGetPropertyData(
            objectId: Int,
            address: AudioObjectPropertyAddress,
            qualifierSize: Int,
            qualifierData: Pointer?,
            ioDataSize: IntByReference,
            outData: Pointer
        ): Int
    }

    @Structure.FieldOrder("mSelector", "mScope", "mElement")
    class AudioObjectPropertyAddress(
        @JvmField
        var mSelector: Int = 0,
        @JvmField
        var mScope: Int = 0,
        @JvmField
        var mElement: Int = 0
    ) : Structure()

    companion object {
        private const val CAPABILITY_KEY_PATH = """Software\Microsoft\Windows\CurrentVersion\CapabilityAccessManager"""
        private const val MICROPHONE_KEY_PATH = """$CAPABILITY_KEY_PATH\ConsentStore\microphone"""
        private const val NON_PACKAGED_KEY_PATH = "$MICROPHONE_KEY_PATH\\NonPackaged"
        private const val LAST_USED_TIME_START = "LastUsedTimeStart"
        private const val LAST_USED_TIME_STOP = "LastUsedTimeStop"

        private const val CORE_AUDIO_LIBRARY = "CoreAudio"
        private const val NO_ERROR = 0
        private const val SYSTEM_OBJECT = 1
        private const val MAIN_ELEMENT = 0
        private const val GLOBAL_SCOPE = 0x676C6F62
        private const val INPUT_SCOPE = 0x696E7074
        private const val DEVICES_SELECTOR = 0x64657623
        private const val STREAM_CONFIGURATION_SELECTOR = 0x736C6179
        private const val IS_RUNNING_SOMEWHERE_SELECTOR = 0x676F6E65

        private const val AUDIO_BUFFERS_OFFSET = 8L
        private const val AUDIO_BUFFER_SIZE = 16L
    }
}
