package app.microlab.esp.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager

data class PortInfo(
    val device: UsbDevice,
    val deviceId: Int,
    val key: String,
    val vendorId: Int,
    val productId: Int,
    val serial: String?,
    val label: String,
    val hasPermission: Boolean,
    val isNativeEsp: Boolean,
)

object UsbPorts {
    const val ESPRESSIF_VID = 0x303A
    const val USB_JTAG_SERIAL_PID = 0x1001

    fun serialOf(device: UsbDevice): String? = try {
        device.serialNumber?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: SecurityException) {
        null
    } catch (_: Exception) {
        null
    }

    /**
     * Chave estável da placa. Com permissão USB o serial (derivado do MAC) fica
     * disponível e é usado; sem permissão, usa-se o deviceId temporário.
     */
    fun stableKey(device: UsbDevice): String {
        val serial = serialOf(device)
        return if (serial != null) "sn:$serial" else "usb:${device.deviceId}"
    }

    fun hasCdcAcm(device: UsbDevice): Boolean {
        var comm = false
        var data = false
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_COMM) comm = true
            if (intf.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA) data = true
        }
        return comm && data
    }

    fun isCompatible(device: UsbDevice): Boolean =
        device.vendorId == ESPRESSIF_VID || hasCdcAcm(device)

    fun labelFor(device: UsbDevice): String = when {
        device.vendorId == ESPRESSIF_VID && device.productId == USB_JTAG_SERIAL_PID ->
            "ESP32-C3 USB Serial/JTAG"
        device.vendorId == ESPRESSIF_VID ->
            "Espressif USB %04X:%04X".format(device.vendorId, device.productId)
        else -> "Dispositivo CDC-ACM"
    }

    fun hexId(vid: Int, pid: Int): String = "%04X:%04X".format(vid, pid)

    fun toPortInfo(manager: UsbManager, device: UsbDevice): PortInfo = PortInfo(
        device = device,
        deviceId = device.deviceId,
        key = stableKey(device),
        vendorId = device.vendorId,
        productId = device.productId,
        serial = serialOf(device),
        label = labelFor(device),
        hasPermission = try {
            manager.hasPermission(device)
        } catch (_: Exception) {
            false
        },
        isNativeEsp = device.vendorId == ESPRESSIF_VID,
    )

    fun shortSerial(port: PortInfo): String {
        val serial = port.serial ?: return "sem serial"
        return if (serial.length <= 12) serial else serial.take(6) + "…" + serial.takeLast(4)
    }
}
