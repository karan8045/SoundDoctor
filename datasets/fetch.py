"""Fetch verified DCASE 2020 Task 2 development archives for noncommercial research."""
import argparse
import hashlib
from pathlib import Path
from urllib.request import urlopen

CHECKSUMS = {"fan": "649bdfc06263ae7a838963f43b6641e6", "pump": "90e7091ef722b7238a7f1009365779cd"}


def fetch(machine):
    archive = Path("datasets/raw") / f"dev_data_{machine}.zip"
    archive.parent.mkdir(parents=True, exist_ok=True)
    temp = archive.with_suffix(".part")
    if not archive.exists():
        with urlopen(f"https://zenodo.org/records/3678171/files/{archive.name}?download=1", timeout=90) as src, temp.open("wb") as out:
            while chunk := src.read(1024**2):
                out.write(chunk)
    with (archive if archive.exists() else temp).open("rb") as f:
        if hashlib.file_digest(f, "md5").hexdigest() != CHECKSUMS[machine]:
            raise ValueError("Archive checksum mismatch")
    if not archive.exists():
        temp.rename(archive)
    print("Verified", archive)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("machines", choices=list(CHECKSUMS), nargs="+")
    for category in parser.parse_args().machines:
        fetch(category)
