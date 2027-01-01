package studio.rollport

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import studio.rollport.ui.RollApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), RollActions {
    private val activityScope = MainScope()
    private val model get() = (application as RollApplication).connection
    override val preferences get() = model.options
    private val notifyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val usb by lazy { getSystemService(UsbManager::class.java) }
    private val permissionAction get() = "$packageName.USB_PERMISSION"
    private val blePermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (model.state.value.link == Link.BLE) {
            if (hasBleAccess()) model.scan() else model.error("需要附近设备权限才能检测蓝牙机身")
        }
    }

    private val usbEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val state = model.state.value
            if (state.link != Link.USB) return
            when (intent.action) {
                permissionAction -> {
                    if (state.phase != Phase.CONNECTING || !model.awaitingUsb) return
                    // An immutable permission PendingIntent need not contain EXTRA_DEVICE.
                    // Recheck the exact device we asked for, even when another camera is attached.
                    val device = usb.deviceList[model.usbDeviceName]?.takeIf { it.vendorId == 0x04b0 }
                    if (device != null && usb.hasPermission(device)) model.open(device)
                    else model.error("USB 访问未获允许，请重新连接并授权")
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val activeName = model.usbDeviceName ?: return
                    if (state.phase in listOf(Phase.CONNECTING, Phase.READY) && activeName !in usb.deviceList) {
                        model.error("USB 已拔出，请重新连接相机")
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(this, usbEvents, IntentFilter().apply {
            addAction(permissionAction)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        setContent {
            val state by model.state.collectAsState()
            LaunchedEffect(state.phase) {
                if (state.phase == Phase.READY && android.os.Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    val prefs = getSharedPreferences("camera", MODE_PRIVATE)
                    if (!prefs.getBoolean("askedNotifications", false) && !isFinishing) {
                        prefs.edit().putBoolean("askedNotifications", true).apply()
                        notifyPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            val keepAwake = state.progress != null && preferences.keepAwake
            DisposableEffect(keepAwake) {
                val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                if (keepAwake) window.addFlags(flag)
                onDispose { if (keepAwake) window.clearFlags(flag) }
            }
            RollApp(state, this@MainActivity)
        }
        if (savedInstanceState == null) handleAttachment(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAttachment(intent)
    }

    private fun handleAttachment(intent: Intent) {
        if (intent.action != UsbManager.ACTION_USB_DEVICE_ATTACHED ||
            model.state.value.phase in listOf(Phase.CONNECTING, Phase.READY)) return
        val attached = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java) ?: return
        val device = UsbCamera.find(usb, model.state.value.body, attached) ?: return
        if (usb.hasPermission(device)) {
            model.choose(Link.USB)
            model.open(device)
        }
    }

    override fun onStart() {
        super.onStart()
        model.setVisible(true)
    }

    override fun onStop() {
        model.setVisible(false)
        super.onStop()
    }

    override fun onDestroy() {
        activityScope.cancel()
        unregisterReceiver(usbEvents)
        super.onDestroy()
    }

    private fun hasBleAccess() = model.ble.permissions.all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    override fun connect(ip: String) {
        val state = model.state.value
        if (state.phase == Phase.CONNECTING || state.phase == Phase.READY) return
        try {
            when (state.link) {
                Link.WIFI -> model.open(ip = ip)
                Link.BLE -> if (hasBleAccess()) model.scan() else blePermission.launch(model.ble.permissions)
                Link.USB -> {
                    val device = UsbCamera.find(usb, state.body)
                    when {
                        device == null -> model.error("未检测到尼康相机，请检查开机状态、OTG 和数据线")
                        usb.hasPermission(device) -> model.open(device)
                        else -> {
                            model.requestUsb(device)
                            val reply = PendingIntent.getBroadcast(this, 0, Intent(permissionAction).setPackage(packageName),
                                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                            usb.requestPermission(device, reply)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            model.error(e.message ?: "设备暂不可用")
        }
    }

    override val dayCovers get() = model.dayCovers
    override suspend fun cacheSize() = model.cacheSize()
    override fun browse(visible: Boolean, moving: Boolean, month: java.time.YearMonth?) =
        model.browse(visible, moving, month)
    override fun choose(link: Link) = model.choose(link)
    override fun chooseBody(body: ZBody) = model.chooseBody(body)
    override fun chooseWifi(mode: WifiMode) = model.chooseWifi(mode)
    override fun pair(code: String?) = model.pair(code)
    override fun checkBle(name: String) = model.scan(name)
    override fun wifiSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            .onFailure { model.error("请从系统设置打开 Wi-Fi") }
    }
    override fun disconnect() = model.disconnect()
    override fun folderChanged() = model.folderChanged()
    override fun refresh() = model.refresh()
    override fun save(ids: List<Long>, format: DownloadFormat) = model.save(ids, format)
    override fun setLiveMode(mode: LiveMode) = model.setLiveMode(mode)
    override suspend fun planAllNef() = model.planAllNef()
    override fun saveAllNef(plan: NefPlan) = model.saveAllNef(plan)
    override suspend fun prefetch(shot: Shot) = model.prefetch(shot)

    override fun share(shots: List<Shot>) {
        activityScope.launch {
            try {
                openShare(model.prepareShare(shots))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                model.shareFailed(e)
            }
        }
    }

    override suspend fun shareFrames(
        shots: List<Shot>, spec: FrameSpec, info: CaptureInfo,
        picked: android.net.Uri?, onProgress: (Int) -> Unit
    ) = openShare(model.prepareShare(shots, spec, info, picked, onProgress))

    private fun openShare(intent: Intent) {
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
            throw java.io.IOException("请在归片前台打开分享")
        startActivity(intent)
    }

    override fun retryTransfer() = model.retryTransfer()
    override fun discardRetry() = model.discardRetry()
    override fun cancel() = model.cancel()
    override suspend fun thumb(shot: Shot, dense: Boolean, localOnly: Boolean,
                               onCompact: ((android.graphics.Bitmap) -> Unit)?) =
        model.thumb(shot, dense, localOnly, onCompact)
    override suspend fun preview(shot: Shot) = model.preview(shot)
    override suspend fun export(shot: Shot, spec: FrameSpec, info: CaptureInfo, includeRaw: Boolean) =
        model.export(shot, spec, info, includeRaw)
}
