package com.glassous.brandy.feature.transfer

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.security.MessageDigest

internal enum class Phase(val label: String) {
    Invite("等待接收"), Waiting("等待对方接收"), Connecting("正在连接"), Moving("传输中"),
    Retry("正在重连"), Paused("已暂停"), Done("已完成"), Cancel("已取消"), Rejected("已拒绝"),
    Expired("已过期"), Closed("其他设备已处理"), Failed("未完成");

    val busy get() = this == Connecting || this == Moving || this == Retry
    val terminal get() = !busy && this != Invite && this != Waiting && this != Paused
}

internal data class TransferRow(
    val id: String, val label: String, val outgoing: Boolean, val files: List<TransferFile>,
    val phase: Phase, val loaded: Long, val total: Long, val speed: Long, val route: String,
    val note: String, val saved: List<String>, val savedUris: List<String>, val index: Int,
)

internal class TransferTask(
    val id: String, val label: String, val outgoing: Boolean,
    val files: List<TransferFile>, val local: Boolean, var peer: JSONObject?,
) {
    var phase = if (outgoing) Phase.Waiting else Phase.Invite
    var index = 0
    var offset = 0L
    var round = 0
    var route = ""
    var note = ""
    var speed = 0L
    var deadline = System.currentTimeMillis() + 90000
    var retryAt = 0L
    var lostAt = 0L
    var attempts = 0
    var autoResume = false
    var ice = JSONArray()
    var connection: TransferConnection? = null
    var tunnel: RelayChannel? = null
    var useSocket = false
    val saved = mutableListOf<String>()
    val savedUris = mutableListOf<String>()
    val total = files.sumOf { it.size }
    val loaded get() = files.take(index).sumOf { it.size } + offset
    val fileId get() = "$id-$index"
    private var input: InputStream? = null
    private var output: TransferStorage.Output? = null
    private var reader: BlockReader? = null
    private var hash = sha()
    private var hashed = 0L
    private var sampleAt = 0L
    private var sampleBytes = 0L
    private var sentEnd = false
    private var expectedAck: Long? = null

    fun row() = TransferRow(id, label, outgoing, files, phase, loaded, total, speed, route, note,
        saved.toList(), savedUris.toList(), index)

    fun sample(): Boolean {
        val now = System.currentTimeMillis()
        if (now - sampleAt < 500) return false
        if (sampleAt != 0L) speed = (loaded - sampleBytes).coerceAtLeast(0) * 1000 / (now - sampleAt)
        sampleBytes = loaded
        sampleAt = now
        return true
    }

    fun snapshot() = obj("id" to id, "label" to label, "out" to outgoing, "local" to local,
        "peer" to peer, "index" to index, "offset" to offset, "round" to round,
        "saved" to JSONArray(saved), "files" to JSONArray(files.map { it.json(outgoing && !phase.terminal) }),
        "uris" to JSONArray(savedUris), "updated" to System.currentTimeMillis(), "phase" to phase.name, "note" to note,
        "autoResume" to autoResume)

    companion object {
        fun restore(json: JSONObject): TransferTask {
            val task = TransferTask(json.getString("id"), json.getString("label"), json.getBoolean("out"),
                TransferFile.parse(json.getJSONArray("files"), true), json.getBoolean("local"), json.optJSONObject("peer"))
            task.apply {
                index = json.getInt("index")
                offset = json.getLong("offset")
                round = json.getInt("round")
                val savedPhase = runCatching { Phase.valueOf(json.getString("phase")) }.getOrDefault(Phase.Paused)
                phase = savedPhase.takeIf { it.terminal } ?: Phase.Paused
                autoResume = !phase.terminal && (savedPhase.busy || json.optBoolean("autoResume", false))
                note = if (autoResume) "网络恢复后将自动继续" else json.optString("note")
                val paths = json.getJSONArray("saved")
                repeat(paths.length()) {
                    saved.add(paths.getString(it))
                    savedUris.add(json.optJSONArray("uris")?.optString(it).orEmpty())
                }
            }
            return task
        }
    }

    fun disconnect() {
        tunnel = null
        connection?.close()
        connection = null
        reader = null
        expectedAck = null
        sentEnd = false
        speed = 0
        sampleAt = 0
        retryAt = 0
    }

    fun releaseFiles() {
        try { input?.close() } catch (_: java.io.IOException) { }
        try { output?.close() } catch (_: java.io.IOException) { }
        input = null
        output = null
        hashed = 0
        hash = sha()
    }

    private fun send(data: ByteArray, binary: Boolean) {
        tunnel?.let { return it.send(data, binary) }
        (connection ?: throw LinkClosed()).send(data, binary)
    }
    fun control(message: JSONObject) = send(message.toString().toByteArray(), false)

    private fun rebuild(stream: InputStream) {
        hash = sha()
        hashed = 0
        val buffer = ByteArray(BLOCK)
        while (hashed < offset) {
            val length = stream.read(buffer, 0, minOf(buffer.size.toLong(), offset - hashed).toInt())
            check(length > 0) { "断点文件不完整" }
            hash.update(buffer, 0, length)
            hashed += length
            if (hashed % (16 * 1024 * 1024) == 0L) control(obj("op" to "checking"))
        }
    }

    private fun prefix() = (hash.clone() as MessageDigest).digest().hex()

    fun ready(storage: TransferStorage) {
        if (outgoing) return
        if (hashed != offset) storage.prefix(fileId).use { rebuild(it) }
        ack(if (offset > 0) prefix() else null)
    }

    private fun ack(prefix: String? = null) = control(obj("op" to "ack", "index" to index,
        "offset" to offset, "prefix" to prefix))

    fun acknowledge(m: JSONObject, storage: TransferStorage) {
        check(outgoing)
        val next = m.getInt("index")
        val position = m.getLong("offset")
        validateAck(next, position, index, files)
        if (next != index) {
            require(sentEnd || expectedAck == null)
            releaseFiles()
            sentEnd = false
            expectedAck = null
            index = next
            offset = 0
        }
        if (index == files.size) return
        val file = files[index]
        require(expectedAck == null || position == expectedAck) { "重复或无效的接收确认" }
        offset = position
        if (input == null || hashed != offset) {
            input?.close()
            input = storage.source(file)
            rebuild(input!!)
        }
        if (!m.isNull("prefix")) check(m.getString("prefix") == prefix()) { "原文件与断点不一致" }
        if (offset == file.size) {
            sentEnd = true
            control(obj("op" to "end", "digest" to prefix()))
            return
        }
        val block = ByteArray(minOf(BLOCK.toLong(), file.size - offset).toInt())
        var n = 0
        while (n < block.size) {
            val count = input!!.read(block, n, block.size - n)
            check(count > 0) { "源文件发生变化" }
            n += count
        }
        hash.update(block)
        hashed += n
        expectedAck = hashed
        control(obj("op" to "block", "index" to index, "offset" to offset, "digest" to sha().digest(block).hex()))
        for (i in block.indices step FRAME) send(block.copyOfRange(i, minOf(i + FRAME, n)), true)
    }

    fun startBlock(m: JSONObject) {
        check(!outgoing && reader == null && index == m.getInt("index") && offset == m.getLong("offset"))
        reader = BlockReader(minOf(BLOCK.toLong(), files[index].size - offset).toInt(), m.getString("digest"))
    }

    private fun output(storage: TransferStorage) = output ?: storage.open(fileId, files[index], offset)
        .also { output = it }

    fun receive(bytes: ByteArray, storage: TransferStorage, persist: () -> Unit) {
        val block = checkNotNull(reader).append(bytes) ?: return
        output(storage).append(offset, block)
        hash.update(block)
        offset += block.size
        hashed = offset
        reader = null
        persist()
        ack()
    }

    fun finishFile(m: JSONObject, storage: TransferStorage, persist: () -> Unit) {
        check(!outgoing && reader == null && offset == files[index].size && m.getString("digest") == prefix()) {
            "文件校验失败"
        }
        val destination = output(storage)
        saved.add(destination.publish(files[index]))
        savedUris.add(destination.uri.toString())
        releaseFiles()
        offset = 0
        index++
        persist()
        if (index == files.size) {
            try { ack() } catch (_: LinkClosed) { /* The receiver also sends a completion event. */ }
        } else ack()
    }
}
