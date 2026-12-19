package com.example.audio

import com.example.model.EqPreset
import com.example.model.PresetCategory

object EqPresetCatalog {

    private fun p(
        id: String,
        name: String,
        subtitle: String,
        cat: PresetCategory,
        b0: Float, b1: Float, b2: Float, b3: Float, b4: Float,
        b5: Float, b6: Float, b7: Float, b8: Float, b9: Float,
        preamp: Float = 0f
    ) = EqPreset(
        id = id,
        name = name,
        subtitle = subtitle,
        category = cat,
        bandsDb = listOf(b0, b1, b2, b3, b4, b5, b6, b7, b8, b9),
        preampDb = preamp
    )

    val signaturePresets: List<EqPreset> = listOf(
        p("ahb_special", "AHB Special", "Harmonic · Signature Custom Curve", PresetCategory.STUDIO, 6f, 9f, 15f, 8f, 2f, -9f, 7f, -2f, 12f, 6f, 0f)
    )

    val defaultStartupPreset: EqPreset
        get() = harmanAndTargets.first()

    val allBuiltInPresets: List<EqPreset> by lazy {
        signaturePresets +
            harmanAndTargets +
            headphones +
            EqPresetCatalogPart2.iems +
            EqPresetCatalogPart2.studioAndGenres
    }

    val harmanAndTargets: List<EqPreset> = listOf(
        p("harman_oe_2018", "Harman OE 2018 Target", "Sean Olive · Over-Ear Reference", PresetCategory.HARMAN_TARGET, 4.2f, 5.1f, 3.0f, 0.2f, -0.8f, 0.0f, 1.8f, 3.4f, 1.6f, -0.5f, -2.5f),
        p("harman_ie_2019", "Harman IE 2019v2 Target", "Harman Research · In-Ear Curve", PresetCategory.HARMAN_TARGET, 5.4f, 5.8f, 2.8f, -0.6f, -1.2f, 0.4f, 2.6f, 4.2f, 2.2f, 0.4f, -3.0f),
        p("harman_oe_2015", "Harman OE 2015 Curve", "Harman · Warm Studio Balance", PresetCategory.HARMAN_TARGET, 3.4f, 4.2f, 2.4f, 0.5f, -0.4f, 0.0f, 1.4f, 2.8f, 1.4f, -0.2f, -2.0f),
        p("harman_ae_2013", "Harman AE/OE 2013", "Harman · Early Neutral Reference", PresetCategory.HARMAN_TARGET, 2.8f, 3.2f, 1.6f, 0.2f, 0.0f, 0.4f, 1.6f, 2.6f, 1.2f, 0.0f, -1.5f),
        p("harman_diffuse_field", "Harman Diffuse Field", "Harman + Tilted Diffuse Field", PresetCategory.HARMAN_TARGET, 2.4f, 2.8f, 1.2f, -0.4f, -0.8f, 0.2f, 2.2f, 3.2f, 2.0f, 0.8f, -1.5f),
        p("harman_bass_plus", "Harman Target +3dB Sub", "Harman OE · Deep Sub Shelf", PresetCategory.HARMAN_TARGET, 6.8f, 6.4f, 3.4f, 0.0f, -0.8f, 0.0f, 1.8f, 3.2f, 1.6f, -0.4f, -3.5f),
        p("harman_vocal_tilt", "Harman Vocal Tilt", "Harman · Forward Presence", PresetCategory.HARMAN_TARGET, 3.2f, 3.6f, 1.8f, -0.2f, 0.4f, 1.4f, 2.8f, 3.6f, 1.8f, 0.2f, -2.0f),
        p("ief_neutral_2023", "IEF Neutral 2023", "Crinacle · Reference Neutral", PresetCategory.HARMAN_TARGET, 1.2f, 1.4f, 0.4f, -0.2f, 0.0f, 0.2f, 1.6f, 2.4f, 1.0f, -0.4f, -1.0f),
        p("ief_bass_boost", "IEF Neutral + Bass", "Crinacle · Balanced Punch", PresetCategory.HARMAN_TARGET, 4.6f, 4.2f, 1.8f, -0.4f, -0.2f, 0.2f, 1.6f, 2.6f, 1.2f, 0.0f, -2.2f),
        p("olive_welti_room", "Olive-Welti Room Target", "In-Room Flat Loudspeaker Curve", PresetCategory.HARMAN_TARGET, 3.8f, 3.4f, 2.2f, 1.0f, 0.2f, -0.4f, -1.0f, -1.8f, -2.6f, -3.4f, -1.5f),
        p("bk_1974_hifi", "B&K 1974 Optimum Hi-Fi", "Bruel & Kjaer Studio House Curve", PresetCategory.HARMAN_TARGET, 3.0f, 2.8f, 1.8f, 0.8f, 0.0f, -0.4f, -0.8f, -1.4f, -2.2f, -3.0f, -1.2f),
        p("sonarworks_flat", "Sonarworks SoundID Flat", "Calibrated Studio Reference", PresetCategory.HARMAN_TARGET, 0.6f, 0.8f, 0.4f, -0.2f, 0.0f, 0.2f, 0.6f, 1.0f, 0.8f, 0.4f, -0.5f),
        p("sonarworks_harman", "Sonarworks + Harman Mix", "Hybrid Mastering Translation", PresetCategory.HARMAN_TARGET, 3.2f, 3.8f, 1.8f, 0.0f, -0.4f, 0.2f, 1.4f, 2.2f, 1.2f, 0.0f, -1.8f),
        p("etymotic_df", "Etymotic Diffuse Field", "Pure Pinna-Free Reference", PresetCategory.HARMAN_TARGET, 0.0f, 0.2f, -0.4f, -0.6f, 0.0f, 1.2f, 3.4f, 4.2f, 2.4f, 0.6f, -1.8f),
        p("oratory_universal", "Oratory1990 Universal", "Acoustic Mean Correction", PresetCategory.HARMAN_TARGET, 4.0f, 4.6f, 2.2f, -0.4f, -0.8f, 0.2f, 1.6f, 2.8f, 1.4f, -0.2f, -2.2f),
        p("knowles_preferred", "Knowles Balanced Armature", "Knowles 2022 Treble Extension", PresetCategory.HARMAN_TARGET, 4.4f, 4.0f, 1.6f, -0.4f, -0.6f, 0.4f, 2.2f, 3.6f, 3.2f, 2.8f, -2.4f),
        p("usound_target", "USound 2021 Reference", "MEMS Micro-Speaker Target", PresetCategory.HARMAN_TARGET, 4.8f, 4.4f, 2.0f, -0.2f, -0.4f, 0.6f, 2.0f, 3.0f, 2.4f, 1.8f, -2.2f),
        p("apple_spatial_eq", "Apple Adaptive Neutral", "Spatial Audio Reference Curve", PresetCategory.HARMAN_TARGET, 3.4f, 3.8f, 2.0f, 0.2f, -0.2f, 0.4f, 1.6f, 2.6f, 1.8f, 0.6f, -1.8f),
        p("free_field_flat", "Free-Field Anechoic", "0-Degree Direct Sound Target", PresetCategory.HARMAN_TARGET, 0.2f, 0.4f, 0.2f, 0.0f, 0.0f, 0.8f, 2.4f, 3.8f, 2.8f, 1.2f, -1.5f),
        p("jms_harman_warm", "JMS Harman Warmth", "Gentle Mid-Bass & Silky Top", PresetCategory.HARMAN_TARGET, 3.6f, 4.4f, 2.6f, 0.6f, -0.2f, 0.0f, 1.0f, 1.8f, 0.8f, -0.6f, -2.0f),
        p("meta_tilted_df", "JM-1 Tilted Diffuse Field", "Modern Head-Simulator Target", PresetCategory.HARMAN_TARGET, 4.0f, 3.6f, 1.4f, -0.4f, -0.6f, 0.2f, 1.8f, 2.8f, 1.6f, 0.2f, -2.0f),
        p("iso_226_loudness", "ISO-226 Equal Loudness", "Fletcher-Munson Low Volume", PresetCategory.HARMAN_TARGET, 6.2f, 4.8f, 2.2f, 0.4f, -0.6f, -0.8f, 0.4f, 2.2f, 3.0f, 3.4f, -2.8f),
        p("thx_reference", "THX Reference Cinema", "X-Curve High-Frequency Roll", PresetCategory.HARMAN_TARGET, 4.6f, 4.2f, 2.4f, 0.8f, 0.2f, 0.0f, -0.4f, -1.2f, -2.2f, -3.4f, -2.0f),
        p("dolby_atmos_target", "Dolby Atmos Music Target", "Spatial Headroom & Sub Weight", PresetCategory.HARMAN_TARGET, 4.4f, 4.0f, 1.8f, 0.0f, -0.4f, 0.4f, 1.8f, 2.8f, 2.2f, 1.2f, -2.2f)
    )

    val headphones: List<EqPreset> = listOf(
        p("hp_hd600", "Sennheiser HD 600", "Oratory1990 · Sub-Bass Extension", PresetCategory.HEADPHONES, 5.8f, 3.6f, 0.8f, -1.2f, -0.6f, 0.2f, -0.4f, -1.6f, 0.8f, 2.2f, -2.5f),
        p("hp_hd650", "Sennheiser HD 650", "Oratory1990 · Veil Removal + Sub", PresetCategory.HEADPHONES, 5.6f, 3.2f, -0.4f, -1.8f, -0.8f, 0.4f, 0.8f, 1.4f, 2.6f, 3.2f, -2.4f),
        p("hp_hd660s2", "Sennheiser HD 660S2", "Harman Target Correction", PresetCategory.HEADPHONES, 4.2f, 2.6f, 0.2f, -1.0f, -0.4f, 0.6f, 1.4f, 2.2f, 1.6f, 2.0f, -2.0f),
        p("hp_hd800s", "Sennheiser HD 800S", "Taming 6kHz Peak + Harman Bass", PresetCategory.HEADPHONES, 5.4f, 4.0f, 1.2f, -0.4f, -0.2f, 0.8f, 1.6f, -3.8f, -1.4f, 1.2f, -2.5f),
        p("hp_hd560s", "Sennheiser HD 560S", "Warm Analytical Balance", PresetCategory.HEADPHONES, 4.4f, 3.0f, 0.6f, -0.4f, 0.0f, 0.4f, -0.6f, -1.8f, 0.4f, 1.4f, -2.0f),
        p("hp_hd280pro", "Sennheiser HD 280 Pro", "Studio Isolation Calibration", PresetCategory.HEADPHONES, 3.2f, 2.4f, 0.8f, -0.8f, -0.4f, 0.8f, 2.2f, 2.8f, 1.6f, 0.8f, -1.6f),
        p("hp_momentum4", "Sennheiser Momentum 4", "De-Bloated Mid-Bass + Clarity", PresetCategory.HEADPHONES, -1.8f, -3.4f, -2.8f, -0.8f, 0.8f, 1.4f, 2.2f, 2.6f, 1.4f, 0.8f, -1.2f),
        p("hp_dt770_80", "Beyerdynamic DT 770 (80Ω)", "Tame Beyer Treble + Clean Mids", PresetCategory.HEADPHONES, 1.8f, 1.2f, -0.6f, -1.2f, 0.8f, 1.6f, 1.2f, -2.4f, -4.2f, 0.8f, -1.4f),
        p("hp_dt770_250", "Beyerdynamic DT 770 (250Ω)", "Studio Harman Calibration", PresetCategory.HEADPHONES, 2.4f, 1.6f, -0.4f, -1.0f, 0.6f, 1.4f, 1.6f, -2.8f, -4.6f, 0.4f, -1.5f),
        p("hp_dt880", "Beyerdynamic DT 880 Pro", "Semi-Open Neutral + Sub Fill", PresetCategory.HEADPHONES, 4.8f, 3.2f, 0.8f, -0.6f, 0.2f, 0.8f, 0.4f, -2.6f, -3.2f, 0.6f, -2.2f),
        p("hp_dt990", "Beyerdynamic DT 990 Pro", "Smooth 8kHz Spike + Mid Body", PresetCategory.HEADPHONES, 3.6f, 1.8f, -1.4f, -1.8f, 1.0f, 1.8f, 1.2f, -3.4f, -5.2f, -0.4f, -1.8f),
        p("hp_dt1990", "Beyerdynamic DT 1990 Pro", "Analytical Pads Harman Match", PresetCategory.HEADPHONES, 4.0f, 2.8f, 0.4f, -0.8f, 0.4f, 1.2f, 0.8f, -2.2f, -4.0f, 0.8f, -1.8f),
        p("hp_xm5", "Sony WH-1000XM5", "Oratory1990 · Clean Mid-Bass", PresetCategory.HEADPHONES, 0.4f, -2.6f, -3.8f, -2.2f, 0.6f, 1.8f, 2.8f, 3.2f, 2.0f, 1.2f, -1.6f),
        p("hp_xm4", "Sony WH-1000XM4", "Tame 125Hz Boom + Airy Vocals", PresetCategory.HEADPHONES, 0.8f, -3.2f, -4.4f, -2.6f, 0.8f, 2.0f, 3.2f, 3.6f, 2.2f, 1.4f, -1.8f),
        p("hp_mdr7506", "Sony MDR-7506", "Broadcast Monitor De-Harsh", PresetCategory.HEADPHONES, 3.8f, 2.6f, 0.6f, -0.8f, 0.4f, 0.2f, -1.8f, -3.2f, -1.6f, 1.0f, -1.8f),
        p("hp_mdrz1r", "Sony MDR-Z1R", "Flagship Harman Refinement", PresetCategory.HEADPHONES, 1.8f, 0.4f, -1.4f, -1.2f, 0.6f, 1.4f, 2.4f, -1.2f, -2.6f, 1.2f, -1.4f),
        p("hp_m50x", "Audio-Technica ATH-M50x", "Reduce Upper-Bass + Open Mids", PresetCategory.HEADPHONES, 1.6f, 0.4f, -1.8f, -1.6f, 0.8f, 1.4f, 1.8f, -0.8f, -2.2f, 1.2f, -1.4f),
        p("hp_m40x", "Audio-Technica ATH-M40x", "Flat Studio Monitor Curve", PresetCategory.HEADPHONES, 2.2f, 1.2f, -0.6f, -0.8f, 0.6f, 1.0f, 1.4f, 0.6f, -1.4f, 0.8f, -1.2f),
        p("hp_r70x", "Audio-Technica ATH-R70x", "Reference Open-Back Sub Boost", PresetCategory.HEADPHONES, 5.2f, 3.6f, 0.8f, -1.0f, -0.6f, 0.4f, 1.2f, 1.6f, 1.0f, 1.8f, -2.2f),
        p("hp_k702", "AKG K702", "Soundstage Sub-Bass Fill", PresetCategory.HEADPHONES, 6.0f, 4.2f, 1.4f, -0.2f, -0.4f, 0.2f, -1.4f, -0.8f, -1.2f, 1.4f, -2.6f),
        p("hp_k712", "AKG K712 Pro", "Mastering Neutralization", PresetCategory.HEADPHONES, 4.6f, 2.8f, 0.0f, -1.2f, -0.4f, 0.6f, 0.8f, 1.2f, -1.4f, 1.2f, -2.0f),
        p("hp_k371", "AKG K371", "Fine-Tuned Harman Perfection", PresetCategory.HEADPHONES, 0.4f, 0.6f, 0.2f, 0.4f, 0.2f, -0.2f, 0.4f, -0.8f, 0.6f, 0.8f, -0.5f),
        p("hp_k240", "AKG K240 Studio", "Classic Semi-Open Balance", PresetCategory.HEADPHONES, 5.4f, 3.8f, 1.0f, -1.4f, -0.8f, 0.6f, 1.4f, 2.0f, 0.8f, 1.6f, -2.4f),
        p("hp_sundara", "HIFIMAN Sundara", "Planar Sub-Bass + 2kHz Presence", PresetCategory.HEADPHONES, 5.2f, 3.4f, 1.0f, 0.0f, -0.4f, 0.2f, 1.8f, 0.6f, -1.4f, 0.6f, -2.2f),
        p("hp_ananda", "HIFIMAN Ananda", "Planar Harman Low Shelf", PresetCategory.HEADPHONES, 4.8f, 3.2f, 0.8f, -0.2f, -0.4f, 0.4f, 1.6f, 0.4f, -1.8f, 0.4f, -2.0f),
        p("hp_arya", "HIFIMAN Arya Organic", "Tame Bright Treble + Deep Sub", PresetCategory.HEADPHONES, 4.4f, 3.0f, 0.8f, 0.0f, -0.2f, 0.6f, 1.4f, -1.2f, -2.4f, 0.2f, -2.0f),
        p("hp_he400se", "HIFIMAN HE400se", "Budget Planar Harman Target", PresetCategory.HEADPHONES, 5.6f, 3.8f, 1.2f, 0.2f, -0.4f, 0.4f, 2.2f, 1.0f, -1.6f, 0.8f, -2.4f),
        p("hp_clear_mg", "Focal Clear MG", "Open Dynamic Punch + Air", PresetCategory.HEADPHONES, 4.2f, 2.6f, 0.4f, -0.6f, -0.4f, 0.4f, 1.2f, 2.0f, 1.8f, 1.4f, -2.0f),
        p("hp_utopia", "Focal Utopia", "Flagship Beryllium Calibration", PresetCategory.HEADPHONES, 4.0f, 2.4f, 0.2f, -0.4f, -0.2f, 0.2f, 0.8f, 0.4f, -1.2f, 1.0f, -1.8f),
        p("hp_bathys", "Focal Bathys", "DAC Mode Harman Polish", PresetCategory.HEADPHONES, 1.6f, 0.8f, -0.8f, -0.8f, 0.4f, 0.8f, 1.4f, 1.8f, 1.0f, 0.8f, -1.0f),
        p("hp_lcdx", "Audeze LCD-X (2021)", "Linear Planar + Upper-Mid Fill", PresetCategory.HEADPHONES, 4.6f, 3.0f, 0.8f, -0.2f, -0.4f, 0.4f, 2.6f, 3.8f, 1.6f, 1.2f, -2.2f),
        p("hp_lcd2c", "Audeze LCD-2 Classic", "Audeze Dark House to Harman", PresetCategory.HEADPHONES, 4.2f, 2.8f, 0.6f, -0.4f, -0.2f, 0.6f, 2.8f, 4.4f, 2.4f, 2.0f, -2.4f),
        p("hp_maxwell", "Audeze Maxwell", "Immersive Planar Tuning", PresetCategory.HEADPHONES, 2.2f, 1.4f, 0.2f, -0.4f, 0.0f, 0.4f, 1.0f, 1.4f, 0.8f, 0.6f, -1.0f),
        p("hp_airpods_max", "Apple AirPods Max", "Harman Upper-Mid Compensation", PresetCategory.HEADPHONES, 1.8f, 0.8f, -0.6f, -0.8f, 0.2f, 0.8f, 2.2f, 3.0f, 1.6f, 1.8f, -1.6f),
        p("hp_qc_ultra", "Bose QuietComfort Ultra", "Tighten Bass + Crisp Detail", PresetCategory.HEADPHONES, 0.4f, -1.8f, -2.4f, -0.8f, 0.6f, 1.2f, 2.0f, 2.4f, 1.4f, 1.2f, -1.2f),
        p("hp_qc45", "Bose QuietComfort 45", "Tame 6kHz Sibilance + Smooth", PresetCategory.HEADPHONES, 1.4f, -1.2f, -1.6f, -0.4f, 0.4f, 1.0f, 1.8f, -1.6f, -2.2f, 0.8f, -1.0f),
        p("hp_srh840", "Shure SRH840A", "Tracking Studio Precision", PresetCategory.HEADPHONES, 2.0f, 1.2f, -0.8f, -1.0f, 0.4f, 0.8f, 1.6f, 1.2f, -1.4f, 1.0f, -1.2f),
        p("hp_srh1540", "Shure SRH1540", "Closed Reference Alcantara", PresetCategory.HEADPHONES, 0.8f, -0.8f, -1.4f, -0.6f, 0.4f, 1.2f, 1.8f, 2.2f, 0.6f, 1.0f, -1.2f),
        p("hp_sr80x", "Grado SR80x", "Tame 2kHz Bite + Add Sub", PresetCategory.HEADPHONES, 5.8f, 4.2f, 1.2f, -0.6f, -0.4f, 0.2f, -3.2f, -2.6f, -1.2f, 0.8f, -2.6f),
        p("hp_shp9500", "Philips SHP9500", "Open Air Sub-Bass + Smooth 6k", PresetCategory.HEADPHONES, 6.2f, 4.4f, 1.6f, -0.2f, -0.4f, 0.2f, 0.8f, -2.0f, -1.4f, 0.8f, -2.6f),
        p("hp_x2hr", "Philips Fidelio X2HR", "Fun V-Shape to Studio Linear", PresetCategory.HEADPHONES, 3.2f, 1.2f, -1.4f, -1.4f, 0.2f, 1.0f, 1.8f, -1.2f, -2.4f, 1.0f, -1.4f),
        p("hp_meze99", "Meze 99 Classics", "Clean Up 250Hz Bloom", PresetCategory.HEADPHONES, 0.6f, -2.2f, -3.6f, -3.2f, -0.4f, 1.4f, 2.4f, 2.8f, 1.6f, 1.4f, -1.4f),
        p("hp_meze109", "Meze 109 Pro", "Warm Musicality + Smooth Air", PresetCategory.HEADPHONES, 3.4f, 2.2f, 0.2f, -0.8f, -0.2f, 0.6f, 1.4f, -0.6f, -1.8f, 0.6f, -1.6f),
        p("hp_px8", "Bowers & Wilkins Px8", "Reference Studio Calibration", PresetCategory.HEADPHONES, 0.4f, -1.6f, -2.6f, -1.2f, 0.4f, 1.2f, 2.0f, 1.6f, -0.8f, 0.8f, -1.2f),
        p("hp_beats_sp", "Beats Studio Pro", "Modern Neutral Contour", PresetCategory.HEADPHONES, 1.8f, 0.4f, -1.0f, -0.8f, 0.4f, 1.0f, 1.8f, 2.4f, 1.2f, 1.0f, -1.2f),
        p("hp_h95", "Bang & Olufsen H95", "Nordic Warm Reference", PresetCategory.HEADPHONES, 1.6f, 0.4f, -1.0f, -0.8f, 0.2f, 0.8f, 1.6f, 2.2f, 1.4f, 1.2f, -1.2f),
        p("hp_hix65", "Austrian Audio Hi-X65", "Vienna Mastering Open-Back", PresetCategory.HEADPHONES, 4.2f, 2.8f, 0.8f, -0.4f, 0.0f, 0.6f, 1.0f, -1.8f, -2.2f, 0.8f, -1.8f),
        p("hp_nth100", "Rode NTH-100", "Broadcast Flat Calibration", PresetCategory.HEADPHONES, 3.0f, 1.8f, 0.0f, -1.0f, -0.4f, 0.6f, 1.8f, 2.6f, 2.0f, 1.6f, -1.6f),
        p("hp_atrium", "ZMF Atrium", "Bio-Cellulose Musical Target", PresetCategory.HEADPHONES, 3.6f, 2.4f, 0.4f, -1.0f, -0.4f, 0.4f, 1.6f, 2.2f, 1.2f, 1.0f, -1.8f)
    )
}
