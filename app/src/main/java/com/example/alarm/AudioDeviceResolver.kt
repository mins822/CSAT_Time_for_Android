package com.example.alarm

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.utils.tr

data class SelectableAudioDevice(
    val key: String,
    val label: String,
    val status: String,
    val isBluetooth: Boolean = false
)

object AudioDeviceResolver {
    private const val TAG = "AudioDeviceResolver"
    const val MODE_USAGE_MEDIA = "USAGE_MEDIA"
    const val MODE_USAGE_ALARM = "USAGE_ALARM"
    private const val PREF_AUDIO_STREAM_MODE = "audio_stream_usage_mode"

    fun getAudioStreamUsageMode(context: Context): String {
        val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        return prefs.getString(PREF_AUDIO_STREAM_MODE, MODE_USAGE_MEDIA) ?: MODE_USAGE_MEDIA
    }

    fun setAudioStreamUsageMode(context: Context, mode: String) {
        val normalized = if (mode == MODE_USAGE_ALARM) MODE_USAGE_ALARM else MODE_USAGE_MEDIA
        val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        prefs.edit().putString(PREF_AUDIO_STREAM_MODE, normalized).apply()
        PlaybackLogger.logEventIfEnabled(
            context,
            "AUDIO_STREAM_POLICY_CHANGED",
            "오디오 스트림 재생 정책 변경: $normalized"
        )
    }

    fun getAudioStreamUsage(context: Context): Int {
        return if (getAudioStreamUsageMode(context) == MODE_USAGE_ALARM) {
            AudioAttributes.USAGE_ALARM
        } else {
            AudioAttributes.USAGE_MEDIA
        }
    }

    fun buildAudioAttributes(context: Context): AudioAttributes {
        val usage = getAudioStreamUsage(context)
        val contentType = if (usage == AudioAttributes.USAGE_ALARM) {
            AudioAttributes.CONTENT_TYPE_SONIFICATION
        } else {
            AudioAttributes.CONTENT_TYPE_MUSIC
        }
        return AudioAttributes.Builder()
            .setUsage(usage)
            .setContentType(contentType)
            .build()
    }

    fun hasBluetoothConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isBluetoothDeviceType(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                type == 26 /* TYPE_BLE_HEADSET */ ||
                type == 23 /* TYPE_HEARING_AID */ ||
                type == 30 /* TYPE_BLE_SPEAKER */ ||
                type == 31 /* TYPE_BLE_BROADCAST */
    }

    /**
     * 미디어 재생(USAGE_MEDIA) 시 오디오 라우팅 우선순위.
     * A2DP 및 BLE 미디어 프로필을 SCO(통화용)보다 절대 우선.
     */
    fun getBluetoothDevicePriority(type: Int): Int {
        return when (type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> 100
            26 /* TYPE_BLE_HEADSET */ -> 90
            30 /* TYPE_BLE_SPEAKER */ -> 90
            31 /* TYPE_BLE_BROADCAST */ -> 80
            23 /* TYPE_HEARING_AID */ -> 70
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> 10
            else -> 0
        }
    }

    fun getDeviceTypeName(type: Int): String {
        return when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "내장 스피커 (Built-in Speaker)"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "수화기 (Earpiece)"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "유선 헤드셋 (Wired Headset)"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "유선 헤드폰 (Wired Headphones)"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "블루투스 오디오 (Bluetooth A2DP)"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "블루투스 통화용 (Bluetooth SCO)"
            AudioDeviceInfo.TYPE_USB_DEVICE -> "USB 오디오 기기 (USB Device)"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "USB 헤드셋 (USB Headset)"
            26 -> "BLE 헤드셋 (BLE Headset)"
            23 -> "보청기 (Hearing Aid)"
            30 -> "BLE 스피커 (BLE Speaker)"
            31 -> "BLE 브로드캐스트 (BLE Broadcast)"
            else -> "기타 기기 (Type $type)"
        }
    }

    /**
     * 포맷팅된 기기 상세설명 (블루투스라면 MAC 주소 및 제품명 포함)
     */
    fun getFormattedDeviceInfo(dev: AudioDeviceInfo): String {
        val typeName = getDeviceTypeName(dev.type)
        val isBt = isBluetoothDeviceType(dev.type)
        val rawAddr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("NewApi")
            dev.address?.trim()
        } else null
        val macAddr = if (!rawAddr.isNullOrEmpty()) rawAddr else "N/A (권한 필요 또는 기본 주소)"
        val productName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            dev.productName?.toString()?.ifBlank { "알 수 없는 기기명" } ?: "알 수 없는 기기명"
        } else {
            "N/A (Android P 이상 지원)"
        }

        return if (isBt) {
            "[블루투스 기기] 이름: '$productName', MAC/주소: $macAddr, 타입: $typeName (ID: ${dev.id})"
        } else {
            "[오디오 출력] 타입: $typeName, 이름: '$productName' (ID: ${dev.id})"
        }
    }

    /**
     * 현재 연결되어 있는 오디오 출력 기기 목록 정보 수집
     */
    fun getConnectedOutputDevicesInfo(context: Context): List<String> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return devices.map { getFormattedDeviceInfo(it) }
    }

    /**
     * 알람/그룹 편집 화면에서 공통으로 사용하는 중복 제거된 출력 기기 선택 목록
     */
    fun getSelectableOutputDevices(
        context: Context,
        savedDeviceKey: String? = null,
        showBtMac: Boolean = false
    ): List<SelectableAudioDevice> {
        val result = mutableListOf<SelectableAudioDevice>()
        result.add(SelectableAudioDevice("DEFAULT", context.tr("자동 선택", "Auto Select"), context.tr("현재 시스템 재생 기기", "Current system output"), false))
        result.add(SelectableAudioDevice("SPEAKER", context.tr("기기 스피커", "Device Speaker"), context.tr("전화기 내장 스피커", "Built-in phone speaker"), false))

        val seenBtMacs = mutableSetOf<String>()
        val seenBtNames = mutableSetOf<String>()
        val hasBtPerm = hasBluetoothConnectPermission(context)

        val bluetoothAdapter = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
            btManager?.adapter
        } else {
            @Suppress("DEPRECATION")
            android.bluetooth.BluetoothAdapter.getDefaultAdapter()
        }

        // 1. 현재 활성 연결된 오디오 출력 기기 조회 (A2DP > BLE > SCO 우선순위 정렬)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val rawDevices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.toList() ?: emptyList()

            // 유선/USB 헤드셋
            rawDevices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                        it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
            }?.let { wiredDev ->
                val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    wiredDev.productName?.toString()?.takeIf { it.isNotBlank() } ?: context.tr("유선 이어폰/헤드폰", "Wired Headphones")
                } else {
                    context.tr("유선 이어폰/헤드폰", "Wired Headphones")
                }
                result.add(SelectableAudioDevice("HEADSET", name, context.tr("연결 됨", "Connected"), false))
            }

            // 블루투스 출력 기기 (우선순위 높은 프로필 기준 중복 제거)
            val btOutputDevices = rawDevices
                .filter { isBluetoothDeviceType(it.type) }
                .sortedByDescending { getBluetoothDevicePriority(it.type) }

            btOutputDevices.forEach { dev ->
                var name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    dev.productName?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: context.tr("블루투스 오디오 기기", "Bluetooth Audio Device")
                } else {
                    context.tr("블루투스 오디오 기기", "Bluetooth Audio Device")
                }
                @Suppress("NewApi")
                val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    dev.address?.trim()?.takeIf { it.isNotBlank() }
                } else null

                if (!address.isNullOrBlank() && bluetoothAdapter != null && hasBtPerm) {
                    try {
                        @Suppress("MissingPermission", "NewApi")
                        val btDev = bluetoothAdapter.getRemoteDevice(address)
                        val btName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            @Suppress("MissingPermission")
                            btDev?.alias ?: @Suppress("MissingPermission") btDev?.name
                        } else {
                            @Suppress("MissingPermission")
                            btDev?.name
                        }
                        if (!btName.isNullOrBlank()) {
                            name = btName.trim()
                        }
                    } catch (_: Exception) {}
                }

                val normAddr = address?.uppercase() ?: ""
                val normName = name.lowercase()
                val alreadyAdded = (normAddr.isNotEmpty() && seenBtMacs.contains(normAddr)) ||
                        (normName.isNotEmpty() && seenBtNames.contains(normName))

                if (!alreadyAdded) {
                    val key = if (normAddr.isNotEmpty()) {
                        "BT_${address}|$name"
                    } else {
                        "BT_NAME|$name"
                    }
                    val displayLabel = if (showBtMac && normAddr.isNotEmpty()) "$name ($normAddr)" else name
                    result.add(SelectableAudioDevice(key, displayLabel, context.tr("연결 됨", "Connected"), true))
                    if (normAddr.isNotEmpty()) seenBtMacs.add(normAddr)
                    if (normName.isNotEmpty()) seenBtNames.add(normName)
                }
            }
        }

        // 2. 시스템 페어링(등록)된 블루투스 오디오 기기 조회
        if (bluetoothAdapter != null && hasBtPerm) {
            try {
                @Suppress("MissingPermission")
                val bondedDevices = try { bluetoothAdapter.bondedDevices } catch (_: Exception) { null }
                bondedDevices?.forEach { dev ->
                    @Suppress("MissingPermission")
                    val btClass = dev.bluetoothClass
                    val majorClass = btClass?.majorDeviceClass
                    val devClass = btClass?.deviceClass

                    val isAudioDevice = majorClass == android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO ||
                            devClass == android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER ||
                            devClass == android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO ||
                            devClass == android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES ||
                            devClass == android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET ||
                            devClass == android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE

                    if (isAudioDevice) {
                        @Suppress("MissingPermission")
                        val devName = try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                dev.alias ?: dev.name
                            } else {
                                dev.name
                            }
                        } catch (_: Exception) { null }?.trim()?.takeIf { it.isNotBlank() } ?: context.tr("블루투스 기기", "Bluetooth Device")

                        val addr = dev.address?.trim() ?: ""
                        val normAddr = addr.uppercase()
                        val normName = devName.lowercase()

                        // 만약 이미 연결된 기기 목록에 이름만 있고 MAC이 없었다면 MAC을 보강한 키로 교체
                        val existingIdx = result.indexOfFirst {
                            it.isBluetooth && (it.key == "BT_NAME|$devName" || it.label.equals(devName, ignoreCase = true))
                        }
                        if (existingIdx >= 0 && normAddr.isNotEmpty()) {
                            val existing = result[existingIdx]
                            val upgradedKey = "BT_${addr}|$devName"
                            val displayLabel = if (showBtMac) "$devName ($normAddr)" else devName
                            result[existingIdx] = existing.copy(key = upgradedKey, label = displayLabel)
                            seenBtMacs.add(normAddr)
                            seenBtNames.add(normName)
                        } else if ((normAddr.isEmpty() || !seenBtMacs.contains(normAddr)) && !seenBtNames.contains(normName)) {
                            val key = if (normAddr.isNotEmpty()) "BT_${addr}|$devName" else "BT_NAME|$devName"
                            val displayLabel = if (showBtMac && normAddr.isNotEmpty()) "$devName ($normAddr)" else devName
                            result.add(SelectableAudioDevice(key, displayLabel, context.tr("등록 됨", "Paired"), true))
                            if (normAddr.isNotEmpty()) seenBtMacs.add(normAddr)
                            seenBtNames.add(normName)
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // 3. 기존 알람에 저장되어 있던 블루투스/헤드셋 기기가 현재 연결 해제 상태여도 목록에서 사라지지 않도록 보존
        if (!savedDeviceKey.isNullOrBlank() &&
            savedDeviceKey != "DEFAULT" &&
            savedDeviceKey != "SPEAKER" &&
            result.none { isDeviceKeySelected(savedDeviceKey, it.key) }
        ) {
            if (savedDeviceKey == "HEADSET") {
                result.add(SelectableAudioDevice("HEADSET", context.tr("유선 이어폰/헤드폰", "Wired Headphones"), context.tr("연결 시 자동 전환", "Auto-switch when connected"), false))
            } else if (savedDeviceKey.startsWith("BT_")) {
                val raw = savedDeviceKey.removePrefix("BT_")
                val parts = raw.split("|")
                val savedFirst = parts.getOrNull(0)?.trim().orEmpty()
                val savedSecond = parts.getOrNull(1)?.trim().orEmpty()
                val displayName = when {
                    savedFirst.equals("NAME", ignoreCase = true) && savedSecond.isNotEmpty() -> savedSecond
                    savedSecond.isNotEmpty() -> if (showBtMac && savedFirst.contains(":")) "$savedSecond ($savedFirst)" else savedSecond
                    savedFirst.isNotEmpty() && !savedFirst.equals("ACTIVE", ignoreCase = true) -> savedFirst
                    else -> context.tr("블루투스 오디오 기기", "Bluetooth Audio Device")
                }
                result.add(SelectableAudioDevice(savedDeviceKey, displayName, context.tr("저장된 기기 (연결 시 자동 전환)", "Saved device (auto-switch when connected)"), true))
            }
        }

        return result
    }

    fun isDeviceKeySelected(selectedKey: String, candidateKey: String): Boolean {
        if (selectedKey == candidateKey) return true
        if (!selectedKey.startsWith("BT_") || !candidateKey.startsWith("BT_")) return false

        val selRaw = selectedKey.removePrefix("BT_")
        val candRaw = candidateKey.removePrefix("BT_")

        val selParts = selRaw.split("|")
        val candParts = candRaw.split("|")

        val selFirst = selParts.getOrNull(0)?.trim().orEmpty()
        val selSecond = selParts.getOrNull(1)?.trim().orEmpty()
        val candFirst = candParts.getOrNull(0)?.trim().orEmpty()
        val candSecond = candParts.getOrNull(1)?.trim().orEmpty()

        // MAC 일치 비교
        if (selFirst.contains(":") && candFirst.contains(":") && selFirst.equals(candFirst, ignoreCase = true)) {
            return true
        }
        // 기기 이름 일치 비교
        val selName = if (selFirst.equals("NAME", ignoreCase = true)) selSecond else selSecond.ifEmpty { selFirst }
        val candName = if (candFirst.equals("NAME", ignoreCase = true)) candSecond else candSecond.ifEmpty { candFirst }
        if (selName.isNotEmpty() && candName.isNotEmpty() && selName.equals(candName, ignoreCase = true)) {
            return true
        }
        return false
    }

    fun resolveAndApplyDevice(context: Context, player: MediaPlayer, audioDevice: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null) {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = (audioDevice == "SPEAKER" || audioDevice == "BUILTIN_SPEAKER")
            }
            PlaybackLogger.logEventIfEnabled(context, "AUDIO_DEVICE_CONNECT", "Android M 미만 기기 - 스피커폰 설정: ${audioDevice == "SPEAKER"}")
            return false
        }

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val connectedInfo = devices.joinToString("; ") { getFormattedDeviceInfo(it) }
        PlaybackLogger.logEventIfEnabled(
            context,
            "AUDIO_DEVICE_RESOLVE_START",
            "요청 오디오 출력 기기: '$audioDevice' | 현재 연결된 출력 기기(${devices.size}개): [$connectedInfo]"
        )
        Log.d(TAG, "Resolving routing for: '$audioDevice'. Connected count: ${devices.size}")

        val targetDev: AudioDeviceInfo? = when {
            audioDevice == "SPEAKER" || audioDevice == "BUILTIN_SPEAKER" -> {
                devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            }
            audioDevice == "HEADSET" -> {
                devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_DEVICE
                }
            }
            audioDevice.startsWith("BT_") -> {
                val rawBt = audioDevice.removePrefix("BT_")
                var targetAddress: String? = null
                var targetName: String? = null

                if (rawBt.contains("|")) {
                    val parts = rawBt.split("|")
                    val first = parts.getOrNull(0)?.trim()?.ifBlank { null }
                    val second = parts.getOrNull(1)?.trim()?.ifBlank { null }
                    if (first.equals("NAME", ignoreCase = true)) {
                        targetAddress = null
                        targetName = second
                    } else {
                        targetAddress = first
                        targetName = second
                    }
                } else if (rawBt.contains(":") || rawBt.length == 12 || rawBt.equals("ACTIVE", ignoreCase = true)) {
                    targetAddress = if (rawBt.equals("ACTIVE", ignoreCase = true)) null else rawBt
                } else {
                    targetAddress = rawBt
                    targetName = rawBt
                }

                var btDev: AudioDeviceInfo? = null
                var matchReason = ""

                // 1. Match by address
                if (!targetAddress.isNullOrBlank()) {
                    btDev = devices.filter { dev ->
                        isBluetoothDeviceType(dev.type) && run {
                            @Suppress("NewApi")
                            val devAddr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) dev.address ?: "" else ""
                            devAddr.equals(targetAddress, ignoreCase = true) ||
                            devAddr.replace(":", "").equals(targetAddress.replace(":", ""), ignoreCase = true) ||
                            dev.id.toString() == targetAddress
                        }
                    }.maxByOrNull { getBluetoothDevicePriority(it.type) }

                    if (btDev != null) {
                        @Suppress("NewApi")
                        val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) btDev.address else "N/A"
                        matchReason = "MAC 주소/주소 일치 ($addr)"
                    }
                }

                // 2. Match by product name
                if (btDev == null) {
                    val searchName = targetName ?: targetAddress
                    if (!searchName.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        btDev = devices.filter { dev ->
                            isBluetoothDeviceType(dev.type) && run {
                                val devName = dev.productName?.toString() ?: ""
                                devName.isNotBlank() && (
                                    devName.contains(searchName, ignoreCase = true) ||
                                    searchName.contains(devName, ignoreCase = true)
                                )
                            }
                        }.maxByOrNull { getBluetoothDevicePriority(it.type) }

                        if (btDev != null) {
                            matchReason = "블루투스 제품명 일치 (${btDev.productName})"
                        }
                    }
                }

                // 3. Fallback to any active bluetooth output device (A2DP > BLE > SCO)
                if (btDev == null) {
                    btDev = devices.filter { dev -> isBluetoothDeviceType(dev.type) }
                        .maxByOrNull { getBluetoothDevicePriority(it.type) }

                    if (btDev != null) {
                        @Suppress("NewApi")
                        val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) btDev.address else "N/A"
                        matchReason = "연결된 최우선 블루투스 기기 폴백 (MAC: $addr, Name: ${if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) btDev.productName else "N/A"})"
                    }
                }

                if (btDev != null) {
                    PlaybackLogger.logEventIfEnabled(context, "AUDIO_DEVICE_BT_MATCH_SUCCESS", "블루투스 기기 매칭 성공: $matchReason | 상세: ${getFormattedDeviceInfo(btDev)}")
                } else {
                    PlaybackLogger.logEventIfEnabled(context, "AUDIO_DEVICE_BT_MATCH_FAILED", "요청된 블루투스 기기 '$audioDevice' 매칭 실패 (연결된 블루투스 기기 없음)")
                }

                btDev
            }
            else -> null
        }

        return if (targetDev != null) {
            val success = try {
                @Suppress("NewApi")
                player.setPreferredDevice(targetDev)
            } catch (e: Exception) {
                Log.e(TAG, "Exception during setPreferredDevice", e)
                PlaybackLogger.logEventIfEnabled(context, "AUDIO_DEVICE_CONNECT_EXCEPTION", "setPreferredDevice 예외 발생: ${e.message}")
                false
            }

            val targetDesc = getFormattedDeviceInfo(targetDev)
            if (success) {
                PlaybackLogger.logEventIfEnabled(
                    context,
                    "AUDIO_DEVICE_CONNECT_SUCCESS",
                    "오디오 라우팅 연결 성공! 출력 기기: $targetDesc"
                )
            } else {
                PlaybackLogger.logEventIfEnabled(
                    context,
                    "AUDIO_DEVICE_CONNECT_FAILED",
                    "오디오 라우팅 연결 실패 (setPreferredDevice = false) -> 시스템 기본 라우팅으로 전환. 대상 기기: $targetDesc"
                )
            }

            if (!success) {
                try {
                    @Suppress("NewApi")
                    player.setPreferredDevice(null)
                } catch (e: Exception) { e.printStackTrace() }
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
                false
            } else {
                if (targetDev.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = true
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = false
                }

                if (targetDev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || (audioDevice.contains("SCO") && !audioDevice.contains("A2DP"))) {
                    @Suppress("DEPRECATION")
                    audioManager.isBluetoothScoOn = true
                    @Suppress("DEPRECATION")
                    audioManager.startBluetoothSco()
                } else {
                    @Suppress("DEPRECATION")
                    if (audioManager.isBluetoothScoOn) {
                        audioManager.isBluetoothScoOn = false
                        audioManager.stopBluetoothSco()
                    }
                }
                true
            }
        } else {
            PlaybackLogger.logEventIfEnabled(
                context,
                "AUDIO_DEVICE_CONNECT_AUTO",
                "별도 라우팅 지정 없음 또는 매칭 기기 없음 -> 안드로이드 시스템 오디오 자동 라우팅 사용"
            )
            try {
                @Suppress("NewApi")
                player.setPreferredDevice(null)
            } catch (e: Exception) { e.printStackTrace() }
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
            false
        }
    }
}
