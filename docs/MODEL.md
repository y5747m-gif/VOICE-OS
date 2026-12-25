# FARES VISION AI — model integration

The app runs with a bundled **deterministic baseline** out of the box. To get model-grade
detection, add a compatible TensorFlow Lite classifier.

## Drop-in contract

Place two files in `app/src/main/assets/models/`:

```
app/src/main/assets/models/fares_vision_nsfw.tflite
app/src/main/assets/models/labels.txt
```

### Input

* rank 4, NHWC: `[1, H, W, 3]` (H/W may be e.g. 224, 192, 320),
* dtype `FLOAT32` with values in `0..1`, **or** `UINT8` with values in `0..255`,
* no normalisation metadata is read — the engine applies `/255` for FLOAT32 and raw bytes for
  UINT8.

### Output

* `FLOAT32`, shape `[1, N]`,
* `N == 1`: treated as a single "explicit" probability head,
* `N == number of labels`: treated as a probability distribution (softmax is applied when the
  values do not already sum to ≈1).

### Labels

`labels.txt` must contain one line per output neuron, using **exactly** these names:

```
SAFE
SUGGESTIVE
PARTIAL_NUDITY
EXPLICIT_NUDITY
SEXUAL_CONTENT
```

Order must match the model's output order. Any unknown label, a shape mismatch, or a load
failure makes the factory fall back to the baseline engine, and the reason is shown in
Dashboard → AI engine and in Diagnostics.

## What the app verifies at runtime

1. Asset presence (`.tflite` + `labels.txt`).
2. Tensor shapes and dtypes (`require` in `TfliteVisionEngine.create`).
3. Output/label count agreement.
4. The self-test (AI screen → "Run self-test") classifies synthetic frames and checks confidence
   range + determinism.

Loading happens on a background thread once per process (`VisionEngineHolder`), with 1–2
interpreter threads chosen from the CPU count.

## Choosing a model

You must source a model with a licence that permits your distribution. Common options:

* train/export your own (MobileNetV3/EfficientNet-Lite, NSFW-labelled dataset),
* use an open model from a repository whose licence you have verified.

The repository intentionally contains **no model weights**: bundling an unlicensed binary would
be a legal risk, and an untrained placeholder would be a fake feature.

## Optimising for mobile

* Post-training quantisation (dynamic-range or full-integer) usually gives the best
  size/latency trade-off for this task.
* Keep input ≤ 224×224; the capture is already downscaled to half resolution.
* Prefer a model that accepts `UINT8` input to avoid float conversion cost.
* Benchmark on your target devices; `ScreenMonitorService` logs per-frame latency and the
  dashboard shows the last inference time.

## Suggested export snippet

```python
import tensorflow as tf

model = tf.keras.models.load_model("fares_vision.h5")
converter = tf.lite.TFLiteConverter.from_keras_model(model)
converter.optimizations = [tf.lite.Optimize.DEFAULT]
tflite_model = converter.convert()
open("fares_vision_nsfw.tflite", "wb").write(tflite_model)
```

`tools/export_model.py` in this repository is a commented reference script (it is not run by the
build and does not download anything).

After dropping the two files in, validate them offline:

```bash
tools/verify_model_assets.sh
# exit 0 = valid drop-in, 1 = broken contract, 2 = no model bundled (baseline engine)
```

It checks the flatbuffer identifier, the label vocabulary/uniqueness and the class count
(1 head or 5 classes). It cannot check output *order* or accuracy — the app checks the count at
load time and reports a mismatch as a fallback reason.

## Evaluation before shipping

Do not advertise accuracy you have not measured. Minimum before release:

1. 1,000+ images per class from a licensed evaluation set,
2. report per-class precision/recall and the threshold you chose,
3. verify false-positive behaviour on neutral content (children, beaches, medical images),
4. re-run the self-test and the manual device plan in `TESTING.md`.
