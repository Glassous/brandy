package com.glassous.brandy.feature.chat

import com.glassous.brandy.data.local.MessageEntity

internal const val ChatMessageIntervalMs = 5 * 60_000L

internal fun inSameMessageRun(previous: MessageEntity?, next: MessageEntity?): Boolean =
    previous != null && next != null && !previous.recalled && !next.recalled &&
        previous.senderId.isNotBlank() && previous.senderId == next.senderId &&
        previous.createdAt > 0L && next.createdAt - previous.createdAt in 0..ChatMessageIntervalMs
