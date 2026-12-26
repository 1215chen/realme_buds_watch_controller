package com.cyhao.realmebuds.ble

import java.util.concurrent.atomic.AtomicInteger

/**
 * realme / OPPO 系耳机控制通道的两种串流帧方言。
 *
 * 逆向资料（realme Link APK 静态分析 + 公开的 HCI 抓包逆向）显示同一套 16 位命令字
 * 被两种 SDK 使用，帧头不同：
 *
 * - [OPO]：`AA | LL | 00 | 00 | CC CC | SS | PP PP | payload`（9 字节头，little-endian）
 *   证据：realme Buds Air 7 Pro HCI 抓包 + Gadgetbridge/NTeditor 的 OPlus 实现。
 * - [TL]：`CC CC | SS | PP PP | payload`（5 字节头，big-endian；`CC` bit15=响应标志）
 *   证据：com.realme.iot.headset.tl.protocol.packet.Packet（官方客户端静态分析）+ docs/PROTOCOL.md。
 *
 * 两种方言共用命令字（0x0106 电量、0x0105 固件、0x010C/0x0404 降噪、0x0406 EQ…），
 * 但没有可靠的型号→方言映射，因此运行时做「发送探测 + 收包自适应」。
 * TODO(真机)：确定具体型号使用的方言后，可把 [FrameDialect] 固定到配置里。
 */
internal enum class FrameDialect {
    /** OPO v1 / OPlus 帧（realme Air 系列 RFCOMM、部分 OPPO/OnePlus BLE GATT）。 */
    OPO,

    /** Telink SDK 帧（realme Link 新版 RUS/VENDOR_TL 型号）。 */
    TL,
}

/** 一条已解码的协议帧。 */
internal data class ProtocolFrame(
    val command: Int,
    val seq: Int,
    val payload: ByteArray,
    val dialect: FrameDialect,
) {
    /** 帧中的响应标志位（bit15）。 */
    val isResponse: Boolean get() = (command and FRAME_RESPONSE_FLAG) != 0

    /** 去掉方向位后的基命令。 */
    val baseCommand: Int get() = command and 0x7FFF

    companion object {
        const val FRAME_RESPONSE_FLAG: Int = 0x8000
    }
}

/** 帧编码器：维护自增序号，按方言组包。 */
internal class FrameEncoder {

    private val sequence = AtomicInteger(0)

    fun encode(dialect: FrameDialect, command: Int, payload: ByteArray = EMPTY): ByteArray =
        when (dialect) {
            FrameDialect.OPO -> encodeOpo(command, payload)
            FrameDialect.TL -> encodeTl(command, payload)
        }

    /** 供协议层构造探测帧时使用。 */
    fun encodeOpo(command: Int, payload: ByteArray = EMPTY): ByteArray {
        // 帧：AA <TotalLen LEB128> 00 00 CC CC SS PP PP payload；
        // TotalLen 计自身之后的全部字节，整包 = 7 + payload.size；超过 127 时用多字节 LEB128。
        val totalLen = 7 + payload.size
        val lengthBytes = encodeLeb128(totalLen)
        val frame = ByteArray(1 + lengthBytes.size + totalLen)
        frame[0] = OPO_PREAMBLE
        lengthBytes.copyInto(frame, 1)
        val base = 1 + lengthBytes.size
        frame[base] = 0 // Slice: 整包
        frame[base + 1] = 0
        frame[base + 2] = (command and 0xFF).toByte()
        frame[base + 3] = ((command ushr 8) and 0xFF).toByte()
        frame[base + 4] = nextSeq()
        frame[base + 5] = (payload.size and 0xFF).toByte()
        frame[base + 6] = ((payload.size ushr 8) and 0xFF).toByte()
        payload.copyInto(frame, base + 7)
        return frame
    }

    fun encodeTl(command: Int, payload: ByteArray = EMPTY): ByteArray {
        // 帧：CC CC SS LL LL payload（big-endian，LL = payload 长度）
        val frame = ByteArray(TL_HEADER_SIZE + payload.size)
        frame[0] = ((command ushr 8) and 0xFF).toByte()
        frame[1] = (command and 0xFF).toByte()
        frame[2] = nextSeq()
        frame[3] = ((payload.size ushr 8) and 0xFF).toByte()
        frame[4] = (payload.size and 0xFF).toByte()
        payload.copyInto(frame, TL_HEADER_SIZE)
        return frame
    }

    fun nextSeq(): Byte = (sequence.getAndIncrement() and 0xFF).toByte()

    companion object {
        val EMPTY: ByteArray = ByteArray(0)

        val OPO_PREAMBLE: Byte = 0xAA.toByte()
        const val OPO_HEADER_SIZE: Int = 9
        const val TL_HEADER_SIZE: Int = 5
        const val MAX_FRAME_LEN: Int = 4096

        /** OPO 的 TotalLen 为无符号 LEB128（1–3 字节，低位在前，bit7 表示还有后续字节）。 */
        fun encodeLeb128(value: Int): ByteArray {
            var remaining = value
            val out = ArrayList<Byte>(3)
            do {
                var byte = remaining and 0x7F
                remaining = remaining ushr 7
                if (remaining != 0) byte = byte or 0x80
                out.add(byte.toByte())
            } while (remaining != 0)
            return out.toByteArray()
        }

        /** TL 帧首字节允许的命令高位（0x01..0x05 / 0x0F 及其响应变体）。 */
        private val TL_FIRST_BYTES: Set<Int> = buildSet {
            for (value in 0x01..0x05) add(value)
            add(0x0F)
            for (value in 0x81..0x85) add(value)
            add(0x8F)
        }

        fun looksLikeTlHeader(firstByte: Int): Boolean = firstByte in TL_FIRST_BYTES
    }
}

/**
 * 流式帧组装器：自动识别 OPO / TL 方言，处理粘包、半包与 OPO 长帧。
 *
 * OPO 帧格式：`AA <TotalLen LEB128> <Slice> 00 [<Fsn>] <Cmd LE> <Seq> <PayLen LE> <Payload>`。
 * TotalLen 超过 127 时占 2–3 字节（如 Air5 Pro 的 JSON 状态帧会到 165/429 字节）；
 * 大包可能拆分片（Slice 1/2/3，带 Fsn），需要按序拼接后解析。
 *
 * 只在仓库的单线程 Handler 上调用，无需额外同步。
 */
internal class FrameAssembler {

    private var buffer: ByteArray = ByteArray(0)
    private var sliceData: ByteArray = ByteArray(0)
    private var sliceActive: Boolean = false

    fun reset() {
        buffer = ByteArray(0)
        sliceData = ByteArray(0)
        sliceActive = false
    }

    fun feed(chunk: ByteArray, onFrame: (ProtocolFrame) -> Unit) {
        if (chunk.isEmpty()) return
        val merged = ByteArray(buffer.size + chunk.size)
        buffer.copyInto(merged)
        chunk.copyInto(merged, buffer.size)

        var start = 0
        loop@ while (start < merged.size) {
            val first = merged[start].toInt() and 0xFF
            if (first == (FrameEncoder.OPO_PREAMBLE.toInt() and 0xFF)) {
                val length = readLeb128(merged, start + 1)
                if (!length.complete) break@loop
                if (!length.valid || length.value < 2 || length.value > FrameEncoder.MAX_FRAME_LEN) {
                    start++
                    continue@loop
                }
                val total = 1 + length.size + length.value
                if (merged.size - start < total) break@loop
                val header = start + 1 + length.size
                val slice = merged[header].toInt() and 0xFF
                when (slice and 0x07) {
                    0 -> {
                        // 整包：Slice, 00, Cmd(2), Seq(1), PayLen(2), Payload。
                        if (length.value < 7) {
                            start++
                            continue@loop
                        }
                        val payloadLength = (merged[header + 5].toInt() and 0xFF) or
                            ((merged[header + 6].toInt() and 0xFF) shl 8)
                        val payloadStart = header + 7
                        val available = start + total - payloadStart
                        if (available < 0) {
                            start++
                            continue@loop
                        }
                        val command = (merged[header + 2].toInt() and 0xFF) or
                            ((merged[header + 3].toInt() and 0xFF) shl 8)
                        onFrame(
                            ProtocolFrame(
                                command = command,
                                seq = merged[header + 4].toInt() and 0xFF,
                                payload = merged.copyOfRange(
                                    payloadStart,
                                    payloadStart + minOf(payloadLength, available),
                                ),
                                dialect = FrameDialect.OPO,
                            )
                        )
                        sliceActive = false
                        sliceData = ByteArray(0)
                    }

                    else -> {
                        // 分片：Slice, 00, Fsn, data；末片拼完后按 Cmd(2)+Seq(1)+PayLen(2)+Payload 解析。
                        if (length.value < 4) {
                            start++
                            continue@loop
                        }
                        val dataStart = header + 3
                        val dataEnd = start + total
                        if (dataEnd < dataStart) {
                            start++
                            continue@loop
                        }
                        val data = merged.copyOfRange(dataStart, dataEnd)
                        when (slice and 0x07) {
                            1 -> {
                                sliceData = data
                                sliceActive = true
                            }

                            2 -> if (sliceActive) {
                                sliceData += data
                            }

                            3 -> {
                                if (sliceActive) {
                                    parseSlicedMessage(sliceData + data)?.let(onFrame)
                                }
                                sliceActive = false
                                sliceData = ByteArray(0)
                            }
                        }
                    }
                }
                start += total
            } else if (FrameEncoder.looksLikeTlHeader(first)) {
                if (merged.size - start < FrameEncoder.TL_HEADER_SIZE) break@loop
                val payloadLength = ((merged[start + 3].toInt() and 0xFF) shl 8) or
                    (merged[start + 4].toInt() and 0xFF)
                if (payloadLength > FrameEncoder.MAX_FRAME_LEN) {
                    start++
                    continue@loop
                }
                val total = FrameEncoder.TL_HEADER_SIZE + payloadLength
                if (merged.size - start < total) break@loop
                val command = ((merged[start].toInt() and 0xFF) shl 8) or
                    (merged[start + 1].toInt() and 0xFF)
                val seq = merged[start + 2].toInt() and 0xFF
                onFrame(
                    ProtocolFrame(
                        command = command,
                        seq = seq,
                        payload = merged.copyOfRange(
                            start + FrameEncoder.TL_HEADER_SIZE,
                            start + total,
                        ),
                        dialect = FrameDialect.TL,
                    )
                )
                start += total
            } else {
                start++
            }
        }
        buffer = if (start >= merged.size) {
            ByteArray(0)
        } else {
            merged.copyOfRange(start, merged.size)
        }
    }

    private fun parseSlicedMessage(message: ByteArray): ProtocolFrame? {
        if (message.size < 5) return null
        val payloadLength = (message[3].toInt() and 0xFF) or
            ((message[4].toInt() and 0xFF) shl 8)
        val available = message.size - 5
        val command = (message[0].toInt() and 0xFF) or
            ((message[1].toInt() and 0xFF) shl 8)
        return ProtocolFrame(
            command = command,
            seq = message[2].toInt() and 0xFF,
            payload = message.copyOfRange(5, 5 + minOf(payloadLength, available)),
            dialect = FrameDialect.OPO,
        )
    }

    private data class Leb128(
        val value: Int,
        val size: Int,
        val complete: Boolean,
        val valid: Boolean,
    )

    private fun readLeb128(source: ByteArray, offset: Int): Leb128 {
        var value = 0
        var shift = 0
        for (index in 0 until 3) {
            val position = offset + index
            if (position >= source.size) return Leb128(0, index, complete = false, valid = true)
            val byte = source[position].toInt() and 0xFF
            value = value or ((byte and 0x7F) shl shift)
            if ((byte and 0x80) == 0) {
                return Leb128(value, index + 1, complete = true, valid = value <= FrameEncoder.MAX_FRAME_LEN)
            }
            shift += 7
        }
        return Leb128(0, 3, complete = true, valid = false)
    }
}
