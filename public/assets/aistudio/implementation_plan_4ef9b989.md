# Harmonic Playback Stability, Library Sections, Spotify Integration & Update Polish

Resolves the **Slow-to-0%** playback freeze and unresponsive Play/Pause bug, puts **AHB Special** first in the Equalizer presets list (keeping Harman as the first-launch default), adds horizontal marquee scrolling to preset subtitles, renames **4D Audio** to **8D Audio**, upgrades the **Library** with top navigation sections (**Tracks**, **Artists**, **Albums**, **Genres**, **Spotify**), integrates **Spotify** OAuth album import with **"Spotify"** badges, and internalizes the GitHub update repository so the user sees only the app version and **Check for Update** button.

---

## User Review & Critical Decisions

> [!IMPORTANT]
> **Confirmed & Revised Decisions**
> - **Slow-to-0% Failure Behavior**: Dropping **Slow** back to **0%** mid-playback stopped the song and froze **Play/Pause**, traced to an audio sink reconfiguration stall where `playWhenReady` remained active after audio drained.
> - **AHB Special Position vs. Startup Default**: **AHB Special** moves to position #1 at the very top of the Equalizer preset list, while **Harman OE 2018 Target** remains the active default on first app launch.
> - **Library Sections & Spotify Tab**: The Library gains a horizontal top section bar (**Tracks**, **Artists**, **Albums**, **Genres**, **Spotify**) alongside imported **"Spotify"** badges.
> - **Internal GitHub Update Checker**: The GitHub repository (`AHBorno/Harmonic`) is locked internally—removing the editable repository text field and leaving a clean version badge, status box, and **Check for Update** action.

> [!WARNING]
> **Important Spotify Playback & Credentials Note**
> 1. **Spotify Developer Client ID**: Connecting to real Spotify accounts and importing albums uses standard **Spotify OAuth 2.0 PKCE** and requires configuring your Spotify Client ID in the **AI Studio Secrets panel** (redirect URI: `harmonic://spotify-callback`).
> 2. **Audio Stream DRM Reality**: Spotify does **not** expose unencrypted full-song audio streams to third-party players (and has restricted 30-second preview URLs on many tracks). Tracks that provide an official preview stream—or imported Spotify tracks that you link/match to a local audio file on your device—play **directly inside Harmonic** with full **10-band Pro EQ**, **Preamp/Bass/Treble**, **Lo-Fi Slow/Reverb**, and **8D Audio**. For DRM-locked tracks without a preview or local audio match, Harmonic provides an explicit one-tap **"Open in Spotify"** or **"Link Local Audio"** action rather than faking playback.

---

## 1. Overview & Core Concept

- **What It Does**:
  1. Fixes the **Slow -> 0%** mid-stream audio sink deadlock with an atomic playback-boundary flush, protected stall watchdog, and resilient Play/Pause recovery.
  2. Promotes **AHB Special** to the top of the Equalizer preset list (keeping Harman as startup default), adds continuous sliding marquee text to preset subtitles, and renames **4D Audio** to **8D Audio**.
  3. Rebuilds the **Library** with top section tabs (**Tracks**, **Artists**, **Albums**, **Genres**, **Spotify**) for clean browsing by collection as well as individual songs.
  4. Adds **Spotify** connection & album import: sign in via OAuth PKCE, browse your saved Spotify albums or search/paste album links, import tracks into Harmonic with a crisp green **`Spotify`** badge, and play supported audio directly through Harmonic's full DSP pipeline.
  5. Simplifies the **App Version & Updates** card by hardcoding the GitHub repository internally and removing the manual repo text box.
- **Target Audience**: Listeners managing growing local and Spotify-linked libraries while shaping sound in real time with Harmonic's EQ, Lo-Fi, and 8D Spatial console.
- **Key Value**: Reliable glitch-free speed transitions, faster browsing by artist/album/Spotify, instant access to AHB Special, and a cleaner update panel with zero manual configuration.

---

## 2. User Experience & Visual Design

- **Key User Flows**:
  1. **Organized Library Sections (`Tracks`, `Artists`, `Albums`, `Genres`, `Spotify`)**:
     - Directly below the **Music Library** header and search bar, a scrollable horizontal pill bar lets the listener switch smoothly between **Tracks**, **Artists**, **Albums**, **Genres**, and **Spotify**.
     - **Tracks**: Displays the full searchable library with the fast A–Z scrollbar; any Spotify-imported track carries a compact green **`Spotify`** badge next to its title/subtitle.
     - **Artists / Albums / Genres**: Displays grouped cards showing artwork, track count, and artist/album titles; tapping a card expands or filters straight into its songs for instant playback.
     - **Spotify**: Dedicated hub to **Connect Spotify**, browse **Saved Albums** or **Search Albums**, and tap **Import Album** to save its tracks cleanly into Harmonic's library. Each imported track shows its **`Spotify`** badge and plays directly through Harmonic's Equalizer, Bass/Treble, Lo-Fi, and 8D Audio when a stream preview or linked local audio file is present (with easy local file pairing or external Spotify fallback if DRM-blocked).
  2. **Instant Slow-to-0% Recovery & Unbreakable Play/Pause**:
     - Dragging or resetting **Slow** back to **0%** performs a quick, clean stream boundary transition so audio resumes smoothly at `1.0x`, and Play/Pause remains responsive across player, mini-player, and headset controls.
  3. **Equalizer & 8D Console Refinements**:
     - **8D Audio** appears directly below **Preamp Gain** with updated `"8D Audio"` labels and `"Active · Wide mixed 8D orbit sweep"` status copy.
     - **AHB Special** sits as card #1 at the top of **Pro Equalizer Presets** (`Harman OE 2018 Target` remains active on fresh install).
     - Long preset subtitles slide smoothly horizontally via continuous marquee instead of truncating with `...`.
  4. **Streamlined App Version & Update Card**:
     - Displays the **Harmonic** version badge, last-checked timestamp/status box, **Check for Update** button, and **Update Now** button when a newer GitHub release is available—with no editable repository input field.
- **Visual Identity & Theme**:
  - Consistent Obsidian (`ObsidianBg`) and `ConsoleSurface` mastering aesthetic: Warm Amber active tabs and EQ controls, `DolbyCyan` accents for Reverb/8D Audio, and a subtle signature Spotify emerald pill (`#1DB954`-inspired high-contrast dark pill) exclusively for **`Spotify`** source badges and import actions.
  - All interactive section chips, album cards, track rows, and buttons enforce `48.dp` touch targets, `basicMarquee` on long titles/subtitles, and ripple feedback.
- **Interactive Feedback & Motion**:
  - Smooth horizontal section chip transitions, loading spinners during Spotify album fetches and GitHub release checks, clear empty states (e.g., Spotify setup/connect prompt), and zero idle background resource usage when paused or stopped.

---

## 3. Key Product Decisions & Trade-Offs

- **Decision 1 — Atomic Speed-Boundary Flush & Session-Level Play Recovery**:
  - *Chosen Approach*: Pause briefly around the current position when crossing between **Slow** and **0%** (`1.0x`), apply playback parameters, seek/re-prepare, and resume under an active-transition guard so the stall watchdog isn't canceled mid-switch. Also intercept Play commands so tapping Play while stalled triggers full sink recovery.
  - *Why*: Eliminates mid-stream audio sink drain stalls when toggling time-stretching off (`Slow -> 0%`) and prevents Play/Pause deadlocks where `playWhenReady` remains stuck `true`.
  - *Alternatives Considered*: Keeping pure mid-stream `setPlaybackParameters` calls—unreliable across Android audio HALs when resetting back to `1.0x`.

- **Decision 2 — Real Spotify OAuth 2.0 PKCE + Album Import + Honest Hybrid Playback**:
  - *Chosen Approach*: Implement standard OAuth 2.0 PKCE authentication against Spotify's official Web API (storing tokens securely in local settings, requiring a configured Spotify Client ID), fetch saved/searched albums and their tracks, mark imported songs with a **`Spotify`** source flag and badge, and support direct Harmonic playback (with full Pro EQ, Lo-Fi, and 8D Audio) via available Spotify audio preview URLs OR one-tap local audio file matching—while offering an **"Open in Spotify"** action when a track has no unencrypted stream.
  - *Why*: Strictly avoids fake mock data and prohibits DRM circumvention while still providing real album importing, library organization, `Spotify` badges, and full Harmonic DSP playback wherever playable audio exists.
  - *Alternatives Considered*: Using Spotify App Remote only (cannot pass audio through Harmonic's Pro EQ, Lo-Fi, or 8D DSP), or populating static fake Spotify albums (violates real-integration standards).

- **Decision 3 — Multi-Section Library Architecture**:
  - *Chosen Approach*: Drive **Tracks**, **Artists**, **Albums**, **Genres**, and **Spotify** from the unified library state in the ViewModel so imported local tracks and Spotify-imported tracks work together seamlessly across sections and playback queues.
  - *Why*: Users can view imported Spotify albums inside both **Spotify** and **Albums**, search across everything at once, and apply the same Pro EQ/Lo-Fi/8D settings uniformly.
  - *Alternatives Considered*: Maintaining a completely separate disconnected player screen for Spotify—creates duplicate queues and inconsistent EQ behavior.

- **Decision 4 — Internalized Update Repo & Preset Placement**:
  - *Chosen Approach*: Lock the GitHub update check endpoint internally to `AHBorno/Harmonic` and remove the repository input field from the UI. Place **AHB Special** at index 0 of the presets list while separating the startup default pointer to **Harman OE 2018 Target**. Add `basicMarquee` to preset subtitle rows and rename **4D Audio** UI text to **8D Audio**.
  - *Why*: Cleanly matches every UX request with zero breaking changes to existing saved user settings.
  - *Alternatives Considered*: Leaving the repo input read-only—clutters the card unnecessarily when the user asked to remove the input section.

---

## 4. Technical Architecture & Data Strategy

- **Architecture & Component Diagram**:

```text
┌───────────────────────────────────────────────────────────────────────────┐
│                         Harmonic Navigation Shell                         │
│  ┌─────────────────────────────────────────────────────────────────────┐  │
│  │ Library Screen                                                      │  │
│  │  • Top Section Tabs: [Tracks] [Artists] [Albums] [Genres] [Spotify] │  │
│  │  • Tracks/Groups: Search + Fast Scrollbar + [Spotify Badge] chips   │  │
│  │  • Spotify Hub: OAuth PKCE Connect · Saved/Search Albums · Import   │  │
│  └───────────────────────────────┬─────────────────────────────────────┘  │
│  ┌───────────────────────────────▼─────────────────────────────────────┐  │
│  │ Equalizer & Updates Screens                                         │  │
│  │  • Slow Slider (boundary flush at 0%) · 8D Audio Toggle             │  │
│  │  • Presets: [#1 AHB Special] + Marquee Sub-Text (Harman default)    │  │
│  │  • Updates Card: Version Badge + Status + [Check for Update] only   │  │
│  └───────────────────────────────┬─────────────────────────────────────┘  │
└──────────────────────────────────┼────────────────────────────────────────┘
                                   ▼ ViewModel + Local Settings / Spotify API
┌───────────────────────────────────────────────────────────────────────────┐
│        Playback Service, Spotify API Client & GitHub Release Checker      │
│  • Playback: Speed-boundary flush, Watchdog guard & stalled-Play recovery │
│  • Spotify Client: OAuth PKCE token exchange + Album/Track metadata fetch │
│  • Update Checker: Internal repo target (no user input) + daily check     │
│  • Zero Idle Work: Releases DSP/PCM buffers & timers when paused/stopped  │
└───────────────────────────────────────────────────────────────────────────┘
```

- **Data Model & State**:
  - Extend the track model with source metadata (`sourceType`: Local / Built-In / Spotify, `spotifyTrackId`, `spotifyAlbumId`, `spotifyUri`, and optional matched local audio URI) persisted cleanly in local JSON preferences so **`Spotify`** badges and imported albums survive restarts.
  - Add Spotify session/UI state (connection status, PKCE verifier/tokens, saved & searched albums, loading/error states) plus a Client ID placeholder in `.env.example` (injected via `BuildConfig`).
  - Separate the explicit startup default EQ preset (**Harman OE 2018 Target**) from the top list entry (**AHB Special**).
  - Lock the GitHub update checker to the internal repository constant while retaining existing `lastUpdateCheckMs` persistence.
- **Interactive Component & State Mapping**:
  - **Library Top Section Tabs**: Switches active section state (`Tracks`, `Artists`, `Albums`, `Genres`, `Spotify`), applies search filtering across sections, and drills cleanly from Artist/Album/Genre cards into playable track lists.
  - **Spotify Section & Album Importer**: Initiates browser OAuth PKCE (`harmonic://spotify-callback` deep link), exchanges code for tokens, loads saved or searched albums, imports chosen albums with **`Spotify`** badges, and plays available audio through Media3 ExoPlayer (with local-file linking or Spotify app handoff when a track lacks an unencrypted preview URL).
  - **Slow Slider (`Slow <-> 0%`) & Play/Pause**: Flushes stream boundaries cleanly without stalling `DefaultAudioSink`, preserves the stall watchdog across brief transitions, and guarantees Play/Pause always recovers playback.
  - **Presets & 8D Audio**: Renders **AHB Special** first with marquee subtitles, preserves **Harman** on first boot, and displays **8D Audio** below Preamp Gain.
  - **Version & Updates Card**: Shows app version, status, and **Check for Update** against the internal GitHub repo with zero editable repo input.
