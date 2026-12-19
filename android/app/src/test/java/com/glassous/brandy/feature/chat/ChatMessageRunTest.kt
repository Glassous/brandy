package com.glassous.brandy.feature.chat

import com.glassous.brandy.data.local.MessageEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMessageRunTest {
    private val first = MessageEntity(
        localId = "first",
        accountId = "viewer",
        conversationId = "group:chat",
        senderId = "alice",
        content = "Hello",
        createdAt = 60_000L,
    )
    private val next = first.copy(localId = "next", createdAt = first.createdAt + ChatMessageIntervalMs)

    @Test fun groupsAdjacentMessagesFromTheSameSenderWithinFiveMinutes() {
        assertTrue(inSameMessageRun(first, next))
        assertFalse(inSameMessageRun(first, next.copy(createdAt = next.createdAt + 1)))
        assertFalse(inSameMessageRun(next, first))
    }

    @Test fun startsANewRunAfterMissingSendersChangesOrRecalls() {
        assertFalse(inSameMessageRun(null, next))
        assertFalse(inSameMessageRun(first, null))
        assertFalse(inSameMessageRun(first, next.copy(senderId = "bob")))
        assertFalse(inSameMessageRun(first.copy(senderId = ""), next.copy(senderId = "")))
        assertFalse(inSameMessageRun(first.copy(recalled = true), next))
        assertFalse(inSameMessageRun(first, next.copy(recalled = true)))
    }
}
