// On-device cat/dog classifier: ONNX Runtime Web + the pet-cnn ResNet-18.
// Preprocessing constants come from models/pet.json (written by edgedemo.export), never hard-coded.
"use strict";

const $ = (id) => document.getElementById(id);
const SAMPLES = ["Persian_269.jpg", "Bombay_27.jpg", "Ragdoll_219.jpg",
                 "english_cocker_spaniel_69.jpg", "english_cocker_spaniel_19.jpg", "beagle_199.jpg"];
let meta = null;
const sessions = {};
let camTimer = null;

async function session(name) {
  if (!sessions[name]) {
    $("timing").textContent = `Loading the ${name} model…`;
    const t = performance.now();
    sessions[name] = await ort.InferenceSession.create(`models/pet_${name}.onnx`,
                                                       { executionProviders: ["wasm"] });
    $("timing").textContent = `${name} model loaded in ${Math.round(performance.now() - t)} ms.`;
  }
  return sessions[name];
}

// Same steps as pet-cnn preprocess.to_input: shorter side -> SIZE, centre crop SIZE, centre crop
// CROP, scale to 0-1, subtract the ImageNet mean, divide by std, channels first.
function toTensor(source, w, h) {
  const s = meta.size / Math.min(w, h);
  const W = Math.max(meta.size, Math.round(w * s)), H = Math.max(meta.size, Math.round(h * s));
  // Pillow (reducing_gap=3) first shrinks big photos by a whole factor with a box average, then
  // resizes; one big jump in the browser blurs differently (a 1280-px photo moved the score by 1.6).
  const factor = Math.floor(Math.min(w / W, h / H) / 3);
  if (factor > 1) {
    const mid = document.createElement("canvas");
    mid.width = Math.ceil(w / factor); mid.height = Math.ceil(h / factor);
    const m = mid.getContext("2d");
    m.imageSmoothingEnabled = true;
    m.imageSmoothingQuality = "high";
    m.drawImage(source, 0, 0, mid.width, mid.height);
    source = mid;
  }
  const big = document.createElement("canvas");
  big.width = W; big.height = H;
  const g = big.getContext("2d", { willReadFrequently: true });
  g.imageSmoothingEnabled = true;
  g.imageSmoothingQuality = "high";
  g.drawImage(source, 0, 0, W, H);
  const off = (meta.size - meta.crop) >> 1;
  const left = ((W - meta.size) >> 1) + off, top = ((H - meta.size) >> 1) + off;
  const px = g.getImageData(left, top, meta.crop, meta.crop).data;
  const n = meta.crop * meta.crop;
  const x = new Float32Array(3 * n);
  for (let i = 0; i < n; i++) {
    for (let c = 0; c < 3; c++) {
      x[c * n + i] = (px[4 * i + c] / 255 - meta.mean[c]) / meta.std[c];
    }
  }
  // Show what the model actually sees.
  const view = $("view").getContext("2d");
  view.imageSmoothingEnabled = false;
  view.putImageData(new ImageData(new Uint8ClampedArray(px), meta.crop, meta.crop), 0, 0);
  view.drawImage($("view"), 0, 0, meta.crop, meta.crop, 0, 0, 256, 256);
  return new ort.Tensor("float32", x, [1, 3, meta.crop, meta.crop]);
}

async function logits(source, w, h, name = $("model").value) {
  const sess = await session(name);
  const input = toTensor(source, w, h);
  const t = performance.now();
  const out = await sess.run({ input });
  return { z: Array.from(out.logits.data), ms: performance.now() - t };
}

function show({ z, ms }) {
  const m = Math.max(...z), e = z.map((v) => Math.exp(v - m)), sum = e[0] + e[1];
  const [pc, pd] = e.map((v) => v / sum);
  $("verdict").textContent = pc > pd ? "Cat" : "Dog";
  $("pcat").textContent = `${(100 * pc).toFixed(1)}%`;
  $("pdog").textContent = `${(100 * pd).toFixed(1)}%`;
  $("bcat").style.width = `${100 * pc}%`;
  $("bdog").style.width = `${100 * pd}%`;
  $("timing").textContent = `Answered in ${ms.toFixed(1)} ms on this device (${$("model").value} model).`;
}

function loadImage(src) {
  return new Promise((ok, fail) => {
    const img = new Image();
    img.onload = () => ok(img);
    img.onerror = fail;
    img.src = src;
  });
}

async function classifyImage(src) {
  stopCamera();
  const img = await loadImage(src);
  show(await logits(img, img.naturalWidth, img.naturalHeight));
}

async function startCamera() {
  if (camTimer) { stopCamera(); return; }
  if (!navigator.mediaDevices?.getUserMedia) {
    $("verdict").textContent = "Camera needs https or localhost";
    return;
  }
  const v = $("video");
  v.srcObject = await navigator.mediaDevices.getUserMedia({ video: { facingMode: "environment" }, audio: false });
  await v.play();
  $("cam").textContent = "Stop camera";
  let busy = false;
  camTimer = setInterval(async () => {
    if (busy || !v.videoWidth) return;
    busy = true;
    try { show(await logits(v, v.videoWidth, v.videoHeight)); } finally { busy = false; }
  }, 300);
}

function stopCamera() {
  if (!camTimer) return;
  clearInterval(camTimer);
  camTimer = null;
  $("video").srcObject?.getTracks().forEach((t) => t.stop());
  $("cam").textContent = "Start camera";
}

async function selfTest() {
  const golden = await (await fetch("samples/golden.json")).json();
  const rows = [];
  let worst = 0, flips = 0;
  for (const name of ["fp32", "int8"]) {
    for (const f of SAMPLES) {
      const img = await loadImage(`samples/${f}`);
      const { z } = await logits(img, img.naturalWidth, img.naturalHeight, name);
      const ref = golden[f][`logits_${name}`];
      const diff = Math.max(...z.map((v, i) => Math.abs(v - ref[i])));
      const agree = (z[0] > z[1]) === (ref[0] > ref[1]);
      worst = Math.max(worst, diff);
      flips += agree ? 0 : 1;
      rows.push(`<tr><td>${name}</td><td>${f}</td><td>${z.map((v) => v.toFixed(3)).join(", ")}</td>` +
                `<td>${ref.join(", ")}</td><td>${diff.toFixed(3)}</td><td>${agree ? "yes" : "NO"}</td></tr>`);
    }
  }
  $("selftest-out").innerHTML =
    `<p id="selftest-summary" data-worst="${worst}" data-flips="${flips}">` +
    `Largest score difference: <b>${worst.toFixed(3)}</b>; answers that differ from Python: <b>${flips}</b> of ${rows.length}.</p>` +
    `<table><tr><th>model</th><th>photo</th><th>browser</th><th>python</th><th>|diff|</th><th>same answer</th></tr>${rows.join("")}</table>`;
}

async function init() {
  meta = await (await fetch("models/pet.json")).json();
  ort.env.wasm.numThreads = 1;       // like a small device; also avoids needing cross-origin isolation
  for (const f of SAMPLES) {
    const img = document.createElement("img");
    img.src = `samples/${f}`;
    img.alt = f.replace(/_\d+\.jpg$/, "").replaceAll("_", " ");
    img.title = img.alt;
    img.onclick = () => classifyImage(img.src);
    $("samples").append(img);
  }
  $("file").onchange = (e) => e.target.files[0] && classifyImage(URL.createObjectURL(e.target.files[0]));
  $("cam").onclick = () => startCamera().catch((err) => { $("verdict").textContent = `Camera error: ${err.message}`; });
  $("model").onchange = () => { $("timing").textContent = `Switched to the ${$("model").value} model.`; };
  $("selftest").onclick = () => selfTest();
  if (new URLSearchParams(location.search).has("selftest")) {
    $("selftest-box").open = true;
    selfTest();
  }
}

init();
