"""pet-cnn ResNet-18 -> ONNX (fp32 and int8), checked against PyTorch on the official test split.

Outputs go to web/models/ (served to the browser and copied into the Android app) and
results/export.json. The preprocessing constants are written to web/models/pet.json so the
JavaScript and Kotlin code never hard-code them.
"""
from __future__ import annotations

import json
import time
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[2]
PET = ROOT.parent / "pet-cnn"
OUT = ROOT / "web" / "models"
MODEL = "resnet18-official"


def load_torch():
    from petcnn import models
    from safetensors.torch import load_file

    meta = json.loads((PET / "models" / MODEL / "meta.json").read_text())
    m = models.build(meta["arch"], len(meta["classes"]), pretrained=False)
    m.load_state_dict(load_file(PET / "models" / MODEL / "model.safetensors"))
    return m.eval(), meta


def inputs(split: str, limit: int | None = None):
    """Official-split images exactly as pet-cnn evaluation sees them: (N,3,128,128), labels."""
    from petcnn import data, preprocess

    imgs, y, _ = data.load("official", split, "species", limit=limit)
    return preprocess.normalize(preprocess.center_crop(imgs)), y


class Calibration:
    """Feeds validation images (never test) to the int8 calibrator."""

    def __init__(self, x: np.ndarray):
        self.it = iter([{"input": x[i:i + 1]} for i in range(len(x))])

    def get_next(self):
        return next(self.it, None)


def export() -> dict:
    import onnxruntime as ort
    import torch
    from onnxruntime.quantization import CalibrationDataReader, QuantFormat, QuantType, quantize_static
    from onnxruntime.quantization.shape_inference import quant_pre_process
    from petcnn import preprocess

    model, meta = load_torch()
    OUT.mkdir(parents=True, exist_ok=True)
    fp32, pre, int8 = OUT / "pet_fp32.onnx", OUT / "pet_pre.onnx", OUT / "pet_int8.onnx"
    dummy = torch.zeros(1, 3, meta["crop"], meta["crop"])
    torch.onnx.export(model, (dummy,), fp32, input_names=["input"], output_names=["logits"],
                      opset_version=17, dynamo=False, external_data=False)

    CalibrationDataReader.register(Calibration)
    xcal, _ = inputs("val", limit=200)
    quant_pre_process(str(fp32), str(pre))
    quantize_static(str(pre), str(int8), Calibration(xcal), quant_format=QuantFormat.QDQ,
                    per_channel=True, activation_type=QuantType.QUInt8, weight_type=QuantType.QInt8)
    pre.unlink()

    (OUT / "pet.json").write_text(json.dumps({
        "classes": meta["classes"], "size": preprocess.SIZE, "crop": preprocess.CROP,
        "mean": preprocess.MEAN.tolist(), "std": preprocess.STD.tolist(),
        "source": f"pet-cnn models/{MODEL}"}, indent=2))

    x, y = inputs("test")
    with torch.no_grad():
        ref = torch.cat([model(torch.from_numpy(x[i:i + 256])) for i in range(0, len(x), 256)]).numpy()
    report = {"n_test": int(len(y)), "pytorch_accuracy": float((ref.argmax(1) == y).mean())}
    for name, path in (("fp32", fp32), ("int8", int8)):
        so = ort.SessionOptions()
        so.intra_op_num_threads = 1                          # one core, like a small device
        sess = ort.InferenceSession(str(path), so, providers=["CPUExecutionProvider"])
        out = np.concatenate([sess.run(None, {"input": x[i:i + 1]})[0] for i in range(len(x))])
        t = time.perf_counter()
        for i in range(200):
            sess.run(None, {"input": x[i:i + 1]})
        report[name] = {
            "accuracy": float((out.argmax(1) == y).mean()),
            "agrees_with_pytorch": float((out.argmax(1) == ref.argmax(1)).mean()),
            "max_abs_logit_diff": float(np.abs(out - ref).max()),
            "ms_per_image_1_thread": round((time.perf_counter() - t) / 200 * 1000, 2),
            "mb": round(path.stat().st_size / 2**20, 2),
        }
    (ROOT / "results").mkdir(exist_ok=True)
    (ROOT / "results" / "export.json").write_text(json.dumps(report, indent=2))
    return report


if __name__ == "__main__":
    print(json.dumps(export(), indent=2))
