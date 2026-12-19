package com.example.model

enum class PresetCategory(val label: String) {
    ALL("All"),
    HARMAN_TARGET("Harman & Target"),
    HEADPHONES("Pro Headphones"),
    IEMS("Audiophile IEMs"),
    STUDIO("Studio & Mastering"),
    GENRES("Genres"),
    CUSTOM("Custom")
}

data class EqPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val category: PresetCategory,
    val bandsDb: List<Float>, // 10 bands: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz
    val preampDb: Float = 0f,
    val isCustom: Boolean = false
) {
    companion object {
        val BAND_FREQUENCIES_HZ = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        val BAND_LABELS = listOf("31", "62", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")
    }
}
