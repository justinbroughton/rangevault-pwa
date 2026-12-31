package com.rangevault.platform

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.rangevault.domain.RangeLocationUtils
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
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
    private var ammoBoxPickerLauncher: ActivityResultLauncher<PickVisualMediaRequest>? = null
    private var openAmmoPdfLauncher: ActivityResultLauncher<Array<String>>? = null
    private var openCsvLauncher: ActivityResultLauncher<Array<String>>? = null
    private var createFileLauncher: ActivityResultLauncher<String>? = null
    private var permissionsLauncher: ActivityResultLauncher<Array<String>>? = null

    private var pendingPhotoCallback: Pair<(CapturedPhotoResult) -> Unit, (String) -> Unit>? = null
    private var pendingAmmoOcrCallback: Pair<(String) -> Unit, (String) -> Unit>? = null
    private var pendingAmmoPdfCallback: Pair<(String) -> Unit, (String) -> Unit>? = null
    private const val OCR_DIAG_PREFS = "rangevault_ocr_diag"
    private const val OCR_DIAG_KEY = "events"
    private const val OCR_DIAG_MAX = 15

    fun recordScanEvent(event: String) {
        val ctx = contextOrNull()
        val timeFmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
        val line = "${timeFmt.format(java.util.Date())} $event"
        runCatching { android.util.Log.d("RangeVaultOCR", line) }
        if (ctx == null) return
        runCatching {
            val prefs = ctx.getSharedPreferences(OCR_DIAG_PREFS, Context.MODE_PRIVATE)
            val existing = prefs.getString(OCR_DIAG_KEY, "").orEmpty()
                .lines()
                .filter { it.isNotBlank() }
                .toMutableList()
            existing += line
            val trimmed = if (existing.size > OCR_DIAG_MAX) existing.takeLast(OCR_DIAG_MAX) else existing
            prefs.edit().putString(OCR_DIAG_KEY, trimmed.joinToString("\n")).apply()
        }
    }

    fun getScanDiagnostics(): String {
        val ctx = contextOrNull() ?: return ""
        return runCatching {
            ctx.getSharedPreferences(OCR_DIAG_PREFS, Context.MODE_PRIVATE)
                .getString(OCR_DIAG_KEY, "").orEmpty()
        }.getOrDefault("")
    }

    fun clearScanDiagnostics() {
        val ctx = contextOrNull() ?: return
        runCatching {
            ctx.getSharedPreferences(OCR_DIAG_PREFS, Context.MODE_PRIVATE)
                .edit().remove(OCR_DIAG_KEY).apply()
        }
    }
    private var pendingCsvCallback: Pair<(String, String) -> Unit, (String) -> Unit>? = null
    private var pendingExportContent: String? = null
    private var pendingGeofencePermCallback: ((GeofenceStatus) -> Unit)? = null
    private var pendingGpsCallback: Pair<(Double, Double) -> Unit, (String) -> Unit>? = null
    private var pendingMicPermCallback: Pair<() -> Unit, (String) -> Unit>? = null
    @Volatile
    private var pendingOpenSessionId: String? = null
    @Volatile
    private var pendingOpenSessionListener: ((String) -> Unit)? = null
    private val json = Json { ignoreUnknownKeys = true }

    fun currentActivity(): ComponentActivity? = activityRef?.get()
    fun contextOrNull(): Context? = appContext ?: activityRef?.get()?.applicationContext

    fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun postToMain(block: () -> Unit) {
        mainHandler.post(block)
    }

    fun runOnMainDelayed(delayMs: Long, block: () -> Unit) {
        if (delayMs <= 0L) {
            runOnMain(block)
        } else {
            mainHandler.postDelayed(block, delayMs)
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

        ammoBoxPickerLauncher = activity.registerForActivityResult(
            ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            val callbacks = pendingAmmoOcrCallback
            pendingAmmoOcrCallback = null
            if (callbacks == null) {
                recordScanEvent("photo_cb_null uri=${uri != null} scheme=${uri?.scheme ?: "none"}")
                if (uri != null) {
                    runOnMain {
                        android.widget.Toast.makeText(
                            activity,
                            "Scan interrupted by Android. Please tap Photo again.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
                return@registerForActivityResult
            }
            if (uri == null) {
                recordScanEvent("photo_uri_null")
                runOnMain { callbacks.second("") }
                return@registerForActivityResult
            }
            val ctx = appContext ?: run {
                recordScanEvent("photo_ctx_null")
                runOnMain { callbacks.second("Unable to open selected image.") }
                return@registerForActivityResult
            }
            recordScanEvent("photo_start scheme=${uri.scheme ?: "none"}")
            ioExecutor.execute {
                runCatching {
                    val image = InputImage.fromFilePath(ctx, uri)
                    recordScanEvent("photo_loaded ${image.width}x${image.height}")
                    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    recognizer.process(image)
                        .addOnSuccessListener { result ->
                            val text = reconstructOcrRows(result).trim()
                            recognizer.close()
                            if (text.isNotEmpty()) {
                                recordScanEvent("photo_ocr_ok chars=${text.length} lines=${text.lines().size}")
                                runOnMain { callbacks.first(text) }
                            } else {
                                recordScanEvent("photo_ocr_empty")
                                runOnMain { callbacks.second("No readable text found on the ammo box image.") }
                            }
                        }
                        .addOnFailureListener { err ->
                            recognizer.close()
                            val detail = "${err.javaClass.simpleName}: ${err.message.orEmpty().take(80)}"
                            recordScanEvent("photo_ocr_fail $detail")
                            runOnMain { callbacks.second(err.message ?: "Could not read text from image.") }
                        }
                }.onFailure { err ->
                    val detail = "${err.javaClass.simpleName}: ${err.message.orEmpty().take(80)}"
                    recordScanEvent("photo_exc $detail")
                    runOnMain { callbacks.second(err.message ?: "Unable to open selected image.") }
                }
            }
        }

        openAmmoPdfLauncher = activity.registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            val callbacks = pendingAmmoPdfCallback
            pendingAmmoPdfCallback = null
            if (callbacks == null) {
                recordScanEvent("pdf_cb_null uri=${uri != null}")
                if (uri != null) {
                    runOnMain {
                        android.widget.Toast.makeText(
                            activity,
                            "PDF import interrupted by Android. Please try again.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
                return@registerForActivityResult
            }
            if (uri == null) {
                recordScanEvent("pdf_uri_null")
                runOnMain { callbacks.second("") }
                return@registerForActivityResult
            }
            val ctx = appContext ?: run {
                recordScanEvent("pdf_ctx_null")
                runOnMain { callbacks.second("Unable to open selected PDF.") }
                return@registerForActivityResult
            }
            recordScanEvent("pdf_start scheme=${uri.scheme ?: "none"}")
            ioExecutor.execute {
                processPdfDocumentForOcr(ctx, uri, callbacks.first, callbacks.second)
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

        permissionsLauncher = activity.registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { _ ->
            val ctx = appContext ?: return@registerForActivityResult
            val micCb = pendingMicPermCallback
            if (micCb != null) {
                pendingMicPermCallback = null
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    micCb.first()
                } else {
                    micCb.second("Microphone permission was denied. You can still use Par-Time-Only mode.")
                }
            }

            val gpsCb = pendingGpsCallback
            if (gpsCb != null) {
                pendingGpsCallback = null
                if (hasFineLocation(ctx)) {
                    fetchCurrentLocationInternal(ctx, gpsCb.first, gpsCb.second)
                } else {
                    gpsCb.second("Location permission is required to read current GPS coordinates.")
                }
            }

            val geoCb = pendingGeofencePermCallback
            if (geoCb != null) {
                val status = RangeGeofenceManager.getStatus(ctx)
                if (status.hasForegroundPermission && !status.hasBackgroundPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // Android requires foreground location first, then background ("Allow all the time") as a second prompt
                    val bgLauncher = permissionsLauncher
                    if (bgLauncher != null) {
                        pendingGeofencePermCallback = { finalStatus ->
                            RangeGeofenceManager.reregisterFromPrefs(ctx) { synced ->
                                runOnMain { geoCb(synced) }
                            }
                        }
                        runOnMain {
                            runCatching {
                                bgLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                            }.onFailure {
                                pendingGeofencePermCallback = null
                                geoCb(status)
                            }
                        }
                        return@registerForActivityResult
                    }
                }
                pendingGeofencePermCallback = null
                RangeGeofenceManager.reregisterFromPrefs(ctx) { synced ->
                    runOnMain { geoCb(synced) }
                }
            }
        }
    }

    fun unregisterActivity(activity: ComponentActivity) {
        if (activityRef?.get() === activity) {
            activityRef = null
            photoPickerLauncher = null
            ammoBoxPickerLauncher = null
            openAmmoPdfLauncher = null
            openCsvLauncher = null
            createFileLauncher = null
            permissionsLauncher = null
        }
    }

    fun setPendingOpenSessionId(sessionId: String?) {
        if (!sessionId.isNullOrBlank()) {
            pendingOpenSessionId = sessionId
            val listener = pendingOpenSessionListener
            if (listener != null) {
                runOnMain { listener(sessionId) }
            }
        }
    }

    fun observePendingOpenSession(onSessionId: (String) -> Unit) {
        pendingOpenSessionListener = onSessionId
        val existing = pendingOpenSessionId
        if (!existing.isNullOrBlank()) {
            runOnMain { onSessionId(existing) }
        }
    }

    fun consumePendingOpenSessionId(): String? {
        val current = pendingOpenSessionId
        pendingOpenSessionId = null
        return current
    }

    fun ensureMicrophonePermission(onGranted: () -> Unit, onDenied: (String) -> Unit) {
        val ctx = contextOrNull()
        if (ctx == null) {
            onDenied("Microphone unavailable.")
            return
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            onGranted()
            return
        }
        val launcher = permissionsLauncher
        if (launcher == null) {
            onDenied("Unable to request microphone permission right now.")
            return
        }
        pendingMicPermCallback = onGranted to onDenied
        runOnMain {
            runCatching { launcher.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) }
                .onFailure {
                    pendingMicPermCallback = null
                    onDenied("Could not prompt for microphone permission.")
                }
        }
    }

    fun requestGeofencePermissions(onUpdated: (GeofenceStatus) -> Unit) {
        val ctx = contextOrNull()
        val launcher = permissionsLauncher
        if (ctx == null || launcher == null) {
            onUpdated(ctx?.let { RangeGeofenceManager.getStatus(it) } ?: GeofenceStatus(supported = true))
            return
        }
        val status = RangeGeofenceManager.getStatus(ctx)
        val needed = mutableListOf<String>()
        if (!status.hasForegroundPermission) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !status.hasNotificationPermission) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isEmpty() && !status.hasBackgroundPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            needed.add(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        if (needed.isEmpty()) {
            RangeGeofenceManager.reregisterFromPrefs(ctx) { synced ->
                runOnMain { onUpdated(synced) }
            }
            return
        }
        pendingGeofencePermCallback = onUpdated
        runOnMain {
            runCatching { launcher.launch(needed.toTypedArray()) }
                .onFailure {
                    pendingGeofencePermCallback = null
                    onUpdated(status)
                }
        }
    }

    fun getCurrentLocation(
        onLocation: (Double, Double) -> Unit,
        onError: (String) -> Unit
    ) {
        val ctx = contextOrNull()
        if (ctx == null) {
            onError("Location unavailable.")
            return
        }
        if (hasFineLocation(ctx)) {
            fetchCurrentLocationInternal(ctx, onLocation, onError)
            return
        }
        val launcher = permissionsLauncher
        if (launcher == null) {
            onError("Allow location permission to read GPS coordinates.")
            return
        }
        pendingGpsCallback = onLocation to onError
        runOnMain {
            runCatching {
                launcher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }.onFailure {
                pendingGpsCallback = null
                onError("Could not request location permission.")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchCurrentLocationInternal(
        ctx: Context,
        onLocation: (Double, Double) -> Unit,
        onError: (String) -> Unit
    ) {
        val client = LocationServices.getFusedLocationProviderClient(ctx)
        val cts = CancellationTokenSource()
        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    runOnMain { onLocation(loc.latitude, loc.longitude) }
                } else {
                    client.lastLocation
                        .addOnSuccessListener { last ->
                            if (last != null) {
                                runOnMain { onLocation(last.latitude, last.longitude) }
                            } else {
                                runOnMain { onError("Could not get GPS fix. Make sure Location is turned on.") }
                            }
                        }
                        .addOnFailureListener {
                            runOnMain { onError("Could not read GPS location.") }
                        }
                }
            }
            .addOnFailureListener {
                runOnMain { onError("Could not read GPS location.") }
            }
    }

    fun openExternalUrl(url: String) {
        val isTel = url.startsWith("tel:", ignoreCase = true)
        val isWeb = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
        if (!isTel && !isWeb) return
        val act = currentActivity()
        val ctx = act ?: contextOrNull() ?: return
        runOnMain {
            runCatching {
                val action = if (isTel) Intent.ACTION_DIAL else Intent.ACTION_VIEW
                val intent = Intent(action, Uri.parse(url)).apply {
                    if (act == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(intent)
            }
        }
    }

    fun searchAddress(
        query: String,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    ) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            onResults(emptyList())
            return
        }
        ioExecutor.execute {
            val combined = mutableListOf<RangeSearchResult>()
            val seen = mutableSetOf<String>()
            var hadSuccess = false

            fun pushUnique(item: RangeSearchResult) {
                val key = "${(item.latitude * 10000).toInt()},${(item.longitude * 10000).toInt()}"
                if (seen.add(key)) combined.add(item)
            }

            val encoded = RangeLocationUtils.encodeQueryParam(trimmed)

            // 1. Photon fuzzy POI + street search
            runCatching {
                val body = httpGetJson("https://photon.komoot.io/api/?limit=6&lang=en&q=$encoded")
                hadSuccess = true
                val root = json.parseToJsonElement(body) as? JsonObject
                val features = root?.get("features")?.jsonArray.orEmpty()
                for (el in features) {
                    val f = el as? JsonObject ?: continue
                    val geom = f["geometry"] as? JsonObject ?: continue
                    val coords = geom["coordinates"]?.jsonArray ?: continue
                    if (coords.size < 2) continue
                    val lon = (coords[0] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: continue
                    val lat = (coords[1] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: continue
                    val props = f["properties"] as? JsonObject
                    val house = (props?.get("housenumber") as? JsonPrimitive)?.content?.trim().orEmpty()
                    val street = (props?.get("street") as? JsonPrimitive)?.content?.trim().orEmpty()
                    val city = (props?.get("city") as? JsonPrimitive)?.content?.trim()
                        ?: (props?.get("town") as? JsonPrimitive)?.content?.trim()
                        ?: (props?.get("village") as? JsonPrimitive)?.content?.trim()
                        ?: ""
                    val state = (props?.get("state") as? JsonPrimitive)?.content?.trim().orEmpty()
                    val postcode = (props?.get("postcode") as? JsonPrimitive)?.content?.trim().orEmpty()
                    val streetLine = listOf(house, street).filter { it.isNotEmpty() }.joinToString(" ")
                    val addr = listOf(streetLine, city, state, postcode)
                        .filter { it.isNotEmpty() }
                        .joinToString(", ")
                    val name = (props?.get("name") as? JsonPrimitive)?.content?.trim().orEmpty()
                        .ifBlank { addr.ifBlank { trimmed } }
                    pushUnique(
                        RangeSearchResult(
                            displayName = name,
                            address = addr.ifBlank { name },
                            latitude = lat,
                            longitude = lon
                        )
                    )
                }
            }

            // 2. Nominatim fallback (strong for exact US street addresses)
            if (combined.size < 3) {
                runCatching {
                    val body = httpGetJson("https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=5&q=$encoded")
                    hadSuccess = true
                    val arr = json.parseToJsonElement(body).jsonArray
                    for (el in arr) {
                        val obj = el as? JsonObject ?: continue
                        val lat = (obj["lat"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: continue
                        val lon = (obj["lon"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: continue
                        val display = (obj["display_name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                        val name = (obj["name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                            .ifBlank { display.substringBefore(",").ifBlank { trimmed } }
                        pushUnique(
                            RangeSearchResult(
                                displayName = name,
                                address = display.ifBlank { name },
                                latitude = lat,
                                longitude = lon
                            )
                        )
                    }
                }
            }

            if (!hadSuccess && combined.isEmpty()) {
                runOnMain {
                    onError("Address search unavailable offline. Paste a Google Maps link or use Current GPS.")
                }
            } else {
                runOnMain { onResults(combined.take(6)) }
            }
        }
    }

    fun getLocalBoolPref(key: String, defaultValue: Boolean): Boolean {
        val ctx = contextOrNull() ?: return defaultValue
        return ctx.getSharedPreferences("rangevault_ui_prefs", Context.MODE_PRIVATE)
            .getBoolean(key, defaultValue)
    }

    fun setLocalBoolPref(key: String, value: Boolean) {
        val ctx = contextOrNull() ?: return
        ctx.getSharedPreferences("rangevault_ui_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean(key, value)
            .apply()
    }

    fun getLocalStringPref(key: String, defaultValue: String): String {
        val ctx = contextOrNull() ?: return defaultValue
        return ctx.getSharedPreferences("rangevault_ui_prefs", Context.MODE_PRIVATE)
            .getString(key, defaultValue) ?: defaultValue
    }

    fun setLocalStringPref(key: String, value: String) {
        val ctx = contextOrNull() ?: return
        ctx.getSharedPreferences("rangevault_ui_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString(key, value)
            .apply()
    }

    fun findNearbyRanges(
        latitude: Double,
        longitude: Double,
        radiusMiles: Int,
        onResults: (List<RangeSearchResult>) -> Unit,
        onError: (String) -> Unit
    ) {
        ioExecutor.execute {
            val safeMiles = radiusMiles.coerceIn(5, 100)
            val dLat = safeMiles / 69.0
            val cosLat = kotlin.math.cos(Math.toRadians(latitude)).coerceAtLeast(0.15)
            val dLon = safeMiles / (69.0 * cosLat)
            val minLat = (latitude - dLat).coerceAtLeast(-89.9)
            val maxLat = (latitude + dLat).coerceAtMost(89.9)
            val minLon = (longitude - dLon).coerceAtLeast(-179.9)
            val maxLon = (longitude + dLon).coerceAtMost(179.9)
            val photonBbox = "${String.format(java.util.Locale.US, "%.4f", minLon)}," +
                "${String.format(java.util.Locale.US, "%.4f", minLat)}," +
                "${String.format(java.util.Locale.US, "%.4f", maxLon)}," +
                "${String.format(java.util.Locale.US, "%.4f", maxLat)}"
            val overpassBbox = "${String.format(java.util.Locale.US, "%.4f", minLat)}," +
                "${String.format(java.util.Locale.US, "%.4f", minLon)}," +
                "${String.format(java.util.Locale.US, "%.4f", maxLat)}," +
                "${String.format(java.util.Locale.US, "%.4f", maxLon)}"

            val combined = mutableListOf<RangeSearchResult>()
            val seenCoords = mutableSetOf<String>()
            val seenNames = mutableSetOf<String>()
            var hadSuccess = false

            val excludedOsmKeys = setOf("highway", "waterway", "natural", "place", "boundary", "railway")
            val excludedOsmValues = setOf("pier", "ruins", "footway", "residential", "unclassified", "road", "path", "track", "street")
            val roadNameRegex = Regex("""\b(road|street|avenue|drive|lane|trail)\b""", RegexOption.IGNORE_CASE)

            fun isExcludedNonFirearmVenue(name: String, osmKey: String = "", osmValue: String = ""): Boolean {
                if (osmKey.lowercase() in excludedOsmKeys) return true
                if (osmValue.lowercase() in excludedOsmValues) return true
                if (roadNameRegex.containsMatchIn(name)) return true
                val lower = "$name $osmKey $osmValue".lowercase()
                return lower.contains("golf") ||
                    lower.contains("driving range") ||
                    lower.contains("archery") ||
                    lower.contains("paintball") ||
                    lower.contains("airsoft") ||
                    lower.contains("laser tag") ||
                    lower.contains("nerf") ||
                    lower.contains("bb gun") ||
                    lower.contains("bb  gun") ||
                    lower.contains("pier") ||
                    lower.contains("ruins") ||
                    lower.contains("bocce")
            }

            fun pushUnique(name: String, address: String, lat: Double, lon: Double, osmKey: String = "", osmValue: String = "") {
                val cleanName = name.trim()
                if (cleanName.isBlank() || isExcludedNonFirearmVenue(cleanName, osmKey, osmValue)) return
                val distMi = haversineMiles(latitude, longitude, lat, lon)
                if (distMi > safeMiles.toDouble()) return
                val roundedDist = kotlin.math.round(distMi * 10.0) / 10.0
                val coordKey = "${(lat * 800).toInt()},${(lon * 800).toInt()}"
                val nameKey = cleanName.lowercase().replace(Regex("[^a-z0-9]"), "")
                if (seenCoords.contains(coordKey) || (nameKey.length >= 5 && seenNames.contains(nameKey))) return
                seenCoords.add(coordKey)
                if (nameKey.length >= 5) seenNames.add(nameKey)
                combined.add(
                    RangeSearchResult(
                        displayName = cleanName,
                        address = address.trim().ifBlank { "${String.format(java.util.Locale.US, "%.4f", lat)}, ${String.format(java.util.Locale.US, "%.4f", lon)}" },
                        latitude = lat,
                        longitude = lon,
                        distanceMiles = roundedDist
                    )
                )
            }

            // 1. Primary: Nominatim bounded viewbox search (fast, reliable even when Photon/Overpass rate-limit)
            val nominatimViewbox = "${String.format(java.util.Locale.US, "%.4f", minLon)}," +
                "${String.format(java.util.Locale.US, "%.4f", maxLat)}," +
                "${String.format(java.util.Locale.US, "%.4f", maxLon)}," +
                "${String.format(java.util.Locale.US, "%.4f", minLat)}"
            listOf(
                "rifle and pistol range",
                "indoor shooting range",
                "rod & gun club",
                "shooting range",
                "gun club"
            ).forEach { term ->
                runCatching {
                    val enc = RangeLocationUtils.encodeQueryParam(term)
                    val body = httpGetJson(
                        "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&bounded=1&viewbox=$nominatimViewbox&limit=15&q=$enc",
                        timeoutMs = 7_000
                    )
                    hadSuccess = true
                    val arr = json.parseToJsonElement(body).jsonArray
                    for (el in arr) {
                        val obj = el as? JsonObject ?: continue
                        val lat = (obj["lat"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: continue
                        val lon = (obj["lon"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: continue
                        val name = (obj["name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                        if (name.isBlank()) continue
                        val addrObj = obj["address"] as? JsonObject
                        val house = (addrObj?.get("house_number") as? JsonPrimitive)?.content?.trim().orEmpty()
                        val road = (addrObj?.get("road") as? JsonPrimitive)?.content?.trim().orEmpty()
                        val city = (addrObj?.get("city") as? JsonPrimitive)?.content?.trim()
                            ?: (addrObj?.get("town") as? JsonPrimitive)?.content?.trim()
                            ?: (addrObj?.get("village") as? JsonPrimitive)?.content?.trim()
                            ?: (addrObj?.get("municipality") as? JsonPrimitive)?.content?.trim()
                            ?: ""
                        val state = (addrObj?.get("state") as? JsonPrimitive)?.content?.trim().orEmpty()
                        val postcode = (addrObj?.get("postcode") as? JsonPrimitive)?.content?.trim().orEmpty()
                        val streetLine = listOf(house, road).filter { it.isNotEmpty() }.joinToString(" ")
                        val formattedAddr = listOf(streetLine, city, state, postcode)
                            .filter { it.isNotEmpty() }
                            .joinToString(", ")
                            .ifBlank {
                                (obj["display_name"] as? JsonPrimitive)?.content
                                    ?.split(",")?.drop(1)?.take(4)?.joinToString(", ") { it.trim() }.orEmpty()
                            }
                        val osmClass = (obj["class"] as? JsonPrimitive)?.content
                            ?: (obj["category"] as? JsonPrimitive)?.content.orEmpty()
                        val osmType = (obj["type"] as? JsonPrimitive)?.content.orEmpty()
                        pushUnique(name, formattedAddr, lat, lon, osmClass, osmType)
                    }
                }
            }

            // 2. Secondary enrichment: short-timeout Photon + Overpass queries
            listOf("shooting range", "rifle pistol range").forEach { term ->
                runCatching {
                    val enc = RangeLocationUtils.encodeQueryParam(term)
                    val body = httpGetJson(
                        "https://photon.komoot.io/api/?limit=15&lang=en&bbox=$photonBbox&lat=$latitude&lon=$longitude&q=$enc",
                        timeoutMs = 4_500
                    )
                    hadSuccess = true
                    val root = json.parseToJsonElement(body) as? JsonObject
                    val features = root?.get("features")?.jsonArray.orEmpty()
                    for (el in features) {
                        val f = el as? JsonObject ?: continue
                        val geom = f["geometry"] as? JsonObject ?: continue
                        val coords = geom["coordinates"]?.jsonArray ?: continue
                        if (coords.size < 2) continue
                        val lon = (coords[0] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: continue
                        val lat = (coords[1] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: continue
                        val props = f["properties"] as? JsonObject
                        val name = (props?.get("name") as? JsonPrimitive)?.content?.trim().orEmpty()
                        if (name.isBlank()) continue
                        val house = (props?.get("housenumber") as? JsonPrimitive)?.content?.trim().orEmpty()
                        val street = (props?.get("street") as? JsonPrimitive)?.content?.trim().orEmpty()
                        val city = (props?.get("city") as? JsonPrimitive)?.content?.trim()
                            ?: (props?.get("town") as? JsonPrimitive)?.content?.trim()
                            ?: (props?.get("village") as? JsonPrimitive)?.content?.trim()
                            ?: ""
                        val state = (props?.get("state") as? JsonPrimitive)?.content?.trim().orEmpty()
                        val postcode = (props?.get("postcode") as? JsonPrimitive)?.content?.trim().orEmpty()
                        val streetLine = listOf(house, street).filter { it.isNotEmpty() }.joinToString(" ")
                        val addr = listOf(streetLine, city, state, postcode).filter { it.isNotEmpty() }.joinToString(", ")
                        val osmKey = (props?.get("osm_key") as? JsonPrimitive)?.content.orEmpty()
                        val osmValue = (props?.get("osm_value") as? JsonPrimitive)?.content.orEmpty()
                        pushUnique(name, addr, lat, lon, osmKey, osmValue)
                    }
                }
            }

            runCatching {
                val overpassQuery = "[out:json][timeout:4][bbox:$overpassBbox];(" +
                    """nwr["sport"="shooting"];nwr["club"="shooting"];nwr["amenity"="shooting_range"];nwr["leisure"="shooting_ground"];""" +
                    ");out center tags 60;"
                val encodedQ = RangeLocationUtils.encodeQueryParam(overpassQuery)
                val body = httpGetJson(
                    "https://overpass-api.de/api/interpreter?data=$encodedQ",
                    timeoutMs = 4_500
                )
                hadSuccess = true
                val root = json.parseToJsonElement(body) as? JsonObject
                val elements = root?.get("elements")?.jsonArray.orEmpty()
                for (el in elements) {
                    val obj = el as? JsonObject ?: continue
                    val center = obj["center"] as? JsonObject
                    val lat = (obj["lat"] as? JsonPrimitive)?.content?.toDoubleOrNull()
                        ?: (center?.get("lat") as? JsonPrimitive)?.content?.toDoubleOrNull()
                        ?: continue
                    val lon = (obj["lon"] as? JsonPrimitive)?.content?.toDoubleOrNull()
                        ?: (center?.get("lon") as? JsonPrimitive)?.content?.toDoubleOrNull()
                        ?: continue
                    val tags = obj["tags"] as? JsonObject ?: continue
                    val name = (tags["name"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    if (name.isBlank()) continue
                    val house = (tags["addr:housenumber"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val street = (tags["addr:street"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val city = (tags["addr:city"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val state = (tags["addr:state"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val postcode = (tags["addr:postcode"] as? JsonPrimitive)?.content?.trim().orEmpty()
                    val streetLine = listOf(house, street).filter { it.isNotEmpty() }.joinToString(" ")
                    val addr = listOf(streetLine, city, state, postcode).filter { it.isNotEmpty() }.joinToString(", ")
                    val sportTag = (tags["sport"] as? JsonPrimitive)?.content.orEmpty()
                    pushUnique(name, addr, lat, lon, "", sportTag)
                }
            }

            val sorted = combined.sortedBy { it.distanceMiles ?: Double.MAX_VALUE }.take(30)
            if (!hadSuccess && sorted.isEmpty()) {
                runOnMain { onError("Could not search nearby ranges right now. Check your connection or add a range manually.") }
            } else {
                runOnMain { onResults(sorted) }
            }
        }
    }

    private fun haversineMiles(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val rMiles = 3958.7613
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = kotlin.math.sin(dLat / 2.0) * kotlin.math.sin(dLat / 2.0) +
            kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
            kotlin.math.sin(dLon / 2.0) * kotlin.math.sin(dLon / 2.0)
        return rMiles * 2.0 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1.0 - a))
    }

    private fun httpGetJson(urlString: String, timeoutMs: Int = 10_000): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "RangeVault-Android/2.6 (https://range-vault.web.app)")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun hasFineLocation(ctx: Context): Boolean {
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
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

    /**
     * Reconstructs OCR output in visual reading order (top-to-bottom rows, left-to-right columns)
     * instead of ML Kit's default column-grouped block order, so 2-column receipts/screenshots keep
     * each item paired with its right-aligned price.
     */
    private fun reconstructOcrRows(result: com.google.mlkit.vision.text.Text): String {
        data class OcrLineBox(val text: String, val left: Int, val midY: Float, val height: Int)
        val allLines = mutableListOf<OcrLineBox>()
        for (block in result.textBlocks) {
            for (line in block.lines) {
                val txt = line.text.trim()
                if (txt.isEmpty()) continue
                val box = line.boundingBox
                if (box != null) {
                    allLines += OcrLineBox(txt, box.left, box.exactCenterY(), box.height().coerceAtLeast(1))
                } else {
                    allLines += OcrLineBox(txt, 0, Float.MAX_VALUE, 1)
                }
            }
        }
        if (allLines.isEmpty()) return result.text.orEmpty()
        val positioned = allLines.filter { it.midY != Float.MAX_VALUE }.sortedBy { it.midY }
        if (positioned.isEmpty()) return allLines.joinToString("\n") { it.text }

        val medianHeight = positioned.map { it.height }.sorted()[positioned.size / 2].toFloat()
        val rowTol = (medianHeight * 0.55f).coerceAtLeast(10f)
        val rows = mutableListOf<MutableList<OcrLineBox>>()
        for (ln in positioned) {
            val matchRow = rows.lastOrNull()?.takeIf { row ->
                val anchorY = row.map { it.midY }.average().toFloat()
                kotlin.math.abs(ln.midY - anchorY) <= rowTol
            }
            if (matchRow != null) {
                matchRow += ln
            } else {
                rows += mutableListOf(ln)
            }
        }
        return rows.joinToString("\n") { row ->
            row.sortedBy { it.left }.joinToString("  ") { it.text }
        }
    }

    fun launchAmmoBoxScanner(
        onText: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val launcher = ammoBoxPickerLauncher
        if (launcher == null) {
            recordScanEvent("photo_launcher_null")
            onError("Android Photo Picker is not ready. Please reopen RangeVault.")
            return
        }
        recordScanEvent("photo_launch")
        pendingAmmoOcrCallback = onText to onError
        runOnMain {
            runCatching {
                launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }.onFailure { err ->
                recordScanEvent("photo_launch_fail ${err.javaClass.simpleName}")
                pendingAmmoOcrCallback = null
                onError(err.message ?: "Could not open Android Photo Picker.")
            }
        }
    }

    fun launchAmmoPdfPicker(
        onText: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val launcher = openAmmoPdfLauncher
        if (launcher == null) {
            recordScanEvent("pdf_launcher_null")
            onError("PDF picker is not ready. Please reopen RangeVault.")
            return
        }
        recordScanEvent("pdf_launch")
        pendingAmmoPdfCallback = onText to onError
        runOnMain {
            runCatching {
                launcher.launch(arrayOf("application/pdf"))
            }.onFailure { err ->
                recordScanEvent("pdf_launch_fail ${err.javaClass.simpleName}")
                pendingAmmoPdfCallback = null
                onError(err.message ?: "Could not open PDF picker.")
            }
        }
    }

    private fun processPdfDocumentForOcr(
        ctx: Context,
        uri: Uri,
        onText: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val pfd = runCatching { ctx.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd == null) {
            runOnMain { onError("Unable to open selected PDF.") }
            return
        }
        val renderer = runCatching { android.graphics.pdf.PdfRenderer(pfd) }.getOrElse { err ->
            runCatching { pfd.close() }
            runOnMain { onError(err.message ?: "Could not read PDF file.") }
            return
        }
        val pageCount = renderer.pageCount.coerceAtMost(5)
        if (pageCount <= 0) {
            runCatching { renderer.close() }
            runCatching { pfd.close() }
            runOnMain { onError("PDF has no pages.") }
            return
        }
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val collectedPages = mutableListOf<String>()

        fun finish(success: String?, error: String?) {
            runCatching { recognizer.close() }
            runCatching { renderer.close() }
            runCatching { pfd.close() }
            if (success != null) {
                recordScanEvent("pdf_ocr_ok pages=$pageCount chars=${success.length}")
            } else {
                recordScanEvent("pdf_ocr_fail ${error.orEmpty().take(80)}")
            }
            runOnMain {
                if (success != null) onText(success)
                else onError(error ?: "No readable text found in PDF.")
            }
        }

        fun renderAndRecognizePage(index: Int) {
            if (index >= pageCount) {
                val combined = collectedPages.joinToString("\n").trim()
                if (combined.isNotEmpty()) finish(combined, null)
                else finish(null, "No readable text found in PDF.")
                return
            }
            val bitmap = runCatching {
                renderer.openPage(index).use { page ->
                    val maxEdge = 2200f
                    val baseW = page.width.coerceAtLeast(1).toFloat()
                    val baseH = page.height.coerceAtLeast(1).toFloat()
                    val scale = (maxEdge / maxOf(baseW, baseH)).coerceIn(1.5f, 3.0f)
                    val bmpW = (baseW * scale).toInt().coerceAtLeast(1)
                    val bmpH = (baseH * scale).toInt().coerceAtLeast(1)
                    val bmp = android.graphics.Bitmap.createBitmap(bmpW, bmpH, android.graphics.Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }.getOrElse { err ->
                finish(null, err.message ?: "Failed to render PDF page.")
                return
            }
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    val text = reconstructOcrRows(result).trim()
                    if (text.isNotEmpty()) collectedPages += text
                    bitmap.recycle()
                    renderAndRecognizePage(index + 1)
                }
                .addOnFailureListener { err ->
                    bitmap.recycle()
                    finish(null, err.message ?: "Could not read text from PDF.")
                }
        }

        renderAndRecognizePage(0)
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
        val item = clip.getItemAt(0)
        val uri = item.uri
        if (uri != null) {
            ioExecutor.execute {
                runCatching { AndroidTargetAnalyzer.processImageUri(ctx, uri) }
                    .onSuccess { res -> runOnMain { onCaptured(res) } }
                    .onFailure { err -> runOnMain { onError(err.message ?: "Could not paste image from clipboard.") } }
            }
            return
        }
        val rawText = item.text?.toString()?.trim().orEmpty()
        if (rawText.startsWith("data:image/", ignoreCase = true) && rawText.contains("base64,", ignoreCase = true)) {
            val b64 = rawText.substringAfter("base64,").trim()
            ioExecutor.execute {
                runCatching {
                    val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                    val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: throw IllegalArgumentException("Could not decode pasted image.")
                    try {
                        AndroidTargetAnalyzer.processBitmap(bmp)
                    } finally {
                        bmp.recycle()
                    }
                }
                    .onSuccess { res -> runOnMain { onCaptured(res) } }
                    .onFailure { err -> runOnMain { onError(err.message ?: "Could not paste image from clipboard.") } }
            }
            return
        }
        onError("No image URI in clipboard. Tap Attach & Analyze Target Photo to pick directly from Google Photos.")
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
