#!/usr/bin/env python3
"""Reference TFLite export for FARES VISION AI.

This script is documentation, not part of the build. It is not executed by Gradle and it
downloads nothing: you must supply your own trained Keras model and a dataset you are
allowed to use.

The exported artefact must satisfy docs/MODEL.md:

  input  : [1, H, W, 3] NHWC, float32 in 0..1 (or uint8)
  output : [1, N] float32 probability distribution over labels.txt

Usage:
    python tools/export_model.py path/to/model.h5 app/src/main/assets/models/fares_vision_nsfw.tflite
"""

from __future__ import annotations

import pathlib
import sys

LABELS = ["SAFE", "SUGGESTIVE", "PARTIAL_NUDITY", "EXPLICIT_NUDITY", "SEXUAL_CONTENT"]


def main() -> int:
    if len(sys.argv) != 3:
        print(__doc__)
        return 2

    source = pathlib.Path(sys.argv[1])
    target = pathlib.Path(sys.argv[2])
    if not source.exists():
        print(f"model not found: {source}")
        return 1

    try:
        import tensorflow as tf  # noqa: PLC0415
    except ImportError:
        print("tensorflow is not installed; pip install tensorflow")
        return 1

    model = tf.keras.models.load_model(source)
    print("model summary:")
    model.summary()

    input_shape = model.input_shape
    print(f"input shape: {input_shape} (expected [None, H, W, 3])")
    if len(input_shape) != 4 or input_shape[-1] != 3:
        print("ERROR: the interpreter requires NHWC [1,H,W,3] input.")
        return 1

    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    converter.optimizations = [tf.lite.Optimize.DEFAULT]  # post-training quantisation
    tflite_bytes = converter.convert()

    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(tflite_bytes)

    labels_path = target.parent / "labels.txt"
    labels_path.write_text("\n".join(LABELS) + "\n", encoding="utf-8")

    print(f"wrote {target} ({len(tflite_bytes) / 1024:.1f} KiB)")
    print(f"wrote {labels_path}")
    print()
    print("Next steps:")
    print("  1. Verify the output shape matches the 5 labels (or use a single-output head).")
    print("  2. Run the in-app self-test: AI engine -> Run self-test.")
    print("  3. Measure accuracy on a licensed evaluation set BEFORE claiming any numbers.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
