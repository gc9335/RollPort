package studio.rollport

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.mtp.MtpDevice
import android.mtp.MtpDeviceInfo
import android.os.ParcelFileDescriptor
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal class UsbCamera private constructor(
    private val mtp: MtpDevice,
    private val device: MtpDeviceInfo
) : Camera {
    override val model: String = device.model.ifBlank { "Nikon" }
    override val identity = model + "/" + device.serialNumber.orEmpty()
    private val date = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss").withZone(ZoneId.systemDefault())
    private var partial = device.isOperationSupported(0x101b)
    private val buffer by lazy { ByteArray(2 * 1024 * 1024) }

    companion object {
        fun find(manager: UsbManager, preferred: ZBody, attached: UsbDevice? = null): UsbDevice? =
            manager.deviceList.values
                .filter { it.vendorId == 0x04b0 && (attached == null || it.deviceName == attached.deviceName) }
                .maxByOrNull { device ->
                    val body = ZBody.recognize(device.productName)
                    when {
                        body == preferred -> 3
                        preferred == ZBody.Z30 && device.productId == 0x0452 -> 2
                        body != null -> 1
                        else -> 0
                    }
                }

        fun open(manager: UsbManager, usb: UsbDevice): UsbCamera {
            val connection = manager.openDevice(usb) ?: throw IOException("无法打开 USB，请重新插线并允许访问")
            val mtp = MtpDevice(usb)
            try {
                requireTransfer(mtp.open(connection), "请将相机 USB 设为 MTP/PTP，并退出其他导入应用")
                val info = mtp.deviceInfo ?: throw IOException("无法读取相机信息，请重新连接 USB")
                return UsbCamera(mtp, info)
            } catch (e: Exception) {
                mtp.close()
                connection.close()
                throw e
            }
        }
    }

    override fun handles(): IntArray {
        val storage = mtp.storageIds ?: throw IOException("无法读取存储卡列表")
        val ids = ArrayList<Int>()
        for (slot in storage) {
            if (slot and 0xffff == 0) continue
            val handles = mtp.getObjectHandles(slot, 0, 0)
                ?: throw IOException("无法访问存储卡，请检查相机和数据线")
            if (storage.size == 1) return handles
            handles.forEach { ids.add(it) }
        }
        return ids.toIntArray()
    }

    override fun info(handle: Int): Photo? {
        val data = mtp.getObjectInfo(handle) ?: throw IOException("读取照片信息失败，请检查 USB 连接")
        if (data.format == 0x3001) return null
        val taken = if (data.dateCreated > 0) date.format(Instant.ofEpochMilli(data.dateCreated)) else ""
        return makePhoto(handle, data.name, data.compressedSizeLong,
            data.imagePixWidthLong.toInt(), data.imagePixHeightLong.toInt(), taken, data.storageId, data.parent)
    }

    override fun thumbnail(handle: Int, dense: Boolean): ByteArray? = mtp.getThumbnail(handle)

    override fun part(handle: Int, offset: Long, size: Int): ByteArray? {
        if (!partial) return null
        val bytes = ByteArray(size)
        return try {
            val n = mtp.getPartialObject(handle, offset, size.toLong(), bytes)
            if (n == size.toLong()) bytes else null
        } catch (_: IOException) {
            null
        }
    }

    override fun copy(photo: Photo, output: OutputStream, progress: (Long) -> Unit) {
        val handle = photo.id.toInt()
        var offset = 0L
        while (partial && offset < photo.size) {
            val count = minOf(buffer.size.toLong(), photo.size - offset)
            val read = try {
                mtp.getPartialObject(handle, offset, count, buffer)
            } catch (e: IOException) {
                if (offset != 0L) throw e
                0L
            }
            if (read == 0L && offset == 0L) {
                // Some cameras advertise GetPartialObject but only implement GetObject.
                partial = false
                break
            }
            requireTransfer(read in 1..count, "USB 传输中断，请重连相机")
            output.write(buffer, 0, read.toInt())
            offset += read
            progress(offset)
        }
        if (!partial) {
            requireTransfer(output is FileOutputStream, "保存位置不支持原片导入")
            val file = output as FileOutputStream
            ParcelFileDescriptor.dup(file.fd).use { fd ->
                requireTransfer(mtp.importFile(handle, fd), "相机导入失败，请检查 USB 连接")
            }
            requireTransfer(file.channel.size() == photo.size, "USB 原片长度不符")
            progress(photo.size)
        }
    }

    override fun close() = mtp.close()
}
