package com.glassous.brandy.feature.transfer

import com.glassous.brandy.ui.components.PreviewType

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyFactory
import java.security.KeyPair
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

class TransferProtocolTest {
    @Test fun localPreviewTypesAndPrivateReceiveReferences() {
        val file = TransferFile("相片.JPG", 123)
        assertEquals(PreviewType.Image, file.previewType())
        assertEquals(PreviewType.Pdf, file.copy(name = "资料.pdf").previewType())
        assertEquals(PreviewType.Other, file.copy(name = "资料.pdf.exe").previewType())
        val t = TransferTask("test", "设备", false, listOf(file), false, null)
        t.saved.add("Download/Brandy/相片.JPG")
        t.savedUris.add("content://media/downloads/1")
        t.phase = Phase.Done
        val restored = TransferTask.restore(t.snapshot()).row()
        assertEquals(t.savedUris, restored.savedUris)
        assertFalse(restored.files.single().json().toString().contains("content://"))
    }

    @Test fun readsWebRelayAndRejectsReplay() {
        val packet = "MDAwMDAwMDAtMDAwMC00MDAwLTgwMDAtMDAwMDAwMDAwMDAxAAAAAwG7Ix3xrOt4pa7aQ9vjO9GtdoMKKTAltZhq/wIRocy01tJn5A==".unbase64()
        val id = "00000000-0000-4000-8000-000000000001"
        val key = ByteArray(32) { 7 }
        var reply = byteArrayOf()
        val channel = RelayChannel(id, 3, "offer", false, key) { reply = it; true }
        var decoded = ""
        channel.receive(packet) { bytes, binary -> assertTrue(binary); decoded = bytes.decodeToString() }
        assertEquals("payload", decoded)
        assertTrue(runCatching { channel.receive(packet) { _, _ -> fail() } }.isFailure)
        channel.send("ack".toByteArray(), false)
        RelayChannel(id, 3, "offer", true, key) { false }.receive(reply) { bytes, binary ->
            assertFalse(binary)
            decoded = bytes.decodeToString()
        }
        assertEquals("ack", decoded)
    }
    @Test fun opensWebCryptoInvitation() {
        // Disposable v1 test vector generated using WebCrypto, never used by the app.
        val factory = KeyFactory.getInstance("EC")
        val crypto = TransferCrypto(KeyPair(
            factory.generatePublic(X509EncodedKeySpec("MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEkmB/U5v0a67m6PWV3IEtUxRAq2mWxPeL6qxE0sCsH/vjZRntiDoHvY3Oi1b9Xnf7vsQFsxXkeNA+iGfRNrvpYg==".unbase64())),
            factory.generatePrivate(PKCS8EncodedKeySpec("MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQg+5t0hdSu5PWYSH9EQnPIxCvKgjQ1lD2uvKW8zAUWVm6hRANCAASSYH9Tm/Rrrubo9ZXcgS1TFECraZbE94vqrETSwKwf++NlGe2IOge9jc6LVv1ed/u+xAWzFeR40D6IZ9E2u+li".unbase64())),
        ))
        val key = crypto.shared("BPdWbWyq07JA/OVKEqLL9YWEaWuImyRN9OoC4kObAd9F8zdxRRAct66P+uZJ2H4tDPPH4EIxOTiw4ez6QUUHrlw=")
        val data = "vBps+cog/uVILAyizUasK4nQOsF72zRi52hc6UeTIHABSlPYRGcI5XeQgypnlxln3LvHIdMNTFiucdY4XrrGdGBNa+uWbTQ="
        val body = TransferCrypto.open(key, data, "invite:fixture")
        assertEquals(TransferFile("report.txt", 31), TransferFile.parse(body.getJSONArray("files")).single())
        assertEquals(65, crypto.exported.unbase64().size)
        assertTrue(runCatching { TransferCrypto.open(key, data, "signal:fixture") }.isFailure)
    }

    @Test fun encryptedLanEnvelope() {
        val key = ByteArray(32) { it.toByte() }
        val message = obj("msg" to obj("type" to "beacon"), "time" to 1234567890123L)
        val sealed = TransferCrypto.seal(key, message, "brandy-v1")
        val body = TransferCrypto.open(key, sealed, "brandy-v1")
        assertEquals("beacon", body.getJSONObject("msg").getString("type"))
        assertEquals(1234567890123L, body.getLong("time"))
    }

    @Test fun streamingBlockBoundary() {
        val block = ByteArray(BLOCK) { it.toByte() }
        val reader = BlockReader(BLOCK, sha().digest(block).hex())
        for (start in 0 until BLOCK step FRAME) {
            val result = reader.append(block.copyOfRange(start, start + FRAME))
            if (start + FRAME < BLOCK) assertNull(result) else assertArrayEquals(block, result)
        }
        assertTrue(runCatching { reader.append(byteArrayOf(1)) }.isFailure)
        assertTrue(runCatching { BlockReader(1, "bad-digest").append(byteArrayOf(0)) }.isFailure)
    }

    @Test fun ackRequiresCommittedBoundary() {
        val size = 10L * 1024 * 1024 * 1024 + 1
        val files = listOf(TransferFile("文件.bin", size))
        validateAck(0, 8L * 1024 * 1024 * 1024, 0, files)
        validateAck(0, size, 0, files)
        validateAck(1, 0, 0, files)
        assertTrue(runCatching { validateAck(0, size - 2, 0, files) }.isFailure)
        assertTrue(runCatching { validateAck(0, size + 1, 0, files) }.isFailure)
    }

    @Test fun checkpointPreservesSourceOnlyUntilTaskEnds() {
        val file = TransferFile("分块.bin", BLOCK * 2L, 8, "content://private/example")
        val task = TransferTask("test", "设备", true, listOf(file), false, null)
        task.phase = Phase.Moving
        task.offset = BLOCK.toLong()
        val pending = TransferTask.restore(task.snapshot())
        assertEquals(Phase.Paused, pending.phase)
        assertEquals(file, pending.files.single())
        assertEquals(BLOCK.toLong(), pending.offset)
        task.phase = Phase.Cancel
        val history = TransferTask.restore(task.snapshot())
        assertEquals(Phase.Cancel, history.phase)
        assertEquals("", history.files.single().source)
    }

    @Test fun interruptedTransferAutoResumesAfterRestart() {
        val file = TransferFile("恢复.bin", 4096)
        val moving = TransferTask("moving", "设备", false, listOf(file), false, null)
        moving.phase = Phase.Moving
        assertTrue(TransferTask.restore(moving.snapshot()).autoResume)
        moving.phase = Phase.Paused
        moving.autoResume = true
        assertTrue(TransferTask.restore(moving.snapshot()).autoResume)
        moving.autoResume = false
        assertFalse(TransferTask.restore(moving.snapshot()).autoResume)
        moving.phase = Phase.Done
        assertFalse(TransferTask.restore(moving.snapshot()).autoResume)
    }

    @Test fun remoteFileCannotSpecifyLocalSource() {
        val file = TransferFile("说明.txt", 0, 8, "content://private/example")
        assertFalse(file.json().has("source"))
        val files = JSONArray().put(file.json(true))
        assertEquals("", TransferFile.parse(files).single().source)
        assertEquals(file, TransferFile.parse(files, true).single())
    }
}
