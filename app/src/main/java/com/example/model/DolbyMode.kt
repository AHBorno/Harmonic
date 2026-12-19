package com.example.model

enum class DolbyMode(
    val title: String,
    val subtitle: String,
    val badge: String
) {
    OFF("Off", "Pure unprocessed stereo signal", "OFF"),
    ATMOS_MUSIC("Atmos Music", "Balanced spatial width, warm low-end & crisp air", "MUSIC"),
    ATMOS_MOVIE("Atmos Cinema", "Expansive 3D stage, deep LFE & centered dialogue", "CINEMA"),
    ATMOS_VOICE("Atmos Voice", "Crystal vocal clarity with sibilance control", "VOICE"),
    ATMOS_NIGHT("Atmos Night", "Intelligent volume leveling for quiet listening", "NIGHT")
}

data class SpatialTelemetry(
    val androidSpatializerAvailable: Boolean = false,
    val androidSpatializerEnabled: Boolean = false,
    val headTrackerAvailable: Boolean = false,
    val systemDolbyDetected: Boolean = false,
    val systemDolbyName: String? = null,
    val activeEngineLabel: String = "Standby (Zero Idle Power)"
)

data class AudioEffectsState(
    val eqEnabled: Boolean = true,
    val autoEqEnabled: Boolean = false,
    val autoEqReason: String = "",
    val activePresetId: String = "harman_oe_2018",
    val activePresetName: String = "Harman OE 2018 Target",
    val bandsDb: List<Float> = List(10) { 0f },
    val bassDb: Float = 0f,           // -12f to +12f
    val trebleDb: Float = 0f,         // -12f to +12f
    val preampDb: Float = 0f,         // -6f to +6f
    val dolbyMode: DolbyMode = DolbyMode.ATMOS_MUSIC,
    val autoDolbyEnabled: Boolean = false,
    val autoDolbyNightEnabled: Boolean = false,
    val autoDolbyReason: String = "",
    val surroundWidth: Float = 0.65f, // 0f to 1f
    val dialogueEnhancer: Float = 0.35f,
    val volumeLeveler: Boolean = false,
    val spatial4dEnabled: Boolean = false,
    val lofiSlow: Float = 0f,         // 0f to 1f
    val lofiReverb: Float = 0f        // 0f to 1f
)
