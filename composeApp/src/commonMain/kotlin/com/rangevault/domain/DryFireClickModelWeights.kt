package com.rangevault.domain

/**
 * Generated numeric weights for [DryFireClickModel].
 *
 * Replace this file automatically by running:
 *   python scripts/dryfire_ml/train.py --input <exported_reports_dir>
 *
 * NOTE: v0-provisional is a hand-seeded baseline reflecting known Staccato / P365 /
 * holster / scrape acoustic separation so the owner-only Shadow Compare & Model Live
 * workflow can be exercised immediately. Keep regular users on CLASSIC_RULES until
 * retrained on diverse multi-firearm, multi-phone reports from dry_fire_reports.
 */
object DryFireClickModelWeights {
    const val MODEL_VERSION: String = "v0-provisional"
    const val TRAINING_SAMPLE_COUNT: Int = 0
    const val INTERCEPT: Double = -5.2

    // Matches DryFireClickModel.FEATURE_NAMES (31 features)
    val WEIGHTS: DoubleArray = doubleArrayOf(
        // [0] peak
        28.0,
        // [1] crestFactor
        -0.32,
        // [2] centroidHz / 1000.0
        0.22,
        // [3] hiLoRatio (clamped 0..60)
        0.02,
        // [4] pct10k
        2.1,
        // [5] pct12k
        1.1,
        // [6] abs10k
        1.15,
        // [7] abs12k
        0.35,
        // [8] dur20Ms (excess > 45ms penalized in DryFireClickModel)
        0.04,
        // [9] impulseEnergy20Ms
        4.2,
        // [10] tailEnergyMs
        9.5,
        // [11] earlyEnergy6Ms
        -1.6,
        // [12] tailOverE20
        4.4,
        // [13] tailOverEarly
        1.8,
        // [14] isQuietStriker (1.0 if QUIET_STRIKER else 0.0)
        2.3,
        // [15..30] 16-bin bandSpectrum (populated once retrained from real reports)
        0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
        0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0
    )

    val FEATURE_MEANS: DoubleArray = DoubleArray(31) { 0.0 }
    val FEATURE_STDS: DoubleArray = DoubleArray(31) { 1.0 }
}
