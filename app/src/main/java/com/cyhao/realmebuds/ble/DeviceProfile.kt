package com.cyhao.realmebuds.ble

import com.cyhao.realmebuds.data.AncLevel
import com.cyhao.realmebuds.data.AncMode

/**
 * 同族 OPO 协议的机型差异。
 *
 * 协议引擎保持通用，只有各型号的位值/传输差异放在这里。
 * 目前包含 realme 默认、Enco Air4（PID 069010）、Enco Free4、OnePlus Buds 4、Enco Air5 Pro，
 * 以及给未识别 OPPO/OnePlus/Enco 型号用的现代 HeyMelody 兜底表。
 * 每个型号各自维护 ANC 写入/上报表；即使当前数值相同也不共用分支，便于独立验证和调整。
 */
internal enum class DeviceProfile {
    REALME,
    ENCO_AIR4,
    ENCO_FREE4,
    ONEPLUS_BUDS4,
    ENCO_AIR5_PRO,
    HEYMELODY,
    ;

    /** 是否只接受结构化的 ANC 事件（拒绝旧式兜底字节与未知类型）。 */
    internal val strictAncEvents: Boolean
        get() = when (this) {
            ENCO_FREE4, ONEPLUS_BUDS4, ENCO_AIR5_PRO, HEYMELODY -> true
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

        // OPPO Enco Air5 Pro（PID 06C410）独立表。1.2.2 诊断日志实测：
        // 旧 realme 通透 0x02 被耳机当成降噪（回报 0x0020），关闭 0x01 回报 0x0008；
        // 型号树与同族 HeyMelody 表一致，通透应写 0x04，等级写 0x10/0x20/0x40/0x80。
        ENCO_AIR5_PRO -> when (mode) {
            AncMode.Off -> 0x01
            AncMode.Transparency -> 0x04
            AncMode.NoiseCancellation -> when (level) {
                AncLevel.Smart -> 0x80
                AncLevel.Deep -> 0x10
                AncLevel.Medium -> 0x20
                AncLevel.Light -> 0x40
            }
        }

        // 未识别的 OPPO / OnePlus / Enco 不再落到 legacy REALME 表；先按现代 HeyMelody 表兜底。
        // 真正的陌生品牌/无法判断的型号仍由 fromDeviceName 落回 REALME。
        HEYMELODY -> when (mode) {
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

        // Air5 Pro 独立上报表。日志实测 Off=0x0008、ANC 父节点/等级=0x0020；
        // 兼容部分固件直接回报写入位（Off 0x0001 / 通透 0x0004）以及通透 0x0100/0x0200。
        ENCO_AIR5_PRO -> when (value) {
            0x0001, 0x0008 -> AncMode.Off to null
            0x0004, 0x0100, 0x0200 -> AncMode.Transparency to null
            0x0002 -> AncMode.NoiseCancellation to null
            0x0010 -> AncMode.NoiseCancellation to AncLevel.Deep
            0x0020 -> AncMode.NoiseCancellation to AncLevel.Medium
            0x0040 -> AncMode.NoiseCancellation to AncLevel.Light
            0x0080 -> AncMode.NoiseCancellation to AncLevel.Smart
            else -> null
        }

        // 兜底表按现代 HeyMelody 常见上报位解析；兼容 Free4 的 Off/Transparency 别名。
        HEYMELODY -> when (value) {
            0x0001, 0x0008 -> AncMode.Off to null
            0x0004, 0x0100, 0x0200 -> AncMode.Transparency to null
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
        ENCO_AIR5_PRO -> buds4Level(value)
        HEYMELODY -> buds4Level(value)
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
         * 已识别型号各自独立；未识别的 OPPO/OnePlus/Enco 走现代 HeyMelody 兜底，
         * realme 与无法判断品牌的型号保留 REALME 旧表。
         */
        fun fromDeviceName(name: String): DeviceProfile {
            val compact = name.lowercase().replace(" ", "").replace("-", "")
            // 独立匹配，避免 Free4 / OnePlus Buds 4 / Air5 Pro 互相套用。
            // 注意 realme Buds Air 5 Pro 也含 "air5pro"，所以只匹配 Enco 的完整片段。
            if (compact.contains("encoair5pro")) return ENCO_AIR5_PRO
            if (compact.contains("free4")) return ENCO_FREE4
            if (compact.contains("buds4")) return ONEPLUS_BUDS4
            // Air4s / Air4i 与标准 Air4 同属旧位表（Air4i 无 ANC，映射无副作用）；
            // 仅 Air4 Pro 使用现代表，不能套 Air4 profile。
            val isAir4 = compact.contains("encoair4") && !compact.contains("pro")
            if (isAir4) return ENCO_AIR4
            if (compact.contains("realme")) return REALME
            // 未识别的 OPPO / OnePlus / Enco：不再默认套 legacy REALME，先按现代 HeyMelody 表兜底。
            if (compact.contains("oppo") || compact.contains("oneplus") || compact.contains("enco")) {
                return HEYMELODY
            }
            return REALME
        }
    }
}
