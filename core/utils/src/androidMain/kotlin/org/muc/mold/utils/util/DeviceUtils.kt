@file:Suppress("unused", "DEPRECATION")

package org.muc.mold.utils.util

import android.Manifest.permission.ACCESS_WIFI_STATE
import android.Manifest.permission.CHANGE_WIFI_STATE
import android.Manifest.permission.INTERNET
import android.Manifest.permission.READ_PHONE_STATE
import android.annotation.SuppressLint
import android.content.Context
import android.content.Context.WIFI_SERVICE
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Base64
import androidx.annotation.RequiresPermission
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.NetworkInterface
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/**
 * <pre>
 * author: Muc
 * blog  : http://Muc.com
 * time  : 2016/8/1
 * desc  : utils about device
 * </pre>
 */
object DeviceUtils {

    // =============================================================================================
    // 基础设备信息
    // =============================================================================================

    val isDeviceRooted: Boolean
        get() {
            val su = "su"
            val locations = arrayOf(
                "/system/bin/", "/system/xbin/", "/sbin/", "/system/sd/xbin/",
                "/system/bin/failsafe/", "/data/local/xbin/", "/data/local/bin/",
                "/data/local/", "/system/sbin/", "/usr/bin/", "/vendor/bin/",
            )
            return locations.any { File(it + su).exists() }
        }

    val isAdbEnabled: Boolean
        get() = Settings.Secure.getInt(
            Utils.app.contentResolver, Settings.Global.ADB_ENABLED, 0
        ) > 0

    val sDKVersionName: String get() = Build.VERSION.RELEASE
    val sDKVersionCode: Int get() = Build.VERSION.SDK_INT

    @get:SuppressLint("HardwareIds")
    val androidID: String
        get() {
            val id: String? = Settings.Secure.getString(
                Utils.app.contentResolver, Settings.Secure.ANDROID_ID
            )
            if ("9774d56d682e549c" == id) return ""
            return id ?: ""
        }

    // =============================================================================================
    // Serial
    // =============================================================================================

    private val serialCache = AtomicReference<String?>(null)

    @RequiresPermission(
        allOf = [READ_PHONE_STATE, "android.permission.READ_PRIVILEGED_PHONE_STATE"]
    )
    @SuppressLint("HardwareIds")
    suspend fun getSerial(): String = serialCache.get() ?: withContext(Dispatchers.IO) {
        serialCache.get() ?: runCatching {
            val id = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Build.getSerial()
            } else {
                Build.SERIAL
            }
            if (id == "unknown") readSerialFromShell() else id
        }.getOrElse {
            if (it is CancellationException) throw it
            readSerialFromShell()
        }.also { serialCache.compareAndSet(null, it) }
    }

    private suspend fun readSerialFromShell(): String =
        ShellUtils.exec("getprop ro.serialno", isDeviceRooted)
            .getOrNull()?.stdout?.trim().orEmpty()

    // =============================================================================================
    // MAC 地址
    // =============================================================================================

    @get:RequiresPermission(allOf = [ACCESS_WIFI_STATE, CHANGE_WIFI_STATE])
    val macAddress: String
        get() {
            val mac = getMacAddress(null)
            if (mac.isNotEmpty()) return mac
            if (!isWifiEnabled) {
                toggleWifiForMac()
                return getMacAddress(null)
            }
            return mac
        }

    @RequiresPermission(CHANGE_WIFI_STATE)
    private fun toggleWifiForMac() {
        setWifiEnabled(true)
        try {
            // 给系统一点时间生效；调用方应在 IO 线程
            Thread.sleep(500)
        } finally {
            setWifiEnabled(false)
        }
    }

    @get:RequiresPermission(ACCESS_WIFI_STATE)
    private val isWifiEnabled: Boolean
        get() {
            val manager = Utils.app.getSystemService(WIFI_SERVICE) as? WifiManager ?: return false
            return manager.isWifiEnabled
        }

    @RequiresPermission(CHANGE_WIFI_STATE)
    private fun setWifiEnabled(enabled: Boolean) {
        val manager = Utils.app.getSystemService(WIFI_SERVICE) as? WifiManager ?: return
        if (enabled == manager.isWifiEnabled) return
        runCatching { manager.setWifiEnabled(enabled) }
    }

    @RequiresPermission(allOf = [ACCESS_WIFI_STATE])
    fun getMacAddress(vararg excepts: String?): String {
        var macAddress = macAddressByNetworkInterface
        if (isAddressNotInExcepts(macAddress, *excepts)) return macAddress
        macAddress = macAddressByInetAddress
        if (isAddressNotInExcepts(macAddress, *excepts)) return macAddress
        macAddress = macAddressByWifiInfo
        if (isAddressNotInExcepts(macAddress, *excepts)) return macAddress
        @Suppress("DEPRECATION")
        macAddress = macAddressByFile
        if (isAddressNotInExcepts(macAddress, *excepts)) return macAddress
        return ""
    }

    private fun isAddressNotInExcepts(address: String?, vararg excepts: String?): Boolean {
        if (address.isNullOrEmpty()) return false
        if ("02:00:00:00:00:00" == address) return false
        if (excepts.isEmpty()) return true
        return excepts.none { it != null && it == address }
    }

    // [FIX] @SuppressLint 移到 @get:，不夹在 lambda 语句中；lambda 以 String? 结尾
    @get:RequiresPermission(ACCESS_WIFI_STATE)
    @get:SuppressLint("HardwareIds")
    private val macAddressByWifiInfo: String
        get() = runCatchingIgnore {
            val wifi = Utils.app.applicationContext
                .getSystemService(WIFI_SERVICE) as? WifiManager
            val mac = wifi?.connectionInfo?.macAddress
            mac?.takeIf { it.isNotEmpty() }
        } ?: "02:00:00:00:00:00"

    // [FIX] 以 var result + break 收敛到 String?，避免 lambda 以 while(Unit) 结尾
    private val macAddressByNetworkInterface: String
        get() = runCatchingIgnore {
            val nis = NetworkInterface.getNetworkInterfaces()
            var result: String? = null
            while (nis.hasMoreElements()) {
                val ni = nis.nextElement() ?: continue
                if (!ni.name.equals("wlan0", true)) continue
                val mac = ni.getHardwareAddress()
                    ?.takeIf { it.isNotEmpty() }
                    ?.toMacString()
                if (mac != null) {
                    result = mac
                    break
                }
            }
            result
        } ?: "02:00:00:00:00:00"

    private val macAddressByInetAddress: String
        get() = runCatchingIgnore {
            inetAddress?.let { NetworkInterface.getByInetAddress(it) }
                ?.getHardwareAddress()
                ?.takeIf { it.isNotEmpty() }
                ?.toMacString()
        } ?: "02:00:00:00:00:00"

    private fun ByteArray.toMacString(): String =
        joinToString(":") { String.format("%02x", it) }

    // [FIX] 用 var found + break@outer 收敛到 InetAddress?，避免 return@ 与非 null 混用
    private val inetAddress: InetAddress?
        get() = runCatchingIgnore {
            val nis = NetworkInterface.getNetworkInterfaces()
            var found: InetAddress? = null
            outer@ while (nis.hasMoreElements()) {
                val ni = nis.nextElement()
                if (!ni.isUp) continue
                val addresses = ni.getInetAddresses()
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (!addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        // 过滤 IPv6（含 ':'）和模拟器地址
                        if (host.indexOf(':') < 0 && host != "10.0.2.15") {
                            found = addr
                            break@outer
                        }
                    }
                }
            }
            found
        }

    @RequiresPermission(ACCESS_WIFI_STATE)
    private suspend fun macAddressByFileSuspend(): String = withContext(Dispatchers.IO) {
        runCatchingIgnore {
            val iface = ShellUtils.exec("getprop wifi.interface", false)
                .getOrNull()?.stdout?.trim().orEmpty()
            if (iface.isEmpty()) {
                null
            } else {
                ShellUtils.exec("cat /sys/class/net/$iface/address", false)
                    .getOrNull()?.stdout?.trim()?.takeIf { it.isNotEmpty() }
            }
        } ?: "02:00:00:00:00:00"
    }

    // 同步版本仅用于无法 suspend 的旧调用点，明确标注阻塞风险
    @Deprecated(
        "Use macAddressByFileSuspend() in coroutine context",
        ReplaceWith("macAddressByFileSuspend()")
    )
    private val macAddressByFile: String
        get() = runBlocking { macAddressByFileSuspend() }

    // =============================================================================================
    // 其他设备属性
    // =============================================================================================

    val manufacturer: String get() = Build.MANUFACTURER
    val model: String get() = Build.MODEL?.trim()?.replace("\\s*", "") ?: ""
    val aBIs: Array<String> get() = Build.SUPPORTED_ABIS

    val isTablet: Boolean
        get() = (Resources.getSystem().configuration.screenLayout and
                Configuration.SCREENLAYOUT_SIZE_MASK) >= Configuration.SCREENLAYOUT_SIZE_LARGE

    val isEmulator: Boolean
        get() {
            val checkProperty =
                Build.FINGERPRINT.startsWith("generic") ||
                        Build.FINGERPRINT.lowercase().contains("vbox") ||
                        Build.FINGERPRINT.lowercase().contains("test-keys") ||
                        Build.MODEL.contains("google_sdk") ||
                        Build.MODEL.contains("Emulator") ||
                        Build.MODEL.contains("Android SDK built for x86") ||
                        Build.MANUFACTURER.contains("Genymotion") ||
                        (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic")) ||
                        "google_sdk" == Build.PRODUCT
            if (checkProperty) return true

            val tm = Utils.app.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            if (tm?.networkOperatorName?.lowercase() == "android") return true

            val intent = Intent(Intent.ACTION_DIAL, "tel:123456".toUri())
            if (intent.resolveActivity(Utils.app.packageManager) == null) return true
            if (isEmulatorByCpu) return true
            return false
        }

    private val isEmulatorByCpu: Boolean
        get() = readCpuInfo().let { it.contains("intel") || it.contains("amd") }

    private fun readCpuInfo(): String = runCatchingIgnore {
        val process = ProcessBuilder("/system/bin/cat", "/proc/cpuinfo").start()
        BufferedReader(InputStreamReader(process.inputStream, "utf-8")).use { reader ->
            reader.readLines().joinToString("")
        }.lowercase()
    } ?: ""

    val isDevelopmentSettingsEnabled: Boolean
        get() = Settings.Global.getInt(
            Utils.app.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0
        ) > 0

    // =============================================================================================
    // 唯一设备 ID（UDID）
    //
    // 存储格式约定：
    //   {prefix}{type}_{22位 URL-Safe Base64}
    //   - prefix 为调用方前缀，约定不含 '_'（生成端会剔除）
    //   - type: 1=MAC, 2=AndroidId, 3=Serial, 9=随机
    //   - 分隔符 '_' 唯一，取 lastIndexOf 解析，兼容任意长度 prefix
    // =============================================================================================

    private val udidMutex = Mutex()

    @Volatile
    private var udid: String? = null

    private const val KEY_UDID = "Udid"
    private const val SEPARATOR = '_'
    private const val TYPE_MAC = '1'
    private const val TYPE_ANDROID_ID = '2'
    private const val TYPE_SERIAL = '3'
    private const val TYPE_RANDOM = '9'
    private const val INVALID_MAC = "02:00:00:00:00:00"
    private const val BASE64_LEN = 22

    @RequiresPermission(
        allOf = [READ_PHONE_STATE, "android.permission.READ_PRIVILEGED_PHONE_STATE"]
    )
    suspend fun getUniqueDeviceId(
        prefix: String = "",
        useCache: Boolean = true,
        useSerial: Boolean = true,
    ): String {
        if (!useCache) return getUniqueDeviceIdReal(prefix, useSerial)

        udid?.let { return it }

        return udidMutex.withLock {
            udid?.let { return@withLock it }

            val cached = Utils.sp.getString(KEY_UDID, null)
            if (!cached.isNullOrEmpty()) {
                udid = cached
                return@withLock cached
            }
            getUniqueDeviceIdReal(prefix, useSerial).also { udid = it }
        }
    }

    @RequiresPermission(
        allOf = [READ_PHONE_STATE, "android.permission.READ_PRIVILEGED_PHONE_STATE"]
    )
    private suspend fun getUniqueDeviceIdReal(
        prefix: String,
        useSerial: Boolean = true,
    ): String {
        val safePrefix = prefix.replace(SEPARATOR.toString(), "")

        val tag: Char = when {
            useSerial -> {
                val serial = safeCall { getSerial() }.orEmpty()
                if (serial.isNotEmpty()) TYPE_SERIAL else findNonSerialTag()
            }
            else -> findNonSerialTag()
        }

        val rawId: String = when (tag) {
            TYPE_SERIAL -> safeCall { getSerial() }.orEmpty()
            TYPE_ANDROID_ID -> androidID
            TYPE_MAC -> macAddress
            else -> ""
        }

        return saveUdid(safePrefix, tag, rawId)
    }

    private suspend fun findNonSerialTag(): Char {
        if (androidID.isNotEmpty()) return TYPE_ANDROID_ID
        val mac = macAddress
        if (mac.isNotEmpty() && mac != INVALID_MAC) return TYPE_MAC
        return TYPE_RANDOM
    }

    /**
     * 判定给定 UDID 是否属于本机。
     */
    @RequiresPermission(
        allOf = [ACCESS_WIFI_STATE, INTERNET, CHANGE_WIFI_STATE, READ_PHONE_STATE]
    )
    suspend fun isSameDevice(uniqueDeviceId: String): Boolean {
        if (uniqueDeviceId.isEmpty()) return false

        // 快速路径：内存 / SP 命中
        if (uniqueDeviceId == udid) return true
        if (uniqueDeviceId == Utils.sp.getString(KEY_UDID, null)) return true

        // 解析 {prefix}{type}_{base64}
        val sepIndex = uniqueDeviceId.lastIndexOf(SEPARATOR)
        if (sepIndex < 1) return false
        if (sepIndex == uniqueDeviceId.lastIndex) return false

        val type = uniqueDeviceId[sepIndex - 1]
        val expectedBase64 = uniqueDeviceId.substring(sepIndex + 1)
        if (expectedBase64.length != BASE64_LEN) return false

        val rawId: String = when (type) {
            TYPE_MAC -> {
                val mac = macAddress
                if (mac.isEmpty() || mac == INVALID_MAC) return false
                mac
            }
            TYPE_ANDROID_ID -> {
                val id = androidID
                if (id.isEmpty()) return false
                id
            }
            TYPE_SERIAL -> {
                val serial = safeCall { getSerial() }.orEmpty()
                if (serial.isEmpty()) return false
                serial
            }
            else -> return false
        }

        return uuidToBase64(rawId) == expectedBase64
    }

    private fun saveUdid(prefix: String, type: Char, rawId: String): String =
        buildUdid(prefix, type, rawId).also {
            udid = it
            Utils.sp.edit { putString(KEY_UDID, it) }
        }

    private fun buildUdid(prefix: String, type: Char, rawId: String): String {
        val base64 = uuidToBase64(rawId)
        return "$prefix$type$SEPARATOR$base64"
    }

    /** rawId 为空时生成随机 UUID，否则基于 rawId 生成确定性 UUID，再编码为 22 位 URL-Safe Base64。 */
    private fun uuidToBase64(rawId: String): String {
        val uuid = if (rawId.isEmpty()) {
            UUID.randomUUID()
        } else {
            UUID.nameUUIDFromBytes(rawId.toByteArray(Charsets.UTF_8))
        }
        return uuid.toBase64Url()
    }

    private fun UUID.toBase64Url(): String {
        val bytes = ByteBuffer.allocate(16)
            .putLong(mostSignificantBits)
            .putLong(leastSignificantBits)
            .array()
        return Base64.encodeToString(
            bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
    }

    // =============================================================================================
    // 工具
    // =============================================================================================

    /** 忽略常规异常，但不吞协程取消。lambda 必须以 T? 结尾。 */
    private inline fun <T> runCatchingIgnore(block: () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }

    /** suspend 版本，捕获 Exception 但不吞 CancellationException。 */
    private suspend inline fun <T> safeCall(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}