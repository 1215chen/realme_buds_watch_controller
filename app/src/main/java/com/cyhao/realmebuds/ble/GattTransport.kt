package com.cyhao.realmebuds.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.os.Handler
import android.util.Log
import java.util.UUID

/**
 * BLE GATT 传输层：
 * 连接 → 服务发现 → 请求 MTU → 订阅通知 → 读取 BAS/DIS → 就绪回调。
 *
 * 私有控制通道选择策略：
 * 1. 先找 OPO 服务（[BleConstants.OPO_SERVICE]）中的写/通知特征；
 * 2. 找不到时退化为「非标准服务里同时具备可写 + 可通知特征」的通用通道
 *    （realme Link 的私有 UUID 可能随型号配置下发，静态分析未拿到字面量）。
 *    通用通道只作为候选，由仓库先用 OPO 握手/查询探测，收到有效帧后才启用。
 *
 * GATT 操作规范：
 * - Android 的 GATT 操作必须串行：一次只允许一个未完成操作；
 * - 因此 CCCD 订阅逐个写、数据写入按队列发（WRITE_TYPE_DEFAULT 等 onCharacteristicWrite 回调）；
 * - 只有「至少一个控制通知订阅成功」才会上报 GATT 就绪，避免控制指令发不出去却显示已连接。
 *
 * 所有回调都 post 到仓库的 Handler 线程。
 */
internal class GattTransport(
    private val context: Context,
    private val adapter: BluetoothAdapter,
    private val handler: Handler,
    private val address: String,
    private val callbacks: Callbacks,
) {

    internal interface Callbacks {
        fun onGattReady(opoChannelAvailable: Boolean, genericChannelAvailable: Boolean)
        fun onGattData(data: ByteArray)
        fun onGattBatteryLevel(level: Int)
        fun onGattModel(model: String)
        fun onGattFirmware(firmware: String)
        fun onGattDisconnected()
        fun onGattFailed()
    }

    private var gatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private var writeType: Int = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
    private val notifyCharacteristics = mutableListOf<BluetoothGattCharacteristic>()
    private var batteryCharacteristic: BluetoothGattCharacteristic? = null
    private var modelCharacteristic: BluetoothGattCharacteristic? = null
    private var firmwareCharacteristic: BluetoothGattCharacteristic? = null

    private val readQueue = ArrayDeque<BluetoothGattCharacteristic>()
    private val subscriptionQueue = ArrayDeque<BluetoothGattCharacteristic>()
    private val writeQueue = ArrayDeque<ByteArray>()

    private var subscribedCount = 0
    private var subscriptionFailures = 0
    private var cccdInFlight = false
    private var writeInFlight = false
    private var notifyExpected = false

    private var mtu: Int = 23
    private var ready = false
    private var closed = false
    private var setupFinished = false
    private var opoChannelAvailable = false
    private var usingOpoService = false
    private var usingGenericService = false

    private val connectTimeoutRunnable = Runnable {
        if (!ready && !closed) {
            Log.w(TAG, "GATT connect timeout")
            callbacks.onGattFailed()
            close()
        }
    }

    private val setupRunnable = Runnable { beginSetup() }

    private val readyRunnable = Runnable {
        if (closed || setupFinished) return@Runnable
        if (notifyExpected && subscribedCount == 0) {
            Log.w(TAG, "GATT setup finished without any notification subscription")
            callbacks.onGattFailed()
            close()
            return@Runnable
        }
        finishSetup()
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (closed) return
        val device = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "invalid address $address", e)
            callbacks.onGattFailed()
            return
        }
        handler.postDelayed(connectTimeoutRunnable, BleConstants.CONNECT_TIMEOUT_MS)
        try {
            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: Exception) {
            Log.w(TAG, "connectGatt failed", e)
            gatt = null
        }
        if (gatt == null) {
            handler.removeCallbacks(connectTimeoutRunnable)
            callbacks.onGattFailed()
        }
    }

    /**
     * 发送控制指令：按 MTU 分片，串行写入。
     * - 特征仅支持 PROPERTY_WRITE 时使用 WRITE_TYPE_DEFAULT（等 onCharacteristicWrite 再发下一片）；
     * - 支持 PROPERTY_WRITE_NO_RESPONSE 时使用 WRITE_TYPE_NO_RESPONSE，逐片连续发送。
     */
    fun write(bytes: ByteArray) {
        if (closed || !ready) return
        if (writeCharacteristic == null) return
        if (bytes.isEmpty()) return
        val chunkSize = (mtu - 3).coerceAtLeast(20)
        var offset = 0
        while (offset < bytes.size) {
            val length = minOf(chunkSize, bytes.size - offset)
            writeQueue.addLast(bytes.copyOfRange(offset, offset + length))
            offset += length
        }
        pumpWrite()
    }

    fun close() {
        if (closed) return
        closed = true
        ready = false
        handler.removeCallbacks(connectTimeoutRunnable)
        handler.removeCallbacks(setupRunnable)
        handler.removeCallbacks(readyRunnable)
        readQueue.clear()
        subscriptionQueue.clear()
        writeQueue.clear()
        notifyCharacteristics.clear()
        writeCharacteristic = null
        batteryCharacteristic = null
        modelCharacteristic = null
        firmwareCharacteristic = null
        cccdInFlight = false
        writeInFlight = false
        val activeGatt = gatt
        gatt = null
        try {
            activeGatt?.disconnect()
        } catch (e: Exception) {
            Log.w(TAG, "gatt.disconnect failed", e)
        }
        try {
            activeGatt?.close()
        } catch (e: Exception) {
            Log.w(TAG, "gatt.close failed", e)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            handler.post {
                if (closed) return@post
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    val started = try {
                        gatt.discoverServices()
                    } catch (e: SecurityException) {
                        false
                    }
                    if (!started) {
                        Log.w(TAG, "discoverServices failed to start")
                        callbacks.onGattFailed()
                        close()
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    handler.removeCallbacks(connectTimeoutRunnable)
                    ready = false
                    callbacks.onGattDisconnected()
                    close()
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            handler.post {
                if (closed) return@post
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    handleServices(gatt)
                } else {
                    Log.w(TAG, "onServicesDiscovered status=$status")
                    callbacks.onGattFailed()
                    close()
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            handler.post {
                if (closed) return@post
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    this@GattTransport.mtu = mtu
                }
            }
        }

        // Android 13 起回调带 value 参数；旧系统走重载方法（两者共用 handleCharacteristicRead）
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            handleCharacteristicRead(characteristic, value, status)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            @Suppress("DEPRECATION")
            handleCharacteristicRead(characteristic, characteristic.value, status)
        }

        private fun handleCharacteristicRead(
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            handler.post {
                if (closed) return@post
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    when (characteristic.uuid) {
                        BleConstants.CHAR_BATTERY_LEVEL ->
                            StandardGattProfile.parseBatteryLevel(value)?.let(callbacks::onGattBatteryLevel)

                        BleConstants.CHAR_MODEL_NUMBER ->
                            StandardGattProfile.parseText(value)
                                .takeIf { it.isNotBlank() }
                                ?.let(callbacks::onGattModel)

                        BleConstants.CHAR_FIRMWARE_REVISION ->
                            StandardGattProfile.parseText(value)
                                .takeIf { it.isNotBlank() }
                                ?.let(callbacks::onGattFirmware)

                        BleConstants.CHAR_MANUFACTURER_NAME -> Unit
                    }
                }
                readNext()
                maybeFinishSetup()
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            handleCharacteristicChanged(value)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            @Suppress("DEPRECATION")
            handleCharacteristicChanged(characteristic.value)
        }

        private fun handleCharacteristicChanged(value: ByteArray) {
            handler.post {
                if (closed) return@post
                if (value.isNotEmpty()) callbacks.onGattData(value)
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            handler.post {
                if (closed) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    Log.w(TAG, "onCharacteristicWrite status=$status")
                    writeQueue.clear()
                }
                writeInFlight = false
                pumpWrite()
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            handler.post {
                if (closed) return@post
                cccdInFlight = false
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    subscribedCount++
                } else {
                    subscriptionFailures++
                    Log.w(TAG, "CCCD write status=$status ${descriptor.uuid}")
                }
                writeNextCccd()
            }
        }
    }

    private fun handleServices(activeGatt: BluetoothGatt) {
        val services = activeGatt.services.orEmpty()
        val opoService: BluetoothGattService? =
            services.firstOrNull { it.uuid == BleConstants.OPO_SERVICE }

        var writeCharacteristic = opoService?.getCharacteristic(BleConstants.OPO_WRITE_CHARACTERISTIC)
        val notifiable = mutableListOf<BluetoothGattCharacteristic>()
        opoService?.characteristics?.forEach { characteristic ->
            if (characteristic.isNotifiable) notifiable.add(characteristic)
        }
        services.firstOrNull { it.uuid == BleConstants.FAST_PAIR_SERVICE }
            ?.characteristics
            ?.forEach { characteristic ->
                if (characteristic.uuid == BleConstants.FE2C_TELEMETRY_CHARACTERISTIC &&
                    characteristic.isNotifiable
                ) {
                    notifiable.add(characteristic)
                }
            }

        val opoServiceMatched = writeCharacteristic != null && notifiable.isNotEmpty()
        if (writeCharacteristic == null || notifiable.isEmpty()) {
            // 兜底：非标准服务中同时具备「可写」与「可通知」特征的通用私有通道。
            val genericService = services.firstOrNull { service ->
                service.uuid !in STANDARD_SERVICES_UUIDS &&
                    service.characteristics.any { it.isWritable } &&
                    service.characteristics.any { it.isNotifiable }
            }
            if (genericService != null) {
                writeCharacteristic = genericService.characteristics.firstOrNull { it.isWritable }
                notifiable.clear()
                genericService.characteristics.forEach { characteristic ->
                    if (characteristic.isNotifiable) notifiable.add(characteristic)
                }
                Log.i(TAG, "using generic private GATT channel service=${genericService.uuid}")
            }
        }

        this.writeCharacteristic = writeCharacteristic
        this.usingOpoService = opoServiceMatched
        this.usingGenericService = !opoServiceMatched &&
            writeCharacteristic != null &&
            notifiable.isNotEmpty()
        this.writeType = resolveWriteType(writeCharacteristic)
        notifyCharacteristics.clear()
        notifyCharacteristics.addAll(notifiable)

        val standard = services
        batteryCharacteristic = standard.firstOrNull { it.uuid == BleConstants.SERVICE_BATTERY }
            ?.getCharacteristic(BleConstants.CHAR_BATTERY_LEVEL)
        val deviceInfo = standard.firstOrNull { it.uuid == BleConstants.SERVICE_DEVICE_INFO }
        modelCharacteristic = deviceInfo?.getCharacteristic(BleConstants.CHAR_MODEL_NUMBER)
        firmwareCharacteristic = deviceInfo?.getCharacteristic(BleConstants.CHAR_FIRMWARE_REVISION)

        try {
            activeGatt.requestMtu(BleConstants.MTU_TARGET)
        } catch (e: Exception) {
            Log.w(TAG, "requestMtu failed", e)
        }
        handler.postDelayed(setupRunnable, BleConstants.GATT_SETUP_DELAY_MS)
    }

    /**
     * 串行订阅：逐个写 CCCD，等 onDescriptorWrite 回调后再写下一个。
     * 避免连续调用异步 writeDescriptor 导致后续请求被忽略。
     */
    private fun beginSetup() {
        if (closed) return
        val activeGatt = gatt ?: return
        subscribedCount = 0
        subscriptionFailures = 0
        subscriptionQueue.clear()
        notifyExpected = notifyCharacteristics.isNotEmpty()

        notifyCharacteristics.forEach { characteristic ->
            try {
                activeGatt.setCharacteristicNotification(characteristic, true)
            } catch (e: Exception) {
                Log.w(TAG, "setCharacteristicNotification failed", e)
                return@forEach
            }
            subscriptionQueue.addLast(characteristic)
        }

        readQueue.clear()
        batteryCharacteristic?.let(readQueue::addLast)
        modelCharacteristic?.let(readQueue::addLast)
        firmwareCharacteristic?.let(readQueue::addLast)

        handler.removeCallbacks(readyRunnable)
        handler.postDelayed(readyRunnable, BleConstants.GATT_READY_FALLBACK_MS)

        writeNextCccd()
    }

    private fun writeNextCccd() {
        if (closed) return
        val activeGatt = gatt ?: return
        while (true) {
            val characteristic = subscriptionQueue.removeFirstOrNull() ?: break
            val descriptor = characteristic.getDescriptor(BleConstants.DESCRIPTOR_CCCD)
            if (descriptor == null) {
                // 没有 CCCD 的通知特征：部分设备仍可收到通知，这里按成功处理继续
                subscribedCount++
                continue
            }
            val enableValue =
                if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                } else {
                    BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                }
            val started = writeDescriptorCompat(activeGatt, descriptor, enableValue)
            if (started) {
                cccdInFlight = true
                return
            }
            subscriptionFailures++
            Log.w(TAG, "writeDescriptor rejected")
        }
        cccdInFlight = false
        onSubscriptionsDone(activeGatt)
    }

    private fun onSubscriptionsDone(activeGatt: BluetoothGatt) {
        if (closed) return
        if (notifyExpected && subscribedCount == 0) {
            Log.w(TAG, "no notification subscribed (failures=$subscriptionFailures)")
            callbacks.onGattFailed()
            close()
            return
        }
        readNext()
        if (readQueue.isEmpty()) {
            maybeFinishSetup()
        }
    }

    private fun readNext() {
        if (closed) return
        val activeGatt = gatt ?: return
        val characteristic = readQueue.removeFirstOrNull() ?: return
        try {
            activeGatt.readCharacteristic(characteristic)
        } catch (e: Exception) {
            Log.w(TAG, "readCharacteristic failed", e)
        }
    }

    private fun maybeFinishSetup() {
        if (closed || setupFinished) return
        if (cccdInFlight || writeInFlight) return
        if (subscriptionQueue.isNotEmpty()) return
        if (readQueue.isNotEmpty()) return
        finishSetup()
    }

    private fun pumpWrite() {
        if (closed || writeInFlight) return
        val activeGatt = gatt ?: return
        val characteristic = writeCharacteristic ?: return
        while (true) {
            val chunk = writeQueue.removeFirstOrNull() ?: return
            val success = writeCharacteristicCompat(activeGatt, characteristic, chunk, writeType)
            if (!success) {
                Log.w(TAG, "writeCharacteristic rejected, drop remaining chunks")
                writeQueue.clear()
                return
            }
            if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) {
                // 需要等待 onCharacteristicWrite 才能发下一片
                writeInFlight = true
                return
            }
        }
    }

    private fun finishSetup() {
        if (closed || setupFinished) return
        setupFinished = true
        handler.removeCallbacks(connectTimeoutRunnable)
        handler.removeCallbacks(readyRunnable)
        ready = true
        val controlReady = writeCharacteristic != null &&
            (!notifyExpected || subscribedCount > 0)
        // OPO 服务直接作为控制通道；通用私有服务只作为「候选」，由仓库探测握手/查询
        // 是否有真实响应后再启用，避免把无关服务误当控制通道，也兼容 T200 等
        // 实际使用通用私有服务的型号。
        opoChannelAvailable = usingOpoService && controlReady
        val genericChannelAvailable = usingGenericService && controlReady
        callbacks.onGattReady(opoChannelAvailable, genericChannelAvailable)
    }

    private fun resolveWriteType(characteristic: BluetoothGattCharacteristic?): Int {
        val properties = characteristic?.properties ?: 0
        return when {
            properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0 ->
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE

            properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0 ->
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

            else -> BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }
    }

    private fun writeDescriptorCompat(
        gatt: BluetoothGatt,
        descriptor: BluetoothGattDescriptor,
        value: ByteArray,
    ): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, value) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = value
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(descriptor)
        }
    } catch (e: Exception) {
        Log.w(TAG, "writeDescriptor failed", e)
        false
    }

    private fun writeCharacteristicCompat(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
        type: Int,
    ): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(characteristic, value, type) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            characteristic.writeType = type
            @Suppress("DEPRECATION")
            characteristic.value = value
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(characteristic)
        }
    } catch (e: Exception) {
        Log.w(TAG, "writeCharacteristic failed", e)
        false
    }

    private val BluetoothGattCharacteristic.isWritable: Boolean
        get() = (properties and (
            BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
            )) != 0

    private val BluetoothGattCharacteristic.isNotifiable: Boolean
        get() = (properties and (
            BluetoothGattCharacteristic.PROPERTY_NOTIFY or
                BluetoothGattCharacteristic.PROPERTY_INDICATE
            )) != 0

    private companion object {
        const val TAG = "GattTransport"

        val STANDARD_SERVICES_UUIDS: Set<UUID> = setOf(
            UUID.fromString("00001800-0000-1000-8000-00805f9b34fb"), // Generic Access
            UUID.fromString("00001801-0000-1000-8000-00805f9b34fb"), // Generic Attribute
            BleConstants.SERVICE_DEVICE_INFO,
            BleConstants.SERVICE_BATTERY,
            UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb"), // Heart Rate
        )
    }
}
