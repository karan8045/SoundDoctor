# Architecture decisions

```mermaid
flowchart LR
  Mic[AudioRecord] --> PCM
  Picker[Android document picker] --> Decode[MediaExtractor + MediaCodec] --> PCM
  PCM --> Gate[Signal quality]
  Gate -->|pass| DSP[FFT and mel features]
  DSP --> Compare[Personal baseline]
  DSP --> Lab[Lab and export]
  Compare --> Room[(Private history)]
  Room --> UI[Compose + StateFlow]
  Room --> Reminders[WorkManager]
  UI -->|explicit share| Files[FileProvider]
```

- Separate signal math and decision rules from Android APIs so numerical behavior can be tested on the JVM. Capture only in the foreground. Keep originals in app-private files and derived values in Room. No internet permission.
- A user identifies the machine and selects the reference. Operating state and microphone placement are confounders. No component infers physical causes from a distance metric.
- Keep training out of the mobile build. Split by identity before segmentation or augmentation. A learned candidate must demonstrate useful out-of-unit results and phone robustness before influencing reports. A missing model must not disable local comparisons.
- Use explicit export instead of server accounts. Exports cross the trust boundary. No backend is required.
