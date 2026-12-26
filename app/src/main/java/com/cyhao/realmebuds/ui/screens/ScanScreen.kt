package com.cyhao.realmebuds.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.cyhao.realmebuds.R
import com.cyhao.realmebuds.data.BudsViewModel
import com.cyhao.realmebuds.data.ConnectionState
import com.cyhao.realmebuds.data.ScannedDevice
import com.cyhao.realmebuds.ui.components.WearListButton
import com.cyhao.realmebuds.ui.components.WearSectionHeader
import com.cyhao.realmebuds.ui.components.CrownScrollEffect
import kotlinx.coroutines.delay

/** 扫描只需要 BLUETOOTH_SCAN；连接权限在真正连接时再单独申请。 */
private val ScanPermissions: Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    arrayOf(Manifest.permission.BLUETOOTH_SCAN)
} else {
    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
}

private fun hasScanPermissions(context: Context): Boolean = ScanPermissions.all { permission ->
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

private fun hasConnectPermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        true
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED
    }

/**
 * 扫描设备：进入即请求蓝牙权限并开始扫描，结果列表点击连接，连接成功后自动返回。
 */
@Composable
fun ScanScreen(vm: BudsViewModel, navController: NavHostController) {
    val context = LocalContext.current
    val view = LocalView.current
    val state by vm.state.collectAsState()
    val demo by vm.demoMode.collectAsState()
    val scanning by vm.scanning.collectAsState()
    val results by vm.scanResults.collectAsState()
    val listState = rememberScalingLazyListState()
    CrownScrollEffect(listState)

    var hasScanPermission by remember { mutableStateOf(hasScanPermissions(context)) }
    var scanPermissionDenied by remember { mutableStateOf(false) }
    var connectPermissionDenied by remember { mutableStateOf(false) }
    var pendingConnectDevice by remember { mutableStateOf<ScannedDevice?>(null) }
    var connectingAddress by remember { mutableStateOf<String?>(null) }
    var scanTrigger by remember { mutableIntStateOf(0) }

    val scanPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = ScanPermissions.all { result[it] == true } || hasScanPermissions(context)
        hasScanPermission = granted
        scanPermissionDenied = !granted
    }

    val connectPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { grantedResult ->
        val granted = grantedResult || hasConnectPermission(context)
        val pending = pendingConnectDevice
        pendingConnectDevice = null
        if (granted) {
            connectPermissionDenied = false
            if (pending != null) {
                connectingAddress = pending.address
                vm.stopScan()
                vm.connect(pending)
            }
        } else {
            connectingAddress = null
            connectPermissionDenied = true
        }
    }

    // 扫描只在这里触发：权限变化或 scanTrigger（重扫/蓝牙重新打开）各触发一次，避免回调重复启动。
    LaunchedEffect(demo, hasScanPermission, scanTrigger) {
        if (demo || hasScanPermission) {
            vm.startScan()
        } else {
            scanPermissionLauncher.launch(ScanPermissions)
        }
    }

    // 离开页面时停止扫描
    DisposableEffect(Unit) {
        onDispose { vm.stopScan() }
    }

    // 扫描期间保持屏幕常亮
    DisposableEffect(scanning) {
        if (scanning) view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // 从系统设置返回时刷新权限状态；首次/再次获得权限由上面的 LaunchedEffect 统一触发扫描。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = hasScanPermissions(context)
                hasScanPermission = granted
                if (granted) {
                    scanPermissionDenied = false
                } else {
                    vm.stopScan()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 蓝牙开关监听：关闭时停止扫描，打开且已有扫描权限时自动重扫。
    val currentHasScanPermission by rememberUpdatedState(hasScanPermission)
    val currentDemo by rememberUpdatedState(demo)
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                when (intent?.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                    BluetoothAdapter.STATE_ON -> {
                        if (currentDemo || currentHasScanPermission) scanTrigger++
                    }

                    BluetoothAdapter.STATE_OFF -> vm.stopScan()
                }
            }
        }
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }

    // 连接成功自动返回主页
    LaunchedEffect(state.connection) {
        when (state.connection) {
            ConnectionState.Connected -> {
                vm.stopScan()
                navController.popBackStack()
            }

            ConnectionState.Disconnected -> connectingAddress = null
            ConnectionState.Connecting -> Unit
        }
    }

    // 连接若在进入 Connecting 前就失败（例如蓝牙刚好关闭），恢复结果列表可点击状态。
    val currentConnection by rememberUpdatedState(state.connection)
    LaunchedEffect(connectingAddress) {
        if (connectingAddress == null) return@LaunchedEffect
        delay(3_000)
        if (currentConnection == ConnectionState.Disconnected) {
            connectingAddress = null
        }
    }

    ScreenScaffold(scrollState = listState) { padding ->
        ScalingLazyColumn(state = listState, contentPadding = padding) {
            item {
                ListHeader {
                    Text(
                        text = stringResource(R.string.scan_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (!demo && !hasScanPermission) {
                item {
                    Text(
                        text = stringResource(R.string.scan_permission_needed),
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                }
                item {
                    WearListButton(
                        iconRes = R.drawable.ic_bluetooth,
                        label = stringResource(R.string.scan_grant_permission),
                        onClick = { scanPermissionLauncher.launch(ScanPermissions) },
                    )
                }
                if (scanPermissionDenied) {
                    item {
                        Text(
                            text = stringResource(R.string.scan_permission_denied_hint),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                }
            } else {
                if (scanning) {
                    item { ScanningIndicator() }
                }
                if (state.connection == ConnectionState.Connecting) {
                    item { ConnectingIndicator() }
                }
                if (results.isEmpty() && !scanning) {
                    item {
                        Text(
                            text = stringResource(R.string.scan_empty),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                    item {
                        Text(
                            text = stringResource(R.string.scan_hint),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                }
                if (results.isNotEmpty()) {
                    item { WearSectionHeader(stringResource(R.string.scan_section_results)) }
                    items(results, key = { it.address }) { device ->
                        ScanResultRow(
                            device = device,
                            connecting = connectingAddress == device.address,
                            enabled = connectingAddress == null &&
                                state.connection != ConnectionState.Connecting,
                            onClick = {
                                connectPermissionDenied = false
                                if (demo || hasConnectPermission(context)) {
                                    connectingAddress = device.address
                                    vm.stopScan()
                                    vm.connect(device)
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    pendingConnectDevice = device
                                    connectPermissionLauncher.launch(
                                        Manifest.permission.BLUETOOTH_CONNECT,
                                    )
                                }
                            },
                        )
                    }
                }
                if (connectPermissionDenied) {
                    item {
                        Text(
                            text = stringResource(R.string.scan_connect_permission_denied_hint),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                }
                item {
                    WearListButton(
                        iconRes = R.drawable.ic_refresh,
                        label = stringResource(R.string.scan_rescan),
                        enabled = !scanning && state.connection != ConnectionState.Connecting,
                        onClick = {
                            if (demo) {
                                scanTrigger++
                            } else {
                                val granted = hasScanPermissions(context)
                                hasScanPermission = granted
                                scanPermissionDenied = !granted
                                if (granted) {
                                    scanTrigger++
                                } else {
                                    scanPermissionLauncher.launch(ScanPermissions)
                                }
                            }
                        },
                    )
                }
                if (demo) {
                    item {
                        Text(
                            text = stringResource(R.string.scan_demo_hint),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                }
            }
        }
    }
}

/** 扫描中的转圈 + 提示。 */
@Composable
private fun ScanningIndicator() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.dp,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.scan_scanning),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
}

/** 连接中的转圈 + 提示。 */
@Composable
private fun ConnectingIndicator() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.dp,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.scan_connecting),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** 扫描结果行：真我设备用耳机图标 + 品牌标记。 */
@Composable
private fun ScanResultRow(
    device: ScannedDevice,
    connecting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    WearListButton(
        iconRes = if (device.realme) R.drawable.ic_buds else R.drawable.ic_bluetooth,
        label = device.name.ifBlank { device.address },
        secondaryLabel = when {
            connecting -> stringResource(R.string.scan_connecting)
            device.realme -> stringResource(R.string.scan_realme_rssi, device.rssi)
            else -> stringResource(R.string.scan_rssi, device.rssi)
        },
        enabled = enabled,
        onClick = onClick,
    )
}
