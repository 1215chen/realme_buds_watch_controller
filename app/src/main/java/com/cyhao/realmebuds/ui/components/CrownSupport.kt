package com.cyhao.realmebuds.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.channels.BufferOverflow

/**
 * 表冠按键输入总线。
 *
 * - Wear OS 与 ColorOS 的旋转表冠最终都由 Wear Compose 原生 rotary 处理；
 *   ColorOS 的 SOURCE_MOUSE 滚动由 cnwearoverlay 插件转换成标准 rotary 事件。
 * - 部分旧系统仍把表冠上报为 DPAD/PAGE 按键，由这里转成列表滚动步数，
 *   再由各页面的 [CrownScrollEffect] 消费。
 */
object CrownInput {
    private val _events = MutableSharedFlow<Int>(
        replay = 0,
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<Int> = _events.asSharedFlow()

    fun emit(steps: Int) {
        if (steps != 0) _events.tryEmit(steps.coerceIn(-1, 1))
    }
}

/**
 * 让页面列表响应表冠输入（按键 / 滚动事件两种来源）。
 * 放在 ScreenScaffold 之前调用一次即可。
 */
@Composable
fun CrownScrollEffect(state: ScalingLazyListState) {
    LaunchedEffect(state) {
        CrownInput.events.collect { steps ->
            val info = state.layoutInfo
            if (info.totalItemsCount <= 0) return@collect
            val items = info.visibleItemsInfo
            if (items.isEmpty()) return@collect
            val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
            val current = items.minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - viewportCenter) }?.index ?: 0
            val target = (current + steps).coerceIn(0, (info.totalItemsCount - 1).coerceAtLeast(0))
            if (target != current) {
                state.animateScrollToItem(target)
            }
        }
    }
}
