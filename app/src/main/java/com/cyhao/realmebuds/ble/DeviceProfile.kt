package com.cyhao.realmebuds.ble

import com.cyhao.realmebuds.data.AncLevel
import com.cyhao.realmebuds.data.AncMode

/**
 * 同族 OPO 协议的机型差异。
 *
 * 协议引擎保持通用，只有各型号的位值/传输差异放在这里。
 * 目前仅有 realme 默认和 Enco Air4（PID 069010）两种；后续可按 PID 扩展。
 */
internal enum class DeviceProfile {
    REALME,
    ENCO_AIR4,
    ;

    /** 0x0404 的 ANC 位值。realme 使用 0x01/0x02/等级位，Enco Air4 使用 slot 0/1/2。 */
    fun ancSetValue(mode: AncMode, level: AncLevel): Int = when (this) {
        REALME -> when (mode) {
            AncMode.Off -> 0x01
            AncMode.Transparency -> 0x02
            AncMode.NoiseCancellation -> when (level) {
                AncLevel.Smart -> 0x20
                AncLevel.Deep -> 0x08
                AncLevel.Medium -> 0x10
                AncLevel.Light -> 0x04
            }
        }

        // QuickBuds 模型表：Enco Air4 的 slot 为 ANC=0、关闭=1、通透=2。
        ENCO_AIR4 -> when (mode) {
            AncMode.NoiseCancellation -> 0x01
            AncMode.Off -> 0x02
            AncMode.Transparency -> 0x04
        }
    }

    /** 把 0x810C 上报的模式位还原为 UI 状态；未知值返回 null。 */
    fun ancEvent(value: Int): Pair<AncMode, AncLevel?>? = when (this) {
        REALME -> when (value) {
            0x01 -> AncMode.Off to null
            0x02 -> AncMode.Transparency to null
            0x04 -> AncMode.NoiseCancellation to AncLevel.Light
            0x08 -> AncMode.NoiseCancellation to AncLevel.Deep
            0x10 -> AncMode.NoiseCancellation to AncLevel.Medium
            0x20 -> AncMode.NoiseCancellation to AncLevel.Smart
            else -> null
        }

        ENCO_AIR4 -> when (value) {
            0x01 -> AncMode.NoiseCancellation to null
            0x02 -> AncMode.Off to null
            0x04 -> AncMode.Transparency to null
            else -> null
        }
    }

    companion object {
        /**
         * 在拿到协议 PID 之前，先用蓝牙名做保守匹配。
         * 只匹配标准版 Enco Air4，不把 Air4 Pro/i/s 等不同 ANC 位的型号套进来。
         */
        fun fromDeviceName(name: String): DeviceProfile {
            val compact = name.lowercase().replace(" ", "").replace("-", "")
            val isAir4 = compact.contains("encoair4") &&
                !compact.contains("pro") &&
                !compact.contains("air4i") &&
                !compact.contains("air4s")
            return if (isAir4) ENCO_AIR4 else REALME
        }
    }
}
