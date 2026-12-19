package com.example

import android.media.AudioManager
import android.view.KeyEvent
import com.example.audio.AudioOutputKind
import com.example.audio.AutoDolbyInput
import com.example.audio.AutoDolbySelector
import com.example.audio.AutoEqInput
import com.example.audio.AutoEqSelector
import com.example.audio.EqCodeDecodeResult
import com.example.audio.EqPresetCatalog
import com.example.audio.EqShareCodeCodec
import com.example.audio.LofiAudioMath
import com.example.audio.SharedEqTune
import com.example.data.PlaybackResumeResolver
import com.example.data.SavedPlaybackState
import com.example.model.AudioEffectsState
import com.example.model.AudioTrack
import com.example.model.DolbyMode
import com.example.playback.HeadphoneButtonDetector
import com.example.playback.VolumeGestureDetector
import com.example.update.GitHubUpdateChecker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun eqPresetCatalog_hasHundredsOfValidTenBandPresets() {
        val presets = EqPresetCatalog.allBuiltInPresets
        assertTrue("Expected at least 160 presets, got ${presets.size}", presets.size >= 160)
        assertTrue(presets.any { it.name.contains("Harman", ignoreCase = true) })

        val uniqueIds = presets.map { it.id }.toSet()
        assertEquals("Preset IDs must be unique", presets.size, uniqueIds.size)

        presets.forEach { preset ->
            assertEquals("Preset ${preset.id} must have 10 bands", 10, preset.bandsDb.size)
            preset.bandsDb.forEach { gain ->
                assertTrue("Band gain out of range for ${preset.id}: $gain", gain in -15f..15f)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun headphoneButtonDetector_recognizesSingleDoubleAndTripleClicks() = runTest {
        var playPauseCount = 0
        var nextCount = 0
        var prevCount = 0

        val detector = HeadphoneButtonDetector(
            scope = this,
            onPlayPause = { playPauseCount++ },
            onNext = { nextCount++ },
            onPrevious = { prevCount++ }
        ).apply { windowMs = 300L }

        // Single click -> Play/Pause
        detector.registerClick("test")
        advanceTimeBy(350L)
        advanceUntilIdle()
        assertEquals(1, playPauseCount)
        assertEquals(0, nextCount)
        assertEquals(0, prevCount)

        // Double click -> Next
        detector.registerClick("test")
        advanceTimeBy(100L)
        detector.registerClick("test")
        advanceTimeBy(350L)
        advanceUntilIdle()
        assertEquals(1, playPauseCount)
        assertEquals(1, nextCount)
        assertEquals(0, prevCount)

        // Triple click -> Previous
        detector.registerClick("test")
        advanceTimeBy(80L)
        detector.registerClick("test")
        advanceTimeBy(80L)
        detector.registerClick("test")
        advanceUntilIdle()
        assertEquals(1, playPauseCount)
        assertEquals(1, nextCount)
        assertEquals(1, prevCount)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun headphoneButtonDetector_handlesDownUpActionUpOnlyAndAllHeadsetKeyCodes() = runTest {
        var playPauseCount = 0
        var nextCount = 0
        var prevCount = 0

        val detector = HeadphoneButtonDetector(
            scope = this,
            onPlayPause = { playPauseCount++ },
            onNext = { nextCount++ },
            onPrevious = { prevCount++ }
        ).apply { windowMs = 300L }

        // ACTION_DOWN + ACTION_UP for KEYCODE_HEADSETHOOK must count once (not twice)
        assertTrue(detector.handleKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, 0, 100L, 101L))
        assertTrue(detector.handleKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_UP, 0, 100L, 130L))
        advanceTimeBy(350L)
        assertEquals(1, playPauseCount)

        // ACTION_UP-only delivery (e.g. if OEM swallowed ACTION_DOWN) must still count once
        assertTrue(detector.handleKeyEvent(KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.ACTION_UP, 0, 200L, 220L))
        advanceTimeBy(100L)
        assertTrue(detector.handleKeyEvent(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.ACTION_UP, 0, 320L, 340L))
        advanceTimeBy(350L)
        assertEquals(1, nextCount)

        // Direct NEXT / PREVIOUS media keys
        assertTrue(detector.handleKeyEvent(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_DOWN, 0, 400L, 401L))
        assertTrue(detector.handleKeyEvent(KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.ACTION_DOWN, 0, 500L, 501L))
        assertEquals(2, nextCount)
        assertEquals(1, prevCount)

        // Unrelated key ignored
        assertFalse(detector.handleKeyEvent(KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_DOWN, 0, 600L, 601L))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun volumeGestureDetector_screenOffHoldChangesVolumeWithoutSkippingSong() = runTest {
        var nowMs = 1000L
        var currentVolume = 8
        var nextCount = 0
        var prevCount = 0
        var screenOff = true

        lateinit var detector: VolumeGestureDetector
        val fakeController = object : VolumeGestureDetector.StreamVolumeController {
            override fun adjustMusicVolume(direction: Int, showUi: Boolean) {
                val prev = currentVolume
                currentVolume = (currentVolume + if (direction == AudioManager.ADJUST_RAISE) 1 else -1).coerceIn(0, 15)
                detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, currentVolume, prev)
            }

            override fun setMusicVolumeSilent(volume: Int) {
                val prev = currentVolume
                currentVolume = volume.coerceIn(0, 15)
                detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, currentVolume, prev)
            }

            override fun currentMusicVolume(): Int = currentVolume
            override fun maxMusicVolume(): Int = 15
        }

        detector = VolumeGestureDetector(
            volumeController = fakeController,
            scope = this,
            onNextTrack = { nextCount++ },
            onPreviousTrack = { prevCount++ },
            clockMs = { nowMs },
            isScreenOffProvider = { screenOff },
            osKeyRepeatTimeoutMsProvider = { 500L }
        ).apply { holdThresholdMs = 350L }

        // 1. Screen-OFF VOLUME_CHANGED_ACTION safety (Pixel/AOSP): never skips songs on volume broadcasts
        currentVolume = 9
        detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, 9, 8)
        val waitMs = detector.computeBackgroundSingleClickWindowMs() + 50L
        nowMs += waitMs
        advanceTimeBy(waitMs)
        assertEquals(9, currentVolume)
        assertEquals("Screen-off VOLUME_CHANGED_ACTION must never skip", 0, nextCount)
        assertEquals(0, prevCount)

        // 2. Screen-ON background hold with 500ms OS initial key-repeat timeout -> must NOT skip song!
        screenOff = false
        currentVolume = 10
        detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, 10, 9)
        nowMs += 500L
        advanceTimeBy(500L)
        assertEquals("Hold must not skip before OS 500ms repeat arrives", 0, nextCount)

        currentVolume = 11
        detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, 11, 10)
        nowMs += 120L
        advanceTimeBy(120L)
        currentVolume = 12
        detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, 12, 11)
        nowMs += 900L
        advanceTimeBy(900L)
        assertEquals(12, currentVolume)
        assertEquals(0, nextCount)
        assertEquals(0, prevCount)

        // 3. Screen-ON background single Vol+ click -> no repeat within window -> restores volume 13 -> 12 and skips Next
        currentVolume = 13
        detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, 13, 12)
        nowMs += waitMs
        advanceTimeBy(waitMs)
        assertEquals(12, currentVolume)
        assertEquals(1, nextCount)
        assertEquals(0, prevCount)

        // 4. Screen-ON background single Vol- click -> restores volume 11 -> 12 and skips Previous
        currentVolume = 11
        detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, 11, 12)
        nowMs += waitMs
        advanceTimeBy(waitMs)
        assertEquals(12, currentVolume)
        assertEquals(1, nextCount)
        assertEquals(1, prevCount)

        // 5. Exact key hold (foreground/accessibility) -> self volume changes must never trigger skip
        assertTrue(detector.onForegroundKeyDown(KeyEvent.KEYCODE_VOLUME_UP, 0))
        nowMs += 400L
        advanceTimeBy(400L) // triggers hold loop & adjustMusicVolume -> fires onSystemVolumeChanged
        assertTrue(detector.onForegroundKeyUp(KeyEvent.KEYCODE_VOLUME_UP))
        nowMs += 900L
        advanceTimeBy(900L)
        assertTrue("Volume should have increased during hold", currentVolume > 12)
        assertEquals("Hold must not skip song", 1, nextCount)

        // 6. Exact key single click -> skips immediately on UP with zero volume change
        val volBeforeClick = currentVolume
        assertTrue(detector.onForegroundKeyDown(KeyEvent.KEYCODE_VOLUME_UP, 0))
        nowMs += 80L
        advanceTimeBy(80L)
        assertTrue(detector.onForegroundKeyUp(KeyEvent.KEYCODE_VOLUME_UP))
        assertEquals(2, nextCount)
        assertEquals(volBeforeClick, currentVolume)

        detector.cancel()
    }

    @Test
    fun autoDolbySelector_picksOptimalProfilesAcrossContentAndOutputContexts() {
        // 1. Multichannel 5.1 -> Atmos Cinema
        val multichannel = AutoDolbySelector.select(
            AutoDolbyInput(
                title = "Studio Demo",
                channelCount = 6,
                outputKind = AudioOutputKind.WIRED_HEADPHONES
            )
        )
        assertEquals(DolbyMode.ATMOS_MOVIE, multichannel.mode)
        assertTrue(multichannel.surroundWidth >= 0.85f)

        // 2. Spoken / Podcast -> Atmos Voice with dialogue boost
        val podcast = AutoDolbySelector.select(
            AutoDolbyInput(
                title = "Tech Podcast Ep. 42",
                artist = "Daily Talk",
                outputKind = AudioOutputKind.BLUETOOTH
            )
        )
        assertEquals(DolbyMode.ATMOS_VOICE, podcast.mode)
        assertTrue(podcast.dialogueEnhancer >= 0.8f)

        // 3. Movie Soundtrack / Orchestral -> Atmos Cinema
        val cinema = AutoDolbySelector.select(
            AutoDolbyInput(
                title = "Cornfield Chase (Interstellar OST)",
                artist = "Hans Zimmer",
                outputKind = AudioOutputKind.WIRED_HEADPHONES
            )
        )
        assertEquals(DolbyMode.ATMOS_MOVIE, cinema.mode)

        // 4. Late-night quiet listening -> Atmos Night with volume leveler
        val night = AutoDolbySelector.select(
            AutoDolbyInput(
                title = "Midnight Jazz",
                artist = "Trio",
                hourOfDay = 23,
                volumeRatio = 0.25f,
                nightDetectionEnabled = true,
                outputKind = AudioOutputKind.WIRED_HEADPHONES
            )
        )
        assertEquals(DolbyMode.ATMOS_NIGHT, night.mode)
        assertTrue(night.volumeLeveler)

        // 5. Same track with Smart Night OFF -> Atmos Music
        val musicNightOff = AutoDolbySelector.select(
            AutoDolbyInput(
                title = "Midnight Jazz",
                artist = "Trio",
                hourOfDay = 23,
                volumeRatio = 0.25f,
                nightDetectionEnabled = false,
                outputKind = AudioOutputKind.WIRED_HEADPHONES
            )
        )
        assertEquals(DolbyMode.ATMOS_MUSIC, musicNightOff.mode)

        // 6. Standard stereo music on speaker gets tighter width than on headphones
        val speakerMusic = AutoDolbySelector.select(
            AutoDolbyInput(
                title = "Alfaazo",
                artist = "MITRAZ",
                hourOfDay = 15,
                volumeRatio = 0.7f,
                outputKind = AudioOutputKind.SPEAKER
            )
        )
        val headphoneMusic = AutoDolbySelector.select(
            AutoDolbyInput(
                title = "Alfaazo",
                artist = "MITRAZ",
                hourOfDay = 15,
                volumeRatio = 0.7f,
                outputKind = AudioOutputKind.WIRED_HEADPHONES
            )
        )
        assertEquals(DolbyMode.ATMOS_MUSIC, speakerMusic.mode)
        assertEquals(DolbyMode.ATMOS_MUSIC, headphoneMusic.mode)
        assertTrue(headphoneMusic.surroundWidth > speakerMusic.surroundWidth)
    }

    @Test
    fun autoEqSelector_adaptsPresetAndBandsToMusicDeviceAndLoudness() {
        // 1. Hindi / Bollywood track -> Bollywood & Indian Classical curve
        val hindiWired = AutoEqSelector.select(
            AutoEqInput(
                title = "Alfaazo - @MITRAZ | New Hindi Music",
                artist = "Big Bang Music",
                outputKind = AudioOutputKind.WIRED_HEADPHONES,
                volumeRatio = 0.65f
            )
        )
        assertEquals("gn_bollywood", hindiWired.presetId)
        assertEquals(10, hindiWired.bandsDb.size)

        // 2. Same track on Device Speaker caps 31Hz sub-bass to prevent speaker distortion
        val hindiSpeaker = AutoEqSelector.select(
            AutoEqInput(
                title = "Alfaazo - @MITRAZ | New Hindi Music",
                artist = "Big Bang Music",
                outputKind = AudioOutputKind.SPEAKER,
                volumeRatio = 0.65f
            )
        )
        assertTrue(hindiSpeaker.bandsDb[0] <= 2.5f)
        assertTrue(hindiSpeaker.bandsDb[0] < hindiWired.bandsDb[0])

        // 3. Low volume listening boosts Bass & Treble via ISO-226 loudness contour
        val quietWired = AutoEqSelector.select(
            AutoEqInput(
                title = "Alfaazo - @MITRAZ | New Hindi Music",
                artist = "Big Bang Music",
                outputKind = AudioOutputKind.WIRED_HEADPHONES,
                volumeRatio = 0.18f
            )
        )
        assertTrue(quietWired.bassDb > hindiWired.bassDb)
        assertTrue(quietWired.trebleDb > hindiWired.trebleDb)

        // 4. Podcast / Voice -> Podcast & Audiobook curve with bass roll-off
        val podcast = AutoEqSelector.select(
            AutoEqInput(
                title = "Science Podcast Ep. 99",
                outputKind = AudioOutputKind.BLUETOOTH,
                volumeRatio = 0.6f
            )
        )
        assertEquals("gn_podcast", podcast.presetId)
        assertTrue(podcast.bassDb < 0f)
        assertTrue(podcast.trebleDb > 0f)

        // 5. Generic track defaults to Harman OE 2018 on headphones and Small Speaker on speaker
        val genericWired = AutoEqSelector.select(
            AutoEqInput(
                title = "Track 01",
                artist = "Studio Artist",
                outputKind = AudioOutputKind.WIRED_HEADPHONES
            )
        )
        val genericSpeaker = AutoEqSelector.select(
            AutoEqInput(
                title = "Track 01",
                artist = "Studio Artist",
                outputKind = AudioOutputKind.SPEAKER
            )
        )
        assertEquals("harman_oe_2018", genericWired.presetId)
        assertEquals("gn_small_spk", genericSpeaker.presetId)
    }

    @Test
    fun playbackResumeResolver_restoresLastTrackAndTimestampAcrossColdStarts() {
        val tracks = listOf(
            AudioTrack(
                id = "builtin_rhodes",
                title = "Obsidian Rhodes",
                artist = "Harmonic",
                album = "Ref",
                uriString = "android.resource://com.example/1",
                durationMs = 14_000L
            ),
            AudioTrack(
                id = "ms_42",
                title = "Alfaazo",
                artist = "MITRAZ",
                album = "Single",
                uriString = "content://media/external/audio/media/42",
                durationMs = 160_000L
            )
        )

        // 1. Cold start restores exact saved track & timestamp
        val restored = PlaybackResumeResolver.resolve(
            tracks = tracks,
            activeControllerTrackId = null,
            activeControllerPositionMs = 0L,
            preferActiveController = false,
            savedState = SavedPlaybackState(
                trackId = "ms_42",
                trackUri = "content://media/external/audio/media/42",
                positionMs = 64_250L
            )
        )
        assertTrue(restored.matchedSavedTrack)
        assertEquals(1, restored.trackIndex)
        assertEquals(64_250L, restored.positionMs)

        // 2. Fallback by URI if MediaStore ID changed, and clamp timestamp safely inside track duration
        val byUri = PlaybackResumeResolver.resolve(
            tracks = tracks,
            activeControllerTrackId = null,
            activeControllerPositionMs = 0L,
            preferActiveController = false,
            savedState = SavedPlaybackState(
                trackId = "ms_old_id",
                trackUri = "content://media/external/audio/media/42",
                positionMs = 999_000L
            )
        )
        assertTrue(byUri.matchedSavedTrack)
        assertEquals(1, byUri.trackIndex)
        assertEquals(159_500L, byUri.positionMs)

        // 3. Active playback is preserved over saved state when returning from background
        val active = PlaybackResumeResolver.resolve(
            tracks = tracks,
            activeControllerTrackId = "builtin_rhodes",
            activeControllerPositionMs = 5_000L,
            preferActiveController = true,
            savedState = SavedPlaybackState(
                trackId = "ms_42",
                trackUri = "content://media/external/audio/media/42",
                positionMs = 64_250L
            )
        )
        assertFalse(active.matchedSavedTrack)
        assertEquals(0, active.trackIndex)
        assertEquals(5_000L, active.positionMs)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun volumeGestureDetector_ignoresOnScreenVolumeBarAndPreventsScreenOffDoubleAction() = runTest {
        var nowMs = 5_000L
        var currentVolume = 8
        var nextCount = 0
        var prevCount = 0
        var allowBroadcastGestures = false
        var screenOff = false

        lateinit var detector: VolumeGestureDetector
        val fakeController = object : VolumeGestureDetector.StreamVolumeController {
            override fun adjustMusicVolume(direction: Int, showUi: Boolean) {
                val prev = currentVolume
                currentVolume = (currentVolume + if (direction == AudioManager.ADJUST_RAISE) 1 else -1).coerceIn(0, 15)
                detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, currentVolume, prev)
            }

            override fun setMusicVolumeSilent(volume: Int) {
                val prev = currentVolume
                currentVolume = volume.coerceIn(0, 15)
                detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, currentVolume, prev)
            }

            override fun currentMusicVolume(): Int = currentVolume
            override fun maxMusicVolume(): Int = 15
        }

        detector = VolumeGestureDetector(
            volumeController = fakeController,
            scope = this,
            onNextTrack = { nextCount++ },
            onPreviousTrack = { prevCount++ },
            allowVolumeBroadcastGesturesProvider = { allowBroadcastGestures },
            clockMs = { nowMs },
            isScreenOffProvider = { screenOff },
            osKeyRepeatTimeoutMsProvider = { 500L }
        ).apply { holdThresholdMs = 350L }

        val waitMs = detector.computeBackgroundSingleClickWindowMs() + 50L

        // 1. Touching/sliding on-screen volume bar while Accessibility/Foreground is active -> NEVER triggers skip
        currentVolume = 9
        detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, 9, 8)
        nowMs += waitMs
        advanceTimeBy(waitMs)
        assertEquals(9, currentVolume)
        assertEquals(0, nextCount)
        assertEquals(0, prevCount)

        // 2. Multi-step jump on on-screen volume bar even in background fallback mode -> NEVER triggers skip
        allowBroadcastGestures = true
        currentVolume = 12
        detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, 12, 9)
        nowMs += waitMs
        advanceTimeBy(waitMs)
        assertEquals(12, currentVolume)
        assertEquals(0, nextCount)

        // 3. Screen-OFF single click when OS bumps volume BEFORE ACTION_DOWN -> skips song AND restores baseline
        allowBroadcastGestures = false
        screenOff = true
        currentVolume = 13
        detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, 13, 12)
        nowMs += 20L
        assertTrue(detector.onForegroundKeyDown(KeyEvent.KEYCODE_VOLUME_UP, 0, "Screen-Off Key"))
        nowMs += 70L
        advanceTimeBy(70L)
        assertTrue(detector.onForegroundKeyUp(KeyEvent.KEYCODE_VOLUME_UP, "Screen-Off Key"))
        advanceTimeBy(200L)
        assertEquals("Should skip to next track", 1, nextCount)
        assertEquals("Volume must stay restored at 12 (not 13)", 12, currentVolume)

        // 4. Screen-OFF single click when OS bumps volume AFTER ACTION_UP -> skips song AND reverts delayed OS bump
        nowMs += 400L
        assertTrue(detector.onForegroundKeyDown(KeyEvent.KEYCODE_VOLUME_DOWN, 0, "Screen-Off Key"))
        nowMs += 60L
        advanceTimeBy(60L)
        assertTrue(detector.onForegroundKeyUp(KeyEvent.KEYCODE_VOLUME_DOWN, "Screen-Off Key"))
        nowMs += 30L
        currentVolume = 11
        detector.onSystemVolumeChanged(AudioManager.STREAM_MUSIC, 11, 12)
        nowMs += 150L
        advanceTimeBy(180L)
        assertEquals("Should skip to previous track", 1, prevCount)
        assertEquals("Delayed OS volume drop must be reverted back to 12", 12, currentVolume)

        detector.cancel()
    }

    @Test
    fun eqShareCodeCodec_roundTripExtractionAndChecksumValidation() {
        val original = SharedEqTune(
            name = "Borno Studio V2",
            bandsDb = listOf(4.5f, 3.0f, 1.5f, -0.5f, -1.0f, 0.5f, 2.0f, 3.5f, 4.0f, 2.5f),
            bassDb = 5.5f,
            trebleDb = 1.5f,
            preampDb = -1.5f
        )

        val code = EqShareCodeCodec.encode(original)
        assertTrue("Code must start with HMQ1-, got $code", code.startsWith(EqShareCodeCodec.PREFIX))

        // Direct decode
        val decodedDirect = EqShareCodeCodec.decode(code)
        assertTrue(decodedDirect is EqCodeDecodeResult.Success)
        val tune = (decodedDirect as EqCodeDecodeResult.Success).tune
        assertEquals(original.name, tune.name)
        assertEquals(original.bandsDb, tune.bandsDb)
        assertEquals(original.bassDb, tune.bassDb, 0.001f)
        assertEquals(original.trebleDb, tune.trebleDb, 0.001f)
        assertEquals(original.preampDb, tune.preampDb, 0.001f)

        // Embedded inside a shared chat message
        val fromMessage = EqShareCodeCodec.decode("Try my custom EQ tune!\n$code\nSounds awesome!")
        assertTrue(fromMessage is EqCodeDecodeResult.Success)
        assertEquals(original.name, (fromMessage as EqCodeDecodeResult.Success).tune.name)

        // Tampered code fails CRC checksum
        val lastChar = code.last()
        val flipped = if (lastChar == 'A') 'B' else 'A'
        val tampered = code.dropLast(1) + flipped
        val tamperedResult = EqShareCodeCodec.decode(tampered)
        assertTrue("Tampered code should return Error", tamperedResult is EqCodeDecodeResult.Error)

        // Invalid prefix fails cleanly
        val invalidResult = EqShareCodeCodec.decode("NOT_A_CODE")
        assertTrue(invalidResult is EqCodeDecodeResult.Error)
    }

    @Test
    fun audioEffectsState_smartNightAndQuietLevelingIsOffByDefault() {
        val defaultState = AudioEffectsState()
        assertFalse(
            "Smart Night & Quiet Leveling must be OFF by default",
            defaultState.autoDolbyNightEnabled
        )
    }

    @Test
    fun githubUpdateChecker_enforcesDailyCheckSlugNormalizationAndSemVer() {
        // Daily check gating (once per 24h)
        assertTrue(GitHubUpdateChecker.shouldRunDailyCheck(lastCheckedMs = 0L, nowMs = 1_000L))
        assertFalse(
            GitHubUpdateChecker.shouldRunDailyCheck(
                lastCheckedMs = 10_000L,
                nowMs = 10_000L + GitHubUpdateChecker.ONE_DAY_MS - 1L
            )
        )
        assertTrue(
            GitHubUpdateChecker.shouldRunDailyCheck(
                lastCheckedMs = 10_000L,
                nowMs = 10_000L + GitHubUpdateChecker.ONE_DAY_MS
            )
        )

        // Repository slug normalization + configured default
        assertEquals("AHBorno/Harmonic", GitHubUpdateChecker.DEFAULT_REPO_SLUG)
        assertEquals(
            "AHBorno/Harmonic",
            GitHubUpdateChecker.normalizeRepoSlug("https://github.com/AHBorno/Harmonic")
        )
        assertEquals("octocat/harmonic", GitHubUpdateChecker.normalizeRepoSlug("octocat/harmonic"))
        assertEquals(
            "octocat/harmonic",
            GitHubUpdateChecker.normalizeRepoSlug("https://github.com/octocat/harmonic.git")
        )
        assertEquals(
            "octocat/harmonic",
            GitHubUpdateChecker.normalizeRepoSlug("https://github.com/octocat/harmonic/")
        )
        assertNull(GitHubUpdateChecker.normalizeRepoSlug("invalid-repo-only"))
        assertNull(GitHubUpdateChecker.normalizeRepoSlug(""))

        // Semantic version comparison against v1.0
        assertTrue(GitHubUpdateChecker.isNewerVersion("v1.0.1", "1.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("Harmonic-v1.1", "1.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("v1.1", "1.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("2.0.0", "1.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v1.0", "1.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v1.0.0", "1.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v0.9.9", "1.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v1.0.0-beta", "1.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("v1.1.0-beta", "1.0"))
    }

    @Test
    fun lofiAndSpatial4dControls_defaultsAndMathCurvesAreAccurate() {
        val defaults = AudioEffectsState()
        assertEquals(0f, defaults.lofiSlow, 0.0001f)
        assertEquals(0f, defaults.lofiReverb, 0.0001f)
        assertFalse(defaults.spatial4dEnabled)

        // Zero state -> unity speed/pitch, zero wet gain, unity dry gain, zero EQ contour
        assertFalse(LofiAudioMath.isSlowActive(0f))
        assertFalse(LofiAudioMath.isReverbActive(0f))
        assertEquals(1.0f, LofiAudioMath.computePlaybackSpeed(0f), 0.0001f)
        assertEquals(1.0f, LofiAudioMath.computePlaybackPitch(0f), 0.0001f)
        assertEquals(0f, LofiAudioMath.computeReverbWetGain(0f), 0.0001f)
        assertEquals(1.0f, LofiAudioMath.computeReverbDryGain(0f), 0.0001f)
        assertEquals(0f, LofiAudioMath.computeReverbFeedback(0f), 0.0001f)
        assertTrue(LofiAudioMath.computeWarmthContour(0f, 0f).all { it == 0f })

        // Active slow slows speed & pitch smoothly within safe 2-decimal bounds
        val midSpeed = LofiAudioMath.computePlaybackSpeed(0.5f)
        val fullSpeed = LofiAudioMath.computePlaybackSpeed(1.0f)
        assertTrue(midSpeed in 0.85f..0.92f)
        assertEquals(0.76f, fullSpeed, 0.001f)
        assertEquals(0.84f, LofiAudioMath.computePlaybackPitch(1.0f), 0.001f)

        // Calibrated active reverb delivers rich tail without clipping distortion
        assertTrue(LofiAudioMath.isReverbActive(0.4f))
        assertTrue(LofiAudioMath.computeReverbWetGain(0.4f) in 0.55f..0.65f)
        assertTrue(LofiAudioMath.computeReverbWetGain(1.0f) in 0.85f..0.95f)
        assertTrue(LofiAudioMath.computeReverbDryGain(1.0f) in 0.64f..0.72f)
        assertTrue(LofiAudioMath.computeReverbFeedback(1.0f) in 0.88f..0.92f)
        assertTrue(LofiAudioMath.computeReverbDamping(0.5f) in 0.30f..0.62f)
        assertEquals(0.88f, LofiAudioMath.softLimitSample(0.88f), 0.0001f)
        assertTrue(LofiAudioMath.softLimitSample(1.8f) in 0.90f..0.992f)
        assertTrue(LofiAudioMath.softLimitSample(-1.8f) in -0.992f..-0.90f)

        // Mixed 4D spatial pan: same side at modePhase=0, opposite sides at modePhase=PI
        val (sameVocal, sameMusic) = LofiAudioMath.compute4dPanTargets(
            orbitPhaseRad = Math.PI / 2.0,
            modePhaseRad = 0.0
        )
        assertTrue("Vocal & music should pan together to right ear", sameVocal > 0.7f && sameMusic > 0.7f)

        val (splitVocal, splitMusic) = LofiAudioMath.compute4dPanTargets(
            orbitPhaseRad = Math.PI / 2.0,
            modePhaseRad = Math.PI
        )
        assertTrue("Vocal & music should pan to opposite ears in split phase", splitVocal > 0.7f && splitMusic < -0.7f)

        val contour = LofiAudioMath.computeWarmthContour(0.8f, 0.7f)
        assertEquals(10, contour.size)
        assertTrue("16 kHz band should gently roll off for Lo-Fi warmth", contour[9] < -2.0f)
    }

    @Test
    fun eqPresetCatalog_includesAhbSpecialBuiltInPresetWithExactCurve() {
        val ahb = EqPresetCatalog.allBuiltInPresets.firstOrNull { it.id == "ahb_special" }
        assertTrue("AHB Special must exist as a built-in preset", ahb != null)
        assertEquals("AHB Special", ahb!!.name)
        assertFalse(ahb.isCustom)
        assertEquals(
            listOf(6f, 9f, 15f, 8f, 2f, -9f, 7f, -2f, 12f, 6f),
            ahb.bandsDb
        )
        // AHB Special is listed first in built-in presets while Harman OE 2018 Target stays default at startup
        assertEquals("ahb_special", EqPresetCatalog.allBuiltInPresets.first().id)
        assertEquals("harman_oe_2018", EqPresetCatalog.defaultStartupPreset.id)
        assertEquals("harman_oe_2018", AudioEffectsState().activePresetId)
    }

    @Test
    fun velocityTiltMath_computesSymmetricalBoundedTiltAndBlendsVelocity() {
        assertEquals(0f, com.example.ui.components.VelocityTiltMath.computeTiltDegrees(0f), 0.0001f)

        val rightTilt = com.example.ui.components.VelocityTiltMath.computeTiltDegrees(
            velocityPxPerSec = 1800f,
            maxTiltDeg = 16f,
            referenceSpeedPxPerSec = 1350f
        )
        val leftTilt = com.example.ui.components.VelocityTiltMath.computeTiltDegrees(
            velocityPxPerSec = -1800f,
            maxTiltDeg = 16f,
            referenceSpeedPxPerSec = 1350f
        )
        assertTrue("Positive velocity should tilt positively", rightTilt in 10f..16f)
        assertEquals("Velocity tilt should be symmetric", -rightTilt, leftTilt, 0.0001f)

        val extremeTilt = com.example.ui.components.VelocityTiltMath.computeTiltDegrees(
            velocityPxPerSec = 99_000f,
            maxTiltDeg = 16f
        )
        assertTrue("Saturation must stay within maxTiltDeg", extremeTilt <= 16f && extremeTilt > 15.9f)

        val blended = com.example.ui.components.VelocityTiltMath.blendVelocity(1000f, -1000f)
        assertEquals(-100f, blended, 0.001f)
    }
}


