# SoundDoctor

**Every machine has a voice. Listen before it breaks.**

SoundDoctor is an offline Android app for comparing the sound of a fan, water pump or electric motor with its own healthy recordings. It shows which frequency bands changed, preserves the original sound and keeps a maintenance history on your phone.

**Engineering preview · Android 8.0+ · No sign-in, cloud service or paid API**

[Download the debug APK](https://github.com/karan8045/SoundDoctor/releases/tag/v0.1.0) · [User guide](docs/MANUAL.md) · [Build from source](docs/DEVELOPMENT.md) · [Research results](MODEL_CARD.md)

<img align="right" width="230" src="assets/dashboard.png" alt="SoundDoctor dashboard on the Android emulator">

## Try it

1. Add a machine in Garage. Use a separate profile for each operating mode.
2. Record 10, 15 or 30 seconds from a safe position, or import a short clip. The app checks the signal before saving it.
3. Save a recording from independently known healthy operation as the reference. A second scan shows the change in the distribution of sound energy.
4. Confirm four more independent healthy examples to enable experimental screening levels for subsequent scans. The app withholds them when healthy examples vary too much.
5. Open Acoustic lab to inspect spectra and features, compare two scans or share a report.

**Safety matters.** Keep clear of moving, energized, hot and pressurized equipment. Follow the [safety guidance](docs/MANUAL.md). Sound alone cannot tell you whether equipment is safe or establish a physical fault. Seek a qualified technician for suspected problems.

<br clear="right">

## Inside the app

| Feature | Implementation |
|---|---|
| Scanner | Foreground AudioRecord, live waveform and FFT, timer, level and clipping indicators, import through Android codecs and original playback |
| Acoustic lab | Hann STFT, mel spectrogram, MFCCs, harmonic energy, spectral peaks, entropy, flux, RMS and other explained features |
| Personal reference | Offline ONNX total variation distance over 48 mel bands, contribution breakdown, cosine and Euclidean comparison |
| Garage | Profiles with photos, service events, symptoms, user-entered technician findings, score and frequency trends, reminders |
| Reports | Offline PDF with preview, CSV features, JSON analysis and consent-gated local research ZIP |
| Privacy | App-private media, Room, DataStore, no internet permission, per-scan deletion and local erasure |

## What the experiments showed

A small study of 256 labeled fan and pump recordings compared classical and neural models on machine IDs excluded from training. The validation-selected candidates flagged 15 of 16 normal fan clips and all 16 normal pump clips on the held-out units. Those false alarms are why no learned classifier runs in the app. The [model card](MODEL_CARD.md) explains the method, evaluation and limitations. The app measures acoustic change. Its provisional thresholds also require field validation. In an exploratory test of the personal reference method, **15 of 16 anomalous pump clips fell in the normal range**. See the [screening audit](benchmarks/README.md).

The Android implementation uses Kotlin, Compose Material 3, StateFlow, Hilt, Room, WorkManager and ONNX Runtime. The Python research pipeline uses NumPy, SciPy, librosa, scikit-learn and PyTorch. Reproduce the experiments with the [training guide](docs/DEVELOPMENT.md) or [Colab notebook](https://colab.research.google.com/github/karan8045/SoundDoctor/blob/main/notebooks/SoundDoctor.ipynb).

## Build

Install JDK 17 and Android SDK 36. Set ANDROID_HOME to your SDK.

```sh
git clone https://github.com/karan8045/SoundDoctor.git
cd SoundDoctor/android-app
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

See the [developer guide](docs/DEVELOPMENT.md) for Python setup, instrumentation, Apple Silicon, signing and release checks.

## Repository guide

- [Android source](android-app/) · [Architecture](ARCHITECTURE.md) · [Local interfaces](docs/API.md)
- [ML engine](ml-engine/) · [Dataset scripts](datasets/) · [Training](training/) · [Model export](models/) · [Benchmarks](benchmarks/)
- [Tests](tests/) · [Roadmap](docs/ROADMAP.md) · [Backend boundary](backend/) · [Changelog](CHANGELOG.md)
- [Privacy](PRIVACY.md) · [Security](SECURITY.md) · [Contributing](CONTRIBUTING.md)

Original source code is [MIT licensed](LICENSE). Research recordings have separate terms. See the [dataset card](DATASET_CARD.md) for DCASE, MIMII and ToyADMOS attribution, permitted uses and split design. The repository excludes private audio, trained research weights and signing credentials.
