package com.rangevault.platform

import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/**
 * Activity-scoped Android host bridge handling native Photo Picker (PickVisualMedia with Google Photos
 * built in), Storage Access Framework CSV/JSON import & export, clipboard image paste, and connectivity.
 */
object AndroidHostBridge {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var appContext: Context? = null

    private var activityRef: WeakReference<ComponentActivity>? = null
    private var photoPickerLauncher: ActivityResultLauncher<PickVisualMediaRequest>? = null
    private var openCsvLauncher: ActivityResultLauncher<Array<String>>? = null
    private var createFileLauncher: ActivityResultLauncher<String>? = null

    private var pendingPhotoCallback: Pair<(CapturedPhotoResult) -> Unit, (String) -> Unit>? = null
    private var pendingCsvCallback: Pair<(String, String) -> Unit, (String) -> Unit>? = null
    private var pendingExportContent: String? = null

    fun currentActivity(): ComponentActivity? = activityRef?.get()
    fun contextOrNull(): Context? = appContext ?: activityRef?.get()?.applicationContext

    fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun registerActivity(activity: ComponentActivity) {
        appContext = activity.applicationContext
        activityRef = WeakReference(activity)

        photoPickerLauncher = activity.registerForActivityResult(
            ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            val callbacks = pendingPhotoCallback
            pendingPhotoCallback = null
            if (uri == null || callbacks == null) return@registerForActivityResult
            val ctx = appContext ?: return@registerForActivityResult
            ioExecutor.execute {
                runCatching { AndroidTargetAnalyzer.processImageUri(ctx, uri) }
                    .onSuccess { res -> runOnMain { callbacks.first(res) } }
                    .onFailure { err ->
                        runOnMain { callbacks.second(err.message ?: "Unable to process target photo.") }
                    }
            }
        }

        openCsvLauncher = activity.registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            val callbacks = pendingCsvCallback
            pendingCsvCallback = null
            if (uri == null || callbacks == null) return@registerForActivityResult
            val ctx = appContext ?: return@registerForActivityResult
            ioExecutor.execute {
                runCatching {
                    val filename = queryDisplayName(ctx, uri) ?: "import.csv"
                    val content = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalStateException("Could not read selected file.")
                    filename to content
                }.onSuccess { (name, text) ->
                    runOnMain { callbacks.first(name, text) }
                }.onFailure { err ->
                    runOnMain { callbacks.second(err.message ?: "Failed to read CSV file.") }
                }
            }
        }

        createFileLauncher = activity.registerForActivityResult(
            ActivityResultContracts.CreateDocument("*/*")
        ) { uri ->
            val content = pendingExportContent
            pendingExportContent = null
            if (uri == null || content == null) return@registerForActivityResult
            val ctx = appContext ?: return@registerForActivityResult
            ioExecutor.execute {
                runCatching {
                    ctx.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(content) }
                }
            }
        }
    }

    fun unregisterActivity(activity: ComponentActivity) {
        if (activityRef?.get() === activity) {
            activityRef = null
            photoPickerLauncher = null
            openCsvLauncher = null
            createFileLauncher = null
        }
    }

    fun launchPhotoPicker(
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        val launcher = photoPickerLauncher
        if (launcher == null) {
            onError("Android Photo Picker is not ready. Please reopen RangeVault.")
            return
        }
        pendingPhotoCallback = onCaptured to onError
        runOnMain {
            runCatching {
                launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }.onFailure { err ->
                pendingPhotoCallback = null
                onError(err.message ?: "Could not open Android Photo Picker.")
            }
        }
    }

    fun pasteImageFromClipboard(
        onCaptured: (CapturedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        val ctx = contextOrNull()
        if (ctx == null) {
            onError("Clipboard unavailable.")
            return
        }
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip
        if (clip == null || clip.itemCount == 0) {
            onError("Clipboard is empty. Copy a target image first, or tap Attach & Analyze Target Photo.")
            return
        }
        val uri = clip.getItemAt(0).uri
        if (uri == null) {
            onError("No image URI in clipboard. Tap Attach & Analyze Target Photo to pick directly from Google Photos.")
            return
        }
        ioExecutor.execute {
            runCatching { AndroidTargetAnalyzer.processImageUri(ctx, uri) }
                .onSuccess { res -> runOnMain { onCaptured(res) } }
                .onFailure { err -> runOnMain { onError(err.message ?: "Could not paste image from clipboard.") } }
        }
    }

    fun launchCsvPicker(
        onLoaded: (String, String) -> Unit,
        onError: (String) -> Unit
    ) {
        val launcher = openCsvLauncher
        if (launcher == null) {
            onError("File picker is not ready.")
            return
        }
        pendingCsvCallback = onLoaded to onError
        runOnMain {
            runCatching {
                launcher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
            }.onFailure { err ->
                pendingCsvCallback = null
                onError(err.message ?: "Could not open file picker.")
            }
        }
    }

    fun launchSaveTextFile(filename: String, content: String) {
        val launcher = createFileLauncher ?: return
        pendingExportContent = content
        runOnMain {
            runCatching { launcher.launch(filename) }
        }
    }

    fun isOnline(): Boolean {
        val ctx = contextOrNull() ?: return true
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun observeOnlineStatus(onChange: (Boolean) -> Unit) {
        val ctx = contextOrNull() ?: return
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    runOnMain { onChange(true) }
                }

                override fun onLost(network: Network) {
                    runOnMain { onChange(isOnline()) }
                }
            })
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }
}
