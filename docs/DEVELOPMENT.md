# Development and releases

## Android

Use Android Studio or the checked-in Gradle wrapper from an Apple Silicon Mac, Linux or Windows. Install Android platform 36, build-tools 35.0.0 and a JDK 17 distribution. Point ANDROID_HOME to the SDK or create an ignored android-app/local.properties with sdk.dir. The first build downloads dependencies.

```sh
# macOS
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
export ANDROID_HOME="$HOME/Library/Android/sdk"
cd android-app
./gradlew testDebugUnitTest assembleDebug
# One clean API 26+ test device or emulator, microphone permission initially denied
./gradlew connectedDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The tests write synthetic audio only. With the documented DCASE subsets on disk, ResearchTest also writes app/build/personal-audit.csv. Missing corpora skip that audit. Do not publish recordings or machine names in logs. Run tests on disposable devices. Gradle instrumentation may uninstall the app after tests.

### Release

Change the package ID for your distribution if needed, increment versionCode, review dependency notices, test migrations and complete the field checks below. Build an unsigned APK with `./gradlew assembleRelease`. In Android Studio use **Build → Generate Signed Bundle or APK** and a private release keystore held outside this checkout. For command-line signing, use Android SDK build-tools with paths set in your shell. Let apksigner prompt for credentials.

```sh
zipalign -P 16 -f 4 app/build/outputs/apk/release/app-release-unsigned.apk /tmp/sd-aligned.apk
apksigner sign --ks "$KEYSTORE" --ks-key-alias "$ALIAS" --out SoundDoctor-release.apk /tmp/sd-aligned.apk
apksigner verify --verbose SoundDoctor-release.apk
```

Check native library page-size support on target devices. A debug build is for evaluation. No production key is supplied.

## Research

From the repository root use Python 3.11. The dependency file pins the main libraries. CPU is the reproducibility baseline. Accelerator and OS versions can change results.

```sh
python3.11 -m venv .venv
source .venv/bin/activate
pip install -r ml-engine/requirements.txt
python models/export_distance.py
pytest -q
# Read DATASET_CARD.md and the source terms before noncommercial use.
python datasets/subset.py pump
python datasets/subset.py fan
scripts/experiment.sh pump
scripts/experiment.sh fan
pytest -q
```

The subset script resumes at completed clips. Delete an incomplete or corrupt cache only after backing up personal work. The optional full-archive command `python datasets/fetch.py fan pump` uses about 2.4 GB. If an archive exists it takes precedence over its subset. For this custom supervised study the preparer reads only the labeled development test folder. It is not the official challenge protocol.

Pass `--device mps` on supported Macs or `--device cuda` in an available GPU runtime. The [notebook](../notebooks/SoundDoctor.ipynb) works from the public repository. No cloud session is necessary. CPU training is often sufficient for the small study.

For a new, separate research checkout, optionally install sounddevice and PortAudio and run `python scripts/collect.py fan 01 --healthy` or use `--confirmed-fault "technician finding"` only with supporting evidence. The collector stores local WAV and JSON in datasets/raw/local. To prepare authorized local data, copy the labeled files into a clean datasets/raw/fan, pump or motor directory in an isolated checkout. Keep every machine in exactly one group. Use at least three units and verify label balance. Unlabeled examples are excluded. Never merge independent ID namespaces or recordings across incompatible settings.

### Outputs

- datasets/processed contains the manifest, compressed features and training-only exploratory plots.
- runs contains model cards, ONNX graphs and evaluation reports. These remain local and are excluded from Git. The published benchmark JSONs are the original pilot run.
- models/export_distance.py rebuilds the Android mathematical comparator. The research graphs have a different input contract.

### Field verification before wider use

Record a controlled matrix of phone models, positions, speeds and background sounds with consent, including interrupted capture, incoming calls, Bluetooth routes and speech. Use independently verified reference states, out-of-category audio and unrelated machines. Report rejection rates and false positives per group. Test TalkBack, large text, low storage, permission revocation, reboot, battery saver, reminder delivery, memory use and long-term database growth. Never induce damage or unsafe operation to collect data.
