FARES VISION AI — model slot
============================

This directory is where an optional trained TensorFlow Lite classifier is packaged.

  fares_vision_nsfw.tflite   model (input [1,H,W,3], see docs/MODEL.md)
  labels.txt                 one label per output neuron, using FARES BLUR category names

With no model here, the app runs the built-in deterministic baseline engine:
  * real pixel analysis (skin/YCbCr statistics, connected components, texture, lighting),
  * confidence capped at 0.62 and reported as "trainedModel = false" in the UI,
  * never random, never simulated.

See docs/MODEL.md for the exact contract, licensing advice and an export script
(tools/export_model.py).
