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

## Android app (android/, written 2026-10-19, not built yet: no Android SDK on this machine)

Kotlin + CameraX + ONNX Runtime Android 1.20.0. Live camera classification, photo picker, int8/fp32
switch, and the same self-check as the web page (assets/samples/golden.json). Gradle copies
`web/models/pet_{int8,fp32}.onnx`, `pet.json` and `web/samples/` into assets at build time, so run
`python -m edgedemo.export` first. Preprocessing math is in Preprocess.kt (JVM unit tests).

On Willie's phone: Settings -> About phone -> tap Build number 7 times -> Developer options ->
USB debugging on; plug in; open `android/` in Android Studio; pick the phone; Run. Emulator:
Device Manager -> create a Pixel; its camera can use the laptop webcam.
Versions (AGP 8.7.3, Kotlin 2.0.21, Gradle 8.11.1, compileSdk 35, CameraX 1.4.1): Studio may offer
upgrades; accept them only after the first successful build.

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
