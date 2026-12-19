package com.glassous.brandy.feature.transfer

import android.content.Context
import android.net.Uri
import com.glassous.brandy.AppContainer
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// One serialized dispatcher owns all session state, file positions and WebRTC handles.
internal class TransferSession(
    private val app: AppContainer,
    val account: String,
    dispatcher: CoroutineDispatcher,
    private val publish: (TransferSession, TransferState) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val storage = TransferStorage(app.appContext)
    private val records = app.appContext.getSharedPreferences("transfer-tasks-$account", Context.MODE_PRIVATE)
    private val network = TransferNetwork(app, account, scope, ::event, ::packet, ::disconnected, ::errorMessage)
    private var wsRelay = false
    private val tasks = linkedMapOf<String, TransferTask>()
    private val nearby = mutableMapOf<String, Pair<JSONObject, Long>>()
    private var devices = emptyList<JSONObject>()
    private var friends = emptyMap<String, String>()
    private var friendPresence: Pair<String, Int>? = null
    private var state = TransferState()
    private var ice = JSONArray()
    private var waitingFor: String? = null
    private var listDeadline = 0L
    private var ready = false
    private var enabled = false
    private val now get() = System.currentTimeMillis()

    private fun post(block: () -> Unit) {
        scope.launch {
            try { block() } catch (e: Exception) { errorMessage(e.message ?: "操作失败") }
        }
    }

    fun start(standby: Boolean) = post {
        network.initialize()
        ready = true
        state = state.copy(standby = standby)
        val expired = mutableListOf<TransferTask>()
        for ((key, value) in records.all) {
            try {
                val json = JSONObject(value as String)
                val task = TransferTask.restore(json)
                if (now - json.getLong("updated") > 7 * 86400000L) {
                    if (!task.phase.terminal) expired.add(task)
                    records.edit().remove(key).apply()
                } else tasks[task.id] = task
            } catch (_: Exception) { records.edit().remove(key).apply() }
        }
        expired.forEach { releasePending(it) }
        render()
        scope.launch {
            var lastRefresh = 0L
            while (isActive) {
                delay(1000)
                if (state.online && now - lastRefresh >= 12000) {
                    lastRefresh = now
                    network.send(obj("type" to "ping"))
                    list(account)
                    state.selected?.takeIf { it.startsWith('f') && waitingFor == null }?.let { list(it.drop(1)) }
                }
                if (nearby.entries.removeAll { now - it.value.second > 15000 }) render()
                if (waitingFor != null && now > listDeadline) errorMessage("未收到好友在线状态，请重试")
                for (t in tasks.values.toList()) {
                    if (t.phase.busy && t.retryAt > 0 && now >= t.retryAt) {
                        t.retryAt = 0
                        if (t.outgoing) negotiate(t) else {
                            tell(t, "resume")
                            t.deadline = now + 15000
                        }
                    } else if (now >= t.deadline) {
                        when {
                            t.phase.busy && t.retryAt == 0L -> retry(t)
                            t.phase == Phase.Waiting || t.phase == Phase.Invite -> end(t, Phase.Expired)
                        }
                    }
                }
            }
        }
    }

    fun shutdown() {
        scope.launch {
            ready = false
            network.enable(false)
            tasks.values.forEach { it.disconnect(); it.releaseFiles() }
            scope.cancel()
        }
    }

    fun enable(value: Boolean) = post {
        if (!ready || enabled == value) return@post
        enabled = value
        network.enable(value)
        if (!value) { nearby.clear(); render() }
    }

    private fun render() {
        val targets = buildList {
            devices.forEach {
                val id = it.getString("device")
                add(Destination("d$id", it.getString("name"), if (id in nearby) "同一局域网" else "在线 · 免确认"))
            }
            nearby.forEach { (id, peer) ->
                if (devices.none { it.getString("device") == id })
                    add(Destination("l$id", peer.first.getString("name"), "局域网"))
            }
            if (state.online) friends.forEach { (id, name) ->
                val count = friendPresence?.takeIf { it.first == id }?.second
                add(Destination("f$id", name, when (count) {
                    null -> "好友 · 需要确认"
                    0 -> "好友离线 · 请对方打开 Brandy"
                    else -> "$count 台设备在线 · 其中一台确认后接收"
                }))
            }
        }
        val rows = tasks.values.toList().asReversed().sortedBy {
            when { it.phase == Phase.Invite -> 0; it.phase.terminal -> 2; else -> 1 }
        }.map { it.row() }
        // The document picker can temporarily background the app and empty the peer list.
        state = state.copy(targets = targets, rows = rows, sending = waitingFor != null,
            deviceName = if (ready) network.me.optString("name") else "", nickname = network.nickname)
        publish(this, state)
    }

    private fun errorMessage(text: String) {
        waitingFor = null
        state = state.copy(notice = text)
        render()
    }

    private fun disconnected() {
        state = state.copy(online = false)
        tasks.values.filter { it.tunnel != null }.forEach(::retry)
        tasks.values.filter { it.phase == Phase.Connecting && it.deadline > now + 5000 }
            .forEach { it.deadline = now + 5000 }
        devices = emptyList()
        friendPresence = null
        waitingFor = null
        if (ready) render()
    }

    fun setStandby(value: Boolean) = post { state = state.copy(standby = value); render() }
    fun rename(value: String) = post { network.rename(value); render() }
    fun removeFile(index: Int) = post {
        waitingFor = null
        state = state.copy(files = state.files.filterIndexed { i, _ -> i != index })
        render()
    }
    fun select(id: String) = post {
        waitingFor = null
        state = state.copy(selected = id, notice = "")
        if (id.startsWith('f')) list(id.drop(1))
        render()
    }

    fun pick(uris: List<Uri>) = post {
        require(uris.size <= 64) { "每次最多选择 64 个文件" }
        waitingFor = null
        state = state.copy(files = uris.distinct().map(storage::select), notice = "")
        render()
    }

    private fun list(target: String) = network.send(obj("type" to "list", "target" to target))

    fun refresh() {
        scope.launch {
            if (!state.online) return@launch
            list(account)
            try {
                val result = app.service.friends()
                if (isActive) { friends = result.associate { it.id to it.displayName }; render() }
            } catch (_: Exception) { if (isActive) errorMessage("好友列表刷新失败") }
        }
    }

    fun sendFiles() = post {
        val id = state.selected ?: return@post
        check(state.targets.any { it.id == id }) { "对方当前离线" }
        if (waitingFor != null || state.files.isEmpty()) return@post
        val target = id.drop(1)
        when (id.first()) {
            'f' -> {
                check(list(target)) { "好友传输需要联网" }
                waitingFor = target
                listDeadline = now + 10000
                render()
            }
            'd' -> invite(listOf(devices.first { it.getString("device") == target }), false)
            'l' -> invite(listOf(nearby.getValue(target).first), true)
        }
    }

    private fun invite(peers: List<JSONObject>, local: Boolean) {
        check(peers.isNotEmpty()) { "对方当前离线" }
        val id = uuid()
        val target = peers.first().getString("user")
        val self = target == account
        val list = state.files
        val files = obj("files" to JSONArray(list.map { it.json() }))
        val boxes = JSONObject()
        for (peer in peers) {
            val key = network.crypto.shared(peer.getString("key"))
            boxes.put(peer.getString("device"), TransferCrypto.seal(key, files, "invite:$id"))
        }
        require(boxes.length() <= 32 && boxes.toString().length < 500000) { "请减少文件数后重试" }
        val peer = peers.first()
        val to = peer.getString("device")
        val label = if (self) peer.getString("name") else friends.getValue(target)
        if (local) network.broadcast(to, obj("type" to "invite", "id" to id, "box" to boxes.getString(to)))
        else check(network.send(obj("type" to "invite", "id" to id, "boxes" to boxes,
            "target" to target, "device" to if (self) to else ""))) { "连接已断开" }
        tasks[id] = TransferTask(id, label, true, list, local, peer.takeIf { self })
        state = state.copy(files = emptyList(), notice = "")
        render()
    }

    private fun tell(t: TransferTask, type: String, payload: String? = null): Boolean {
        val msg = obj("type" to type, "id" to t.id, "payload" to payload)
        if (!t.local) return network.send(msg)
        return try { network.broadcast(t.peer!!.getString("device"), msg); true }
        catch (_: Exception) { false }
    }

    private fun event(msg: JSONObject, local: Boolean) {
        val type = msg.getString("type")
        if (local && type == "beacon") {
            val from = msg.getJSONObject("from")
            nearby[from.getString("device")] = from to now
            render()
            return
        }
        if (!local && type == "hello") {
            wsRelay = msg.optBoolean("relay")
            ice = msg.getJSONArray("ice")
            state = state.copy(online = true, notice = "")
            val resumed = mutableListOf<TransferTask>()
            for (task in tasks.values.toList()) {
                if (task.phase.terminal || task.phase == Phase.Invite) continue
                if (task.phase == Phase.Paused && task.autoResume) {
                    resumed.add(task)
                    continue
                }
                if (task.peer != null) {
                    if (!task.local) tell(task, "credentials")
                    if (task.phase == Phase.Retry && task.retryAt > now) task.retryAt = now
                }
            }
            resumed.forEach(::resumeTask)
            refresh()
            render()
            return
        }
        if (!local && type == "list") {
            val target = msg.getString("target")
            val peers = msg.getJSONArray("peers").objects()
            if (target == account) {
                devices = peers
                render()
            } else if (state.selected == "f$target") {
                friendPresence = target to peers.size
                if (waitingFor == target) {
                    waitingFor = null
                    invite(peers, false)
                } else render()
            }
            return
        }
        val id = msg.optString("id")
        if (id.isBlank()) {
            if (type == "error") errorMessage(msg.optString("reason"))
            return
        }
        require(UUID.fromString(id).toString() == id)
        if (type == "invite") {
            if (tasks.containsKey(id)) return
            val from = msg.getJSONObject("from")
            val user = from.getString("user")
            val self = user == account
            if (local && !self) return
            val body = TransferCrypto.open(network.crypto.shared(from.getString("key")), msg.getString("box"), "invite:$id")
            val files = TransferFile.parse(body.getJSONArray("files"))
            val label = if (self) from.getString("name") else friends[user] ?: "好友 · " + user.takeLast(6)
            val task = TransferTask(id, label, false, files, local, from)
            tasks[id] = task
            if (self) accept(task) else render()
            return
        }
        val t = tasks[id] ?: return
        if (t.phase.terminal || local != t.local) return
        if (local) {
            val peer = msg.getJSONObject("from")
            if (peer.getString("device") != t.peer?.optString("device") || peer.getString("key") != t.peer?.optString("key")) return
        }
        when (type) {
            "accepted" -> if (t.phase == Phase.Waiting) {
                t.peer = msg.getJSONObject("from")
                t.ice = msg.optJSONArray("ice") ?: JSONArray()
                if (t.outgoing) t.files.forEach(storage::retain)
                begin(t)
            }
            "credentials" -> msg.optJSONArray("ice")?.let { t.ice = it }
            "signal" -> if (t.phase.busy || (t.phase == Phase.Paused && t.autoResume && !t.outgoing)) {
                val key = network.crypto.shared(t.peer!!.getString("key"))
                val signal = TransferCrypto.open(key, msg.getString("payload"), "signal:$id")
                val sdp = signal.getJSONObject("sdp")
                val round = signal.getInt("round")
                if (!t.outgoing && sdp.getString("type") == "offer" && round > t.round) {
                    if (t.phase == Phase.Paused) {
                        t.autoResume = false
                        if (!t.local) tell(t, "credentials")
                    }
                    t.round = round
                    negotiate(t, sdp, signal.optBoolean("relay"))
                } else if (t.outgoing && t.phase.busy && sdp.getString("type") == "answer" && round == t.round) {
                    t.connection?.answer(sdp.getString("sdp"))
                }
            }
            "resume" -> if (t.phase == Phase.Paused) {
                t.autoResume = false
                if (!t.local) tell(t, "credentials")
                begin(t)
            }
            "pause" -> if (t.phase.busy) pause(t)
            "done" -> if (t.outgoing) end(t, Phase.Done)
            "cancel" -> end(t, Phase.Cancel)
            "reject" -> end(t, Phase.Rejected)
            "closed" -> end(t, Phase.Closed)
            "error" -> end(t, Phase.Failed, msg.optString("reason"))
        }
    }

    private fun accept(t: TransferTask) {
        try {
            storage.checkSpace(t.total)
            t.phase = Phase.Waiting
            if (t.local) {
                check(tell(t, "accepted")) { "局域网连接失败" }
                begin(t)
            } else check(tell(t, "accept")) { "设备已离线" }
            render()
        } catch (e: Exception) {
            tell(t, "reject")
            end(t, Phase.Failed, e.message.orEmpty())
        }
    }

    fun command(action: String, id: String?) = post {
        if (action == "clear") {
            tasks.values.filter { it.phase.terminal }.forEach {
                tasks.remove(it.id)
                records.edit().remove(it.id).apply()
            }
            render()
            return@post
        }
        for (t in tasks.values.toList()) {
            if (t.phase.terminal || id != null && id != t.id) continue
            if (id == null && !t.phase.busy && t.phase != Phase.Paused) continue
            when (action) {
                "accept" -> if (t.phase == Phase.Invite) accept(t)
                "reject" -> if (t.phase == Phase.Invite) { tell(t, action); end(t, Phase.Rejected) }
                "cancel" -> {
                    notifyPeer(t, action)
                    end(t, Phase.Cancel)
                }
                "pause" -> if (t.phase.busy) { notifyPeer(t, action); pause(t) }
                "resume" -> if (t.phase == Phase.Paused) resumeTask(t)
            }
        }
    }

    private fun notifyPeer(t: TransferTask, action: String) {
        try { t.control(obj("op" to action)) } catch (_: LinkClosed) { }
        tell(t, action)
    }

    private fun save(t: TransferTask) {
        records.edit().putString(t.id, t.snapshot().toString()).apply()
    }

    private fun releasePending(t: TransferTask) {
        if (t.outgoing && t.phase != Phase.Waiting) {
            // A second transfer may still need the same document for a later resume.
            val inUse = tasks.values.asSequence()
                .filter { it !== t && it.outgoing && !it.phase.terminal && it.phase != Phase.Waiting }
                .flatMap { it.files }.map { it.source }.toSet()
            t.files.map { it.source }.distinct().filterNot { it in inUse }.forEach(storage::release)
        } else if (!t.outgoing && t.index < t.files.size) {
            try { storage.discard(t.fileId) } catch (_: Exception) { /* MediaStore expires pending files. */ }
        }
    }

    private fun end(t: TransferTask, phase: Phase, message: String = "") {
        t.disconnect()
        t.releaseFiles()
        releasePending(t)
        if (phase == Phase.Done) { t.index = t.files.size; t.offset = 0 }
        t.phase = phase
        t.note = message
        save(t)
        render()
    }

    private fun pause(t: TransferTask, reason: String = "", auto: Boolean = false) {
        t.disconnect()
        t.releaseFiles()
        t.autoResume = auto
        t.phase = Phase.Paused
        t.note = reason
        save(t)
        render()
    }

    private fun begin(t: TransferTask) {
        t.useSocket = false
        t.lostAt = 0
        t.attempts = 0
        t.autoResume = false
        t.note = ""
        t.phase = Phase.Connecting
        t.deadline = now + 18000
        if (t.outgoing) negotiate(t) else { save(t); render() }
    }

    private fun resumeTask(t: TransferTask) {
        if (t.phase.terminal || t.phase == Phase.Invite) return
        t.disconnect()
        t.useSocket = false
        t.lostAt = 0
        t.attempts = 0
        t.autoResume = false
        t.note = ""
        t.phase = Phase.Connecting
        t.deadline = now + 18000
        save(t)
        if (!t.local) tell(t, "credentials")
        tell(t, "resume")
        if (t.outgoing) negotiate(t) else render()
    }

    private fun retry(t: TransferTask) {
        if (!t.phase.busy) return
        t.disconnect()
        if (t.lostAt == 0L) t.lostAt = now
        if (now - t.lostAt >= 180000) {
            tell(t, "pause")
            pause(t, "长时间未连接，点击继续或等待网络恢复后自动重试", auto = true)
            return
        }
        t.phase = Phase.Retry
        t.autoResume = false
        t.retryAt = now + minOf(15000L, 1000L shl minOf(t.attempts++, 4))
        if (!t.local) tell(t, "credentials")
        render()
    }

    private fun negotiate(t: TransferTask, offer: JSONObject? = null, relay: Boolean = t.attempts > 0) {
        t.disconnect()
        t.phase = Phase.Connecting
        t.deadline = now + if (relay) 18000 else 10000
        if (offer == null) t.round++
        val round = t.round
        val turn = t.ice.objects().any { it.optString("urls").contains("turn:") || it.optString("urls").contains("turns:") }
        val canRelay = !t.local && wsRelay && t.peer?.optBoolean("relay") == true
        val fallback = if (offer != null) offer.optString("transport") == "wss"
            else t.useSocket || t.attempts >= (if (turn) 2 else 1)
        if (canRelay && fallback) {
            t.useSocket = true
            t.route = "正在连接加密中转"
            save(t)
            render()
            try {
                val nonce = offer?.getString("nonce") ?: uuid()
                val key = network.crypto.shared(t.peer!!.getString("key"))
                t.tunnel = RelayChannel(t.id, round, nonce, t.outgoing, key, network::sendFrame)
                if (offer == null) {
                    val sdp = obj("type" to "offer", "transport" to "wss", "nonce" to nonce)
                    val signal = obj("sdp" to sdp, "round" to round)
                    if (!tell(t, "signal", TransferCrypto.seal(key, signal, "signal:" + t.id))) throw LinkClosed()
                } else {
                    markTunnelOpen(t)
                    t.ready(storage)
                }
            } catch (_: LinkClosed) { retry(t) }
            catch (e: Exception) { tell(t, "cancel"); end(t, Phase.Failed, e.message.orEmpty()) }
            return
        }
        if (fallback && offer?.optString("transport") == "wss") {
            tell(t, "pause")
            pause(t, "无法使用加密中转，请检查网络并更新两端")
            return
        }
        t.route = when {
            t.local -> "连接附近设备"
            relay && turn -> "尝试 TURN 中转"
            relay && !canRelay -> "直连失败 · 请检查网络或更新两端"
            else -> "正在尝试直连"
        }
        save(t)
        render()
        val servers = when { t.local -> JSONArray(); relay -> t.ice; else -> ice }
        val connection = TransferConnection(scope,
            onSdp = { description ->
                val key = network.crypto.shared(t.peer!!.getString("key"))
                val signal = obj("sdp" to description, "round" to round, "relay" to relay)
                if (!tell(t, "signal", TransferCrypto.seal(key, signal, "signal:" + t.id))) retry(t)
            },
            onOpen = {
                t.phase = Phase.Moving
                t.deadline = now + 30000
                t.attempts = 0
                t.lostAt = 0L
                t.route = if (t.local) "局域网直连" else "P2P"
                t.ready(storage)
                render()
            },
            onRoute = { t.route = it; render() },
            onLost = { retry(t) },
            onError = { e ->
                if (e is LinkClosed) retry(t)
                else {
                    tell(t, "cancel")
                    end(t, Phase.Failed, e.message ?: "传输异常")
                }
            },
            onFrame = { bytes, binary -> frame(t, bytes, binary) },
        )
        t.connection = connection
        try { connection.start(app.appContext, servers, offer) }
        catch (e: Exception) { retry(t) }
    }

    private fun markTunnelOpen(t: TransferTask) {
        t.phase = Phase.Moving
        t.route = "加密中转 · WebSocket"
        t.deadline = now + 30000
        t.lostAt = 0
        t.attempts = 0
        render()
    }

    private fun packet(id: String, data: ByteArray) {
        val task = tasks[id] ?: return
        try {
            task.tunnel?.receive(data) { bytes, binary ->
                if (task.phase == Phase.Connecting) markTunnelOpen(task)
                frame(task, bytes, binary)
            }
        } catch (_: LinkClosed) { retry(task) }
        catch (e: Exception) {
            tell(task, "cancel")
            end(task, Phase.Failed, e.message ?: "中转数据校验失败")
        }
    }

    private fun frame(t: TransferTask, bytes: ByteArray, binary: Boolean) {
        t.deadline = now + 30000
        if (binary) {
            t.receive(bytes, storage) { save(t) }
        } else {
            require(bytes.size <= 1024)
            val message = JSONObject(bytes.decodeToString())
            when (message.getString("op")) {
                "checking" -> return
                "pause" -> return pause(t)
                "cancel" -> return end(t, Phase.Cancel)
                "ack" -> t.acknowledge(message, storage)
                "block" -> t.startBlock(message)
                "end" -> t.finishFile(message, storage) { if (t.index < t.files.size) save(t) }
                else -> error("未知传输指令")
            }
        }
        if (t.index == t.files.size) {
            if (!t.outgoing) tell(t, "done")
            end(t, Phase.Done)
        } else if (t.sample()) {
            if (t.outgoing) save(t)
            render()
        }
    }
}
