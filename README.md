# PeelRevealLayout

[راهنمای فارسی](README.fa.md)

A reusable **native Android XML/View** protective-film overlay for introducing new
features. Wrap a button, ImageView, TextView or nested layout; the user peels the
film away before using the existing item action.

## Features

- Frame-paced spring tracking, a lifted fold, crease highlight, sheen and a pull tab.
- Continuous spring velocity between dragging, returning and completing a reveal.
- Optional motion-synchronized peeling sound with soft attack/release and speed-based texture.
- Ordinary tap, keyboard and accessibility alternatives to dragging.
- Once-per-account and once-per-feature local persistence.
- Cancellation when hidden/detached, recycled-view rebinding and saved view state.
- Physical right-to-left peel with either RTL or LTR content.
- Theme accent, configurable radius/label/typeface and English/Persian strings.
- No Compose, AndroidX, Material, image-loading or animation-library dependency.

## Project

| Module | Purpose |
| --- | --- |
| `peelreveal` | Reusable Android library, package `io.github.shabanshaban.peelreveal` |
| `sample` | Button, square image and square text demos; account A/B and per-account reset |

Open the root project in Android Studio and run **sample**. Requirements: Android
SDK 36, a JDK 17+ runtime, and an Android 7.0+ device (API 24). The pinned build
uses AGP 8.13.2, Kotlin 2.2.21 and the checksum-verified Gradle 8.14.8 wrapper.

```bash
./gradlew :sample:assembleDebug
./gradlew :peelreveal:assembleRelease
```

On Windows, use `gradlew.bat` instead of `./gradlew`.

## Add to another app

### JitPack

The repository includes Maven publishing configuration and `jitpack.yml` for
Java 17. The following immutable source revision has a successful JitPack AAR build:

```kotlin
// settings.gradle.kts, inside dependencyResolutionManagement.repositories
maven { url = uri("https://jitpack.io") }

// App module dependencies
implementation("com.github.shabanshaban:PeelRevealLayout:5e65ae572f")
```

JitPack builds the selected source revision on first request. Verify the build
status before pinning a version in a production application. Do not use a moving
`main-SNAPSHOT` dependency for releases.

### Local module

Copy the `peelreveal` module into the app project. Include it in `settings.gradle.kts`:

```kotlin
include(":peelreveal")
```

Then add `implementation(project(":peelreveal"))` to the app module. Maven Central
publishing is not configured.

## Wrap any view

```xml
<io.github.shabanshaban.peelreveal.PeelRevealLayout
    android:id="@+id/newFeatureCover"
    android:layout_width="wrap_content"
    android:layout_height="wrap_content"
    app:peelCornerRadius="28dp">

    <Button
        android:id="@+id/originalButton"
        android:layout_width="200dp"
        android:layout_height="56dp"
        android:text="@string/start_lesson" />
</io.github.shabanshaban.peelreveal.PeelRevealLayout>
```

Put parent constraints, margins and layout dimensions on the wrapper. Keep the
content ID and its existing click listener. An ImageView or TextView works the
same way; the sample contains all three examples. A single child's round-rect
outline is followed automatically, including background insets; set an explicit
radius for shapes without a usable outline. The film never reshapes the content.
Give very small targets a 48dp wrapper touch area and center the child inside it.
Hide the wrapper together with content that becomes GONE.

## Remember per account and feature

```kotlin
cover.bindFeature(
    featureKey = "audio_book_entry_v1",
    accountKey = user.id.toString(),
)
cover.onRevealed = { /* optional analytics, not the item's actual action */ }
originalButton.setOnClickListener { openAudioBook() }
```

The built-in store uses application SharedPreferences. You can provide a
`PeelFeatureStore` implementation or `SharedPreferencesPeelFeatureStore` backed
by your existing preferences. Use a stable key per feature/item, such as
`"new_book_${book.id}_v1"`. Include the learning language in the key if needed.
Changing `v1` to `v2` deliberately introduces an updated feature again.

Bind on every item/account change, including every RecyclerView bind. Pass
`isNew = false` for old items. For guests, either use an explicit guest account
scope or `clearFeatureBinding()` for temporary display without persistence.
Clearing app data/reinstalling removes locally remembered state.

## Control and customization

```kotlin
cover.reveal()                         // animate, remember, then call onRevealed
cover.reveal(animate = false)
cover.setCoverVisible(false)           // presentation only; no seen flag/callback
cover.clearFeatureBinding(showCover = true)
cover.label = "New"
cover.labelTypeface = myTypeface
cover.cornerRadius = 16f * resources.displayMetrics.density // pixels; negative = auto
cover.accentColor = myAccentColor
cover.soundEnabled = true             // opt-in; disabled by default
cover.soundVolume = 0.35f              // maximum, 0..1; movement controls the actual level
cover.soundResource = R.raw.my_wrapper // optional app asset; 0 restores the bundled effect
```

XML attributes: `peelCoverVisible`, `peelLabel`, `peelCornerRadius`, `peelAccentColor`,
`peelSoundEnabled`, `peelSoundVolume` and `peelSoundRes`.
Short drag/cancel returns the film without recording it as seen. Completed peel
or tap removes only the film; the next tap performs the child's original action.
The component respects disabled system animations and system haptic settings.

## Motion and sound

Finger motion drives an analytic critically damped spring, rather than resetting
an easing animation for each touch event. Releasing retains the current velocity;
short drags return gently. Existing reveal thresholds and parent-scroll arbitration
are retained. Reduced system animation settings use direct finger tracking and
instant completion/return.

Sound is opt-in. Set `app:peelSoundEnabled="true"` on a wrapper or use the property
above. The sample has a sound toggle. A shared native `SoundPool` per raw resource preloads
the small mono asset for attached, visible, enabled covers; each pool is released
after the last cover using that resource stops needing it. No permission, audio-focus request, network
download or media-player dependency is introduced. Effect loudness follows system
UI-effect volume and is suppressed in silent/vibrate modes. `android:soundEffectsEnabled`
is also respected.

The rustle follows actual visual motion, with speed-dependent level and playback
rate. Pausing motion fades it out; rebind, hide, detach and completion stop it.
An asynchronous sample load never starts playback on its own. The bundled
`peel_rustle.wav` is an original synthesized film-friction/crackle texture, not a
recording. Reproduce it with `python tools/generate_peel_rustle.py` (standard library
only). Audition it on the target device before choosing a production volume.

## Validation status

The release AAR and the sample debug APK for source revision `5e65ae572f` compiled
successfully on [JitPack](https://jitpack.io/#shabanshaban/PeelRevealLayout/5e65ae572f),
and the AAR was published with exit code 0. Source/resource structure, XML, WAV
format/levels and wrapper checksums were inspected. The local preparation
environment could not download Gradle. Touch feel, audio playback and lifecycle
behavior still require target-device testing; compiling the sample does not
verify those runtime properties.

Interaction inspiration: [Peel-off Save Button](https://github.com/graceful1372/playful-ui/tree/master/05-peel-save-button).
Third-party tooling notices are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

To use your own recording, place a short, seamless loop in your app's `res/raw`
and set `app:peelSoundRes="@raw/my_wrapper"` (or `soundResource` in Kotlin).
Use a small decoded sample suitable for SoundPool; mono PCM16 at 24 kHz keeps a
5-second loop around 240 KB, below its per-sample decoded limit. Changing the
resource stops and releases the previous effect before preparing the replacement.
The new resource retains the same movement, volume, silent-mode and lifecycle
behavior. Keep any required sound license/attribution in the consuming app; the
public library only distributes its original generated default.
