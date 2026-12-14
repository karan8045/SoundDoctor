# Evaluation notes

## Applied screening audit

The mobile decision rule needs field validation. The original fixed 35-point rule marked 12 of 15 normal fan sounds and 5 of 15 normal pump sounds as significant deviations from a single reference. That prompted a change to require explicit examples of healthy variation. In SD-Mel 1.1 one reference still gives a numeric distance. Four additional confirmed healthy scans are needed to enable alert levels for subsequent clips. The [model card](../MODEL_CARD.md) gives the formulas.

To reproduce the engineering audit, prepare the two documented 16-clip-per-label subsets and run the Android JVM test ResearchTest. For each family the first normal clip from unit 06 is the reference, the next four establish variation, and 11 normal and 16 anomalous clips remain. Tests score clips individually, without the consecutive-scan escalation rule. The table gives counts in each state.

| Family | Condition | Dataset label | Normal pattern | Minor change | Significant change |
|---|---|---|---:|---:|---:|
| Fan | Original | Normal | 5 | 6 | 0 |
| Fan | Original | Anomaly | 3 | 8 | 5 |
| Pump | Original | Normal | 8 | 3 | 0 |
| Pump | Original | Anomaly | 15 | 1 | 0 |
| Fan | Added noise at 10 dB SNR | Normal | 7 | 4 | 0 |
| Fan | Added noise at 10 dB SNR | Anomaly | 4 | 11 | 1 |
| Pump | Added noise at 10 dB SNR | Normal | 9 | 2 | 0 |
| Pump | Added noise at 10 dB SNR | Anomaly | 15 | 1 | 0 |

Reducing gain to 25% produced the same states as the originals. The noise and gain checks are paired stress tests of existing clips. They are excluded from training and from the learned-model test sets. All clips in this audit passed the quality gate.

**The revised rule missed most anomalous pump clips.** Even a stable acoustic reading does not imply that a machine is healthy. Changes in recording conditions can yield large scores with no fault. These units influenced the decision to revise the original rule, so these results are exploratory and cannot establish generalization. Do not tune to these results or use this tool as a safety monitor. Collect independent field recordings before making diagnostic claims.

## Research reports

[Fan](fan.json) and [pump](pump.json) include validation and test metrics, confusion matrices in TN/FP and FN/TP order, resource measurements, dataset hashes and thresholds. See the [dataset card](../DATASET_CARD.md) for attribution. No experimental classifier is shipped in the Android app.

## Android timing

On one Android 16 ARM64 emulator in airplane mode, the debug test measured 159 ms for DSP on a generated ten-second WAV and 0.025 ms mean for 30 warm distance calls. File decode, cold runtime initialization, persistence and rendering were outside these timings. A desktop-hosted emulator is not representative of a phone. Power use, sustained latency, memory and microphone behavior on physical phones remain unverified.
