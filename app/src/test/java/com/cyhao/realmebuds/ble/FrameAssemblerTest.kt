package com.cyhao.realmebuds.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameAssemblerTest {

    private fun feedAll(vararg chunks: ByteArray): List<ProtocolFrame> {
        val assembler = FrameAssembler()
        val frames = mutableListOf<ProtocolFrame>()
        chunks.forEach { assembler.feed(it) { frame -> frames += frame } }
        return frames
    }

    @Test
    fun parsesLongLeb128OpoFramesWithoutTurningIntoBogusTl() {
        val payload = ByteArray(419) { index -> ((index * 37) and 0xFF).toByte() }
        val encoder = FrameEncoder()
        val first = encoder.encodeOpo(0x0204, payload)
        val second = encoder.encodeOpo(0x0204, payload.copyOf(155))

        // 419 字节 payload → TotalLen 426 → LEB128 AA 03；整包 429 字节。
        assertEquals(429, first.size)
        assertEquals(0xAA.toByte(), first[0])
        assertEquals(0xAA.toByte(), first[1])
        assertEquals(0x03.toByte(), first[2])
        assertEquals(165, second.size)
        assertEquals(0xA2.toByte(), second[1])
        assertEquals(0x01.toByte(), second[2])

        val combined = first + second
        val assembler = FrameAssembler()
        val frames = mutableListOf<ProtocolFrame>()
        assembler.feed(combined.copyOf(100)) { frames += it }
        assembler.feed(combined.copyOfRange(100, 200)) { frames += it }
        assembler.feed(combined.copyOfRange(200, combined.size)) { frames += it }
        assertEquals(2, frames.size)
        assertTrue(frames.all { it.dialect == FrameDialect.OPO })
        assertEquals(0x0204, frames[0].command)
        assertArrayEquals(payload, frames[0].payload)
        assertArrayEquals(payload.copyOf(155), frames[1].payload)
    }

    @Test
    fun reassemblesOpoLongMessageSlices() {
        val command = 0x0204
        val seq = 0x30
        val payload = ByteArray(300) { index -> (index + 1).toByte() }
        val message = byteArrayOf(
            (command and 0xFF).toByte(),
            ((command ushr 8) and 0xFF).toByte(),
            seq.toByte(),
            (payload.size and 0xFF).toByte(),
            ((payload.size ushr 8) and 0xFF).toByte(),
        ) + payload
        val part1 = message.copyOfRange(0, 100)
        val part2 = message.copyOfRange(100, 230)
        val part3 = message.copyOfRange(230, message.size)

        val frames = feedAll(
            opoSlice(1, 0, part1),
            opoSlice(2, 1, part2),
            opoSlice(3, 2, part3),
        )
        assertEquals(1, frames.size)
        assertEquals(0x0204, frames[0].command)
        assertEquals(seq, frames[0].seq)
        assertArrayEquals(payload, frames[0].payload)
    }

    @Test
    fun parsesWholePushWithSliceFlagAndStillParsesTlFrames() {
        val encoder = FrameEncoder()
        val push = encoder.encodeOpo(0x0204, byteArrayOf(0x03, 0x01, 0x01, 0x04))
        val totalLen = 7 + 4
        val lengthBytes = FrameEncoder.encodeLeb128(totalLen)
        push[1 + lengthBytes.size] = 0x08 // bit3：设备主动推送，仍是整包

        val pushFrames = feedAll(push)
        assertEquals(1, pushFrames.size)
        assertEquals(FrameDialect.OPO, pushFrames[0].dialect)
        assertEquals(0x0204, pushFrames[0].command)
        assertArrayEquals(byteArrayOf(0x03, 0x01, 0x01, 0x04), pushFrames[0].payload)

        val tl = byteArrayOf(0x81.toByte(), 0x06, 0x02, 0x00, 0x01, 0x64)
        val tlFrames = feedAll(tl)
        assertEquals(1, tlFrames.size)
        assertEquals(FrameDialect.TL, tlFrames[0].dialect)
        assertEquals(0x8106, tlFrames[0].command)
        assertEquals(0x02, tlFrames[0].seq)
        assertArrayEquals(byteArrayOf(0x64), tlFrames[0].payload)
    }

    private fun opoSlice(type: Int, fsn: Int, data: ByteArray): ByteArray {
        val totalLen = 3 + data.size
        val lengthBytes = FrameEncoder.encodeLeb128(totalLen)
        val frame = ByteArray(1 + lengthBytes.size + totalLen)
        frame[0] = FrameEncoder.OPO_PREAMBLE
        lengthBytes.copyInto(frame, 1)
        val base = 1 + lengthBytes.size
        frame[base] = type.toByte()
        frame[base + 1] = 0
        frame[base + 2] = fsn.toByte()
        data.copyInto(frame, base + 3)
        return frame
    }
}
