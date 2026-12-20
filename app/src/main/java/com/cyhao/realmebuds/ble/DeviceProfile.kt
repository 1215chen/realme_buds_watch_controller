package com.cyhao.realmebuds.ble

import com.cyhao.realmebuds.data.AncLevel
import com.cyhao.realmebuds.data.AncMode

/**
 * 同族 OPO 协议的机型差异。
 *
 * 协议引擎保持通用，只有各型号的位值/传输差异放在这里。
 * 目前包含 realme 默认、Enco Air4（PID 069010）、Enco Free4 与 OnePlus Buds 4。
 * 每个型号各自维护 ANC 写入/上报表；即使当前数值相同也不共用分支，便于独立验证和调整。
 */
internal enum class DeviceProfile {
    REALME,
    ENCO_AIR4,
    ENCO_FREE4,
    ONEPLUS_BUDS4,
    ;

    /** 是否只接受结构化的 ANC 事件（拒绝旧式兜底字节与未知类型）。 */
    internal val strictAncEvents: Boolean
        get() = when (this) {
            ENCO_FREE4, ONEPLUS_BUDS4 -> true
            REALME, ENCO_AIR4 -> false
        }

    /**
     * 0x0404 的 ANC 写入值。
     *
     * - realme：关闭 0x01 / 通透 0x02 / 降噪等级位；
     * - Enco Air4：降噪 0x01 / 关闭 0x02 / 通透 0x04；
     * - Enco Free4：关闭 0x01 / 通透 0x04 / 降噪等级通过 bit 位写入（Deep=0x10、Medium=0x20、
     *   Light=0x40、Smart=0x80）；上报值另有一套位表，见 [ancEvent]。
     */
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

        // Enco Free4 独立表：写入与上报不是同一套位值。
        ENCO_FREE4 -> when (mode) {
            AncMode.Off -> 0x01
            AncMode.Transparency -> 0x04
            AncMode.NoiseCancellation -> when (level) {
                AncLevel.Smart -> 0x80
                AncLevel.Deep -> 0x10
                AncLevel.Medium -> 0x20
                AncLevel.Light -> 0x40
            }
        }

        // OnePlus Buds 4 独立表。依据抓包日志与公开协议记录：
        // Off 写 0x01（上报 0x0008）；Transparency 写 0x04（上报 0x0100）；
        // 旧版按 realme 发 0x02 时，OnePlus 实际进入降噪并回报 0x0080。
        ONEPLUS_BUDS4 -> when (mode) {
            AncMode.Off -> 0x01
            AncMode.Transparency -> 0x04
            AncMode.NoiseCancellation -> when (level) {
                AncLevel.Smart -> 0x80
                AncLevel.Deep -> 0x10
                AncLevel.Medium -> 0x20
                AncLevel.Light -> 0x40
            }
        }
    }

    /**
     * 把 0x810C / 0x0204 上报的模式值还原为 UI 状态；未知值返回 null。
     *
     * Enco Free4 的写入位与上报位不是同一张表：关闭上报 0x0008（也兼容 0x0001）、
     * 通透上报 0x0100 / 语音增强通透 0x0200（也兼容写入位 0x0004）、ANC 父节点 0x0002；
     * 降噪等级上报位与写入位一致。
     */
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

        ENCO_FREE4 -> when (value) {
            0x0001, 0x0008 -> AncMode.Off to null
            0x0004, 0x0100, 0x0200 -> AncMode.Transparency to null
            0x0002 -> AncMode.NoiseCancellation to null
            0x0010 -> AncMode.NoiseCancellation to AncLevel.Deep
            0x0020 -> AncMode.NoiseCancellation to AncLevel.Medium
            0x0040 -> AncMode.NoiseCancellation to AncLevel.Light
            0x0080, 0x0800 -> AncMode.NoiseCancellation to AncLevel.Smart
            else -> null
        }

        // OnePlus Buds 4 自己的一张表。日志实测：0x0008=关闭、0x0080=降噪 Smart、
        // 0x0040=降噪 Light；0x0100=通透（公开协议记录）。不沿用 Free4 的兼容别名。
        ONEPLUS_BUDS4 -> when (value) {
            0x0008 -> AncMode.Off to null
            0x0100, 0x0200 -> AncMode.Transparency to null
            0x0002 -> AncMode.NoiseCancellation to null
            0x0010 -> AncMode.NoiseCancellation to AncLevel.Deep
            0x0020 -> AncMode.NoiseCancellation to AncLevel.Medium
            0x0040 -> AncMode.NoiseCancellation to AncLevel.Light
            0x0080, 0x0800 -> AncMode.NoiseCancellation to AncLevel.Smart
            else -> null
        }
    }

    /**
     * 把 0x810C 04 01 / 0x0204 03 04 01 的等级上报还原为 [AncLevel]。
     *
     * 这类事件只更新等级，不代表当前模式；例如 OnePlus Buds 4 在关闭状态下也会对等级查询
     * 返回 `0x0040`（Light），不能因此把模式改成降噪。多个位同时出现时取最低有效位。
     */
    fun ancLevelEvent(value: Int): AncLevel? = when (this) {
        REALME -> when (value) {
            0x04 -> AncLevel.Light
            0x08 -> AncLevel.Deep
            0x10 -> AncLevel.Medium
            0x20 -> AncLevel.Smart
            else -> null
        }

        ENCO_AIR4 -> null

        ENCO_FREE4 -> buds4Level(value)
        ONEPLUS_BUDS4 -> buds4Level(value)
    }

    private fun buds4Level(value: Int): AncLevel? {
        val lowestBit = value and -value
        return when (lowestBit) {
            0x0010 -> AncLevel.Deep
            0x0020 -> AncLevel.Medium
            0x0040 -> AncLevel.Light
            0x0080, 0x0800 -> AncLevel.Smart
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
            // 独立匹配，避免 Free4 / OnePlus Buds 4 互相套用。
            if (compact.contains("free4")) return ENCO_FREE4
            if (compact.contains("buds4")) return ONEPLUS_BUDS4
            val isAir4 = compact.contains("encoair4") &&
                !compact.contains("pro") &&
                !compact.contains("air4i") &&
                !compact.contains("air4s")
            return if (isAir4) ENCO_AIR4 else REALME
        }
    }
}
