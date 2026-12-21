package com.rangevault.platform

/**
 * Debug-only entrypoint called exclusively by `androidApp/src/debug` BroadcastReceiver so Appium
 * tests can replay PCM clips through the exact live Dry-Fire audio processor and tone-blanking gate.
 */
object DryFireDebugAudio {
    fun setReplayMode(enabled: Boolean) {
        PlatformBridge.setDebugReplayMode(enabled)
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
