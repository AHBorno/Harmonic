package com.example.audio

import com.example.model.EqPreset
import java.util.Locale
import kotlin.math.roundToInt

data class AutoEqInput(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val genre: String = "",
    val durationMs: Long = 0L,
    val channelCount: Int = 2,
    val sampleRateHz: Int = 44100,
    val bitrateBps: Int = 0,
    val mimeType: String = "",
    val outputKind: AudioOutputKind = AudioOutputKind.SPEAKER,
    val hourOfDay: Int = 12,
    val volumeRatio: Float = 0.6f
)

data class AutoEqDecision(
    val presetId: String,
    val presetName: String,
    val bandsDb: List<Float>,
    val bassDb: Float,
    val trebleDb: Float,
    val preampDb: Float,
    val reason: String,
    val outputLabel: String
)

private data class GenreMatchRule(
    val presetId: String,
    val label: String,
    val keywords: List<String>
)

/**
 * Pure, event-driven Auto-Adapt EQ Engine.
 * Matches current music's genre, acoustic cues, stream format (channels/sample-rate/bitrate),
 * output transducer (Wired/USB/Bluetooth/Speaker), and ISO-226 listening-volume loudness contour,
 * without background polling or microphone permissions.
 */
object AutoEqSelector {

    private val presetMap: Map<String, EqPreset> by lazy {
        EqPresetCatalog.allBuiltInPresets.associateBy { it.id }
    }

    private val genreRules: List<GenreMatchRule> = listOf(
        GenreMatchRule(
            presetId = "gn_podcast",
            label = "Spoken / Voice",
            keywords = listOf(
                "podcast", "audiobook", "speech", "interview", "lecture", "talk",
                "commentary", "narration", "monologue", "dialogue", "spoken"
            )
        ),
        GenreMatchRule(
            presetId = "gn_asmr",
            label = "Binaural / ASMR",
            keywords = listOf("asmr", "binaural", "whisper")
        ),
        GenreMatchRule(
            presetId = "gn_bollywood",
            label = "Hindi / South Asian",
            keywords = listOf(
                "hindi", "bollywood", "punjabi", "desi", "urdu", "bengali", "bangla",
                "tamil", "telugu", "sufi", "ghazal", "qawwali", "indian", "sitar", "tabla",
                "arijit", "mitraz", "rahman", "coke studio"
            )
        ),
        GenreMatchRule(
            presetId = "gn_kpop",
            label = "K-Pop / J-Pop",
            keywords = listOf("k-pop", "kpop", "j-pop", "jpop", "bts", "blackpink", "newjeans", "anime")
        ),
        GenreMatchRule(
            presetId = "gn_trap",
            label = "Trap / 808",
            keywords = listOf("trap", "808", "drill", "phonk")
        ),
        GenreMatchRule(
            presetId = "gn_rap",
            label = "Lyrical Rap",
            keywords = listOf("rap", "boom bap", "freestyle", "mc ", "eminem", "kendrick")
        ),
        GenreMatchRule(
            presetId = "gn_hiphop",
            label = "Hip-Hop",
            keywords = listOf("hip-hop", "hiphop", "hip hop", "g-funk")
        ),
        GenreMatchRule(
            presetId = "gn_dnb",
            label = "Drum & Bass",
            keywords = listOf("drum & bass", "drum and bass", "dnb", "jungle", "liquid dnb")
        ),
        GenreMatchRule(
            presetId = "gn_dubstep",
            label = "Dubstep / Bass",
            keywords = listOf("dubstep", "riddim", "brostep", "bass music")
        ),
        GenreMatchRule(
            presetId = "gn_techno",
            label = "Techno",
            keywords = listOf("techno", "industrial", "minimal", "berlin")
        ),
        GenreMatchRule(
            presetId = "gn_deep_house",
            label = "Deep House",
            keywords = listOf("deep house", "house", "tropical house", "progressive house")
        ),
        GenreMatchRule(
            presetId = "gn_trance",
            label = "Trance",
            keywords = listOf("trance", "psytrance", "uplifting", "eurodance")
        ),
        GenreMatchRule(
            presetId = "gn_edm",
            label = "EDM / Electronic",
            keywords = listOf("edm", "electronic", "electro", "dance", "club", "festival", "remix", "dj ")
        ),
        GenreMatchRule(
            presetId = "gn_synthwave",
            label = "Synthwave / Retro",
            keywords = listOf("synthwave", "retrowave", "vaporwave", "80s", "city pop")
        ),
        GenreMatchRule(
            presetId = "gn_lofi",
            label = "Lo-Fi / Chillhop",
            keywords = listOf("lo-fi", "lofi", "chillhop", "study beats", "chillout", "chill")
        ),
        GenreMatchRule(
            presetId = "gn_ambient",
            label = "Ambient / Atmospheric",
            keywords = listOf("ambient", "meditation", "sleep", "drone", "atmospheric", "space", "horizon")
        ),
        GenreMatchRule(
            presetId = "gn_orchestral",
            label = "Cinematic / OST",
            keywords = listOf(
                "soundtrack", "ost", "score", "cinematic", "cinema", "film",
                "epic", "trailer", "hans zimmer", "spatial", "dolby", "atmos"
            )
        ),
        GenreMatchRule(
            presetId = "gn_piano",
            label = "Solo Piano",
            keywords = listOf("piano", "nocturne", "chopin", "debussy", "sonata")
        ),
        GenreMatchRule(
            presetId = "gn_cello_bach",
            label = "Cello / Solo Strings",
            keywords = listOf("cello", "viola", "violin")
        ),
        GenreMatchRule(
            presetId = "gn_classical",
            label = "Classical / Chamber",
            keywords = listOf("classical", "symphony", "orchestra", "philharmonic", "concerto", "chamber", "opera", "aria")
        ),
        GenreMatchRule(
            presetId = "gn_vocal_jazz",
            label = "Vocal Jazz",
            keywords = listOf("vocal jazz", "sinatra", "ella", "billie holiday", "norah")
        ),
        GenreMatchRule(
            presetId = "gn_bossanova",
            label = "Bossa Nova",
            keywords = listOf("bossa", "samba", "joao gilberto")
        ),
        GenreMatchRule(
            presetId = "gn_jazz",
            label = "Jazz",
            keywords = listOf("jazz", "quartet", "bebop", "sax", "rhodes", "swing", "blue note")
        ),
        GenreMatchRule(
            presetId = "gn_neosoul",
            label = "Neo-Soul",
            keywords = listOf("neo-soul", "neosoul", "neo soul", "d'angelo", "erykah")
        ),
        GenreMatchRule(
            presetId = "gn_rnb",
            label = "R&B / Soul",
            keywords = listOf("r&b", "rnb", "rhythm and blues", "soul", "motown")
        ),
        GenreMatchRule(
            presetId = "gn_blues",
            label = "Blues",
            keywords = listOf("blues", "bb king", "stevie ray")
        ),
        GenreMatchRule(
            presetId = "gn_funk",
            label = "Funk / Groove",
            keywords = listOf("funk", "disco", "groove", "slap bass")
        ),
        GenreMatchRule(
            presetId = "gn_metalcore",
            label = "Metalcore",
            keywords = listOf("metalcore", "djent", "deathcore")
        ),
        GenreMatchRule(
            presetId = "gn_heavy_metal",
            label = "Heavy Metal",
            keywords = listOf("metal", "thrash", "heavy", "metallica", "iron maiden")
        ),
        GenreMatchRule(
            presetId = "gn_hard_rock",
            label = "Hard Rock",
            keywords = listOf("hard rock", "arena rock", "classic rock", "led zeppelin", "ac/dc")
        ),
        GenreMatchRule(
            presetId = "gn_punk",
            label = "Punk / Garage",
            keywords = listOf("punk", "garage", "pop punk")
        ),
        GenreMatchRule(
            presetId = "gn_alt_rock",
            label = "Rock / Alternative",
            keywords = listOf("rock", "alt rock", "alternative", "grunge", "shoegaze")
        ),
        GenreMatchRule(
            presetId = "gn_acoustic",
            label = "Acoustic / Unplugged",
            keywords = listOf("acoustic", "unplugged", "fingerstyle", "guitar", "folk", "singer-songwriter")
        ),
        GenreMatchRule(
            presetId = "gn_indie",
            label = "Indie / Dream Pop",
            keywords = listOf("indie", "dream pop", "bedroom pop")
        ),
        GenreMatchRule(
            presetId = "gn_reggae",
            label = "Reggae / Dub",
            keywords = listOf("reggae", "dub", "dancehall", "ska")
        ),
        GenreMatchRule(
            presetId = "gn_afrobeats",
            label = "Afrobeats",
            keywords = listOf("afrobeat", "afrobeats", "amapiano", "afropop")
        ),
        GenreMatchRule(
            presetId = "gn_latin",
            label = "Latin / Reggaeton",
            keywords = listOf("latin", "reggaeton", "salsa", "bachata", "corrido")
        ),
        GenreMatchRule(
            presetId = "gn_country",
            label = "Country",
            keywords = listOf("country", "americana", "bluegrass")
        ),
        GenreMatchRule(
            presetId = "gn_pop",
            label = "Pop",
            keywords = listOf("pop", "hit", "new song", "top 40", "dance pop")
        )
    )

    fun select(input: AutoEqInput): AutoEqDecision {
        val outputLabel = input.outputKind.label
        val combinedText = listOf(input.genre, input.title, input.artist, input.album)
            .joinToString(" ")
            .lowercase(Locale.ROOT)

        // 1. Identify base music/acoustic target
        val isMonoSpeech = input.channelCount == 1 && input.sampleRateHz in 1..24000
        val matchedRule = if (isMonoSpeech) {
            genreRules.firstOrNull { it.presetId == "gn_podcast" }
        } else {
            genreRules.firstOrNull { rule -> matchesAnyKeyword(combinedText, rule.keywords) }
        }

        val defaultPresetId = when {
            input.channelCount > 2 -> "dolby_atmos_target"
            input.outputKind == AudioOutputKind.SPEAKER -> "gn_small_spk"
            input.outputKind == AudioOutputKind.BLUETOOTH -> "harman_ie_2019"
            else -> "harman_oe_2018"
        }

        val chosenPresetId = matchedRule?.presetId ?: defaultPresetId
        val basePreset = presetMap[chosenPresetId]
            ?: presetMap["harman_oe_2018"]
            ?: EqPresetCatalog.allBuiltInPresets.first()

        // 2. Output-transducer acoustic compensation applied cleanly on top of the 10 bands
        val bands = basePreset.bandsDb.toMutableList()
        val deviceNotes = mutableListOf<String>()

        when (input.outputKind) {
            AudioOutputKind.SPEAKER -> {
                if (chosenPresetId != "gn_small_spk") {
                    // Phone speakers roll off steeply below 80 Hz and clip on deep 31Hz boosts
                    bands[0] = (bands[0] * 0.35f).coerceAtMost(2.5f)
                    bands[1] = (bands[1] * 0.65f + 0.8f).coerceIn(-4f, 6f)
                    bands[2] = (bands[2] + 1.4f).coerceIn(-6f, 8f)
                    bands[3] = (bands[3] + 0.8f).coerceIn(-6f, 8f)
                    bands[6] = (bands[6] + 0.6f).coerceIn(-6f, 8f)
                    bands[7] = (bands[7] + 0.6f).coerceIn(-6f, 8f)
                }
                deviceNotes += "Speaker excursion protection"
            }

            AudioOutputKind.BLUETOOTH -> {
                // Trim typical Bluetooth consumer 125–250Hz warmth bump & recover codec upper air
                bands[2] = (bands[2] - 0.8f).coerceIn(-8f, 10f)
                bands[3] = (bands[3] - 0.5f).coerceIn(-8f, 10f)
                bands[8] = (bands[8] + 0.7f).coerceIn(-8f, 10f)
                bands[9] = (bands[9] + 0.8f).coerceIn(-8f, 10f)
                deviceNotes += "BT clarity tuning"
            }

            AudioOutputKind.USB_HEADSET, AudioOutputKind.WIRED_HEADPHONES -> {
                if (input.sampleRateHz >= 48000 ||
                    input.mimeType.contains("flac", ignoreCase = true) ||
                    input.mimeType.contains("wav", ignoreCase = true)
                ) {
                    bands[9] = (bands[9] + 0.5f).coerceIn(-12f, 12f)
                    deviceNotes += "Hi-Res wired extension"
                }
            }
        }

        // 3. Compressed / low-bitrate artifact smoothing
        val isLowBitrate = input.bitrateBps in 1..140_000
        if (isLowBitrate) {
            bands[8] = (bands[8] - 0.8f).coerceIn(-12f, 12f)
            bands[9] = (bands[9] - 1.2f).coerceIn(-12f, 12f)
            deviceNotes += "Lossy sibilance trim"
        }

        // 4. ISO-226 Equal-Loudness contour via dedicated Bass & Treble tone stages
        val isSpoken = basePreset.id == "gn_podcast" || basePreset.id == "st_npr_voice"
        var bassDb = 0f
        var trebleDb = 0f

        when {
            isSpoken -> {
                bassDb = -1.5f
                trebleDb = 1.0f
            }

            input.volumeRatio in 0.01f..0.30f -> {
                // Quiet listening loses perceived sub-bass and high-frequency sparkle
                bassDb = if (input.outputKind == AudioOutputKind.SPEAKER) 1.5f else 2.5f
                trebleDb = 1.5f
                deviceNotes += "Low-vol ISO-226 warmth"
            }

            input.volumeRatio in 0.31f..0.50f -> {
                bassDb = if (input.outputKind == AudioOutputKind.SPEAKER) 0.5f else 1.0f
                trebleDb = 0.5f
            }

            input.volumeRatio >= 0.85f -> {
                // High-SPL protection: slightly tame piercing treble
                bassDb = 0f
                trebleDb = -0.5f
            }
        }

        val normalizedBands = bands.map { snapHalfDb(it.coerceIn(-15f, 15f)) }
        val peakBoost = normalizedBands.maxOrNull()?.coerceAtLeast(0f) ?: 0f
        val toneHeadroom = (bassDb.coerceAtLeast(0f) + trebleDb.coerceAtLeast(0f)) * 0.2f
        val safePreamp = snapHalfDb(
            minOf(basePreset.preampDb, -(peakBoost * 0.45f + toneHeadroom)).coerceIn(-6f, 0f)
        )

        val contentLabel = when {
            matchedRule != null -> "${matchedRule.label} matched"
            input.channelCount > 2 -> "Multichannel (${input.channelCount}ch) spatial mix"
            else -> "Harman reference profile"
        }

        val reasonParts = buildList {
            add(contentLabel)
            add(outputLabel)
            addAll(deviceNotes.take(2))
        }

        return AutoEqDecision(
            presetId = basePreset.id,
            presetName = basePreset.name,
            bandsDb = normalizedBands,
            bassDb = snapHalfDb(bassDb),
            trebleDb = snapHalfDb(trebleDb),
            preampDb = safePreamp,
            reason = reasonParts.joinToString(" · "),
            outputLabel = outputLabel
        )
    }

    private fun snapHalfDb(value: Float): Float = (value * 2f).roundToInt() / 2f

    private fun matchesAnyKeyword(text: String, keywords: List<String>): Boolean {
        if (text.isBlank()) return false
        return keywords.any { kw ->
            val trimmed = kw.trim()
            if (trimmed.length <= 3) {
                Regex("\\b${Regex.escape(trimmed)}\\b").containsMatchIn(text)
            } else {
                text.contains(kw)
            }
        }
    }
}
