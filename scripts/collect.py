"""Optional local Python audio collector. Install sounddevice separately."""
import argparse
from datetime import datetime, timezone
import json
from pathlib import Path
import uuid
import soundfile as sf
import sounddevice as sd

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("family", choices=["fan", "pump", "motor"])
parser.add_argument("unit", help="Pseudonymous two-digit machine ID")
parser.add_argument("--seconds", type=int, choices=[10, 15, 30], default=10)
parser.add_argument("--confirmed-fault")
parser.add_argument("--healthy", action="store_true")
args = parser.parse_args()
if len(args.unit) != 2 or not args.unit.isdigit() or (args.healthy and args.confirmed_fault):
    parser.error("Use a two-digit unit and at most one label")
label = "normal" if args.healthy else "anomaly" if args.confirmed_fault else "unlabeled"
folder = Path("datasets/raw/local") / args.family
folder.mkdir(parents=True, exist_ok=True)
path = folder / f"{label}_id_{args.unit}_{uuid.uuid4().int}.wav"
if input("Keep clear of machinery. With consent, type RECORD to begin microphone capture. ") != "RECORD":
    raise SystemExit("Cancelled")
samples = sd.rec(args.seconds * 16000, samplerate=16000, channels=1, dtype="int16", blocking=True)
sf.write(path, samples, 16000)
path.with_suffix(".json").write_text(json.dumps({"recorded": datetime.now(timezone.utc).isoformat(),
    "label": label, "unit": args.unit, "technician_confirmed": args.confirmed_fault}, indent=2))
print(path)
