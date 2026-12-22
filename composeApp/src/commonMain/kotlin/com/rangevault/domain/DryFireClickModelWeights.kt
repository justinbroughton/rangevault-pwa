package com.rangevault.domain

/**
 * Generated numeric weights for [DryFireClickModel].
 *
 * Replace this file automatically by running:
 *   python scripts/dryfire_ml/train.py --input <exported_reports_dir>
 */
object DryFireClickModelWeights {
    const val MODEL_VERSION: String = "v1-seed-42"
    const val TRAINING_SAMPLE_COUNT: Int = 42
    const val INTERCEPT: Double = 0.611029

    // Matches DryFireClickModel.FEATURE_NAMES (31 features)
    val WEIGHTS: DoubleArray = doubleArrayOf(
        0.233315, 0.227231, -0.533804, 0.000000, 0.665532, -0.678526, 0.617777, 0.284599,
        -0.166819, 0.419842, 0.386819, 0.432510, 0.689474, -0.064813, 1.759469, 0.000000,
        0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000,
        0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000
    )

    val FEATURE_MEANS: DoubleArray = doubleArrayOf(
        0.033729, 4.810952, 10.410264, 60.000000, 0.508914, 0.296660, 0.855333, 0.644976,
        20.785714, 0.172452, 0.113571, 0.127238, 0.656396, 0.927865, 0.761905, 0.000000,
        0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000,
        0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000
    )

    val FEATURE_STDS: DoubleArray = doubleArrayOf(
        0.024761, 1.105647, 0.971952, 1.000000, 0.172545, 0.129526, 0.595451, 0.483004,
        12.154826, 0.111382, 0.076270, 0.084993, 0.141269, 0.296629, 0.425918, 1.000000,
        1.000000, 1.000000, 1.000000, 1.000000, 1.000000, 1.000000, 1.000000, 1.000000,
        1.000000, 1.000000, 1.000000, 1.000000, 1.000000, 1.000000, 1.000000
    )
}
