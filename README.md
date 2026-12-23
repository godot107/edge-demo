# edge-demo: an AI model that runs on your phone, no server

**PetCheck** is a small Android app that tells a cat from a dog using an image model that runs
entirely on the phone. There's no server and no internet permission, so photos never leave the
device. This repo shows the path from a trained PyTorch model to a phone app:

1. **Shrink the model:** export the [pet-cnn](https://github.com/godot107/pet-cnn) ResNet-18 to
   ONNX, then quantise it to 8-bit integers (43 MB → 11 MB) and check what that costs in accuracy.
2. **Run it in a browser** (ONNX Runtime Web) with a self-check against Python's own scores.
3. **Run it in an Android app** (Kotlin + CameraX + ONNX Runtime) with the same self-check, built
   to Google Play's current rules.

App page and privacy policy: [williemaize.com/petcheck](https://williemaize.com/petcheck/).

## Results

Accuracy on the dataset's official test split (3,669 photos the model never saw), one CPU thread:

| Model | Accuracy | Same answer as PyTorch | Size | ms per photo |
|---|---|---|---|---|
| PyTorch (original) | 97.2% | - | - | - |
| ONNX, full precision | 97.2% | 100% | 43 MB | 13.4 |
| ONNX, 8-bit (what the app ships) | 96.5% | 98.5% | 11 MB | 10.3 |

**Same model, same answers, on every device.** Each version runs six test photos and compares its
scores with Python's:

| Where | Same answer | Largest score gap (8-bit) |
|---|---|---|
| Browser | 12/12 (both models) | 1.6 on one large photo |
| Android emulator (Android 16, x86) | 6/6 | 0.85 |
| Pixel 9 Pro XL (Android 17, arm64) | 6/6 | 0.85 |

The app on a phone downloads about **28 MB** (Google Play sends each phone only the code for its
chip).

## What I learned

- **Resizing is part of the model.** The model was trained on photos that Pillow shrank. Android's
  built-in `createScaledBitmap` skips pixels on big shrinks, and the phone's scores drifted by up to
  2.6 points even though every answer was still right. Porting Pillow's resize to Kotlin
  (`PillowResize.kt`, tested pixel by pixel against Pillow) took the full-precision gap to **0.000**
  on 5 of 6 photos.
- **Libraries add permissions you didn't ask for.** ONNX Runtime's Android package adds
  `INTERNET`. The app removes it in its manifest, so "nothing leaves the phone" is enforced, not
  just promised.
- **Lint earns its keep.** It caught a photo-picker call that would have crashed on Android 8; the
  app now needs Android 9+.
- **8-bit is the right trade here:** a quarter of the size, 0.7 points of accuracy.

## Limits

It only knows two answers: a rabbit or a toaster still gets "cat" or "dog", so read the
percentage. It doesn't do breeds (the dataset has 37; a future version could).

## Run it yourself

**Browser demo** (Python 3.11+):

```bash
python -m venv .venv && source .venv/bin/activate
pip install -e . ../pet-cnn                # CPU torch, onnx, onnxruntime
python -m edgedemo.export                  # writes web/models/pet_{fp32,int8}.onnx (~1 min)
python -m http.server 8765 -d web          # open http://localhost:8765 (add ?selftest)
```

**Android app** (JDK 17+ and the Android SDK with platform 36; Android Studio works too):

```bash
cd android
./gradlew testDebugUnitTest assembleDebug  # unit tests + an APK in app/build/outputs/apk/debug/
adb install app/build/outputs/apk/debug/app-debug.apk
```

Gradle copies the 8-bit model and test photos from `web/` into the app, so run the export first.
Release builds (`./gradlew bundleRelease`) are signed with a key kept outside the repo; see
[android/SIGNING.md](android/SIGNING.md) for keys, backups and the release steps.

## Credits

- Data and test photos: [The Oxford-IIIT Pet Dataset](https://www.robots.ox.ac.uk/~vgg/data/pets/)
  (Parkhi, Vedaldi, Zisserman and Jawahar, 2012), CC BY-SA 4.0.
- [ONNX Runtime](https://onnxruntime.ai/) (MIT).
- Code: MIT License (see LICENSE).
