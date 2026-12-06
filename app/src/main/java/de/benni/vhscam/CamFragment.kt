package de.benni.vhscam

import android.app.AlertDialog
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import com.jiangdg.ausbc.CameraClient
import com.jiangdg.ausbc.base.CameraFragment
import com.jiangdg.ausbc.callback.ICaptureCallBack
import com.jiangdg.ausbc.camera.CameraUvcStrategy
import com.jiangdg.ausbc.camera.bean.CameraRequest
import com.jiangdg.ausbc.camera.bean.CameraStatus
import com.jiangdg.ausbc.render.env.RotateType
import com.jiangdg.ausbc.utils.bus.BusKey
import com.jiangdg.ausbc.utils.bus.EventBus
import com.jiangdg.ausbc.widget.AspectRatioTextureView
import com.jiangdg.ausbc.widget.IAspectRatio
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class CamFragment : CameraFragment() {

    private var root: ViewGroup? = null
    private var recFile: File? = null
    private var recStart = 0L
    private val ui = Handler(Looper.getMainLooper())
    private var triedFallback = false

    private val main get() = activity as? MainActivity

    override fun getRootView(inflater: LayoutInflater, container: ViewGroup?): View? {
        root = inflater.inflate(R.layout.fragment_cam, container, false) as ViewGroup
        return root
    }

    override fun getCameraView(): IAspectRatio = AspectRatioTextureView(requireContext())
    override fun getCameraViewContainer(): ViewGroup? = root

    override fun getCameraClient(): CameraClient = CameraClient.newBuilder(requireContext())
        .setEnableGLES(true)
        .setRawImage(true)
        .setCameraStrategy(CameraUvcStrategy(requireContext()))
        .setCameraRequest(
            CameraRequest.Builder()
                .setFrontCamera(false)
                .setPreviewWidth(PREF_W)
                .setPreviewHeight(PREF_H)
                .create()
        )
        .setDefaultRotateType(RotateType.ANGLE_0)
        .openDebug(false)
        .build()

    override fun initData() {
        super.initData()
        EventBus.with<CameraStatus>(BusKey.KEY_CAMERA_STATUS).observe(this) { st ->
            when (st.code) {
                CameraStatus.START -> main?.setStatus(null)
                CameraStatus.ERROR_PREVIEW_SIZE -> fallbackResolution()
                CameraStatus.ERROR -> main?.setStatus(
                    if (st.message?.contains("no uvc", true) == true) "Kein USB-Video-Gerät gefunden – Converter einstecken"
                    else "Fehler: ${st.message}"
                )
                else -> {}
            }
        }
    }

    /** Converter kann 640x480 nicht -> erste verfügbare 4:3 / sonst beliebige Auflösung nehmen */
    private fun fallbackResolution() {
        if (triedFallback) return
        triedFallback = true
        val sizes = getAllPreviewSizes() ?: return
        val pick = sizes.firstOrNull { it.width == 720 && it.height == 576 }
            ?: sizes.firstOrNull { it.width == 720 && it.height == 480 }
            ?: sizes.firstOrNull() ?: return
        updateResolution(pick.width, pick.height)
    }

    fun chooseResolution() {
        if (isRecording()) return
        val sizes = getAllPreviewSizes()?.distinct()?.sortedBy { it.width * it.height } ?: return
        if (sizes.isEmpty()) return
        val labels = sizes.map { "${it.width} x ${it.height}" }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle("Auflösung")
            .setItems(labels) { _, i -> updateResolution(sizes[i].width, sizes[i].height) }
            .show()
    }

    fun isRecording() = recFile != null

    fun toggleRecord() = if (isRecording()) stopRecord() else startRecord()

    fun stopRecordingIfActive() { if (isRecording()) stopRecord() }

    private fun startRecord() {
        if (!isCameraOpened()) { toast("Kein Bild vom Converter"); return }
        val dir = requireContext().getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: return
        val name = "VHS_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.GERMANY).format(Date())
        val base = File(dir, name) // AUSBC hängt ".mp4" selbst an
        recFile = File(dir, "$name.mp4")
        recStart = SystemClock.elapsedRealtime()
        captureVideoStart(object : ICaptureCallBack {
            override fun onBegin() {}
            override fun onError(error: String?) { Log.w(TAG, "capture: $error") }
            override fun onComplete(path: String?) {}
        }, base.absolutePath)
        main?.setRecording(true)
        tick()
    }

    private fun tick() {
        if (!isRecording()) return
        val s = (SystemClock.elapsedRealtime() - recStart) / 1000
        main?.setStatus(String.format("● REC  %02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60))
        ui.postDelayed({ tick() }, 500)
    }

    private fun stopRecord() {
        val file = recFile ?: return
        recFile = null
        captureVideoStop()
        main?.setRecording(false)
        main?.setStatus("Speichere…")
        val app = requireContext().applicationContext
        // Muxer schreibt asynchron fertig -> kurz warten, dann in Galerie (Movies/VHS) kopieren
        thread {
            Thread.sleep(1500)
            val ok = file.exists() && file.length() > 0 && publishToGallery(app, file)
            ui.post {
                main?.setStatus(null)
                Toast.makeText(app, if (ok) "Gespeichert: Movies/VHS/${file.name}" else "Speichern fehlgeschlagen", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun toast(t: String) = Toast.makeText(requireContext(), t, Toast.LENGTH_SHORT).show()

    override fun onDestroyView() {
        stopRecordingIfActive()
        ui.removeCallbacksAndMessages(null)
        super.onDestroyView()
    }

    companion object {
        private const val TAG = "VhsCam"
        const val PREF_W = 640
        const val PREF_H = 480
    }
}

/** Fertige Aufnahme nach Movies/VHS (Galerie) kopieren, private Kopie löschen. */
fun publishToGallery(ctx: android.content.Context, file: File): Boolean = runCatching {
    if (Build.VERSION.SDK_INT < 29) {
        val out = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "VHS").apply { mkdirs() }
        file.copyTo(File(out, file.name), overwrite = true)
    } else {
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/VHS")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val r = ctx.contentResolver
        val uri = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv)!!
        r.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
        cv.clear(); cv.put(MediaStore.Video.Media.IS_PENDING, 0)
        r.update(uri, cv, null, null)
    }
    file.delete()
    true
}.getOrElse { Log.e("VhsCam", "publish", it); false }
