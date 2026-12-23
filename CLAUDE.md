# edge-demo

Run trained models on the device, no special hardware: ONNX export + int8 quantisation, then a
browser demo (ONNX Runtime Web), then an Android app (planned, emulator first). Started
2026-10-19 when Willie asked about edge IoT inference without being a Raspberry Pi expert.
First model: pet-cnn ResNet-18 (cats vs dogs, `../pet-cnn/models/resnet18-official`).
Next model: screen-defect-seg once the GPU trains it.

## Run

```bash
source .venv/bin/activate                 # CPU torch, onnx, onnxruntime, pip install -e . ../pet-cnn
python -m edgedemo.export                 # web/models/pet_{fp32,int8}.onnx + pet.json, results/export.json (~1 min)
python -m http.server 8765 -d web         # open http://localhost:8765  (?selftest runs the parity check)
```

Phone or Android emulator: `adb reverse tcp:8765 tcp:8765`, then open http://localhost:8765 in
Chrome on the device. The camera needs https or localhost, which is why adb reverse beats the LAN IP.

## Android app (android/): Google Play app `com.williemaize.petcheck` (Trello #134)

Kotlin + CameraX + ONNX Runtime Android 1.32.0. Live camera classification, photo picker, int8/fp32
switch, and the same self-check as the web page (assets/samples/golden.json). Gradle copies
`web/models/pet_{int8,fp32}.onnx`, `pet.json` and `web/samples/` into assets at build time, so run
`python -m edgedemo.export` first. Kotlin namespace stays `com.willieman.edgedemo` (internal only).

Toolchain (no sudo, outside the repo) in `/mnt/ssd/android`: `jdk/` (Temurin 21; the system has a
JRE only), `sdk/` (platform 36, build-tools 36, emulator, API 36 x86_64 image), `avd/`, `gradle-home/`.
Google's sdkmanager now wraps the new "Android CLI": use `sdk/cmdline-tools/latest/bin/android
--no-metrics --sdk=/mnt/ssd/android/sdk ...` (flag goes before the command).

```bash
export JAVA_HOME=/mnt/ssd/android/jdk ANDROID_HOME=/mnt/ssd/android/sdk \
       ANDROID_AVD_HOME=/mnt/ssd/android/avd GRADLE_USER_HOME=/mnt/ssd/android/gradle-home
cd android && ./gradlew testDebugUnitTest assembleDebug
$ANDROID_HOME/emulator/emulator -avd petcheck36 -no-window -no-audio -gpu swiftshader_indirect &
$ANDROID_HOME/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Play requires targetSdk 36 for new apps (checked 2026-12-22), hence AGP 8.13.2 / Gradle 8.13 /
compileSdk 36; onnxruntime 1.32 for 16 KB page alignment.

**Release (2026-12-22):** int8 model only (fp32 switch removed; Sync task drops stale assets),
minSdk 28 (ImageDecoder; lint caught the crash on 26-27), camera asked only on tap, name "PetCheck",
adaptive paw icon (maize #FFCB05 / blue #00274C, monochrome layer). `./gradlew bundleRelease` signs
with the upload key from `~/.config/petcheck/signing.properties` (key + password there, mode 600,
NOT on /mnt/ssd: that disk ignores permissions; back it up in Bitwarden). Play App Signing keeps the
real app key. Download per phone (bundletool get-size): arm64 28.3 MB, armv7 27.1 MB (debug APK 178 MB).
bundletool: `/mnt/ssd/android/dl/bundletool-all.jar` (1.18.3, the GitHub "all" jar; Maven's has no main).

**Resize = Pillow, ported (PillowResize.kt).** `Bitmap.createScaledBitmap` samples 2x2 pixels, so
big shrinks aliased: on-device self-check gaps were up to 2.6 (fp32) / 3.8 (int8) logits. The port
of Pillow's BILINEAR + reducing_gap=3 (per-axis box reduce, fractional box, anti-aliased fixed-point
passes) matches Pillow exactly on 5 of 7 fixture shapes and within 1/255 on 12 MP shapes
(`tools/gen_resize_fixture.py` -> PillowResizeTest). Emulator self-check after (2026-12-22):
fp32 0.000 on 5/6 photos (beagle 0.044), int8 <= 0.85, 12/12 same answers.

## Results (official pet-cnn test split, 3,669 images, one CPU thread)

| model | accuracy | agrees with PyTorch | size | ms/image |
|---|---|---|---|---|
| PyTorch | 0.972 | - | - | - |
| ONNX fp32 | 0.972 | 100% (max logit diff 1e-5) | 43 MB | 13.4 |
| ONNX int8 (static, QDQ, per-channel, 200 val images to calibrate) | 0.965 | 98.5% | 11 MB | 10.3 |

Browser self-check (6 test photos x 2 models, results/web_demo.png): same answer as Python 12/12.
Logit differences <= 0.32 except the one large photo (Persian_269, 1280x1024).

## Key decisions

- **Preprocessing is a contract:** export writes `web/models/pet.json` (size 144, crop 128,
  ImageNet mean/std) from pet-cnn's preprocess.py; JS (and later Kotlin) read it.
- **Big-photo resize:** Pillow (reducing_gap=3) box-reduces by a whole factor first; a single
  canvas downscale gave a 1.6 logit gap on the 1280-px photo. app.js copies the two-step resize
  (fp32 gap 1.6 -> 0.49). int8 still differs by 1.6 there: Python's own int8 logits for that
  photo are already far from fp32 (2.1 vs 3.4), so int8 amplifies small input differences.
- onnxruntime-web 1.20.1 from jsdelivr, wasm, 1 thread (no cross-origin isolation needed).
- Sample photos: Oxford-IIIT Pet test split, CC BY-SA 4.0.
