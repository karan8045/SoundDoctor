# Model card · SD-Mel 1.1

## What the Android app runs

A deterministic 230-byte [ONNX graph](android-app/app/src/main/assets/distance.onnx) computes half the L1 distance between normalized 48-band energy distributions. The JVM has an equivalent fallback. There are no learned weights in this graph. The user selects a known-healthy reference per profile. A first scan cannot establish normal condition. Comparisons measure changes in spectral shape and largely ignore overall gain. Raw RMS is displayed separately.

Signals are resampled to 16 kHz mono for measurement. The engine removes DC, peak-normalizes a copy, applies first-order high/low filters and analyzes 1,024-sample Hann frames with 512-sample hop. Frequency resolution is 15.625 Hz. The energy-weighted fingerprint is computed over the full clip. The lab stores sampled chart points. Local peaks and harmonic energy relative to the dominant bin can miss weak or off-bin components.

The 0–100 score is a distance, never a probability. The app reports distance with a single reference and withholds alert levels until the user independently confirms four additional healthy readings against that reference. A healthy spread above 60 disables scoring categories. The minor cutoff is the larger of 15 or the maximum observed healthy distance plus two points. The significant cutoff is the larger of 35 or the minor cutoff plus ten points. Three consecutive readings at or above that significant cutoff against the same reference trigger a stronger inspection message. These margins are engineering choices. They do not bound error rates. The additional trend rule requires three readings exceeding the earlier mean by the larger of five points or two sample standard deviations, after five prior readings. None of these thresholds has clinical, industrial or safety validation.

The quality gate rejects short clips, near-silence, sustained clipping, extended quiet intervals and very high spectral entropy. The low-level estimate is the tenth percentile of 50 ms RMS windows. It includes steady machinery. Speech can pass the gate and broadband machinery can fail it. The quality index is a heuristic penalty for clipping, low level and entropy.

## Research models

See [data selection](DATASET_CARD.md), [fan report](benchmarks/fan.json) and [pump report](benchmarks/pump.json). Each family uses two fit units, one validation unit and one test unit. Logistic regression and SVM tune C on validation ROC-AUC. Forests use 100 trees. Isolation forest and convolutional autoencoder fit only normal observations. CNN, depthwise-separable network and autoencoder train for eight CPU epochs. The int8 experiment changes only the final linear layer. Each cutoff maximizes validation F1. Exploratory logistic calibration reuses validation data and is unsuitable for confidence reporting.

| Family | Highest validation ROC-AUC candidate | Validation ROC-AUC | Held-out ROC-AUC | False positives | False negatives |
|---|---|---:|---:|---:|---:|
| Fan | Logistic regression | 0.605 | 0.621 | 15/16 | 5/16 |
| Pump | Autoencoder | 0.645 | 0.398 | 16/16 | 4/16 |

The high false alarm rates rule out using these candidates to make decisions in the app. The personalized comparator has not been shown to outperform these models. It is used for transparent measurement only. No motor training set was used. No evidence supports identification of specific physical faults. No predicted failure dates or machine identity claims are made.

CPU latency in the JSON files measures individual model calls on precomputed inputs. RSS is a snapshot of the entire Python process including libraries and other models, not peak model memory. File sizes refer to serialized estimators or ONNX graphs. The research front end uses different filters and time aggregation from Android. Research graphs take float32 [batch, 1, 48, 64] log mel inputs from the Python pipeline and return uncalibrated scores. Do not swap them into the app.

Before deployment, validate on independent machines, representative phone microphones, locations, distances, speeds, loads, speech and unsupported categories. Require operator-reviewed ground truth, uncertainty analysis, prospective alert rates, independent calibration and device-level timing, battery and memory measurements.
