# Darkroom

Darkroom was developed for the **Sony A7 (ILCE-7)** and develops JPEGs into
film-inspired images. It may work on other Sony Android cameras, but those models
have not been tested by this project and compatibility is not guaranteed.
It preserves the original JPEG and writes a separate `DRKxxxxx.JPG` alongside it.
Shoot RAW+JPEG to retain the camera RAW as well: Darkroom does **not** decode or
modify RAW files.

**Darkroom is experimental; use it at your own risk.** Keep copies of important
photos, test cautiously, and keep the camera sufficiently charged. Please report
problems on the [GitHub issue tracker](https://github.com/muzsielod/Darkroom/issues).

## Compatibility and output

- The read-only Creative Style check supports **Sony ILCE-7 firmware 3.20 only**.
  Processing and controls on other Sony Android camera models have not been tested.
- The default output is **50% of the source pixel count**, preserving aspect ratio.
  For example, 4000×6000 (24 MP) becomes approximately 2828×4243 (12 MP); an
  APS-C JPEG of 4000×3000 (12 MP) becomes approximately 2828×2121 (6 MP).
  Options can enable full resolution, which requires more time and memory. Processing
  is strip-based and produces JPEG.
- Output records the film name, ID, profile revision, slider values and dimensions in
  the JPEG comment and EXIF description, user comment and Windows Comments field.
  Photo viewers and sharing services vary in which fields they display or preserve.
  Common capture EXIF fields, including orientation and GPS location if present, are
  copied from the original; camera-specific maker notes and embedded thumbnails are
  not. Pixel dimensions reflect the developed image. Darkroom does not rotate pixels;
  EXIF-aware viewers can use the copied orientation. The film looks are starting
  points, not calibrated film matches.
- Output names use `DRK` plus the last five characters of the source name and `.JPG`.
  If that name already exists, another available 8.3 name is chosen; existing files
  are preserved.

## Getting started

1. Install the APK using [Sony-PMCA-RE](https://github.com/ma1co/Sony-PMCA-RE)
   and a computer; check that the camera is supported by the installer.
2. Set the camera to JPEG or RAW+JPEG. Choose your camera's white balance and Creative
   Style yourself; Darkroom does not change them. The built-in looks use Sony Standard
   Creative Style with neutral adjustments and auto white balance as their provisional
   JPEG starting point. Select these manually for the most consistent results.
3. Choose a film with left/right and press Centre to load it and start watching.
   Minimize Darkroom, then take JPEG photographs. New photos in DCIM are developed
   automatically; existing files are ignored at the start of a watch session.
4. Return to the app to see status or developed photos. To develop existing JPEGs,
   open the file browser from the home screen, select files and start development.
   The watcher pauses development while browsing or manually developing, then resumes.
   Successfully developed selections are removed from its pending queue; unprocessed
   photos remain pending. Stopping the watcher does not undo camera settings.

### Navigation

| Control | Action |
|---|---|
| Left / right | Choose a film; switch columns in Options or the file browser |
| Up / down or wheel | Open Options / file browser on the home screen; move within the focused column elsewhere |
| Centre / OK | Load a film; activate a button or checkbox; enter or leave slider editing |
| Delete / Back | Go back; on the home screen choose Exit or Minimize |
| Shutter half/full press | Minimize Darkroom without stopping an active watcher |

When editing a slider, use the wheel or left/right to adjust it. Touch and trackball
navigation are also supported where available. In the photo viewer, left/right on the
image changes photos; down moves focus to the button row, left/right selects Previous,
Next, Delete or Back, centre activates the selected button, and up returns focus to the
image. The viewer shows downsampled previews of DRK JPEGs in DCIM and immediate
subfolders, newest first; reopen it to refresh.
The **Delete** button removes the displayed developed DRK JPEG after confirmation; **No**
is selected by default. It never targets the original camera JPEG. A missing JPEG end
marker is reported as incomplete, but a marker does not prove a
photo is undamaged. If Android refuses a deletion, the viewer keeps the photo in its
list and reports the failure; it does not remove the original camera JPEG. When all detected watched photos have finished, choose **Change
film** on the watching screen (or press Delete to return to the carousel) and select
another film without stopping the watcher. Newly detected photos then use that film.
Pending photos, storage read errors and recovery stops prevent film changes. Detection
uses polling, so the boundary is when Darkroom detects a JPEG, not the shutter press.
The watching screen and Options still offer **Stop watching**.
While watched photos are processing, **Select files** pauses the watcher and opens
the browser. An active attempt is cancelled at a processing boundary; the original
remains pending unless it is successfully developed manually. Camera storage is
still scanned while browsing. Film changes remain blocked while photos are pending,
storage cannot be read, or recovery is required.
Leaving the browser in the background resumes the watcher; returning to the browser
pauses it again.

### Film adjustments

Options are saved separately for each film. Highlight Tone and Shadow Tone are neutral
at 50. Detail below 50 applies chroma noise reduction; above 50 applies sharpening.
Grain and halation are off at 0. Contrast and saturation are neutral at 50; B&W films
remain monochrome. Highlight Rolloff compresses bright tones above 0 but cannot restore
clipped highlights. The full-resolution choice applies globally; when off, output dimensions are scaled by √0.5 in each direction so total pixel count is halved.
Grain combines fine deterministic noise with softly clustered texture, follows a
resolution-aware profile size, and is reduced toward deep shadows and bright highlights.
Conventional black-and-white films also expose a Colour Filter adjustment: Neutral, Yellow,
Orange, Red, Green or Blue. The filter is saved separately for each monochrome stock and
defaults to Neutral; monochrome infrared profiles keep their spectral conversion instead. It changes how coloured scene elements translate to grey, not the colour of
the output; B&W output remains strictly monochrome.

Each film supplies initial slider values. Increasing a film's `profileRevision` resets
that film's saved sliders to its new defaults, leaving other films unchanged. The current
profile-tuning pass refines the 18 colour stocks and 8 conventional monochrome stocks as
separate families: portrait negatives prioritize skin and gentle highlight transitions;
consumer negatives, slide stocks and motion-picture stocks use different colour/contrast
targets; and black-and-white stocks retain different grain and panchromatic weighting.
The four spectral/IR profiles are unchanged in this pass. These are deliberately
conservative creative starting points, not measured reproductions: no reference film scans
or controlled chart captures were supplied for laboratory-style calibration. The 26
revised conventional profiles increment their `profileRevision`, so their saved sliders
reset once to the updated defaults on next load; the four spectral profiles keep their
existing saved settings.

The global **Date and time imprint** option is off by default. When enabled, it burns
an amber, seven-segment `YY-MM-DD HH:mm` timestamp into the lower-right corner of each
developed JPEG; the original is untouched. It reads EXIF DateTimeOriginal when available,
falling back to the JPEG's EXIF DateTime. On older Android versions the original-date
tag may not be exposed; DateTime may reflect an edit rather than capture. If neither
valid date is available, development fails with a message rather than inventing a time.
The imprint follows the stored pixel orientation; Darkroom does not rotate portrait photos.

## Camera settings and color films

Darkroom does not change Creative Style, white balance, Picture Effect, or their
camera adjustments. Earlier versions may have changed them; this upgrade does not
restore their old values. Check the camera menus and choose the settings you want.
Camera settings still affect the source JPEG, so developed results can vary; use
RAW+JPEG to keep the RAW file as well.

All films apply their look in Darkroom, including conversion to monochrome. The
profiles are approximate: auto white balance varies with the scene, and Darkroom
cannot recreate a previous in-camera style or recover colors or highlights already
lost in the source JPEG. The portrait and motion-picture profiles have tentative
adjustments for a Standard input, not measured equivalents of Sony styles.

While watching with a color film, Darkroom periodically reads Creative Style in
the background and warns on the watching screen and briefly via a system message
if it detects B&W. It also warns if the setting cannot be checked. The read-only
check is limited to ILCE-7 firmware 3.20 and has not been verified on camera.
It is advisory: it does not detect every Picture Effect or determine settings used
for an existing JPEG, and cannot restore color lost in a monochrome JPEG. Manual
development does not check the current camera style. Choose a color Creative Style
and check Picture Effect before shooting when using a color film.

## Processing and recovery

The watcher polls DCIM and its immediate subfolders every three seconds. New JPEGs
are recorded in an app-private pending journal and processed one at a time, including
when the app is minimized. Detected new or changing files interrupt an attempt at a
processing boundary. It restarts after files stabilize and the card is quiet for
15 seconds. There is also a 15-second pause between photos. During image processing,
full resolution has up to three one-second pauses and half resolution has up to two,
spaced through the image. These pauses do not free processing buffers or guarantee cooling.

Polling is **not shutter detection**: processing can overlap a capture before a new
JPEG appears or until an in-progress operation reaches a cancellation point. A caught
out-of-memory or unexpected error stops watching for safety. Failed watched photos
are reported after up to three attempts, with ten seconds between retries.

During a queued batch the busy screen shows progress and blocks navigation. Delete
once minimizes after a short delay; press it twice quickly to choose Exit or Resume.
Exit cancels manual work and stops the watcher; watched pending photos remain in the
journal. Busy clears after the queued batch ends. An unreadable DCIM is reported after
30 seconds; unreadable subfolders are logged.

After an unexpected interruption during watched development, automatic retry is
blocked and a report shows the last recorded stage and approximate memory use.
Photograph the report before acknowledging it. Acknowledging stops watching;
starting again may retry journaled photos. A partial output may remain after a
power loss, so recovery uses a different name. Removing app data also removes the
pending journal.

Manual batches monitor new camera JPEGs and restart an interrupted attempt after
the same quiet period, but do not add new photos to the selected batch. Manual
batches survive activity recreation while the process remains alive; unlike watched
jobs, they are not journaled for recovery after process or camera shutdown.

Before each development attempt, Darkroom checks native allocation, available system
memory and input size. It stops conservatively if projected native allocation reaches
48 MiB, available memory would fall to 64 MiB after accounting for the input, or
Android reports low memory. These experimental limits are estimates, not measured safe
boundaries; they cannot prevent all interruptions. The watcher retains pending photos.
The stop is reported on screen and in the Android log; processing diagnostic logs also
record it when enabled. Once writes have finished, powering the camera off may reclaim
process memory before another batch.

The watcher holds a partial CPU wake lock even while idle or minimized. Stop watching
or exit to release it and conserve battery. Manual development holds a wake lock for
the batch. While a manual or watched photo is actively developing, Darkroom also asks
Sony's camera power manager to suppress auto power-off (`APO/NO`), refreshes
that request every 60 seconds, and requests normal power management (`APO/NORMAL`)
when processing ends. This is a proprietary broadcast with no acknowledgement, so
support and effectiveness must be confirmed on each camera and firmware. Darkroom
keeps the CPU awake with a partial wake lock during watched and manual processing,
and holds the Sony `APO/NO` guard while each photo is actively developing. It restores
normal Sony power management (`APO/NORMAL`) when processing ends. The camera's own
one-minute power-saving setting can then turn the camera/display off; no Android
screen-lock or device-administrator permission is requested. The Sony broadcast has no
acknowledgement, so support and effectiveness must still be confirmed on the ILCE-7.

Each development attempt runs in a separate short-lived process. The app waits for
its result and process exit before starting another photo, so Android can reclaim
that process's memory. Unexpected worker failure stops processing without marking
the photo successful; watched photos remain in the journal and a partial output may
remain. Capture-triggered cancellation instead waits for the camera to settle before
restarting the attempt. Short camera tests have covered half- and full-resolution development and
capture-triggered cancellation; longer batches, camera power saving and recovery
from unexpected failures remain unverified.

### Diagnostic test

On the home screen, hold Delete for about 1.3 seconds, choose **Choose test**, and
choose **Develop photos** and select existing JPEGs. Stop watching first. The initial test develops each photo twice,
once with a partial CPU wake lock and once without one. It uses the selected film,
current settings and resolution. A 15-second pause separates attempts. After a successful
initial test, repeated testing can be started explicitly; double-press Delete and choose
Exit to stop it. Do not leave a stress test unattended. Stop if the camera becomes hot
or unstable, and keep copies of important photos.
The diagnostic menus scroll; use the wheel or directional keys to move between the
compact buttons, and Delete to close the menu.

Logs and separate test JPEGs are retained in `Darkroom/LOGS` on the external-storage
root. Files use short 8.3 names. Each log records the selected source paths, settings,
milestones, approximate memory and available battery information; check its contents
before sharing it. A sudden interruption can leave a log without a final completion
or failure entry and may leave an incomplete test JPEG. A JPEG end marker alone does
not prove the file is undamaged. Test output consumes card space; the test stops if
less than 100 MiB is available.

The test uses the real JPEG pipeline and monitors camera storage, but it does not
simulate the camera shutter or exercise the watched-photo queue. The no-wake-lock
pass does not force the camera to sleep; it only removes Darkroom's CPU wake lock.
The log can identify the last recorded stage, not by itself the cause of a reboot.
Use **Enable logs** in the long-press menu to enable separate logs for manual and
watched processing, including attempts, milestones, reported errors and successful outputs.
Selecting photos for a development or decoder test also enables these logs. Choose
**Disable logs** to turn them off; stop watching before changing this setting.
Manual and watched processing stop if their diagnostic log cannot be written.
An abrupt process or camera shutdown may leave only the last synced milestone, not an
error explaining the interruption.
Logging adds storage writes and processing overhead; disable it when it is not needed.
Development-test logs include worker PID and native memory at milestones and an
exit entry after worker death; other memory snapshots are from the main app process.

For a focused memory test, choose **Decoder memory (one photo)** instead, then select
exactly one existing JPEG. The test opens and recycles its region decoder three times,
logging memory before and after each operation and after requesting garbage collection.
It does not develop or alter the photo. The request does not guarantee garbage collection
or native memory release. The precautionary memory limits also apply to this test;
stop it with double-Delete and Exit. Keep the camera attended.
The decoder-only test runs in the main app process; after it ends, power the camera
off once writes have finished to reclaim any memory it retained.

Choose **Power settings (read only)** to check for Sony's optional auto-power-off
settings API and report its raw current and supported values to a separate log.
It checks for the setter but never calls it. This probe does not change settings,
simulate input, keep the screen on or prevent power saving; API presence and raw
values do not establish which settings the camera accepts or whether they work.

**Experimental wheel input** is a separate, attended test, not a keep-awake feature.
After confirmation, Darkroom minimizes and attempts up to four synthetic right/left
wheel pairs, beginning after 15 seconds and repeating every 30 seconds. Input is sent
to the focused window and may change settings or trigger actions; opposite events do
not necessarily cancel. The test stops on an error, after two minutes, or when Darkroom
is reopened. An input already in flight may still complete. It holds no wake lock and
does not develop photos. Android normally restricts injection into other applications
to privileged signatures, so a normal installation may be denied. The result and
errors are recorded in a separate `Darkroom/LOGS` file. An accepted event is not proof
that Sony saw a physical wheel movement or reset its power-saving timer.

## Custom films

Built-in profiles are in `app/src/main/assets/films`. To add a profile without
recompiling, place a lowercase `.film` properties file in `Darkroom/films` under the
external-storage root. Its filename is its ID; an ID matching a built-in replaces it.
The carousel shows color films first, then black-and-white films. Within each group,
films are sorted by `order` (lower first), then by name; custom films default to
order 100. Built-in ordering is an approximate popularity-based selection, not a
measured ranking. Built-in IDs are the filenames in the assets folder. Custom files and the `.film` extension
have not been verified on the A7's card interface. Profiles are cached for the app
process; restart it to reload changes. Invalid profiles are skipped and logged.

```properties
name=My Film
description=Warm and soft
logo=M
accent=E0A030
order=10
profileRevision=1
contrast=0.95
highlightRolloff=20
black=0.03
white=0.98
sat=1.05
gammaR=0.96
gammaG=1.00
gammaB=1.06
grain=0.35
grainSize=1
halation=0.30
# optional (all default to neutral)
mixRG=0.03
satHigh=-0.2
# optional hue-local controls (red, orange, yellow, green, cyan, blue, purple, magenta)
hueShiftOrange=2.0
hueSatGreen=-0.10
toneToe=0.03
toneShoulder=0.35
grainColor=0.3
halationRadius=0.035
halationR=1.0
halationG=0.4
halationB=0.12
```

Contrast and saturation use 1 for neutral; black and white define the tone range.
Channel gamma below 1 brightens that channel. Highlight rolloff is 0–100; older
profiles default to 0. Grain and halation set base strengths; their initial slider
values are the strengths multiplied by 50 and 10 respectively, rounded and clamped.
Set `bw=true` for monochrome. Optional `bwRed`, `bwGreen` and `bwBlue` values (each 0–4,
with at least one positive) define the stock's relative panchromatic sensitivity to the
input's red, green and blue bands. The weights are normalised internally. The B&W Colour
Filter control multiplies these values by a filter-transmission approximation (Neutral,
Yellow, Orange, Red, Green or Blue), then computes the weighted exposure in linear light.
Neutral is the default and preserves a natural panchromatic rendering; yellow/orange/red
filters progressively darken blue skies, while green brightens foliage and blue favours
blue subjects. These are practical RGB approximations rather than measured spectral curves
of the named emulsions. Older custom profiles without these keys retain neutral panchromatic
weights. An optional `artwork` can name a built-in illustration; otherwise the `logo` badge
is shown.

Optional colour keys: `mixRG`, `mixRB`, `mixGR`, `mixGB`, `mixBR` and `mixBG` mix a share of the second channel into the first (for example `mixRG=0.03` adds green into red for yellower greens; use small
values, rows keep their total). `satShadow` and `satHigh` (-1 to 1) change saturation in shadows and
highlights. The optional `hueShiftRed` through `hueShiftMagenta` properties rotate each hue family
by -30 to +30 degrees; `hueSatRed` through `hueSatMagenta` change saturation for the same eight
families by -0.5 to +0.5 (for example, `hueSatGreen=-0.10` gently mutes greens without muting skin).
The controls interpolate around the hue wheel, leave neutral pixels unchanged, and default to zero
so older custom profiles retain their previous rendering. `toneToe` (-0.12 to +0.12) adjusts the
shadow toe (positive lifts it; negative deepens it) and `toneShoulder` (0 to 0.8) gently compresses
highlights above the shoulder start. These are creative profile controls, not calibrated measurements
of a specific emulsion. `grainFloor` (0-1, default 0.125) is how much grain remains in shadows and highlights, and
`grainColor` (0-1) blends shared grain structure into independently placed fine grain in the red and
blue dye layers. `grainSize` scales the grain structure: 1 means a 4-pixel medium cell at a 3 MP working
size (long side about 1732 px); the cell scales with image dimensions, so full- and half-resolution
exports retain the same grain size relative to the photograph. The grain engine combines fine,
medium and coarser deterministic stochastic fields, applies the perturbation in linear-light exposure
space, then converts back to sRGB. Grain remains deterministic and continuous across processing strips.
`halationRadius` (share of the image long edge, 0.005-0.08), `halationR`, `halationG` and
`halationB` (0-1) set the glow size and linear-light colour gains. `halationThreshold` (0.25-0.98,
default 0.68) is the linear-light highlight-key midpoint, `halationSoftness` (0.02-0.60, default
0.20) is its soft-knee width, and `halationBloom` (0-1, default 0.35) controls the broad, lower-energy
diffusion in addition to the tighter halo. The engine extracts highlights before the film grade,
using a linear-light luma/peak blend so saturated practical lights can contribute; it then builds
separate tight and broad blur scales and composites the tinted glow with a linear-light screen blend
before grain. Missing keys in older custom profiles use the defaults. Portrait and landscape images
scale glow radius against the same long edge.
Films with `halation=0` (including the B&W stocks, Vista, Kodachrome, Velvia, Provia and Ektar) skip the halation pass
entirely, which makes them develop faster. Bump `profileRevision` when changing a profile so saved
per-film adjustments reset.

Creative Style byte values used by the read-only warning are documented by
[Recipe Lab](https://github.com/voxivoid/recipe-lab-sony-pmca/blob/main/src/com/voxivoid/recipelab/Recipes.java);
model-specific support still needs camera verification.

### Infrared and full-spectrum looks

Four built-in films provide software simulations inspired by modified-camera spectral photography,
with intentionally different renderings: **Full Spectrum** retains visible colour and adds a restrained
foliage estimate; **IR 550-665 nm** maps bright foliage to gold and keeps clear sky deep blue;
**IR 720 nm** makes foliage cream-white while retaining blue sky; and **IR 830-850 nm** produces
a high-separation monochrome look. These profiles do not turn the unmodified A7 into an infrared
camera and must not be treated as measurements of actual infrared reflectance. The three colour looks follow the other colour films in the carousel;
IR 830-850 nm follows the black-and-white films.

These are creative looks, not infrared captures. On an unmodified A7, the sensor stack's spectral filtering prevents the JPEG from containing
a usable near-infrared measurement. Darkroom therefore estimates an infrared-like response
from visible colour; it does not recover the missing near-infrared wavelengths. The estimator uses soft colour/material clues: green and yellow-green foliage is
lifted most, warm skin/brick colours are lifted modestly, bright blue sky is darkened, and cyan
water/cold shade receives a smaller penalty. Purple, magenta and neutral colours are deliberately
kept out of those classes. Soft transitions reduce colour-boundary artefacts; the four film
profiles then map the estimate back into visible RGB in different ways.

No RGB-only method can identify actual plant species, sky pixels, water, dyes or materials with
certainty. Blue-green foliage in cold light, autumn leaves, dark water, blue clothing and unusual
lighting can still be misclassified. The simulation will vary with the source JPEG's white balance,
exposure and camera processing. Always use colour source JPEGs, including for IR 830-850 nm,
which gives monochrome output but still needs colour input; the colour-style warning only covers
colour films. The 550 nm and 665 nm values refer to nominal long-pass filter cut-on styles, not to a
550-665 nm infrared band. Those cut-ons are within the visible-to-red transition, so such
filters pass some visible light as well as longer wavelengths. The near-infrared region begins
beyond the conventional visible range (roughly 700 nm, depending on the convention).

The estimator relies on colour separation, so the four films start with Detail at 35 (mild chroma
noise reduction). This is retained as a small prefilter for the spectral classifier; setting Detail
to 50 skips it for faster processing. The spectral profiles otherwise start spectral-first: ordinary
film-stock channel mixing, hue response and panchromatic B&W conversion are bypassed, while
contrast, saturation, grain and halation are neutral/off by default. Their profile-specific RGB/NIR
matrix defines the base colour or monochrome result. The matching sliders remain available as
deliberate finishing controls; enabling them adds those extra processing stages.

Profile keys, all optional. The values below are the IR 720 nm starting point:

```properties
irGreen=1.90
irBlue=2.60
irRed=0.20
irOutR=0.05,0.00,0.00,0.95
irOutG=0.00,0.10,0.00,0.90
irOutB=0.00,0.00,0.30,0.70
detail=35
```

- `irGreen`, `irBlue`, `irRed` (0-4): foliage lift, clear-sky/cool-colour suppression, and
  restrained warm-material lift respectively. They scale soft, luminance-normalised colour clues.
- `irOutR`, `irOutG`, `irOutB` (four values each, -4 to 4): output red, green or blue as
  `r*R + g*G + b*B + n*NIR`, using the visible channels and the estimate `NIR`.
- `detail` (0-100, default 50): the film's starting Detail slider; it works for any film.
  Do not put `#` comments after a value in a `.film` file; a comment must be on its own line.

For clean neutral tones, each `irOut` row should add up to 1. The four built-in profiles use
non-negative row-sum-one matrices; this avoids the clipping and abrupt colour shifts caused by
large negative cross-channel weights. For monochrome infrared use `irOutR=0,0,0,1`,
`irOutG=0,0,0,1`, `irOutB=0,0,0,1` with `bw=true`. The stage runs after colour noise reduction and
before the film's own colour and tone, so `mix*`, `gamma*`, `sat`, grain and halation still apply
on top; halation follows the estimated infrared brightness.

The four built-in spectral profiles are revision 3. On upgrade, their saved per-film slider values
are reset once to the new spectral-first defaults; settings for other films are unaffected.

## Build and test

Use JDK 17, Gradle 7.5.1, Android SDK platform 33 and NDK r16b (`16.1.4479499`).
Build the legacy `armeabi` camera interface **before** Gradle. On Windows, from the
repository root, replace the NDK path as needed:

```powershell
& "C:\Android\Sdk\ndk\16.1.4479499\ndk-build.cmd" NDK_PROJECT_PATH=. APP_BUILD_SCRIPT=app\src\main\jni\Android.mk NDK_APPLICATION_MK=app\src\main\jni\Application.mk NDK_LIBS_OUT=app\src\main\jniLibs NDK_OUT=build\camera-ndk
gradle testDebugUnitTest assembleDebug
```

The APK is at `app/build/outputs/apk/debug/`. GitHub Actions builds the native library
before running the same Gradle tasks. The native interface uses API 14 headers and is
loaded only when the camera link is used. Physical camera testing remains necessary.

## License and attribution

Darkroom is GPL-2.0-or-later; see [LICENSE](LICENSE). The Sony backup IPC wrapper
in `app/src/main/jni/camera_store.c` is based on
[OpenMemories-Platform](https://github.com/ma1co/OpenMemories-Platform), copyright
2017 ma1co, under the MIT license. Its complete notice is in
[OPENMEMORIES-LICENSE](OPENMEMORIES-LICENSE); both license texts are packaged in the
APK under `assets/licenses/`. JUnit is a test-only dependency; Android Gradle Plugin
and the Android SDK/NDK are build tools, not bundled app libraries.

## Disclaimer

**Development and test status.** This repository is a testing/development copy of Darkroom, not a separately validated production release. Changes may be experimental, incomplete, temporary, or intended only for a particular test cycle. A successful build or an individual test on one Sony ILCE-7 does not demonstrate compatibility with other cameras, firmware versions, or storage configurations.

**Use with non-critical material.** The app processes photographs and interacts with camera storage. Use a test device or non-critical images wherever possible, back up photographs first, and verify that originals and output files remain intact. Do not rely on this testing copy for unattended operation, irreplaceable images, or time-critical work.

**No warranty or liability.** This software is provided “AS IS”, without warranties or guarantees of any kind. To the fullest extent permitted by applicable law, the author and contributors disclaim responsibility and liability for loss or damage arising from installation, use, testing, misuse, failure, or inability to operate, including damage to cameras, storage media, photographs, firmware, data, or other products. Nothing in this notice excludes liability that cannot lawfully be excluded.

**Reuse and licensing.** This repository's existing `LICENSE` remains in force. Reuse, modification, and redistribution must comply with it and all applicable third-party licenses and notices, including the separate OpenMemories-related notices.
