package com.rangevault.domain

/**
 * Generated numeric weights for [DryFireClickModel].
 *
 * Replace this file automatically by running:
 *   python scripts/dryfire_ml/train.py --input <exported_reports_dir>
 */
object DryFireClickModelWeights {
    const val MODEL_VERSION: String = "v2-seed-72"
    const val TRAINING_SAMPLE_COUNT: Int = 72
    const val INTERCEPT: Double = 0.546821

    // Matches DryFireClickModel.FEATURE_NAMES (31 features)
    val WEIGHTS: DoubleArray = doubleArrayOf(
        0.190432, 0.009369, -0.213570, 0.000000, 0.455097, -0.177053, 0.911262, 0.504002,
        0.256242, 0.161558, 0.148032, 0.186174, 1.264160, 0.041202, 1.979420, 0.000000,
        0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000,
        0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000
    )

    val FEATURE_MEANS: DoubleArray = doubleArrayOf(
        0.026742, 4.924722, 10.541821, 60.000000, 0.517631, 0.311510, 0.674083, 0.511472,
        19.708333, 0.135014, 0.085278, 0.101625, 0.616162, 0.852524, 0.861111, 0.000000,
        0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000,
        0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000, 0.000000
    )

    val FEATURE_STDS: DoubleArray = doubleArrayOf(
        0.021498, 1.185098, 0.946788, 1.000000, 0.163655, 0.140643, 0.514142, 0.410846,
        11.279822, 0.098950, 0.068427, 0.075305, 0.161057, 0.313453, 0.345831, 1.000000,
        1.000000, 1.000000, 1.000000, 1.000000, 1.000000, 1.000000, 1.000000, 1.000000,
        1.000000, 1.000000, 1.000000, 1.000000, 1.000000, 1.000000, 1.000000
    )
}
