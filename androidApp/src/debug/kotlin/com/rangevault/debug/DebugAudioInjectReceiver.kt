package com.rangevault.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.util.Log
import com.rangevault.platform.DryFireDebugAudio
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Debug-build-only BroadcastReceiver (excluded from release APKs/AABs) used by Appium E2E tests
 * to feed real or synthetic 16-bit LE mono PCM audio through the live Dry-Fire detector.
 *
 * Usage:
 *   adb shell am broadcast -a com.rangevault.DEBUG_INJECT_AUDIO --ez replayMode true
 *   adb shell am broadcast -a com.rangevault.DEBUG_INJECT_AUDIO --es file /sdcard/Android/data/com.rangevault.app/files/clip.pcm --ei sampleRate 44100 --ez onNextParBeep false --ei startOffsetMs 0
 */
class DebugAudioInjectReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!isDebuggable) return
        if (intent.action != ACTION_INJECT) return

        if (intent.hasExtra(EXTRA_REPLAY_MODE)) {
            val enabled = intent.getBooleanExtra(EXTRA_REPLAY_MODE, false)
            DryFireDebugAudio.setReplayMode(enabled)
            Log.i(TAG, "Debug replayMode=$enabled")
        }

        if (intent.getBooleanExtra(EXTRA_CLEAR_PAR_HOOK, false)) {
            DryFireDebugAudio.clearParBeepHook()
        }

        val filePath = intent.getStringExtra(EXTRA_FILE) ?: return
        val sampleRate = intent.getIntExtra(EXTRA_SAMPLE_RATE, 44100)
        val startOffsetMs = intent.getIntExtra(EXTRA_START_OFFSET_MS, 0)
        val delayAfterBeepMs = intent.getLongExtra(EXTRA_DELAY_AFTER_BEEP_MS, 15L)
        val onNextParBeep = intent.getBooleanExtra(EXTRA_ON_NEXT_PAR_BEEP, false)

        val file = File(filePath)
        if (!file.exists()) {
            Log.w(TAG, "PCM fixture not found: $filePath")
            return
        }
        val bytes = runCatching { file.readBytes() }.getOrElse {
            Log.w(TAG, "Failed to read PCM fixture: $filePath", it)
            return
        }
        val shortCount = bytes.size / 2
        val shorts = ShortArray(shortCount)
        ByteBuffer.wrap(bytes, 0, shortCount * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(shorts)

        if (onNextParBeep) {
            Log.i(TAG, "Armed next Par beep injection: ${file.name} (${shorts.size} samples, offset=${startOffsetMs}ms)")
            DryFireDebugAudio.armNextParBeep(shorts, sampleRate, startOffsetMs, delayAfterBeepMs)
        } else {
            Log.i(TAG, "Injecting PCM immediately: ${file.name} (${shorts.size} samples, offset=${startOffsetMs}ms)")
            Thread({
                DryFireDebugAudio.injectPcm(shorts, sampleRate, startOffsetMs)
            }, "DryFireDebugImmediateReplay").start()
        }
    }

    companion object {
        private const val TAG = "DryFireDebugAudio"
        const val ACTION_INJECT = "com.rangevault.DEBUG_INJECT_AUDIO"
        const val EXTRA_FILE = "file"
        const val EXTRA_SAMPLE_RATE = "sampleRate"
        const val EXTRA_START_OFFSET_MS = "startOffsetMs"
        const val EXTRA_DELAY_AFTER_BEEP_MS = "delayAfterBeepMs"
        const val EXTRA_ON_NEXT_PAR_BEEP = "onNextParBeep"
        const val EXTRA_REPLAY_MODE = "replayMode"
        const val EXTRA_CLEAR_PAR_HOOK = "clearParHook"
    }
}
