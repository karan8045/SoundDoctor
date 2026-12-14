# Dataset card

## Data used in the experiments

[Koizumi et al., DCASE 2020 Task 2 development data v1.0](https://zenodo.org/records/3678171), created by NTT Corporation and Hitachi, Ltd., provides 16 kHz mono clips of machines with environmental noise. The fan and pump material comes from MIMII. These recordings are governed by [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/). Use the download scripts only for permitted noncommercial work, credit the authors, indicate changes and observe share-alike terms for adaptations. The MIT code license does not apply to recordings, dataset-derived artifacts or third-party components. No raw sounds or learned weights are bundled in this repository or APK.

Required reading and attribution for reuse of this data

- Koizumi et al., [ToyADMOS](https://arxiv.org/abs/1908.03299), WASPAA 2019.
- Purohit et al., [MIMII](https://arxiv.org/abs/1909.09347), DCASE 2019.
- Koizumi et al., [DCASE 2020 Task 2 description and discussion](https://arxiv.org/abs/2006.05822), DCASE 2020.

### Custom experiment

For each of fan and pump, take the first 16 sorted labeled clips per class per ID in the development archive's test folder. The original challenge training folder has only normal recordings. This re-split uses development labels for supervised experiments and cannot be compared with official challenge results. No challenge evaluation data was used.

| Unit IDs per family | Role | Original clips | Added copies |
|---|---|---:|---:|
| 00 and 02 | Fit | 64 | 64 |
| 04 | Tune and set thresholds | 32 | 0 |
| 06 | Hold out | 32 | 0 |

The subset reader verifies each ZIP entry by CRC and the full archive reader verifies the published MD5. Preprocessing decodes samples, checks finite values, deduplicates by normalized-format PCM hash, segments into non-overlapping 10 s clips and writes manifest hashes. Augmentation combines bounded gain, time and pitch shifts, early reflections and additive noise on training clips only. The subset is deliberately balanced, small and ordered. Adjacent clips, operating regimes and shared factory noise may still be correlated. No specific fault labels, smartphone distances or safety outcomes are inferred.

## Sources considered for future work

| Source | Relevance | Disposition |
|---|---|---|
| [MIMII](https://zenodo.org/records/3384388) | Industrial fans, pumps, valves and slide rails | Only used through the licensed DCASE subset. Avoid overlap with DCASE when splitting. |
| [MIMII DUE](https://zenodo.org/records/4740355) | Domain shifts for fans, gearboxes, pumps, slide rails and valves | CC BY-NC-SA 4.0. Future external study, no download. |
| [ToyADMOS](https://zenodo.org/records/3351307) | Miniature cars, conveyors and trains | Separate LICENSE.pdf. Excluded as a proxy for target machinery. |
| [ToyADMOS2](https://zenodo.org/records/4580270) | Toy cars and trains under domain shift | Separate LICENSE.pdf. No standalone toy data used. |

Obtain consent for every local recording. Review voices and sensitive metadata before export. Store operator-reported symptoms separately from technician-confirmed observations, including dates. No shared collection server is active.
