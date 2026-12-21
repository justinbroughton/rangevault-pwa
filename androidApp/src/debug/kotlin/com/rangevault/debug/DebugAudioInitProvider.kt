package com.rangevault.debug

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ApplicationInfo
import android.database.Cursor
import android.net.Uri
import android.util.Log
import com.rangevault.platform.DryFireDebugAudio
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Debug-build-only initializer (excluded from release APKs/AABs) that watches the app's own
 * external files dir (`getExternalFilesDir(null)`) for Appium-pushed PCM fixtures so E2E tests
 * work identically on Android and iOS without requiring Appium `--relaxed-security`.
 */
class DebugAudioInitProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val ctx = context ?: return true
        val isDebuggable = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!isDebuggable) return true

        val dir = ctx.getExternalFilesDir(null) ?: return true
        val modeOnFile = File(dir, "rv_debug_replay_mode")
        val modeOffFile = File(dir, "rv_debug_replay_off")
        val immediateFile = File(dir, "rv_debug_inject.pcm")
        val parFile = File(dir, "rv_debug_inject_par.pcm")

        val exec = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "DryFireDebugFileWatcher").apply { isDaemon = true }
        }
        exec.scheduleWithFixedDelay({
            try {
                if (modeOnFile.exists()) {
                    modeOnFile.delete()
                    DryFireDebugAudio.setReplayMode(true)
                    Log.i(TAG, "Debug replay mode ENABLED via marker file")
                }
                if (modeOffFile.exists()) {
                    modeOffFile.delete()
                    DryFireDebugAudio.setReplayMode(false)
                    DryFireDebugAudio.clearParBeepHook()
                    Log.i(TAG, "Debug replay mode DISABLED via marker file")
                }
                if (parFile.exists() && parFile.length() >= 1024L) {
                    val pcm = readAndDeletePcm(parFile)
                    if (pcm != null) {
                        DryFireDebugAudio.armNextParBeep(pcm, 44100, startOffsetMs = 150, delayAfterBeepMs = 15L)
                        Log.i(TAG, "Armed next Par beep PCM via file watcher (${pcm.size} samples)")
                    }
                }
                if (immediateFile.exists() && immediateFile.length() >= 1024L) {
                    val pcm = readAndDeletePcm(immediateFile)
                    if (pcm != null) {
                        Log.i(TAG, "Injecting immediate PCM via file watcher (${pcm.size} samples)")
                        Thread({
                            DryFireDebugAudio.injectPcm(pcm, 44100, startOffsetMs = 0)
                        }, "DryFireDebugFileReplay").start()
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Debug audio watcher error", t)
            }
        }, 50L, 25L, TimeUnit.MILLISECONDS)
        return true
    }

    private fun readAndDeletePcm(file: File): ShortArray? {
        val bytes = runCatching { file.readBytes() }.getOrNull()
        runCatching { file.delete() }
        if (bytes == null || bytes.size < 1024) return null
        val count = bytes.size / 2
        val shorts = ShortArray(count)
        ByteBuffer.wrap(bytes, 0, count * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(shorts)
        return shorts
    }

    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        private const val TAG = "DryFireDebugAudio"
    }
}
