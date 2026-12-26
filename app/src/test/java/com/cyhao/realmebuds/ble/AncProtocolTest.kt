package com.cyhao.realmebuds.ble

import com.cyhao.realmebuds.data.AncLevel
import com.cyhao.realmebuds.data.AncMode
import com.cyhao.realmebuds.data.UpdateRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AncProtocolTest {

    private fun parse(profile: DeviceProfile, command: Int, payload: ByteArray): List<ProtocolEvent> =
        RealmeProtocol(profile = profile).parse(
            ProtocolFrame(
                command = command,
                seq = 1,
                payload = payload,
                dialect = FrameDialect.OPO,
            )
        )

    private fun bytes(vararg values: Int): ByteArray =
        values.map { it.toByte() }.toByteArray()

    private fun event(profile: DeviceProfile, command: Int, payload: ByteArray): ProtocolEvent.Anc {
        val events = parse(profile, command, payload)
        assertEquals(1, events.size)
        return events.single() as ProtocolEvent.Anc
    }

    @Test
    fun free4ProfileIsDetectedAndUsesItsOwnSetBits() {
        assertEquals(DeviceProfile.ENCO_FREE4, DeviceProfile.fromDeviceName("OPPO Enco Free4"))
        assertEquals(DeviceProfile.ENCO_FREE4, DeviceProfile.fromDeviceName("Enco Free4 丹拿版"))
        assertEquals(
            0x01,
            DeviceProfile.ENCO_FREE4.ancSetValue(AncMode.Off, AncLevel.Smart),
        )
        assertEquals(
            0x04,
            DeviceProfile.ENCO_FREE4.ancSetValue(AncMode.Transparency, AncLevel.Smart),
        )
        assertEquals(
            0x20,
            DeviceProfile.ENCO_FREE4.ancSetValue(AncMode.NoiseCancellation, AncLevel.Medium),
        )
        assertEquals(
            0x80,
            DeviceProfile.ENCO_FREE4.ancSetValue(AncMode.NoiseCancellation, AncLevel.Smart),
        )
    }

    @Test
    fun free4ModeReportsUseReportBitsAndReadMultipleBytes() {
        val off = event(
            DeviceProfile.ENCO_FREE4,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x01, 0x01, 0x08, 0x00),
        )
        assertEquals(AncMode.Off, off.mode)

        val transparency = event(
            DeviceProfile.ENCO_FREE4,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x01, 0x01, 0x00, 0x01),
        )
        assertEquals(AncMode.Transparency, transparency.mode)

        val medium = event(
            DeviceProfile.ENCO_FREE4,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x01, 0x01, 0x20, 0x00),
        )
        assertEquals(AncMode.NoiseCancellation, medium.mode)
        assertEquals(AncLevel.Medium, medium.level)
    }

    @Test
    fun onePlusBuds4HasAnIndependentAncProfile() {
        assertEquals(DeviceProfile.ONEPLUS_BUDS4, DeviceProfile.fromDeviceName("OnePlus Buds 4"))
        assertEquals(DeviceProfile.ONEPLUS_BUDS4, DeviceProfile.fromDeviceName("一加 Buds 4"))
        assertEquals(
            0x04,
            DeviceProfile.ONEPLUS_BUDS4.ancSetValue(AncMode.Transparency, AncLevel.Smart),
        )
        assertEquals(
            0x01,
            DeviceProfile.ONEPLUS_BUDS4.ancSetValue(AncMode.Off, AncLevel.Smart),
        )
        assertEquals(
            0x10,
            DeviceProfile.ONEPLUS_BUDS4.ancSetValue(AncMode.NoiseCancellation, AncLevel.Deep),
        )
        assertEquals(
            0x20,
            DeviceProfile.ONEPLUS_BUDS4.ancSetValue(AncMode.NoiseCancellation, AncLevel.Medium),
        )
        assertEquals(
            0x80,
            DeviceProfile.ONEPLUS_BUDS4.ancSetValue(AncMode.NoiseCancellation, AncLevel.Smart),
        )
        assertEquals(
            0x40,
            DeviceProfile.ONEPLUS_BUDS4.ancSetValue(AncMode.NoiseCancellation, AncLevel.Light),
        )
        // OnePlus 独立表不沿用 Free4 的兼容别名。
        assertNull(DeviceProfile.ONEPLUS_BUDS4.ancEvent(0x0001))
        assertNull(DeviceProfile.ONEPLUS_BUDS4.ancEvent(0x0004))
        assertEquals(
            AncMode.Off to null,
            DeviceProfile.ENCO_FREE4.ancEvent(0x0001),
        )
        val transparency = event(
            DeviceProfile.ONEPLUS_BUDS4,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x01, 0x01, 0x00, 0x01),
        )
        assertEquals(AncMode.Transparency, transparency.mode)
        val off = event(
            DeviceProfile.ONEPLUS_BUDS4,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x01, 0x01, 0x08, 0x00),
        )
        assertEquals(AncMode.Off, off.mode)
        val smart = event(
            DeviceProfile.ONEPLUS_BUDS4,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x01, 0x01, 0x80, 0x00),
        )
        assertEquals(AncMode.NoiseCancellation, smart.mode)
        assertEquals(AncLevel.Smart, smart.level)
        assertTrue(
            parse(
                DeviceProfile.ONEPLUS_BUDS4,
                OpoCommand.SUBSCRIPTION_RET,
                bytes(0x03, 0x02, 0x01, 0x20, 0x00),
            ).isEmpty()
        )
    }

    @Test
    fun free4IgnoresWriteEchoAndHoldCyclePushes() {
        assertTrue(
            parse(
                DeviceProfile.ENCO_FREE4,
                OpoCommand.SUBSCRIPTION_RET,
                bytes(0x03, 0x02, 0x01, 0x20, 0x00),
            ).isEmpty()
        )
        assertTrue(
            parse(
                DeviceProfile.ENCO_FREE4,
                OpoCommand.SUBSCRIPTION_RET,
                bytes(0x03, 0x02, 0x01, 0x08, 0x00),
            ).isEmpty()
        )
    }

    @Test
    fun free4TruePushUpdatesModeAndLevelReadOnlyUpdatesLevel() {
        val push = event(
            DeviceProfile.ENCO_FREE4,
            OpoCommand.SUBSCRIPTION_RET,
            bytes(0x03, 0x01, 0x01, 0x20, 0x00),
        )
        assertEquals(AncMode.NoiseCancellation, push.mode)
        assertEquals(AncLevel.Medium, push.level)

        val levelEvents = parse(
            DeviceProfile.ENCO_FREE4,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x04, 0x01, 0x20, 0x00),
        )
        assertEquals(1, levelEvents.size)
        assertEquals(ProtocolEvent.AncLevelReport(AncLevel.Medium), levelEvents.single())
    }

    @Test
    fun onePlusLevelReportDoesNotTurnOffOrTransparencyIntoNoiseCancellation() {
        val levelEvents = parse(
            DeviceProfile.ONEPLUS_BUDS4,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x04, 0x01, 0x40, 0x00),
        )
        assertEquals(listOf(ProtocolEvent.AncLevelReport(AncLevel.Light)), levelEvents)
        assertEquals(AncLevel.Light, DeviceProfile.ONEPLUS_BUDS4.ancLevelEvent(0x0040))
        assertEquals(AncLevel.Deep, DeviceProfile.ONEPLUS_BUDS4.ancLevelEvent(0x0010))
        assertNull(DeviceProfile.ENCO_AIR4.ancLevelEvent(0x0040))
    }

    @Test
    fun air5ProHasAnIndependentAncProfileFromObservedFrames() {
        assertEquals(DeviceProfile.ENCO_AIR5_PRO, DeviceProfile.fromDeviceName("OPPO Enco Air5 Pro"))
        assertEquals(DeviceProfile.ENCO_AIR5_PRO, DeviceProfile.fromDeviceName("Enco Air5 Pro"))
        assertEquals(DeviceProfile.HEYMELODY, DeviceProfile.fromDeviceName("OPPO Enco Air5"))
        // realme 也有 Air 5 Pro，不能被 OPPO Enco Air5 Pro 的匹配误伤。
        assertEquals(DeviceProfile.REALME, DeviceProfile.fromDeviceName("realme Buds Air 5 Pro"))

        assertEquals(0x01, DeviceProfile.ENCO_AIR5_PRO.ancSetValue(AncMode.Off, AncLevel.Smart))
        assertEquals(0x04, DeviceProfile.ENCO_AIR5_PRO.ancSetValue(AncMode.Transparency, AncLevel.Smart))
        assertEquals(0x10, DeviceProfile.ENCO_AIR5_PRO.ancSetValue(AncMode.NoiseCancellation, AncLevel.Deep))
        assertEquals(0x20, DeviceProfile.ENCO_AIR5_PRO.ancSetValue(AncMode.NoiseCancellation, AncLevel.Medium))
        assertEquals(0x40, DeviceProfile.ENCO_AIR5_PRO.ancSetValue(AncMode.NoiseCancellation, AncLevel.Light))
        assertEquals(0x80, DeviceProfile.ENCO_AIR5_PRO.ancSetValue(AncMode.NoiseCancellation, AncLevel.Smart))

        // 日志 17:50:38.640 raw payload=0001012000：旧 realme 透通命令实际回报的 ANC Medium。
        val medium = event(
            DeviceProfile.ENCO_AIR5_PRO,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x01, 0x01, 0x20, 0x00),
        )
        assertEquals(AncMode.NoiseCancellation, medium.mode)
        assertEquals(AncLevel.Medium, medium.level)

        // 日志 17:50:48.730 订阅 payload=0301010800：关闭。
        val off = event(
            DeviceProfile.ENCO_AIR5_PRO,
            OpoCommand.SUBSCRIPTION_RET,
            bytes(0x03, 0x01, 0x01, 0x08, 0x00),
        )
        assertEquals(AncMode.Off, off.mode)

        val transparency = event(
            DeviceProfile.ENCO_AIR5_PRO,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x01, 0x01, 0x00, 0x01),
        )
        assertEquals(AncMode.Transparency, transparency.mode)

        // 日志 17:50:38.693 payload=0004012000：等级上报只更新等级。
        val levelEvents = parse(
            DeviceProfile.ENCO_AIR5_PRO,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x04, 0x01, 0x20, 0x00),
        )
        assertEquals(listOf(ProtocolEvent.AncLevelReport(AncLevel.Medium)), levelEvents)

        // 回声/保持循环帧不当作模式。
        assertTrue(
            parse(
                DeviceProfile.ENCO_AIR5_PRO,
                OpoCommand.SUBSCRIPTION_RET,
                bytes(0x03, 0x02, 0x01, 0x20, 0x00),
            ).isEmpty()
        )
        // 部分 Air5 Pro 固件可能直接回报写入位，兼容 Off/通透别名。
        assertEquals(AncMode.Off to null, DeviceProfile.ENCO_AIR5_PRO.ancEvent(0x0001))
        assertEquals(AncMode.Transparency to null, DeviceProfile.ENCO_AIR5_PRO.ancEvent(0x0004))
        val transparencyAlias = event(
            DeviceProfile.ENCO_AIR5_PRO,
            OpoCommand.SUBSCRIPTION_RET,
            bytes(0x03, 0x01, 0x01, 0x04, 0x00),
        )
        assertEquals(AncMode.Transparency, transparencyAlias.mode)
    }

    @Test
    fun unknownOppoOnePlusEncoFallsBackToModernTableInsteadOfLegacyRealme() {
        assertEquals(DeviceProfile.HEYMELODY, DeviceProfile.fromDeviceName("OPPO Enco X3"))
        assertEquals(DeviceProfile.HEYMELODY, DeviceProfile.fromDeviceName("OnePlus Buds Pro 4"))
        assertEquals(DeviceProfile.HEYMELODY, DeviceProfile.fromDeviceName("OPPO Enco Air4 Pro"))
        assertEquals(DeviceProfile.ENCO_AIR4, DeviceProfile.fromDeviceName("OPPO Enco Air4"))
        assertEquals(DeviceProfile.ENCO_AIR4, DeviceProfile.fromDeviceName("OPPO Enco Air4s"))
        assertEquals(DeviceProfile.REALME, DeviceProfile.fromDeviceName("realme Buds Air 8"))
        assertEquals(DeviceProfile.REALME, DeviceProfile.fromDeviceName("Some Unknown Earbuds"))

        assertEquals(0x04, DeviceProfile.HEYMELODY.ancSetValue(AncMode.Transparency, AncLevel.Smart))
        val off = event(
            DeviceProfile.HEYMELODY,
            OpoCommand.SUBSCRIPTION_RET,
            bytes(0x03, 0x01, 0x01, 0x08, 0x00),
        )
        assertEquals(AncMode.Off, off.mode)
        val medium = event(
            DeviceProfile.HEYMELODY,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x01, 0x01, 0x20, 0x00),
        )
        assertEquals(AncMode.NoiseCancellation, medium.mode)
        assertEquals(AncLevel.Medium, medium.level)
    }

    @Test
    fun realmeAndAir4BehaviorIsPreserved() {
        val realme = event(
            DeviceProfile.REALME,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x01, 0x01, 0x20, 0x00),
        )
        assertEquals(AncMode.NoiseCancellation, realme.mode)
        assertEquals(AncLevel.Smart, realme.level)

        // realme 旧版两字节订阅仍可解析。
        val legacyPush = event(
            DeviceProfile.REALME,
            OpoCommand.SUBSCRIPTION_RET,
            bytes(0x03, 0x02),
        )
        assertEquals(AncMode.Transparency, legacyPush.mode)

        val air4 = event(
            DeviceProfile.ENCO_AIR4,
            OpoCommand.ANC_CONFIG_RET,
            bytes(0x00, 0x01, 0x01, 0x01),
        )
        assertEquals(AncMode.NoiseCancellation, air4.mode)

        assertTrue(
            parse(
                DeviceProfile.REALME,
                OpoCommand.ANC_CONFIG_RET,
                bytes(0x01),
            ).isEmpty()
        )
    }

    @Test
    fun updateVersionComparisonUnderstandsFixSuffix() {
        assertTrue(UpdateRepository.compareVersions("v1.2.0-fix", "1.2.0") > 0)
        assertTrue(UpdateRepository.compareVersions("v1.2.0", "1.2.0-fix") < 0)
        assertEquals(0, UpdateRepository.compareVersions("v1.2.0-fix", "1.2.0-fix"))
        assertTrue(UpdateRepository.compareVersions("v1.2.1", "1.2.0-fix") > 0)
    }
}
