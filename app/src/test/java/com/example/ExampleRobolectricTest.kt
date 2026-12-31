package com.example

import com.example.data.MessageType
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageTypeUnitTest {

    @Test
    fun mediaMessageTypeIsRecognized() {
        assertEquals(MessageType.MEDIA, MessageType.safeValueOf("MEDIA"))
    }

    @Test
    fun unknownMessageTypeFallsBackToText() {
        assertEquals(MessageType.TEXT, MessageType.safeValueOf("UNKNOWN"))
    }
}
