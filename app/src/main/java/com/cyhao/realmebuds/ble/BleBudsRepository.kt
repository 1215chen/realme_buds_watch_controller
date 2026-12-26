package com.cyhao.realmebuds.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import com.cyhao.realmebuds.AppInfo
import com.cyhao.realmebuds.util.DiagLog
import com.cyhao.realmebuds.R
import com.cyhao.realmebuds.data.AncLevel
import com.cyhao.realmebuds.data.AncMode
import com.cyhao.realmebuds.data.BatteryInfo
import com.cyhao.realmebuds.data.BudsRepository
import com.cyhao.realmebuds.data.BudsState
import com.cyhao.realmebuds.data.ConnectionState
import com.cyhao.realmebuds.data.AppSettings
import com.cyhao.realmebuds.data.DeviceCapabilities
import com.cyhao.realmebuds.data.EarSide
import com.cyhao.realmebuds.data.EqPreset
import com.cyhao.realmebuds.data.GestureAction
import com.cyhao.realmebuds.data.GestureType
import com.cyhao.realmebuds.data.eqPresetFromId
import com.cyhao.realmebuds.data.ScannedDevice
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 真实 BLE 实现。
 *
 * 架构（详见 `docs/BLE_IMPL.md`）：
 * - [BleScanner]：BLE 广播扫描、设备识别/去重、RSSI 刷新、15s 自动停止；
 * - [GattTransport]：`connectGatt(TRANSPORT_LE)` → 服务发现 → MTU → 通知订阅 →
 *   BAS/DIS 标准读取；命中私有写/通知特征时提供 OPO 控制通道；
 * - [RfcommTransport]：realme Air 系列实际使用的经典蓝牙 RFCOMM 控制通道兜底；
 * - [RealmeProtocol] + [FrameEncoder]/[FrameAssembler]：OPO v1 / Telink 两种帧方言的
 *   命令构造与通知解析；
 * - 本类：连接状态机、串行命令队列（ACK/超时/重试）、状态映射、自动重连、生命周期。
 *
 * 所有 BLE 回调与命令均串行化到单个 HandlerThread，StateFlow 更新线程安全。
 */
class BleBudsRepository(
    context: Context,
    initialDevice: ScannedDevice? = null,
) : BudsRepository {

    private val appContext: Context = context.applicationContext
    private val settings = AppSettings(appContext)

    private val _state = MutableStateFlow(BudsState())
    override val state: StateFlow<BudsState> = _state.asStateFlow()

    private val _scanResults = MutableStateFlow<List<ScannedDevice>>(emptyList())
    override val scanResults: StateFlow<List<ScannedDevice>> = _scanResults.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    override val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    override val messages: SharedFlow<Int> = _messages.asSharedFlow()

    private val handlerThread = HandlerThread("budswear-ble").apply { start() }
    private val handler = Handler(handlerThread.looper)

    private val bluetoothManager: BluetoothManager?
        get() = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val adapter: BluetoothAdapter? get() = try {
        bluetoothManager?.adapter
    } catch (e: SecurityException) {
        // 未授予 BLUETOOTH_CONNECT 时平台可能直接抛 SecurityException；扫描/连接会再检查权限。
        DiagLog.w(TAG, "adapter access denied", e)
        null
    }

    // --------------------------------------------------------------- 协议/帧层
    private val frameEncoder = FrameEncoder()
    private var protocol = RealmeProtocol(BleConstants.BLE_HANDSHAKE_TOKEN, DeviceProfile.REALME)
    private val assembler = FrameAssembler()
    private var dialect: FrameDialect = FrameDialect.OPO
    private var receivedFrameCount: Int = 0

    // ------------------------------------------------------------------- 扫描器
    private val scanner = BleScanner(
        appContext = appContext,
        adapterProvider = { adapter },
        handler = handler,
        onResults = { results -> _scanResults.value = results },
        onScanningChanged = { scanningNow -> _scanning.value = scanningNow },
        onFailed = { _messages.tryEmit(R.string.msg_bt_not_ready) },
        onFinished = { _messages.tryEmit(R.string.msg_scan_finished) },
    )

    // ----------------------------------------------------------------- 命令队列
    private val commandQueue = ArrayDeque<PendingCommand>()
    private var pendingCommand: PendingCommand? = null
    private var pendingTimeoutRunnable: Runnable? = null
    private var pendingRequestSeq: Int = -1
    private var sequenceEchoMode: Int = SEQ_ECHO_UNKNOWN

    // ------------------------------------------------------------- ANC 状态同步
    /**
     * 降噪是唯一会被订阅事件持续推送、且页面频繁切换的状态。
     * 用代次把「用户刚下发的目标状态」和「设备稍后上报的旧状态」分开：
     * - 点击后立即乐观更新；
     * - 收到 ACK 后再保留一个保护窗口，丢掉迟到的旧事件；
     * - 窗口结束主动查询真实状态，避免把设备真实回退也永久屏蔽。
     */
    private var ancGeneration: Long = 0L
    private var ancTarget: AncSnapshot? = null
    private var ancFailureVerifyGeneration: Long = -1L
    private var ancConfirmed: AncSnapshot? = null
    private var ancConfirmedGeneration: Long = 0L
    private var ancSettleRunnable: Runnable? = null
    private var ancVerifyTimeoutRunnable: Runnable? = null

    // ----------------------------------------------------------------- 连接状态
    private var gattTransport: GattTransport? = null
    private var rfcommTransport: RfcommTransport? = null
    private var controlChannel: ControlChannel = ControlChannel.NONE
    private var gattReady: Boolean = false
    private var rfcommReady: Boolean = false
    private var rfcommTried: Boolean = false
    private var targetAddress: String? = null
    private var targetName: String = ""
    private var targetIsRealme: Boolean = false
    private var lastDevice: ScannedDevice? = null
    private var modelFromGatt: String = ""
    private var firmwareFromGatt: String = ""
    private var genericGattProbePending: Boolean = false
    private var genericGattProbeTimeoutRunnable: Runnable? = null
    private var reconnectAttempts: Int = 0
    private var userDisconnect: Boolean = false
    private var connectedAnnounced: Boolean = false
    private var closed: Boolean = false

    private val connectTimeoutRunnable = Runnable { onConnectTimeout() }
    private val reconnectRunnable = Runnable { reconnectLastDevice() }

    // --------------------------------------------------------------- 查找耳机
    private var findBudsGeneration: Long = 0L
    private var findBudsInFlight: Boolean = false
    private val findBudsTimeoutRunnable = Runnable { onFindBudsTimeout() }

    // ================================================================== 扫描
    override fun startScan() = runOnBleThread {
        if (closed) {
            DiagLog.w(TAG, "startScan ignored: repository closed")
            return@runOnBleThread
        }
        if (!hasScanPermission()) {
            DiagLog.w(TAG, "startScan failed: scan permission denied")
            _messages.tryEmit(R.string.msg_bt_not_ready)
            return@runOnBleThread
        }
        val bluetoothAdapter = adapter
        if (bluetoothAdapter == null) {
            DiagLog.w(TAG, "startScan failed: BluetoothAdapter is null")
            _messages.tryEmit(R.string.msg_bt_not_ready)
            return@runOnBleThread
        }
        if (!isAdapterReady(bluetoothAdapter)) {
            DiagLog.w(TAG, "startScan failed: adapter disabled or LE scanner unavailable")
            _messages.tryEmit(R.string.msg_bt_not_ready)
            return@runOnBleThread
        }
        if (scanner.start()) {
            _messages.tryEmit(R.string.msg_scanning)
        } else {
            DiagLog.w(TAG, "startScan failed: scanner.start() returned false")
            _messages.tryEmit(R.string.msg_bt_not_ready)
        }
    }

    override fun stopScan() = runOnBleThread { scanner.stop() }

    // ================================================================== 连接
    override fun connect(device: ScannedDevice) = runOnBleThread {
        connectInternal(device, isReconnect = false)
    }

    override fun disconnect() = runOnBleThread {
        userDisconnect = true
        settings.clearDevice()
        sendBestEffortFindStop()
        resetFindBudsState()
        handler.removeCallbacks(connectTimeoutRunnable)
        handler.removeCallbacks(reconnectRunnable)
        closeTransports()
        resetLinkState()
        updateState {
            copy(
                connection = ConnectionState.Disconnected,
                battery = BatteryInfo(),
                controlReady = false,
                findingBuds = false,
            )
        }
        _messages.tryEmit(R.string.msg_disconnected)
        userDisconnect = false
    }

    @SuppressLint("MissingPermission")
    private fun connectInternal(device: ScannedDevice, isReconnect: Boolean) {
        if (closed) return
        if (!hasConnectPermission()) {
            _messages.tryEmit(R.string.msg_bt_not_ready)
            return
        }
        val bluetoothAdapter = adapter
        if (bluetoothAdapter == null || !isAdapterReady(bluetoothAdapter)) {
            _messages.tryEmit(R.string.msg_bt_not_ready)
            return
        }

        scanner.stop()
        handler.removeCallbacks(connectTimeoutRunnable)
        handler.removeCallbacks(reconnectRunnable)
        closeTransports()
        resetLinkState()
        commandQueue.clear()
        pendingCommand = null
        cancelPendingTimeout()

        lastDevice = device
        targetAddress = device.address
        targetName = device.name
        targetIsRealme = device.realme
        protocol = RealmeProtocol(
            BleConstants.BLE_HANDSHAKE_TOKEN,
            DeviceProfile.fromDeviceName(device.name),
        )
        DiagLog.i(
            TAG,
            "connect device='$targetName' profile=${protocol.profile} app=${AppInfo.VERSION}",
        )
        modelFromGatt = ""
        firmwareFromGatt = ""
        dialect = FrameDialect.OPO
        receivedFrameCount = 0
        userDisconnect = false
        if (!isReconnect) reconnectAttempts = 0

        updateState {
            copy(
                connection = ConnectionState.Connecting,
                name = device.name,
                address = device.address,
                isRealme = device.realme,
                controlReady = false,
                findingBuds = false,
                model = "",
                firmware = "",
                battery = BatteryInfo(),
                // 每次连接都重新确认能力，避免把上一台耳机支持的入口带给新设备。
                capabilities = DeviceCapabilities(),
            )
        }
        _messages.tryEmit(R.string.msg_connecting)

        handler.postDelayed(connectTimeoutRunnable, BleConstants.CONNECT_TIMEOUT_MS)
        val transport = GattTransport(
            context = appContext,
            adapter = bluetoothAdapter,
            handler = handler,
            address = device.address,
            callbacks = gattCallbacks,
        )
        gattTransport = transport
        transport.start()
    }

    private fun startRfcommConnection() {
        if (closed || rfcommTried) return
        val bluetoothAdapter = adapter ?: return
        val address = targetAddress ?: return
        rfcommTried = true
        handler.postDelayed(connectTimeoutRunnable, BleConstants.RFCOMM_CONNECT_TIMEOUT_MS + 2_000L)
        val transport = RfcommTransport(
            adapter = bluetoothAdapter,
            handler = handler,
            address = address,
            callbacks = rfcommCallbacks,
        )
        rfcommTransport = transport
        transport.start()
    }

    private fun onConnectTimeout() {
        if (closed) return
        if (controlChannel != ControlChannel.NONE) return
        if (connectedAnnounced && gattReady) {
            DiagLog.i(TAG, "connect timeout: keeping info-only GATT link (rfcommTried=$rfcommTried)")
            return
        }
        DiagLog.i(TAG, "connect timeout, gattReady=$gattReady rfcommTried=$rfcommTried")
        closeGattTransport()
        if (targetIsRealme && !rfcommTried) {
            startRfcommConnection()
        } else {
            failConnection()
        }
    }

    private fun reconnectLastDevice() {
        val device = lastDevice
        if (device == null) {
            failConnection()
            return
        }
        connectInternal(device, isReconnect = true)
    }

    private fun failConnection() {
        if (closed) return
        handler.removeCallbacks(connectTimeoutRunnable)
        handler.removeCallbacks(reconnectRunnable)
        closeTransports()
        resetLinkState()
        commandQueue.clear()
        pendingCommand = null
        cancelPendingTimeout()
        updateState {
            copy(
                connection = ConnectionState.Disconnected,
                battery = BatteryInfo(),
                controlReady = false,
                findingBuds = false,
            )
        }
        _messages.tryEmit(R.string.msg_failed)
    }

    private fun handleLinkLost() {
        if (closed) return
        closeTransports()
        resetLinkState()
        commandQueue.clear()
        pendingCommand = null
        cancelPendingTimeout()
        if (userDisconnect) {
            userDisconnect = false
            updateState {
                copy(
                    connection = ConnectionState.Disconnected,
                    battery = BatteryInfo(),
                    controlReady = false,
                    findingBuds = false,
                )
            }
            _messages.tryEmit(R.string.msg_disconnected)
            return
        }
        if (reconnectAttempts < BleConstants.MAX_RECONNECT_ATTEMPTS) {
            reconnectAttempts++
            updateState {
                copy(
                    connection = ConnectionState.Connecting,
                    controlReady = false,
                    findingBuds = false,
                )
            }
            _messages.tryEmit(R.string.msg_connecting)
            handler.postDelayed(reconnectRunnable, reconnectDelayMs(reconnectAttempts))
        } else {
            updateState {
                copy(
                    connection = ConnectionState.Disconnected,
                    battery = BatteryInfo(),
                    controlReady = false,
                    findingBuds = false,
                )
            }
            _messages.tryEmit(R.string.msg_disconnected)
        }
    }

    private fun resetLinkState() {
        controlChannel = ControlChannel.NONE
        gattReady = false
        rfcommReady = false
        rfcommTried = false
        connectedAnnounced = false
        assembler.reset()
        receivedFrameCount = 0
        pendingRequestSeq = -1
        sequenceEchoMode = SEQ_ECHO_UNKNOWN
        cancelGenericGattProbe()
        resetAncTracking()
        resetFindBudsState()
    }

    private fun closeGattTransport() {
        gattTransport?.close()
        gattTransport = null
        gattReady = false
    }

    private fun closeTransports() {
        closeGattTransport()
        rfcommTransport?.close()
        rfcommTransport = null
        rfcommReady = false
    }

    private val gattCallbacks = object : GattTransport.Callbacks {
        override fun onGattReady(opoChannelAvailable: Boolean, genericChannelAvailable: Boolean) {
            if (closed) return
            gattReady = true
            when {
                opoChannelAvailable -> activeControlChannel(ControlChannel.BLE_GATT)
                genericChannelAvailable -> startGenericGattProbe()
                else -> {
                    // 标准 GATT 可用：先展示电量/型号/固件，再尝试 RFCOMM 拿私有控制通道。
                    announceConnectedIfNeeded()
                    if (targetIsRealme && !rfcommTried) startRfcommConnection()
                }
            }
        }

        override fun onGattData(data: ByteArray) = onTransportData(data)

        override fun onGattBatteryLevel(level: Int) {
            if (closed) return
            // 私有协议电量更精确（左右/盒分别上报）；只有纯标准兜底时才用 BAS 整机电量。
            if (controlChannel != ControlChannel.NONE) return
            updateState { copy(battery = battery.copy(right = level)) }
        }

        override fun onGattModel(model: String) {
            modelFromGatt = model
            if (controlChannel == ControlChannel.NONE && model.isNotBlank()) {
                updateState { copy(model = model) }
            }
        }

        override fun onGattFirmware(firmware: String) {
            firmwareFromGatt = firmware
            if (controlChannel == ControlChannel.NONE && firmware.isNotBlank()) {
                updateState { copy(firmware = firmware) }
            }
        }

        override fun onGattDisconnected() {
            if (closed) return
            gattReady = false
            gattTransport = null
            if (genericGattProbePending) {
                cancelGenericGattProbe()
                controlChannel = ControlChannel.NONE
                commandQueue.clear()
                pendingCommand = null
                pendingRequestSeq = -1
                cancelPendingTimeout()
                assembler.reset()
            }
            when {
                !connectedAnnounced -> {
                    if (targetIsRealme && !rfcommTried) startRfcommConnection() else failConnection()
                }

                controlChannel == ControlChannel.BLE_GATT -> handleLinkLost()
                // RFCOMM 控制通道仍在：GATT 掉线不影响控制，忽略。
                controlChannel == ControlChannel.RFCOMM -> Unit
                // 仅标准 GATT 信息态断线：若 RFCOMM 正在尝试则等待其结果，否则按断链处理。
                rfcommTransport != null -> DiagLog.i(TAG, "info-only GATT disconnected while RFCOMM pending")
                else -> handleLinkLost()
            }
        }

        override fun onGattFailed() {
            if (closed) return
            gattReady = false
            gattTransport = null
            when {
                controlChannel == ControlChannel.RFCOMM -> Unit
                controlChannel == ControlChannel.BLE_GATT -> handleLinkLost()
                connectedAnnounced -> {
                    if (rfcommTransport == null) {
                        if (targetIsRealme && !rfcommTried) startRfcommConnection() else handleLinkLost()
                    }
                }
                targetIsRealme && !rfcommTried -> startRfcommConnection()
                else -> failConnection()
            }
        }
    }

    private val rfcommCallbacks = object : RfcommTransport.Callbacks {
        override fun onRfcommReady() {
            if (closed) return
            rfcommReady = true
            activeControlChannel(ControlChannel.RFCOMM)
        }

        override fun onRfcommData(data: ByteArray) = onTransportData(data)

        override fun onRfcommDisconnected() {
            if (closed) return
            rfcommReady = false
            rfcommTransport = null
            when {
                controlChannel == ControlChannel.RFCOMM -> handleLinkLost()
                !connectedAnnounced -> {
                    if (gattReady) announceConnectedIfNeeded() else failConnection()
                }
                !gattReady && controlChannel == ControlChannel.NONE -> handleLinkLost()
            }
        }

        override fun onRfcommFailed() {
            if (closed) return
            rfcommReady = false
            rfcommTransport = null
            when {
                controlChannel != ControlChannel.NONE -> Unit
                !connectedAnnounced -> {
                    if (gattReady) announceConnectedIfNeeded() else failConnection()
                }
                !gattReady -> handleLinkLost()
            }
        }
    }

    /** 私有控制通道就绪：广播连接成功并开始拉取初始状态。 */
    private fun activeControlChannel(channel: ControlChannel) {
        if (closed) return
        cancelGenericGattProbe()
        controlChannel = channel
        handler.removeCallbacks(connectTimeoutRunnable)
        assembler.reset()
        receivedFrameCount = 0
        announceConnectedIfNeeded()
        startInitSequence()
    }

    /**
     * 通用私有 GATT 服务先按 OPO 握手/初始化流程探测。
     * 收到任意有效帧才广播「已连接」，否则关闭 GATT 回退 RFCOMM，
     * 避免出现「显示已连接但所有操作失败」的假连接。
     */
    private fun startGenericGattProbe() {
        if (closed || genericGattProbePending || controlChannel != ControlChannel.NONE) return
        genericGattProbePending = true
        controlChannel = ControlChannel.BLE_GATT
        DiagLog.i(TAG, "probing generic private GATT channel")
        startInitSequence()
        val timeout = Runnable { onGenericGattProbeTimeout() }
        genericGattProbeTimeoutRunnable = timeout
        handler.postDelayed(timeout, BleConstants.GENERIC_GATT_PROBE_TIMEOUT_MS)
    }

    private fun onGenericGattProbeFrame() {
        if (!genericGattProbePending) return
        genericGattProbePending = false
        cancelGenericGattProbeTimer()
        DiagLog.i(TAG, "generic private GATT channel responded, using it as control channel")
        announceConnectedIfNeeded()
    }

    private fun onGenericGattProbeTimeout() {
        genericGattProbeTimeoutRunnable = null
        if (closed || !genericGattProbePending) return
        genericGattProbePending = false
        DiagLog.w(TAG, "generic private GATT channel did not respond, falling back to RFCOMM")
        controlChannel = ControlChannel.NONE
        commandQueue.clear()
        pendingCommand = null
        pendingRequestSeq = -1
        cancelPendingTimeout()
        assembler.reset()
        closeGattTransport()
        if (targetIsRealme && !rfcommTried) {
            startRfcommConnection()
        } else {
            failConnection()
        }
    }

    private fun cancelGenericGattProbeTimer() {
        genericGattProbeTimeoutRunnable?.let(handler::removeCallbacks)
        genericGattProbeTimeoutRunnable = null
    }

    private fun cancelGenericGattProbe() {
        cancelGenericGattProbeTimer()
        genericGattProbePending = false
    }

    private fun announceConnectedIfNeeded() {
        val hasControl = controlChannel != ControlChannel.NONE
        if (connectedAnnounced) {
            // 从仅信息态升级到私有控制通道就绪（如标准 GATT 先连上，随后 RFCOMM 就绪）。
            if (hasControl && !_state.value.controlReady) {
                reconnectAttempts = 0
                updateState {
                    copy(
                        isRealme = true,
                        controlReady = true,
                    )
                }
                settings.saveDevice(
                    ScannedDevice(
                        name = targetName,
                        address = targetAddress.orEmpty(),
                        rssi = 0,
                        realme = targetIsRealme,
                    )
                )
            }
            return
        }
        connectedAnnounced = true
        if (hasControl) reconnectAttempts = 0
        val current = _state.value
        val resolvedModel = current.model.ifBlank { modelFromGatt.ifBlank { targetName } }
        updateState {
            copy(
                connection = ConnectionState.Connected,
                name = targetName,
                address = targetAddress.orEmpty(),
                isRealme = targetIsRealme || hasControl,
                controlReady = hasControl,
                model = resolvedModel,
                firmware = current.firmware.ifBlank { firmwareFromGatt },
                // 能力项完全由协议通知动态确认（入耳/多点/ANC 等级），不做机型写死
            )
        }
        if (hasControl) {
            // 记住本次建立完整控制通道的设备，下次启动自动回连
            settings.saveDevice(
                ScannedDevice(
                    name = targetName,
                    address = targetAddress.orEmpty(),
                    rssi = 0,
                    realme = targetIsRealme,
                )
            )
        }
        _messages.tryEmit(R.string.msg_connected)
    }

// ============================================================== 命令队列
    private fun sendCommand(
        command: ProtocolCommand,
        onSuccess: (() -> Unit)? = null,
        onFailure: ((CommandFailure) -> Boolean)? = null,
        silent: Boolean = false,
        probeDialect: Boolean = false,
        ancVerifyGeneration: Long? = null,
        ancSetGeneration: Long? = null,
    ): Boolean {
        if (closed) return false
        if (controlChannel == ControlChannel.NONE) {
            if (!silent) _messages.tryEmit(R.string.msg_failed)
            onFailure?.invoke(CommandFailure.NO_CHANNEL)
            return false
        }
        if (!silent) dropQueuedIntrospection()
        commandQueue.addLast(
            PendingCommand(
                protocolCommand = command,
                onSuccess = onSuccess,
                onFailure = onFailure,
                silent = silent,
                probeDialect = probeDialect,
                ancVerifyGeneration = ancVerifyGeneration,
                ancSetGeneration = ancSetGeneration,
            )
        )
        if (pendingCommand == null) sendNextCommand()
        return true
    }

    /** 用户操作优先：丢掉尚未发送的静默初始化查询，避免设置命令等待过久。 */
    private fun dropQueuedIntrospection() {
        commandQueue.removeAll { it.silent }
    }

    private fun sendNextCommand() {
        cancelPendingTimeout()
        val next = commandQueue.removeFirstOrNull()
        if (next == null) {
            pendingCommand = null
            pendingRequestSeq = -1
            return
        }
        pendingCommand = next
        pendingRequestSeq = writeCommand(next)
        val timeout = Runnable { onCommandTimeout(next) }
        pendingTimeoutRunnable = timeout
        handler.postDelayed(timeout, BleConstants.COMMAND_TIMEOUT_MS)
    }

    /** 返回本次编码使用的序号，用于把响应和请求对应起来。 */
    private fun writeCommand(command: PendingCommand): Int {
        val usedDialect = dialect
        val frame = frameEncoder.encode(
            usedDialect,
            command.protocolCommand.command,
            command.protocolCommand.payload,
        )
        val seq = when (usedDialect) {
            FrameDialect.OPO -> frame[6].toInt() and 0xFF
            FrameDialect.TL -> frame[2].toInt() and 0xFF
        }
        writeFrame(frame)
        return seq
    }

    private fun ByteArray.hex(): String = joinToString("") { "%02X".format(it) }

    private fun writeFrame(frame: ByteArray) {
        DiagLog.d(TAG, "TX ch=$controlChannel dialect=$dialect ${frame.size}B ${frame.hex()}")
        when (controlChannel) {
            ControlChannel.BLE_GATT -> gattTransport?.write(frame)
            ControlChannel.RFCOMM -> rfcommTransport?.write(frame)
            ControlChannel.NONE -> Unit
        }
    }

    private fun onCommandTimeout(command: PendingCommand) {
        if (pendingCommand !== command) return
        pendingCommand = null
        pendingRequestSeq = -1
        cancelPendingTimeout()

        // 帧方言探测：OPO 完全无回包时切换 Telink 帧再试一次。
        if (command.probeDialect && receivedFrameCount == 0 && dialect == FrameDialect.OPO) {
            dialect = FrameDialect.TL
            DiagLog.i(TAG, "no frames received, probing TL frame dialect")
            commandQueue.addFirst(command.copy(probeDialect = false))
            sendNextCommand()
            return
        }

        if (!command.silent && command.retries < BleConstants.COMMAND_MAX_RETRIES) {
            commandQueue.addFirst(command.copy(retries = command.retries + 1))
            sendNextCommand()
            return
        }

        if (!command.silent) {
            val handled = command.onFailure?.invoke(CommandFailure.TIMEOUT) ?: false
            if (!handled) _messages.tryEmit(R.string.msg_failed)
        }
        sendNextCommand()
    }

    private fun cancelPendingTimeout() {
        val runnable = pendingTimeoutRunnable ?: return
        handler.removeCallbacks(runnable)
        pendingTimeoutRunnable = null
    }

    // ================================================================== 收包
    private fun onTransportData(data: ByteArray) {
        DiagLog.d(TAG, "RX ch=$controlChannel ${data.size}B ${data.hex()}")
        if (closed) return
        assembler.feed(data) { frame ->
            if (frame.dialect != dialect) {
                if (receivedFrameCount == 0) {
                    dialect = frame.dialect
                    DiagLog.i(TAG, "detected frame dialect ${frame.dialect}")
                } else {
                    // 首帧确定方言后锁定，避免 OPO 大 JSON 被误拆成 TL 包后把后续所有命令带偏。
                    DiagLog.w(TAG, "ignore frame dialect=${frame.dialect}; locked $dialect")
                    return@feed
                }
            }
            receivedFrameCount++
            onGenericGattProbeFrame()
            handleFrame(frame)
        }
    }

    private fun handleFrame(frame: ProtocolFrame) {
        val pending = pendingCommand
        var matched = false
        var ancVerifyGeneration: Long? = null
        if (pending != null && frame.command == pending.protocolCommand.expectedAck) {
            matched = when (sequenceEchoMode) {
                SEQ_ECHO_UNKNOWN -> {
                    // 用首个响应学习该设备是否回显请求序号；学习前不因序号不同丢包。
                    sequenceEchoMode = if (pendingRequestSeq >= 0 && frame.seq == pendingRequestSeq) {
                        SEQ_ECHO_SUPPORTED
                    } else {
                        SEQ_ECHO_UNSUPPORTED
                    }
                    true
                }

                SEQ_ECHO_SUPPORTED -> pendingRequestSeq >= 0 && frame.seq == pendingRequestSeq
                else -> true
            }
            if (matched) {
                // OPPO/realme 写命令的响应首字节是状态：00 表示接受；0E 表示未佩戴入耳，
                // 其他非零值表示被拒绝。若不处理，UI 会先乐观显示新状态，直到回读才发现没生效。
                val status = frame.payload.firstOrNull()?.toInt()?.and(0xFF)
                if (status != null && status != 0x00) {
                    DiagLog.w(
                        TAG,
                        "rejected cmd=0x%04X seq=0x%02X status=0x%02X".format(
                            pending.protocolCommand.command,
                            frame.seq,
                            status,
                        ),
                    )
                    pendingCommand = null
                    pendingRequestSeq = -1
                    cancelPendingTimeout()
                    val handled = pending.onFailure?.invoke(CommandFailure.REJECTED) ?: false
                    if (!pending.silent && !handled) {
                        val messageRes = if (
                            frame.command == OpoCommand.ANC_CONFIG_ACK && status == 0x0E
                        ) {
                            R.string.msg_anc_need_wear
                        } else {
                            R.string.msg_failed
                        }
                        _messages.tryEmit(messageRes)
                    }
                    sendNextCommand()
                    return
                }
                DiagLog.d(
                    TAG,
                    "ACK cmd=0x%04X seq=0x%02X".format(
                        pending.protocolCommand.command,
                        frame.seq,
                    ),
                )
                ancVerifyGeneration = pending.ancVerifyGeneration
                pendingCommand = null
                pendingRequestSeq = -1
                cancelPendingTimeout()
                pending.onSuccess?.invoke()
                sendNextCommand()
            } else {
                DiagLog.d(
                    TAG,
                    "ignore late ACK cmd=0x%04X seq=0x%02X expectedSeq=0x%02X".format(
                        frame.command,
                        frame.seq,
                        pendingRequestSeq,
                    ),
                )
            }
        }
        if (!matched && frame.isResponse) {
            // 超时查询的迟到响应不属于当前请求，不能覆盖用户刚设置的状态。
            DiagLog.d(
                TAG,
                "ignore unmatched response cmd=0x%04X seq=0x%02X pending=%s".format(
                    frame.command,
                    frame.seq,
                    pendingCommand?.protocolCommand?.command?.let { "0x%04X".format(it) } ?: "none",
                ),
            )
            return
        }
        if (
            frame.command == OpoCommand.ANC_CONFIG_RET ||
            (
                frame.command == OpoCommand.SUBSCRIPTION_RET &&
                    frame.payload.isNotEmpty() &&
                    (frame.payload[0].toInt() and 0xFF) == OpoSubscriptionType.ANC_MODE
                )
        ) {
            DiagLog.d(
                TAG,
                "ANC raw profile=${protocol.profile} cmd=0x%04X payload=%s".format(
                    frame.command,
                    frame.payload.hex(),
                ),
            )
        }
        protocol.parse(frame).forEach { applyEvent(it, ancVerifyGeneration) }
    }

    private fun applyEvent(event: ProtocolEvent, ancVerifyGeneration: Long? = null) {
        when (event) {
            is ProtocolEvent.Battery -> updateState { copy(battery = event.info) }
            is ProtocolEvent.Anc -> applyAncEvent(event, ancVerifyGeneration)
            is ProtocolEvent.AncLevelReport -> applyAncLevelEvent(event.level)

            is ProtocolEvent.Eq -> updateState {
                val resolved = eqPresetFromId(event.presetId)
                if (resolved != null) copy(eqPreset = resolved) else this
            }
            is ProtocolEvent.GameMode -> updateState { copy(gameMode = event.enabled) }
            is ProtocolEvent.DualConnection -> updateState {
                copy(
                    dualConnection = event.enabled,
                    capabilities = capabilities.copy(dualConnection = true),
                )
            }

            is ProtocolEvent.InEar -> updateState {
                copy(
                    inEarDetection = event.enabled,
                    // 只有真正收到「已佩戴」事件才认为该型号支持入耳检测，避免把 0x04 状态位误判为支持
                    capabilities = if (event.enabled) {
                        capabilities.copy(inEarDetection = true)
                    } else {
                        capabilities
                    },
                )
            }

            is ProtocolEvent.Gestures -> updateState {
                val merged = gestures.toMutableMap()
                event.gestures.forEach { (side, sideGestures) ->
                    merged[side] = merged[side].orEmpty() + sideGestures
                }
                copy(gestures = merged)
            }

            is ProtocolEvent.Firmware -> updateState { copy(firmware = event.version) }
        }
    }

    // ============================================================== ANC 同步策略
    private fun applyAncEvent(event: ProtocolEvent.Anc, verifyGeneration: Long? = null) {
        val current = currentAncSnapshot()
        val incoming = AncSnapshot(event.mode, event.level ?: current.level)
        val target = ancTarget
        val authoritative = verifyGeneration != null && verifyGeneration == ancGeneration
        DiagLog.d(
            TAG,
            "ANC mode event mode=${event.mode} level=${event.level} profile=${protocol.profile} target=$target",
        )

        if (target != null && !authoritative) {
            val matches = target.mode == event.mode &&
                (event.mode != AncMode.NoiseCancellation ||
                    event.level == null ||
                    event.level == target.level)
            if (!matches) {
                DiagLog.d(
                    TAG,
                    "ignore stale ANC event mode=${event.mode} level=${event.level} " +
                        "target=$target gen=$ancGeneration",
                )
                return
            }
            DiagLog.d(TAG, "ANC event matches optimistic target=$target")
            applyAncSnapshot(incoming, levelReported = event.level != null)
            ancConfirmed = incoming
            ancConfirmedGeneration = maxOf(ancConfirmedGeneration, ancGeneration)
            confirmPendingAncSet(ancGeneration)
            return
        }

        if (authoritative && target != null) {
            val generation = verifyGeneration ?: ancGeneration
            val matches = target.mode == event.mode &&
                (event.mode != AncMode.NoiseCancellation ||
                    event.level == null ||
                    event.level == target.level)
            val failureCheck = ancFailureVerifyGeneration == generation
            DiagLog.i(
                TAG,
                "ANC verification gen=$verifyGeneration " +
                    "target=$target actual=${event.mode}/${event.level}",
            )
            clearAncTarget()
            applyAncSnapshot(incoming, levelReported = event.level != null)
            ancConfirmed = incoming
            ancConfirmedGeneration = maxOf(ancConfirmedGeneration, generation)
            if (failureCheck && !matches) {
                DiagLog.w(TAG, "ANC failure verification mismatch, rollback to actual=$incoming")
                _messages.tryEmit(R.string.msg_failed)
            }
            return
        }
        applyAncSnapshot(incoming, levelReported = event.level != null)
        ancConfirmed = incoming
        ancConfirmedGeneration = maxOf(ancConfirmedGeneration, ancGeneration)
    }

    /**
     * 等级上报只更新等级，绝不单独把模式改成降噪。
     * 例如 OnePlus Buds 4 在关闭状态下也会响应等级查询（0x0040），旧解析会因此误显示降噪。
     */
    private fun applyAncLevelEvent(level: AncLevel) {
        val target = ancTarget
        if (target != null) {
            val matches = target.mode == AncMode.NoiseCancellation && target.level == level
            if (!matches) {
                DiagLog.d(TAG, "ignore ANC level event level=$level target=$target gen=$ancGeneration")
                return
            }
            updateState { copy(capabilities = capabilities.copy(ancLevel = true)) }
            ancConfirmed = (ancConfirmed ?: currentAncSnapshot()).copy(level = level)
            ancConfirmedGeneration = maxOf(ancConfirmedGeneration, ancGeneration)
            confirmPendingAncSet(ancGeneration)
            return
        }
        val current = currentAncSnapshot()
        updateState {
            copy(
                ancLevel = level,
                capabilities = capabilities.copy(ancLevel = true),
            )
        }
        ancConfirmed = current.copy(level = level)
        DiagLog.d(TAG, "ANC level reported level=$level mode=${current.mode}")
    }

    private fun applyAncSnapshot(snapshot: AncSnapshot, levelReported: Boolean) {
        updateState {
            copy(
                ancMode = snapshot.mode,
                ancLevel = snapshot.level,
                // 只有收到带等级的 ANC 状态才认为该型号支持降噪等级
                capabilities = if (levelReported) {
                    capabilities.copy(ancLevel = true)
                } else {
                    capabilities
                },
            )
        }
    }

    private fun currentAncSnapshot(): AncSnapshot =
        AncSnapshot(_state.value.ancMode, _state.value.ancLevel)

    private fun beginAncMutation(target: AncSnapshot): Long {
        if (ancTarget == null) {
            // 记录最后一次设备确认值，命令彻底失败时回退到它。
            ancConfirmed = currentAncSnapshot()
        }
        cancelAncTimers()
        ancGeneration += 1
        ancTarget = target
        ancFailureVerifyGeneration = -1L
        applyAncSnapshot(target, levelReported = false)
        DiagLog.d(
            TAG,
            "ANC user target=$target gen=$ancGeneration confirmed=$ancConfirmed profile=${protocol.profile}",
        )
        return ancGeneration
    }

    private fun onAncSetAck(generation: Long, target: AncSnapshot) {
        if (generation >= ancConfirmedGeneration) {
            ancConfirmed = target
            ancConfirmedGeneration = generation
        }
        if (generation != ancGeneration || ancTarget != target) {
            DiagLog.d(TAG, "ignore ACK for superseded ANC target=$target gen=$generation")
            return
        }
        DiagLog.d(TAG, "ANC set confirmed by device target=$target gen=$generation")
        applyAncSnapshot(target, levelReported = false)
        scheduleAncSettle(generation)
    }

    /**
     * 设备可能不回写 ACK，只主动推送新状态；收到与目标一致的状态推送就视为写入成功，
     * 停止等待 ACK，避免命令超时后误报“操作失败”并把 UI 回滚。
     */
    private fun confirmPendingAncSet(generation: Long) {
        val pending = pendingCommand ?: return
        if (pending.ancSetGeneration != generation) return
        DiagLog.i(TAG, "ANC state event matches target before ACK; complete pending set command")
        cancelPendingTimeout()
        pendingCommand = null
        pendingRequestSeq = -1
        sendNextCommand()
        scheduleAncSettle(generation)
    }

    /** @return true 表示失败已处理（已被新状态取代/设备状态已确认/正在查询实际状态），不再弹通用“操作失败”。 */
    private fun onAncSetFailure(generation: Long, reason: CommandFailure): Boolean {
        if (generation != ancGeneration) {
            DiagLog.d(TAG, "ignore failure for superseded ANC command gen=$generation")
            return true
        }
        val target = ancTarget
        if (target != null && ancConfirmed == target) {
            DiagLog.i(TAG, "ANC set failed after state already reported target; treat as success")
            scheduleAncSettle(generation)
            return true
        }
        if (reason == CommandFailure.TIMEOUT && target != null && controlChannel != ControlChannel.NONE) {
            DiagLog.w(TAG, "ANC set timed out, verify actual state before rollback")
            startAncFailureVerification(generation, target)
            return true
        }
        val rollback = ancConfirmed ?: currentAncSnapshot()
        DiagLog.w(TAG, "ANC set failed, rollback to $rollback")
        clearAncTarget()
        applyAncSnapshot(rollback, levelReported = false)
        ancConfirmed = rollback
        ancConfirmedGeneration = ancGeneration
        // 失败也可能是 ACK 丢失而耳机已生效；稍后静默查询一次真实状态。
        handler.post {
            if (closed || controlChannel == ControlChannel.NONE) return@post
            sendCommand(protocol.ancModeRequest(), silent = true)
            if (_state.value.ancMode == AncMode.NoiseCancellation) {
                sendCommand(protocol.ancLevelRequest(), silent = true)
            }
        }
        return false
    }

    /**
     * 等不到 ACK 时先静默查询实际状态：设备若已切换成功，则保持目标状态且不提示失败；
     * 若实际状态与目标不一致，再用设备回报覆盖并提示“操作失败”。
     */
    private fun startAncFailureVerification(generation: Long, target: AncSnapshot) {
        cancelAncTimers()
        ancFailureVerifyGeneration = generation
        val timeout = Runnable {
            ancVerifyTimeoutRunnable = null
            if (generation != ancGeneration || ancTarget == null || ancFailureVerifyGeneration != generation) {
                return@Runnable
            }
            if (ancConfirmed == ancTarget) {
                DiagLog.i(TAG, "ANC failure verification timeout but target already reported; treat as success")
                clearAncTarget()
                return@Runnable
            }
            DiagLog.w(TAG, "ANC failure verification timed out, rollback")
            val rollback = ancConfirmed ?: currentAncSnapshot()
            clearAncTarget()
            applyAncSnapshot(rollback, levelReported = false)
            ancConfirmed = rollback
            ancConfirmedGeneration = maxOf(ancConfirmedGeneration, generation)
            _messages.tryEmit(R.string.msg_failed)
        }
        ancVerifyTimeoutRunnable = timeout
        handler.postDelayed(timeout, BleConstants.ANC_VERIFY_TIMEOUT_MS)
        handler.post {
            if (closed || generation != ancGeneration || ancTarget == null ||
                ancFailureVerifyGeneration != generation || controlChannel == ControlChannel.NONE
            ) {
                return@post
            }
            sendCommand(protocol.ancModeRequest(), silent = true, ancVerifyGeneration = generation)
            if (target.mode == AncMode.NoiseCancellation) {
                sendCommand(protocol.ancLevelRequest(), silent = true, ancVerifyGeneration = generation)
            }
        }
    }

    private fun scheduleAncSettle(generation: Long) {
        cancelAncTimers()
        val settle = Runnable {
            ancSettleRunnable = null
            if (generation != ancGeneration || ancTarget == null) return@Runnable
            val target = ancTarget ?: return@Runnable
            DiagLog.i(TAG, "ANC settle window elapsed, verify actual state for target=$target")
            sendCommand(
                protocol.ancModeRequest(),
                silent = true,
                ancVerifyGeneration = generation,
            )
            if (target.mode == AncMode.NoiseCancellation) {
                sendCommand(
                    protocol.ancLevelRequest(),
                    silent = true,
                    ancVerifyGeneration = generation,
                )
            }
            val timeout = Runnable {
                ancVerifyTimeoutRunnable = null
                if (generation != ancGeneration || ancTarget == null) return@Runnable
                DiagLog.w(TAG, "ANC verification timed out, stop blocking device events")
                clearAncTarget()
            }
            ancVerifyTimeoutRunnable = timeout
            handler.postDelayed(timeout, BleConstants.ANC_VERIFY_TIMEOUT_MS)
        }
        ancSettleRunnable = settle
        handler.postDelayed(settle, BleConstants.ANC_SETTLE_MS)
    }

    private fun clearAncTarget() {
        cancelAncTimers()
        ancTarget = null
        ancFailureVerifyGeneration = -1L
        ancGeneration += 1
    }

    private fun cancelAncTimers() {
        ancSettleRunnable?.let(handler::removeCallbacks)
        ancSettleRunnable = null
        ancVerifyTimeoutRunnable?.let(handler::removeCallbacks)
        ancVerifyTimeoutRunnable = null
    }

    private fun resetAncTracking() {
        cancelAncTimers()
        ancTarget = null
        ancFailureVerifyGeneration = -1L
        ancConfirmed = null
        ancConfirmedGeneration = 0L
        ancGeneration += 1
        DiagLog.d(TAG, "ANC tracking reset gen=$ancGeneration")
    }

    private data class AncSnapshot(val mode: AncMode, val level: AncLevel)

    // ============================================================== 初始化序列
    private fun startInitSequence() {
        if (closed) return
        assembler.reset()
        receivedFrameCount = 0
        handler.removeCallbacks(connectTimeoutRunnable)
        if (BleConstants.BLE_HANDSHAKE_ENABLED && controlChannel == ControlChannel.BLE_GATT) {
            performBleHandshake()
        } else if (controlChannel == ControlChannel.RFCOMM && protocol.profile == DeviceProfile.ENCO_AIR4) {
            performRfcommEncoHandshake()
        } else {
            enqueueInitCommands()
        }
    }

    /** Enco/部分 OPPO 的 SPP 在首条查询前要先发 0x0100 握手；realme RFCOMM 不需要。 */
    private fun performRfcommEncoHandshake() {
        val hello = protocol.hello()
        writeFrame(frameEncoder.encode(dialect, hello.command, hello.payload))
        handler.postDelayed({
            if (!closed && controlChannel == ControlChannel.RFCOMM) enqueueInitCommands()
        }, 150L)
    }

    /** BLE GATT 形态的 OPO v1 需要 HELLO → REGISTER 会话建立（realme RFCOMM 不需要）。 */
    private fun performBleHandshake() {
        val hello = protocol.hello()
        writeFrame(frameEncoder.encode(dialect, hello.command, hello.payload))
        handler.postDelayed({
            if (closed || controlChannel != ControlChannel.BLE_GATT) return@postDelayed
            if (dialect == FrameDialect.OPO) {
                val register = protocol.register()
                writeFrame(frameEncoder.encode(dialect, register.command, register.payload))
            }
            handler.postDelayed({
                if (!closed) enqueueInitCommands()
            }, BleConstants.BLE_HANDSHAKE_REGISTER_DELAY_MS)
        }, BleConstants.BLE_HANDSHAKE_HELLO_DELAY_MS)
    }

    private fun enqueueInitCommands() {
        if (closed) return
        sendCommand(protocol.batteryRequest(), silent = true, probeDialect = true)
        sendCommand(protocol.miscConfigRequest(), silent = true)
        sendCommand(protocol.statusRequest(), silent = true)
        sendCommand(protocol.ancModeRequest(), silent = true)
        sendCommand(protocol.ancLevelRequest(), silent = true)
        sendCommand(protocol.touchConfigRequest(), silent = true)
        sendCommand(protocol.subscriptionRequest(), silent = true)
        sendCommand(protocol.firmwareRequest(), silent = true)
        sendCommand(protocol.eqRequest(), silent = true)
    }

    // ================================================================ 控制命令
    override fun setAncMode(mode: AncMode) = runOnBleThread {
        val target = AncSnapshot(mode, _state.value.ancLevel)
        val generation = beginAncMutation(target)
        sendCommand(
            protocol.ancSet(target.mode, target.level),
            onSuccess = { onAncSetAck(generation, target) },
            onFailure = { reason -> onAncSetFailure(generation, reason) },
            ancSetGeneration = generation,
        )
    }

    override fun setAncLevel(level: AncLevel) = runOnBleThread {
        val current = _state.value
        if (current.ancMode == AncMode.NoiseCancellation) {
            val target = AncSnapshot(AncMode.NoiseCancellation, level)
            val generation = beginAncMutation(target)
            sendCommand(
                protocol.ancSet(target.mode, target.level),
                onSuccess = { onAncSetAck(generation, target) },
                onFailure = { reason -> onAncSetFailure(generation, reason) },
                ancSetGeneration = generation,
            )
        } else {
            // 未开启降噪时耳机不接受等级设置：只记录本地状态，开启降噪时随模式一起下发。
            updateState { copy(ancLevel = level) }
        }
    }

    override fun setEq(preset: EqPreset) = runOnBleThread {
        sendCommand(protocol.setEq(preset), onSuccess = {
            updateState { copy(eqPreset = preset) }
        })
    }

    override fun setGesture(side: EarSide, type: GestureType, action: GestureAction) = runOnBleThread {
        val command = protocol.setGesture(side, type, action)
        if (command == null) {
            // ToggleAnc 等动作在 realme 协议里没有确认取值（TODO 真机确认）。
            _messages.tryEmit(R.string.msg_failed)
            return@runOnBleThread
        }
        sendCommand(command, onSuccess = {
            updateState {
                copy(gestures = gestures + (side to (gestures[side].orEmpty() + (type to action))))
            }
        })
    }

    override fun setGameMode(enabled: Boolean) = runOnBleThread {
        sendCommand(protocol.setGameMode(enabled), onSuccess = {
            updateState { copy(gameMode = enabled) }
        })
    }

    override fun setDualConnection(enabled: Boolean) = runOnBleThread {
        sendCommand(protocol.setDualConnection(enabled), onSuccess = {
            updateState { copy(dualConnection = enabled) }
        })
    }

    override fun setInEarDetection(enabled: Boolean) = runOnBleThread {
        sendCommand(protocol.setInEarDetection(enabled), onSuccess = {
            updateState { copy(inEarDetection = enabled) }
        })
    }

    override fun findBuds() = runOnBleThread {
        if (_state.value.findingBuds || findBudsInFlight) return@runOnBleThread
        val gen = ++findBudsGeneration
        findBudsInFlight = true
        sendCommand(
            protocol.findBuds(true),
            onSuccess = {
                if (gen != findBudsGeneration) return@sendCommand
                findBudsInFlight = false
                updateState { copy(findingBuds = true) }
                _messages.tryEmit(R.string.msg_find_buds)
                handler.removeCallbacks(findBudsTimeoutRunnable)
                handler.postDelayed(findBudsTimeoutRunnable, FIND_BUDS_TIMEOUT_MS)
            },
            onFailure = { _ ->
                if (gen != findBudsGeneration) return@sendCommand false
                findBudsInFlight = false
                updateState { copy(findingBuds = false) }
                false
            },
        )
    }

    override fun stopFindBuds() = runOnBleThread {
        stopFindBudsInternal()
    }

    private fun stopFindBudsInternal() {
        handler.removeCallbacks(findBudsTimeoutRunnable)
        if (!_state.value.findingBuds && !findBudsInFlight) return
        val gen = ++findBudsGeneration
        findBudsInFlight = false
        if (controlChannel == ControlChannel.NONE) {
            updateState { copy(findingBuds = false) }
            return
        }
        sendCommand(
            protocol.findBuds(false),
            onSuccess = {
                if (gen != findBudsGeneration) return@sendCommand
                updateState { copy(findingBuds = false) }
                _messages.tryEmit(R.string.msg_find_stopped)
            },
            onFailure = { _ ->
                // 停止失败/超时保留 findingBuds 状态，让用户可再次点击停止。
                DiagLog.w(TAG, "stopFindBuds failed, keeping findingBuds state")
                false
            },
        )
    }

    private fun onFindBudsTimeout() {
        if (closed || !_state.value.findingBuds) return
        DiagLog.i(TAG, "findBuds timeout elapsed, sending stop command")
        stopFindBudsInternal()
    }

    private fun sendBestEffortFindStop() {
        if (!_state.value.findingBuds || controlChannel == ControlChannel.NONE) return
        val stop = protocol.findBuds(false)
        writeFrame(frameEncoder.encode(dialect, stop.command, stop.payload))
    }

    private fun resetFindBudsState() {
        handler.removeCallbacks(findBudsTimeoutRunnable)
        findBudsGeneration++
        findBudsInFlight = false
    }

    override fun factoryReset() = runOnBleThread {
        // 恢复出厂在 APK 中对应 setRestoreData，但 opcode 未确认且属于高风险操作；
        // 在拿到真机抓包前不下发，避免误触发。
        DiagLog.w(TAG, "factoryReset: opcode not confirmed, refusing to send")
        _messages.tryEmit(R.string.msg_failed)
    }

    init {
        // 应用启动时自动回连上次成功连接过的耳机
        val device = initialDevice
        if (device != null) {
            DiagLog.i(TAG, "auto-reconnect last device: ${device.name} ${device.address}")
            handler.postDelayed({
                if (!closed && _state.value.connection == ConnectionState.Disconnected) {
                    connectInternal(device, isReconnect = false)
                }
            }, BleConstants.AUTO_CONNECT_DELAY_MS)
        }
    }

    /** 断开后的重连退避：2s, 4s, 8s, 16s, 之后固定 30s。 */
    private fun reconnectDelayMs(attempt: Int): Long {
        val base = BleConstants.RECONNECT_DELAY_MS shl (attempt - 1).coerceIn(0, 5)
        return base.coerceAtMost(BleConstants.MAX_RECONNECT_DELAY_MS)
    }

    // ================================================================ 生命周期
    override fun close() {
        if (closed) return
        closed = true
        handler.post {
            handler.removeCallbacks(connectTimeoutRunnable)
            handler.removeCallbacks(reconnectRunnable)
            resetFindBudsState()
            cancelGenericGattProbe()
            cancelPendingTimeout()
            scanner.close()
            closeTransports()
            commandQueue.clear()
            pendingCommand = null
            handlerThread.quitSafely()
        }
    }

    // ================================================================ 工具方法
    private fun runOnBleThread(block: () -> Unit) {
        if (closed) return
        handler.post {
            if (!closed) block()
        }
    }

    private fun updateState(transform: BudsState.() -> BudsState) {
        _state.value = _state.value.transform()
    }

    private fun hasScanPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_SCAN
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        return appContext.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasConnectPermission(): Boolean {
        // Android 11 及以下连接设备只需要 BLUETOOTH（普通权限，安装即授予）
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return appContext.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    private fun isAdapterReady(bluetoothAdapter: BluetoothAdapter): Boolean = try {
        bluetoothAdapter.isEnabled && bluetoothAdapter.bluetoothLeScanner != null
    } catch (e: SecurityException) {
        false
    }

    private data class PendingCommand(
        val protocolCommand: ProtocolCommand,
        val onSuccess: (() -> Unit)? = null,
        val onFailure: ((CommandFailure) -> Boolean)? = null,
        val silent: Boolean = false,
        val retries: Int = 0,
        val probeDialect: Boolean = false,
        val ancVerifyGeneration: Long? = null,
        val ancSetGeneration: Long? = null,
    )

    private enum class ControlChannel {
        NONE,
        BLE_GATT,
        RFCOMM,
    }

    private enum class CommandFailure {
        TIMEOUT,
        REJECTED,
        NO_CHANNEL,
    }

    private companion object {
        const val TAG = "BleBudsRepository"
        const val FIND_BUDS_TIMEOUT_MS = 3_000L
        const val SEQ_ECHO_UNKNOWN = 0
        const val SEQ_ECHO_SUPPORTED = 1
        const val SEQ_ECHO_UNSUPPORTED = 2
    }
}
