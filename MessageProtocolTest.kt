package com.bluechat.app

import com.bluechat.app.data.MessageProtocol
import com.bluechat.app.data.WirePacket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageProtocolTest {

    @Test
    fun roundTripHelloPacket() {
        val original = WirePacket.Hello(displayName = "Pixel 9", protocolVersion = 1)
        val encoded = MessageProtocol.encode(original)
        assertTrue(encoded.endsWith("\n"))
        val decoded = MessageProtocol.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun roundTripTextMessageWithNewlinesAndEmoji() {
        val original = WirePacket.TextMessage(
            id = "msg-123",
            senderName = "Alice",
            text = "Line 1\nLine 2 🚀\nLine 3 \"quoted\"",
            timestamp = 1766197715000L
        )
        val encoded = MessageProtocol.encode(original)
        // Must remain a single newline-delimited frame.
        assertEquals(1, encoded.count { it == '\n' })
        val decoded = MessageProtocol.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun roundTripAckTypingAndByePackets() {
        val ack = WirePacket.Ack("msg-99")
        assertEquals(ack, MessageProtocol.decode(MessageProtocol.encode(ack)))

        val typingOn = WirePacket.Typing(true)
        assertEquals(typingOn, MessageProtocol.decode(MessageProtocol.encode(typingOn)))

        val typingOff = WirePacket.Typing(false)
        assertEquals(typingOff, MessageProtocol.decode(MessageProtocol.encode(typingOff)))

        assertEquals(WirePacket.Bye, MessageProtocol.decode(MessageProtocol.encode(WirePacket.Bye)))
    }

    @Test
    fun decodeRejectsMalformedOrUnknownPackets() {
        assertNull(MessageProtocol.decode(""))
        assertNull(MessageProtocol.decode("not json"))
        assertNull(MessageProtocol.decode("""{"type":"unknown"}"""))
        assertNull(MessageProtocol.decode("""{"type":"message","id":"","text":"hi"}"""))
        assertNull(MessageProtocol.decode("""{"type":"message","id":"1","text":""}"""))
        assertNull(MessageProtocol.decode("""{"type":"ack"}"""))
    }

    @Test
    fun decodeHelloDefaultsEmptyName() {
        val decoded = MessageProtocol.decode("""{"type":"hello","name":"   "}""")
        assertNotNull(decoded)
        assertEquals(WirePacket.Hello(displayName = "BlueChat Peer", protocolVersion = 1), decoded)
    }
}
