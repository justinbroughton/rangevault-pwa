package com.rangevault.platform

import com.rangevault.domain.AcousticSpikeEvent

/**
 * Debug-only entrypoint called exclusively by `androidApp/src/debug` so Appium tests can replay
 * PCM clips and debug builds can keep a FIFO rotating PCM capture ring buffer without shipping
 * any audio file-writing code in release builds.
 */
object DryFireDebugAudio {
    fun setReplayMode(enabled: Boolean) {
        PlatformBridge.setDebugReplayMode(enabled)
    }

    fun setCaptureCallback(
        callback: ((spike: AcousticSpikeEvent, passedCrestGate: Boolean, sinceGoMs: Long, sinceParMs: Long, rawPcm: ShortArray?) -> Unit)?
    ) {
        PlatformBridge.setDebugCaptureCallback(callback)
    }

    fun injectPcm(pcm: ShortArray, sampleRate: Int, startOffsetMs: Int = 0) {
        PlatformBridge.injectDryFirePcmForDebug(pcm, sampleRate, startOffsetMs)
    }

    fun armNextParBeep(pcm: ShortArray, sampleRate: Int, startOffsetMs: Int = 0, delayAfterBeepMs: Long = 15L) {
        PlatformBridge.setDebugOnParBeep {
            Thread({
                if (delayAfterBeepMs > 0L) {
                    runCatching { Thread.sleep(delayAfterBeepMs) }
                }
                PlatformBridge.injectDryFirePcmForDebug(pcm, sampleRate, startOffsetMs)
            }, "DryFireDebugParReplay").start()
        }
    }

    fun clearParBeepHook() {
        PlatformBridge.setDebugOnParBeep(null)
    }
}
