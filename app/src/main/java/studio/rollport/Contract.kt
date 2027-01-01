package studio.rollport

import android.graphics.Bitmap
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.time.YearMonth

enum class Link { USB, WIFI, BLE }
enum class WifiMode { AP, STA }
enum class LiveMode { OFF, JPG, BOTH }
data class PairRequest(val model: String, val digits: Int)
enum class Phase { IDLE, CONNECTING, READY, ERROR }

data class Photo(
    val id: Long, val name: String, val size: Long,
    val width: Int, val height: Int, val taken: String,
    val raw: Boolean,
    val storageId: Int = 0,
    val parentId: Int = 0
)
data class Preview(val bitmap: Bitmap?, val info: CaptureInfo = CaptureInfo(), val isThumbnail: Boolean = true)
data class Progress(
    val completed: Int, val total: Int, val current: String,
    val bytes: Long, val totalBytes: Long, val mbps: Double,
    val sharing: Boolean = false
)
data class RollState(
    val link: Link = Link.USB,
    val wifiMode: WifiMode = WifiMode.AP,
    val pairing: PairRequest? = null,
    val phase: Phase = Phase.IDLE,
    val body: ZBody = ZBody.Z30,
    val camera: String = body.displayName,
    val message: String = "",
    val shots: List<Shot> = emptyList(),
    val listing: Boolean = false,
    val catalogueReady: Boolean = false,
    val catalogueBursts: Map<Long, List<Shot>> = emptyMap(),
    val liveMode: LiveMode = LiveMode.OFF,
    val liveStarting: Boolean = false,
    val saved: Set<Long> = emptySet(),
    val progress: Progress? = null,
    val retryCount: Int = 0,
    val nearby: List<String> = emptyList(),
    val diagnostics: List<String> = emptyList(),
    val session: Int = 0
)

@androidx.compose.runtime.Stable
interface RollActions {
    val preferences: RollPreferences
    val dayCovers: StateFlow<Map<LocalDate, List<Shot>>>
    suspend fun cacheSize(): String
    fun browse(visible: Boolean, moving: Boolean, month: YearMonth?)
    fun choose(link: Link)
    fun chooseBody(body: ZBody)
    fun chooseWifi(mode: WifiMode)
    fun pair(code: String?)
    fun checkBle(name: String)
    fun connect(ip: String = "")
    fun wifiSettings()
    fun folderChanged()
    fun disconnect()
    fun refresh()
    fun save(ids: List<Long>, format: DownloadFormat)
    fun setLiveMode(mode: LiveMode)
    suspend fun planAllNef(): NefPlan
    fun saveAllNef(plan: NefPlan)
    fun share(shots: List<Shot>)
    suspend fun shareFrames(
        shots: List<Shot>, spec: FrameSpec, info: CaptureInfo,
        picked: android.net.Uri?, onProgress: (Int) -> Unit
    )
    suspend fun prefetch(shot: Shot)
    fun retryTransfer()
    fun discardRetry()
    fun cancel()
    suspend fun thumb(shot: Shot, dense: Boolean = false, localOnly: Boolean = false,
                      onCompact: ((Bitmap) -> Unit)? = null): Bitmap?
    suspend fun preview(shot: Shot): Preview
    suspend fun export(shot: Shot, spec: FrameSpec, info: CaptureInfo, includeRaw: Boolean)
}
