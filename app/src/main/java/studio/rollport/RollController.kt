package studio.rollport

import android.app.Application
import android.graphics.Bitmap
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.SystemClock
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.time.LocalTime
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicInteger
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal class RollController(private val app: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val preferences = app.getSharedPreferences("camera", Application.MODE_PRIVATE)
    val state = MutableStateFlow(RollState(
        body = ZBody.recognize(preferences.getString("body", null)) ?: ZBody.Z30
    ))
    val ble = BleFinder(app)
    var awaitingUsb = false
        private set
    var usbDeviceName: String? = null
        private set
    @Volatile private var store = PhotoStore(app)
    private var savedCheck: Job? = null
    private val stamp = DateTimeFormatter.ofPattern("HH:mm:ss")
    private var connecting: Job? = null
    private var answer: CompletableDeferred<String?>? = null
    private var listing: Job? = null
    private var heartbeat: Job? = null
    private var restoring: Job? = null
    private val readyToRead = MutableStateFlow(false)
    @Volatile private var inFront = false
    @Volatile private var reportedBackground = false
    @Volatile private var foregroundService = false
    private var requestingService = false
    private var currentAp: CameraHotspot? = null
    private var ignoredAp: android.net.Network? = null
    private var autoJoin: Job? = null
    private val observer = HotspotObserver(app) { candidate ->
        currentAp = candidate
        autoJoin?.cancel()
        if (candidate != null && candidate.network != ignoredAp) {
            autoJoin = appScope.launch {
                delay(850L)
                if (inFront && active == null && connecting?.isActive != true &&
                    state.value.phase in listOf(Phase.IDLE, Phase.ERROR) && !awaitingUsb &&
                    state.value.link != Link.BLE && state.value.wifiMode != WifiMode.STA) {
                    open(automatic = candidate)
                }
            }
        }
    }
    private var transfer: Job? = null
    private var dismissResult: Job? = null
    @Volatile private var active: Session? = null
    private val disk = AlbumCache(app)

    // The UI may load multiple visible thumbnails, but PTP has one command stream.
    private inner class Session(val camera: Camera) {
        val io = Mutex()
        val requested = AtomicInteger()
        // Dense grids can show over 100 shots. Don't queue every thumbnail ahead of a save.
        val thumbnailSlots = Semaphore(2)
        val missingPreviewSlot = Semaphore(1)
        val decodeSlots = Semaphore(3)
        val readers = ConcurrentHashMap<Int, Mutex>()
        val unverified = mutableSetOf<Int>()
        var reusedCatalogue: Map<Int, Photo?> = emptyMap()

        // Before staging or saving an original, confirm the precise cached object under the PTP lock.
        fun verify(photo: Photo) {
            val handle = photo.id.toInt()
            if (handle !in unverified) return
            val actual = try {
                if (camera is PtpIp) camera.info(handle, photo, reusedCatalogue[handle xor 0x20000000])
                else camera.info(handle)
            } catch (e: CameraResponse) {
                if (e.code == 0x2009) null else throw e
            }
            if (actual != photo) {
                disk.update(camera.identity, setOf(handle), emptyMap())
                throw IOException("存储卡内容已变化，请刷新相册后重试")
            }
            unverified.remove(handle)
        }
        val firstThumb = java.util.concurrent.atomic.AtomicBoolean(true)
        val firstPortrait = java.util.concurrent.atomic.AtomicBoolean(true)
        val files = Photos(app.cacheDir)
        fun close() {
            CoroutineScope(Dispatchers.IO).launch {
                if (camera is PtpIp) camera.close()
                io.withLock {
                    if (camera !is PtpIp) camera.close()
                    files.clear()
                }
            }
        }
    }

    init {
        // A process may be killed without a final disconnect. Only discard our own abandoned
        // staging files from earlier processes, never an active preview or an exported photo.
        val started = System.currentTimeMillis()
        appScope.launch(Dispatchers.IO) {
            val staged = Regex("""view[0-9]+\.jpg""")
            app.cacheDir.listFiles()?.filter { staged.matches(it.name) && it.isFile && it.lastModified() < started }
                ?.forEach { it.delete() }
        }
    }

    private fun log(text: String) {
        val line = LocalTime.now().format(stamp) + "  " + text.take(170)
        state.update { it.copy(diagnostics = (it.diagnostics + line).takeLast(50)) }
    }

    private fun release() {
        autoJoin?.cancel()
        if (foregroundService || requestingService) CameraLinkService.stop(app)
        requestingService = false
        foregroundService = false
        savedCheck?.cancel()
        awaitingUsb = false
        usbDeviceName = null
        connecting?.cancel()
        answer?.cancel()
        answer = null
        listing?.cancel()
        warming?.cancel()
        dayCovers.value = emptyMap()
        browsing = false
        heartbeat?.cancel()
        restoring?.cancel()
        readyToRead.value = inFront
        transfer?.cancel()
        dismissResult?.cancel()
        active?.close()
        active = null
    }

    fun disconnect() {
        ignoredAp = currentAp?.network
        reset()
    }

    fun serviceActive(online: Boolean) {
        requestingService = false
        if (foregroundService == online) return
        foregroundService = online
        if (online && active != null) {
            readyToRead.value = true
            log("已开启后台相机连接")
        } else if (!inFront) readyToRead.value = false
    }

    fun serviceFailed() {
        requestingService = false
        log("系统未允许后台相机连接，返回后将重新检查")
    }

    private fun keepConnected() {
        if (!inFront || active == null || foregroundService || requestingService) return
        requestingService = true
        try { CameraLinkService.start(app) } catch (_: RuntimeException) { serviceFailed() }
    }

    fun choose(link: Link) {
        if (state.value.link != link) reset(link)
    }

    fun chooseBody(body: ZBody) {
        val view = state.value
        if (view.phase == Phase.CONNECTING || view.phase == Phase.READY || view.body == body) return
        preferences.edit().putString("body", body.name).apply()
        state.update { it.copy(body = body, camera = body.displayName) }
    }

    fun chooseWifi(mode: WifiMode) {
        if (state.value.link != Link.WIFI || state.value.wifiMode == mode) return
        reset()
        state.update { it.copy(wifiMode = mode) }
    }

    fun pair(code: String?) { answer?.complete(code) }

    private suspend fun askCode(request: PairRequest): String = withContext(Dispatchers.Main) {
        ensureActive()
        val response = CompletableDeferred<String?>()
        answer = response
        state.update { it.copy(pairing = request) }
        try {
            withTimeoutOrNull(90_000L) { response.await() } ?: throw IOException("配对已取消或超时，请重新连接")
        } finally {
            if (answer === response) {
                answer = null
                state.update { it.copy(pairing = null) }
            }
        }
    }

    fun reset(link: Link = state.value.link) {
        release()
        state.update { RollState(link = link, wifiMode = it.wifiMode, body = it.body,
            session = it.session + 1, diagnostics = it.diagnostics) }
    }

    fun error(reason: String) {
        reset()
        log(reason)
        state.update { it.copy(phase = Phase.ERROR, message = reason) }
    }

    private fun reason(e: Exception): String = when (e) {
        is EOFException, is SocketException -> "相机连接已断开，请重新连接"
        is SocketTimeoutException -> "相机响应超时，请检查 Wi-Fi 和机身待机状态"
        is SecurityException -> "未获得设备访问权限，请重新授权"
        else -> if (e.message == "Stream closed.") "相机连接已断开，请重新连接"
            else e.message?.take(120) ?: "读取失败，请检查连接和存储卡"
    }

    fun requestUsb(device: UsbDevice) {
        usbDeviceName = device.deviceName
        awaitingUsb = true
        state.update { it.copy(phase = Phase.CONNECTING, message = "请在系统弹窗中允许访问相机") }
    }

    fun scan(name: String? = null) {
        if (state.value.link != Link.BLE || connecting?.isActive == true) return
        val token = state.value.session
        state.update {
            it.copy(phase = Phase.CONNECTING, nearby = if (name == null) emptyList() else it.nearby,
                message = if (name == null) "" else "正在连接 $name")
        }
        connecting = appScope.launch {
            try {
                val message = if (name == null) {
                    ble.scan { names ->
                        state.update { if (it.session == token) it.copy(nearby = names) else it }
                    }
                    if (state.value.nearby.isEmpty()) "未发现相机，请在机身打开「配对 (Bluetooth)」" else ""
                } else {
                    ble.check(name)
                    "蓝牙连接检测通过，已释放连接。可切换至 Wi-Fi 或 USB 传原图"
                }
                ensureActive()
                log(message.ifBlank { "发现 ${state.value.nearby.size} 台设备" })
                state.update { it.copy(phase = Phase.IDLE, message = message) }
            } catch (e: Exception) {
                if (isActive) error(reason(e))
            }
        }
    }

    fun open(usb: UsbDevice? = null, ip: String = "", automatic: CameraHotspot? = null) {
        if (automatic == null) {
            reset()
            usbDeviceName = usb?.deviceName
        }
        val token = state.value.session
        val mode = if (automatic == null) state.value.wifiMode else WifiMode.AP
        if (automatic == null) {
            log(if (state.value.link == Link.WIFI) "连接 Wi-Fi · $mode" else "连接 ${state.value.link.name}")
            state.update { it.copy(phase = Phase.CONNECTING) }
        }
        connecting = appScope.launch(Dispatchers.IO) {
            var created: Session? = null
            var adopted = false
            try {
                val camera = if (usb != null) UsbCamera.open(app.getSystemService(UsbManager::class.java), usb)
                else WifiCamera.open(app, ip, mode, ::askCode, automatic) { line ->
                    if (automatic == null && state.value.session == token) {
                        log(line)
                        if (line.startsWith("已提交配对")) state.update {
                            if (it.session == token) it.copy(message = line) else it
                        }
                    }
                }
                val current = Session(camera)
                created = current
                withContext(Dispatchers.Main) {
                    ensureActive()
                    if (state.value.session != token || automatic != null &&
                        (!inFront || automatic != currentAp || active != null || state.value.phase == Phase.CONNECTING)) {
                        return@withContext
                    }
                    active = current
                    adopted = true
                    if (automatic != null) {
                        state.update { RollState(link = Link.WIFI, body = it.body,
                            session = it.session + 1, diagnostics = it.diagnostics) }
                        log("识别到相机热点，自动进入相册")
                    }
                    log("已连接 ${camera.model}")
                    val detected = ZBody.recognize(camera.model)
                    if (detected != null && detected != state.value.body) {
                        preferences.edit().putString("body", detected.name).apply()
                    }
                    state.update { it.copy(phase = Phase.READY, camera = camera.model,
                        body = detected ?: it.body, message = "") }
                    keepConnected()
                    refresh()
                    if (camera is PtpIp) startHeartbeat(current, camera)
                }
            } catch (e: Exception) {
                if (isActive && automatic == null) withContext(Dispatchers.Main) {
                    if (state.value.session == token) error(reason(e))
                }
            } finally {
                if (!adopted) created?.close()
            }
        }
    }

    private fun startHeartbeat(session: Session, camera: PtpIp) {
        heartbeat = appScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(15_000)
                if (!readyToRead.value || !session.io.tryLock()) continue
                try {
                    camera.keepAlive()
                    if (!inFront && foregroundService && !reportedBackground) {
                        reportedBackground = true
                        log("后台连接正常 · ${camera.model}")
                    }
                } catch (e: IOException) {
                    if (isActive && camera.isClosed) withContext(Dispatchers.Main) {
                        if (active === session) restore(session, camera)
                    }
                } finally {
                    session.io.unlock()
                }
            }
        }
    }

    fun folderChanged() {
        savedCheck?.cancel()
        val destination = PhotoStore(app)
        store = destination
        state.update { it.copy(saved = emptySet()) }
        active?.let { checkSaved(it, destination) }
    }

    private fun checkSaved(current: Session, destination: PhotoStore) {
        savedCheck?.cancel()
        val snapshot = state.value
        savedCheck = appScope.launch(Dispatchers.IO) {
            val existing = mutableSetOf<Long>()
            for (shot in snapshot.shots) {
                ensureActive()
                for (photo in shot.files(DownloadFormat.BOTH)) {
                    if (destination.saved(current.camera.identity, photo)) existing.add(photo.id)
                }
            }
            state.update { if (it.session == snapshot.session && store === destination)
                it.copy(saved = it.saved + existing) else it }
        }
    }

    fun refresh() {
        val current = active ?: return
        if (listing?.isActive == true || transfer?.isActive == true) return
        val session = state.value.session
        val camera = current.camera
        val identity = camera.identity
        val started = SystemClock.elapsedRealtime()
        savedCheck?.cancel()
        warming?.cancel()
        state.update { it.copy(listing = true, message = "") }
        listing = appScope.launch(Dispatchers.IO) {
            val checkpoint = linkedMapOf<Int, Photo?>()
            try {
                val previous = disk.catalogue(identity, camera is PtpIp)
                val ids = current.io.withLock { camera.handles() }
                suspend fun read(id: Int): Photo? {
                    if (!readyToRead.value) readyToRead.first { it }
                    return current.io.withLock {
                        try {
                            if (camera is PtpIp) camera.info(id, previous[id], previous[id xor 0x20000000])
                            else camera.info(id)
                        } catch (e: CameraResponse) {
                            if (e.code == 0x2009) null else throw e
                        }
                    }
                }
                val delta = reconcileAlbum(ids, previous, ::read)
                ensureActive()
                current.io.withLock {
                    current.unverified.clear()
                    current.reusedCatalogue = if (camera is PtpIp) delta.reused else emptyMap()
                    current.unverified.addAll(delta.reused.keys)
                    current.unverified.removeAll(delta.checked.keys)
                    if (delta.removed.isNotEmpty()) current.files.clear()
                }
                val album = ShotIndex()
                delta.reused.values.forEach { if (it != null) album.add(it) }
                val cached = album.snapshot()
                state.update { if (it.session == session) it.copy(shots = cached,
                    saved = it.saved.filterTo(mutableSetOf()) { id -> id.toInt() in delta.reused }) else it }
                if (delta.removed.isNotEmpty() && current === active) dayCovers.value = emptyMap()
                disk.update(identity, delta.removed, emptyMap())
                log("目录缓存 · 复用 ${delta.reused.size} · 待读 ${delta.pending.size} · 抽查 ${delta.checked.size}")
                withContext(Dispatchers.Main) {
                    if (current === active && cached.isNotEmpty()) checkSaved(current, store)
                }
                // On a large first import, give new shooting days a cover while the catalogue
                // is still arriving. Only use idle checkpoints, never hold up a visible tile.
                val seeded = HashSet<LocalDate>()
                val upcoming = ArrayDeque<Shot>()
                // Publish each resolved photo immediately. Only disk transactions are batched.
                for (handle in delta.pending) {
                    ensureActive()
                    val photo = if (handle in delta.checked) delta.checked[handle] else read(handle)
                    ensureActive()
                    checkpoint[handle] = photo
                    if (photo != null) {
                        album.add(photo)
                        val shots = album.snapshot()
                        state.update { if (it.session == session) it.copy(shots = shots) else it }
                        if (!photo.raw && delta.pending.size > 32) {
                            val seed = Shot(photo.id, photo)
                            if (seed.date != null && seeded.add(seed.date)) upcoming.addLast(seed)
                        }
                        val destination = store
                        if (destination.saved(identity, photo)) state.update {
                            if (it.session == session && destination === store) it.copy(saved = it.saved + photo.id) else it
                        }
                    }
                    if (checkpoint.size >= 32) {
                        disk.update(identity, emptySet(), checkpoint)
                        checkpoint.clear()
                        if (!current.firstThumb.get() && upcoming.isNotEmpty() && idle(current)) {
                            try {
                                warmOne(current, upcoming.removeFirst(), waitForIdle = false)
                            } catch (e: IOException) {
                                if (camera is PtpIp && camera.isClosed) throw e
                            }
                        }
                    }
                }
                disk.update(identity, emptySet(), checkpoint)
                checkpoint.clear()
                withContext(Dispatchers.Main) {
                    if (active !== current) return@withContext
                    state.update { it.copy(listing = false) }
                    val shots = state.value.shots
                    val ms = SystemClock.elapsedRealtime() - started
                    log("读取完成 · ${shots.size} 张，其中 ${shots.count { it.paired }} 组双格式 · ${ms} ms")
                    if (camera is PtpIp && state.value.wifiMode == WifiMode.STA) {
                        log("STA 目录 · 无日期 ${shots.count { it.date == null }} · 本地匹配 ${shots.count { !it.cover.staAlias }}")
                        if (shots.any { it.cover.raw }) {
                            val byHandle = shots.map { it.cover }.associateBy { it.id }
                            val raw = byHandle.values.filter { it.raw }
                            val joint = raw.count { byHandle[it.id xor 0x20000000L]?.raw == false }
                            log("STA 配对检查 · 单独 NEF ${raw.size} · 同编号 JPG $joint · 兼容名称 ${raw.count { it.staAlias }}")
                        }
                    }
                    startWarmup(current, shots)
                }
            } catch (e: Exception) {
                if (isActive) withContext(Dispatchers.Main) {
                    if (current !== active) return@withContext
                    if (e is CameraResponse && e.code == 0x200f && camera is PtpIp &&
                        state.value.wifiMode == WifiMode.STA && !camera.isClosed) {
                        log("STA 读卡限制 · ${e.message}")
                        state.update { it.copy(listing = false, message =
                            "已连接，但机身未开放整卡浏览。可切换至「连接至智能设备」使用相机热点。") }
                    } else if (camera is PtpIp && camera.isClosed) {
                        restore(current, camera)
                    } else error(reason(e))
                }
            } finally {
                // A deliberate disconnect keeps the work done since the last checkpoint.
                disk.update(identity, emptySet(), checkpoint)
            }
        }
    }

    // Android can dispose of both PTP/IP sockets while an activity is stopped. Keep the
    // visible album, scroll anchor and selection, then reconcile handles before warming again.
    fun setVisible(visible: Boolean) {
        inFront = visible
        if (!visible) {
            reportedBackground = false
            observer.stop()
            autoJoin?.cancel()
            readyToRead.value = foregroundService && restoring?.isActive != true
            return
        }
        observer.start()
        keepConnected()
        val previous = active
        val remote = previous?.camera as? PtpIp
        if (remote == null || transfer?.isActive == true) {
            readyToRead.value = true
            return
        }
        restore(previous, remote)
    }

    // A short hotspot interruption should not discard the album, selection or scroll position.
    // The transport reopens the same endpoint only and verifies the camera identity before use.
    private fun restore(previous: Session, remote: PtpIp) {
        if (restoring?.isActive == true) return
        if (active !== previous || transfer?.isActive == true) return
        readyToRead.value = false
        restoring = appScope.launch {
            var fresh: PtpIp? = null
            try {
                withContext(Dispatchers.IO) {
                    previous.io.withLock {
                        fresh = remote.recoverConnection {
                            if (active === previous) {
                                log("连接中断 · 正在重新连接原相机")
                                state.update { it.copy(message = "正在恢复相机连接…") }
                            }
                        }
                    }
                }
                val next = fresh ?: return@launch
                if (active !== previous) return@launch
                listing?.cancel()
                listing?.join()
                ensureActive()
                warming?.cancel()
                heartbeat?.cancel()
                previous.close()
                val resumed = Session(next)
                state.value.shots.forEach { shot ->
                    resumed.unverified.add(shot.cover.id.toInt())
                    shot.companionRaw?.let { resumed.unverified.add(it.id.toInt()) }
                }
                active = resumed
                fresh = null
                log("已恢复相机连接 · 正在核对存储卡")
                refresh()
                startHeartbeat(resumed, next)
            } catch (e: Exception) {
                if (isActive && active === previous) error(reason(e))
            } finally {
                fresh?.let { unused -> CoroutineScope(Dispatchers.IO).launch { unused.close() } }
                if (isActive) readyToRead.value = inFront || foregroundService
            }
        }
    }

    // The screen holds only decoded, visible tiles. The session owns one low-priority reader.
    // It never joins the PTP queue ahead of a new viewport, an open photo or a download.
    val dayCovers = MutableStateFlow<Map<LocalDate, List<Shot>>>(emptyMap())
    @Volatile private var browsing = false
    @Volatile private var scrolling = false
    @Volatile private var visibleMonth: YearMonth? = null
    @Volatile private var settleUntil = 0L
    private var warming: Job? = null

    fun browse(visible: Boolean, moving: Boolean, month: YearMonth?) {
        browsing = visible
        scrolling = moving
        visibleMonth = month
        settleUntil = SystemClock.elapsedRealtime() + 180L
    }

    private fun idle(current: Session): Boolean =
        active === current && readyToRead.value && browsing && !scrolling &&
            current.requested.get() == 0 && state.value.progress == null &&
            SystemClock.elapsedRealtime() >= settleUntil

    private suspend fun decodeThumb(
        current: Session, shot: Shot, bytes: ByteArray, dense: Boolean, sourceHint: Int? = null
    ): AlbumCache.Tile? {
        val image = Photos.decode(bytes, if (dense) 384 else 960) ?: return null
        val tagged = sourceOrientation(bytes)
        val original = current.camera.knownOrientation(shot.cover.id.toInt()) ?: sourceHint
            ?: tagged?.takeIf { it != 1 }
            ?: if (image.width >= image.height) {
                current.io.withLock { current.files.originalOrientation(current.camera, shot) }
            } else null
        val angle = previewOrientation(image.width, image.height, tagged, original)
        return AlbumCache.Tile(Photos.rotate(image, angle), dense, original)
    }

    private suspend fun warmOne(current: Session, shot: Shot, waitForIdle: Boolean = true): ByteArray? {
        val identity = current.camera.identity
        val photo = shot.cover
        val handle = photo.id.toInt()
        val reader = current.readers.computeIfAbsent(handle) { Mutex() }
        while (active === current) {
            currentCoroutineContext().ensureActive()
            if (!idle(current) || !reader.tryLock()) {
                if (!waitForIdle) return null
                delay(75)
                continue
            }
            try {
                // A visible request could have persisted this shot while the plan was running.
                disk.signature(identity, photo)?.let { return it }
                if (!disk.hasRoom()) return null
                if (idle(current) && current.io.tryLock()) {
                    val bytes = try {
                        if (idle(current)) current.camera.thumbnail(handle, dense = true) ?: return null
                        else null
                    } finally {
                        current.io.unlock()
                    }
                    if (bytes != null) {
                        currentCoroutineContext().ensureActive()
                        val tile = decodeThumb(current, shot, bytes, dense = true) ?: return null
                        try {
                            return disk.remember(identity, photo, tile, background = true)
                        } finally {
                            tile.bitmap.recycle()
                        }
                    }
                }
            } finally {
                reader.unlock()
            }
            if (!waitForIdle) return null
            delay(40)
        }
        return null
    }

    private suspend fun fillCache(current: Session, shots: List<Shot>) {
        val identity = current.camera.identity
        val inventory = disk.inventory(identity)
        val plan = PreviewPlan(shots)
        var changed = false
        var lastUpdate = 0L
        var cached = 0
        var skipped = 0
        var noRoom = false
        val token = state.value.session

        fun publish(force: Boolean = false) {
            val now = SystemClock.elapsedRealtime()
            if (!force && now - lastUpdate < 100) return
            if (active === current && changed) {
                dayCovers.value = plan.covers.toMap()
                changed = false
            }
            lastUpdate = now
        }

        while (active === current) {
            currentCoroutineContext().ensureActive()
            val shot = plan.next(visibleMonth) ?: break
            val key = shot.cover.cacheKey()
            val present = inventory.containsKey(key)
            var signature = inventory[key]
            if (present) {
                if (signature == null && plan.lookingForCover) {
                    signature = disk.signature(identity, shot.cover)
                }
                cached++
            } else {
                publish()
                if (!noRoom && !disk.hasRoom()) noRoom = true
                if (noRoom) continue
                try {
                    signature = warmOne(current, shot)
                } catch (e: IOException) {
                    if (current.camera is PtpIp && current.camera.isClosed) throw e
                }
                if (signature != null) cached++ else skipped++
            }
            if (signature != null && plan.lookingForCover && plan.offer(shot, signature)) {
                changed = true
                publish()
            }
        }
        currentCoroutineContext().ensureActive()
        publish(force = true)
        if (active === current && state.value.session == token) {
            val detail = when {
                noRoom -> " · 空间不足，已暂停"
                skipped != 0 -> " · ${skipped} 张暂不可用"
                else -> ""
            }
            log("预览缓存 · $cached/${shots.size} 张 · ${cacheSize()}${detail}")
        }
    }

    suspend fun cacheSize(): String = withContext(Dispatchers.IO) {
        String.format(Locale.ROOT, "%.1f MB / 2 GB", disk.bytes() / 1048576.0)
    }

    private fun startWarmup(current: Session, shots: List<Shot>) {
        warming?.cancel()
        warming = appScope.launch(Dispatchers.IO) {
            try {
                fillCache(current, shots)
            } catch (e: Exception) {
                if (isActive) withContext(Dispatchers.Main) {
                    if (active === current && readyToRead.value) {
                        if (current.camera is PtpIp && current.camera.isClosed) restore(current, current.camera)
                        else log("预览缓存暂停 · ${reason(e)}")
                    }
                }
            }
        }
    }

    private suspend fun recoverTile(
        current: Session, photo: Photo, prefix: ByteArray, dense: Boolean
    ): AlbumCache.Tile? {
        // Only visible compositions request this fallback. A fling cancels the delay.
        delay(1050)
        val camera = current.camera as? PtpIp ?: return null
        val handle = photo.id.toInt()
        return current.missingPreviewSlot.withPermit {
            if (!disk.hasTemporarySpace(photo.size)) return@withPermit null
            val tmp = java.io.File.createTempFile("view", ".jpg", app.cacheDir)
            try {
                val complete = tmp.outputStream().use { out ->
                    readMissingPreview(photo, prefix, out) { offset, size ->
                        while (active === current && (!inFront || !browsing || !readyToRead.value || scrolling ||
                                state.value.progress != null || SystemClock.elapsedRealtime() < settleUntil)) {
                            delay(90)
                        }
                        currentCoroutineContext().ensureActive()
                        current.io.withLock {
                            if (active !== current) return@withLock null
                            current.verify(photo)
                            camera.part(handle, offset, size)
                        }
                    }
                }
                if (!complete) return@withPermit null
                currentCoroutineContext().ensureActive()
                val bitmap = Photos.decode(tmp, if (dense) 384 else 960) ?: return@withPermit null
                val angle = camera.knownOrientation(handle) ?: sourceOrientation(prefix)
                AlbumCache.Tile(Photos.rotate(bitmap, angle ?: 1), dense, angle)
            } finally {
                tmp.delete()
            }
        }
    }

    suspend fun thumb(shot: Shot, dense: Boolean, localOnly: Boolean,
                      onCompact: ((Bitmap) -> Unit)?): Bitmap? {
        val current = active ?: return null
        val photo = shot.cover
        val handle = photo.id.toInt()
        val session = state.value.session
        // A NEF can precede its JPEG. Never request its pixels while the pair is still resolving.
        if (!localOnly && photo.raw && state.value.listing) {
            val resolved = state.first { it.session != session || !it.listing }
            if (resolved.session != session ||
                resolved.shots.none { it.id == shot.id && it.cover == photo }) return null
        }
        return media(current, null) {
            val camera = current.camera
            // Do not make a cached cover wait behind an unrelated, slow PTP request.
            val lock = current.readers.computeIfAbsent(handle) { Mutex() }
            lock.withLock {
                val cached = current.decodeSlots.withPermit { disk.thumbnail(camera.identity, photo, dense) }
                if (localOnly && cached == null) return@media null
                val local = if (cached?.legacy == true) {
                    // Old tiles contain rendered pixels, not EXIF. Never rotate a tall tile twice.
                    val known = camera.knownOrientation(handle)
                    val angle = if (known != null || cached.bitmap.height > cached.bitmap.width) known else {
                        if (onCompact != null) withContext(Dispatchers.Main.immediate) { onCompact(cached.bitmap) }
                        if (localOnly) return@media null
                        // Cancel during fast scrolling and keep header requests out of the save queue.
                        delay(100)
                        current.thumbnailSlots.withPermit {
                            current.io.withLock { current.files.originalOrientation(camera, shot) }
                        }
                    }
                    // Mirroring and 180° rotation leave the dimensions unchanged. For those rare
                    // files re-read the camera thumbnail once rather than applying a transform twice.
                    if (angle != null && angle in 2..4) {
                        if (localOnly) {
                            if (onCompact != null) withContext(Dispatchers.Main.immediate) { onCompact(cached.bitmap) }
                            return@media null
                        }
                        cached.copy(sourceAngle = angle)
                    } else disk.orientLegacy(camera.identity, photo, cached, angle)
                } else cached
                val usable = local != null && !local.legacy &&
                    (dense || !local.compact || localOnly || !camera.canUpgradeThumbnail)
                val result = if (usable) checkNotNull(local).bitmap else {
                    if (local != null && onCompact != null) {
                        withContext(Dispatchers.Main.immediate) { onCompact(local.bitmap) }
                    }
                    // Let the viewport settle before upgrading a compact image.
                    delay(if (local != null) 240 else if (dense) 80 else 48)
                    // Limit whole in-flight images (including decode/encode), not just socket reads.
                    var prefix: ByteArray? = null
                    val compact = dense && local?.compact != false
                    fun remember(tile: AlbumCache.Tile) {
                        disk.remember(camera.identity, photo, tile)
                    }
                    val normal = current.thumbnailSlots.withPermit {
                        val bytes = current.io.withLock {
                            camera.visibleThumbnail(photo, compact).also { result ->
                                if (result == null && local == null && camera is PtpIp &&
                                    !photo.raw && photo.size in LARGE_GRID_JPEG) {
                                    prefix = camera.takeMissingPreviewPrefix(handle)
                                }
                            }
                        }
                        bytes?.let { decodeThumb(current, shot, it, compact, local?.sourceAngle) }?.also(::remember)
                    }
                    val tile = normal ?: prefix?.let { recoverTile(current, photo, it, compact) }?.also(::remember)
                        ?: return@media local?.bitmap
                    tile.bitmap
                }
                result.prepareToDraw()
                if (current.firstThumb.getAndSet(false)) {
                    log("相册预览 · ${result.width}×${result.height} · " + if (usable) "本地" else "相机")
                }
                if (result.height > result.width && current.firstPortrait.getAndSet(false)) {
                    log("竖拍预览 · ${result.width}×${result.height}")
                }
                result
            }
        }
    }

    suspend fun preview(shot: Shot): Preview {
        val current = active ?: return Preview(null)
        return media(current, Preview(null)) {
            val owner = currentCoroutineContext().job
            val started = SystemClock.elapsedRealtime()
            val result = current.io.withLock {
                current.verify(shot.cover)
                owner.ensureActive()
                current.files.preview(current.camera, shot) { owner.ensureActive() }
            }
            result.bitmap?.let {
                val kind = if (result.isThumbnail) "预览" else "原图"
                log("单张$kind · ${it.width}×${it.height} · ${SystemClock.elapsedRealtime() - started} ms")
                disk.rememberOpened(current.camera.identity, shot.cover, it)
            }
            result
        }
    }

    suspend fun export(shot: Shot, spec: FrameSpec, info: CaptureInfo, includeRaw: Boolean) {
        val session = active ?: throw IOException("相机已断开")
        val destination = store
        val owner = currentCoroutineContext().job
        try {
            withContext(Dispatchers.IO) {
                val pixels = session.io.withLock {
                    session.verify(shot.cover)
                    val raw = shot.negative
                    if (includeRaw && raw != null && !destination.saved(session.camera.identity, raw)) {
                        if (raw != shot.cover) session.verify(raw)
                        destination.save(session.camera.identity, raw, shot.publication(raw)) { out ->
                            session.files.writeOriginal(session.camera, raw, out) { owner.ensureActive() }
                            owner.ensureActive()
                        }
                        state.update { if (session === active) it.copy(saved = it.saved + raw.id) else it }
                    }
                    session.files.forFrame(session.camera, shot) { owner.ensureActive() }
                }
                // Every image supplies its own Exif. Preview data only fills gaps on the same shot.
                writeFrame(app, pixels, shot.cover.name.substringBeforeLast('.'), spec, pixels.info.withFallback(info), shot)
            }
            log("已保存水印照片")
        } catch (e: IOException) {
            if (active === session && (session.camera as? PtpIp)?.isClosed == true) error(reason(e))
            throw e
        }
    }

    private suspend fun <T> media(current: Session, fallback: T, block: suspend () -> T): T {
        current.requested.incrementAndGet()
        return try {
            if (!readyToRead.value) readyToRead.first { it }
            if (active !== current) fallback else withContext(Dispatchers.IO) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (active === current) {
                if (current.camera is PtpIp && current.camera.isClosed) {
                    withContext(Dispatchers.Main) { restore(current, current.camera) }
                }
                else log("预览 · ${reason(e)}")
            }
            fallback
        } finally {
            current.requested.decrementAndGet()
        }
    }

    fun save(ids: List<Long>, format: DownloadFormat) {
        val current = active ?: return
        if (transfer?.isActive == true) return
        val wanted = ids.toSet()
        val selected = state.value.shots.filter { it.id in wanted }
        val queue = downloadQueue(selected, format)
        if (queue.isEmpty()) return
        val publication = buildMap {
            for (shot in selected) {
                if (!shot.paired) continue
                for (file in shot.files(format)) if (file.staAlias) put(file.id, shot.publication(file))
            }
        }
        dismissResult?.cancel()
        val total = queue.sumOf { it.size }
        val destination = store
        val first = publication[queue.first().id] ?: queue.first()
        state.update { it.copy(progress = Progress(0, queue.size, first.name, 0, total, 0.0), message = "") }
        transfer = appScope.launch(Dispatchers.IO) {
            var complete = 0
            val written = mutableSetOf<Long>()
            var bytes = 0L
            var fromCamera = 0L
            val started = SystemClock.elapsedRealtime()
            val token = state.value.session
            val owner = currentCoroutineContext().job
            var last = 0L
            try {
                current.io.withLock {
                    for (photo in queue) {
                        ensureActive()
                        if (!destination.saved(current.camera.identity, photo)) {
                            current.verify(photo)
                            val cached = current.files.isCached(photo)
                            val published = publication[photo.id] ?: photo
                            destination.save(current.camera.identity, photo, published) { out ->
                                current.files.writeOriginal(current.camera, photo, out) { received ->
                                    owner.ensureActive()
                                    val now = SystemClock.elapsedRealtime()
                                    if (now - last >= 100 || received == photo.size) {
                                        last = now
                                        val speed = (fromCamera + if (cached) 0L else received) * 1000.0 /
                                            (now - started).coerceAtLeast(1) / 1_000_000
                                        state.update {
                                            if (it.session != token) it else it.copy(progress =
                                                Progress(complete, queue.size, published.name, bytes + received, total, speed))
                                        }
                                    }
                                }
                                owner.ensureActive()
                            }
                            written.add(photo.id)
                            if (!cached) fromCamera += photo.size
                        }
                        bytes += photo.size
                        complete++
                        state.update { if (it.session != token) it else it.copy(saved = it.saved + photo.id) }
                    }
                }
                withContext(Dispatchers.Main) {
                    val seconds = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1) / 1000.0
                    val rate = if (fromCamera == 0L) "" else
                        String.format(Locale.US, " · %.1f MB/s", fromCamera / seconds / 1_000_000)
                    val count = selected.count { shot -> shot.files(format).any { it.id in written } }
                    val message = when (count) {
                        0 -> "已在相册"
                        1 -> "已保存"
                        else -> "已保存 $count 张"
                    }
                    showResult(message, "已写入 ${written.size} 个文件，跳过 ${complete - written.size} 个$rate")
                }
            } catch (e: Exception) {
                if (isActive) withContext(Dispatchers.Main) {
                    val message = "已完成 $complete/${queue.size} · ${reason(e)}"
                    if (current.camera is PtpIp && current.camera.isClosed) error(message)
                    else {
                        log(message)
                        state.update { it.copy(progress = null, message = message) }
                    }
                }
            }
        }
    }

    private fun showResult(message: String, detail: String = message) {
        log(detail)
        state.update { it.copy(progress = null, message = message) }
        dismissResult?.cancel()
        dismissResult = appScope.launch {
            delay(1950)
            state.update { if (it.message == message) it.copy(message = "") else it }
        }
    }

    fun cancel() {
        val job = transfer ?: return
        if (!job.isActive) return
        val session = active
        job.cancel()
        state.update { it.copy(message = "正在取消…") }
        appScope.launch {
            job.join()
            if (active === session && transfer === job) {
                if ((session?.camera as? PtpIp)?.isClosed == true) error("已取消传输，请重新连接相机")
                else showResult("已取消，已保存的原片保留")
            }
        }
    }
}
