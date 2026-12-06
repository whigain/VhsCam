package de.benni.vhscam

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.jiangdg.ausbc.utils.CameraUtils

class MainActivity : AppCompatActivity() {

    private val usb by lazy { getSystemService(Context.USB_SERVICE) as UsbManager }
    private lateinit var status: TextView
    private lateinit var btnRec: ImageButton

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION, UsbManager.ACTION_USB_DEVICE_ATTACHED -> checkDevice()
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    if (findCaptureDevice() == null) detachCamera("Converter getrennt – neu einstecken")
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        btnRec = findViewById(R.id.btnRec)

        btnRec.setOnClickListener { cam()?.toggleRecord() ?: setStatus("Keine Quelle verbunden") }
        findViewById<Button>(R.id.btnRes).setOnClickListener { cam()?.chooseResolution() }
        findViewById<Button>(R.id.btnFolder).setOnClickListener {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setType("video/*"))
            }
        }

        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(this, usbReceiver, filter, ContextCompat.RECEIVER_EXPORTED)

        val missing = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            .filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), 1)
        else checkDevice()
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        checkDevice()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        checkDevice()
    }

    override fun onDestroy() {
        unregisterReceiver(usbReceiver)
        super.onDestroy()
    }

    private fun findCaptureDevice(): UsbDevice? =
        usb.deviceList.values.firstOrNull { CameraUtils.isUsbCamera(it) }

    /** Eigene USB-Permission (mutable PendingIntent) – AUSBC 3.2.7 nutzt IMMUTABLE und bekommt
     *  daher ab Android 12 kein Device im Result. Erst mit Permission wird das Fragment gestartet. */
    private fun checkDevice() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            setStatus("Kamera-Berechtigung fehlt"); return
        }
        // Nur Debug-Build: Kamera-Stack ohne Gerät starten (Emulator-Test: am start --ez forceCam true)
        val debuggable = applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (debuggable && intent.getBooleanExtra("testPublish", false)) {
            // Dummy-Datei durch den echten Speicher-Pfad schicken (Emulator-Test)
            val f = java.io.File(getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES), "VHS_TEST.mp4")
            f.writeBytes(ByteArray(1024) { it.toByte() })
            android.util.Log.i("VhsCam", "testPublish ok=" + publishToGallery(this, f) + " privateLeft=" + f.exists())
        }
        if (debuggable && intent.getBooleanExtra("forceCam", false) && cam() == null) {
            supportFragmentManager.beginTransaction().replace(R.id.camContainer, CamFragment(), TAG_CAM).commitAllowingStateLoss()
            return
        }
        val dev = findCaptureDevice() ?: run { setStatus("VHS-Converter einstecken…"); return }
        if (!usb.hasPermission(dev)) {
            setStatus("USB-Zugriff erlauben…")
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(this, 42, Intent(ACTION_USB_PERMISSION).setPackage(packageName), flags)
            usb.requestPermission(dev, pi)
            return
        }
        if (cam() == null) {
            setStatus("Verbinde: ${dev.productName ?: dev.deviceName}")
            supportFragmentManager.beginTransaction()
                .replace(R.id.camContainer, CamFragment(), TAG_CAM)
                .commitAllowingStateLoss()
        }
    }

    private fun detachCamera(msg: String) {
        cam()?.let {
            it.stopRecordingIfActive()
            supportFragmentManager.beginTransaction().remove(it).commitAllowingStateLoss()
        }
        setRecording(false)
        setStatus(msg)
    }

    private fun cam() = supportFragmentManager.findFragmentByTag(TAG_CAM) as? CamFragment

    fun setStatus(text: String?) {
        status.text = text
        status.visibility = if (text.isNullOrEmpty()) TextView.GONE else TextView.VISIBLE
    }

    fun setRecording(rec: Boolean) {
        btnRec.setBackgroundResource(if (rec) R.drawable.rec_active else R.drawable.rec_idle)
    }

    companion object {
        const val ACTION_USB_PERMISSION = "de.benni.vhscam.USB_PERMISSION"
        const val TAG_CAM = "cam"
    }
}
