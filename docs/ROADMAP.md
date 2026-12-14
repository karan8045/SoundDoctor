# Implementation plan

Initial host inspection found Apple Silicon, Android SDK 34–36, JDK 17, Gradle, an ARM emulator profile and Python 3.11. No physical Android device was attached.

1. Establish the Android build and a reproducible Python environment. Capture foreground PCM and validate real measurements with controlled inputs.
2. Keep a versioned, deterministic acoustic fingerprint as the offline comparator. Gate comparison on signal quality and a user-selected healthy reference.
3. Verify source terms, split by unit before training, compare learned models and export candidates separately from app decisions.
4. Connect scans to local profiles, time series, notes, reports, deletion, manual export and reminders.
5. Exercise the APK, document measured results and open gaps. Gate new machine families and specific fault claims on external validation. Keep sync optional.
