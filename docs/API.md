# Local interfaces

The application has no HTTP API. Use the following local contracts.

| Interface | Input | Output |
|---|---|---|
| Kotlin Acoustics.analyze | Finite 16 kHz mono samples scaled to digital full scale, category | Measurement or quality rejection |
| ONNX distance.onnx | scan and reference, each float32[48], nonnegative and summing to one | Scalar total variation in [0, 1] |
| Python sounddoctor.features.features | 160000 mono samples, fan, pump or motor, optional denoise | Feature vector and 48 × 64 research log mel image |
| Python sounddoctor.features.personalized | Embedding and matrix of healthy vectors | Cosine, Euclidean and, with at least ten references, shrinkage Mahalanobis |
| Research ONNX | float32[B,1,48,64] from the Python extractor | B raw classifier logits or per-item reconstruction MSE |

The Android JSON export includes machine, category, manufacturer, model, recordedAtEpochMs, version, status, reference, totalVariation, features, melDistribution, explanation and next. Reference and totalVariation can be null. The feature object includes peaks in Hz. CSV uses metric,value rows and zero-based mel indices. The research ZIP adds original media and userSuppliedHistory. Imported files keep their original bytes with an .original extension. Determine the media type from the bytes. User notes are unverified, even if marked technician-confirmed.

These are pre-1.0 interfaces. Check the version before comparing data across releases.
