"""The detector's training recipe, GPU runbook and evaluation (issue #66).

Nothing here trains the detector when the tests run: the training run is issue #67. This package is
the recipe that run follows, the schema of what it records, the export that turns its checkpoint into
the int8 ONNX file the app ships, and the evaluation that replays an exported file through the
fixture report's own columns.
"""
