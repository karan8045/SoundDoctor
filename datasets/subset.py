"""Read a bounded, deterministic subset of DCASE development data via ZIP ranges."""
import argparse
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import re
import time
from urllib.request import Request, urlopen
from zipfile import ZipFile


def read_range(url, bounds):
    for attempt in range(5):
        try:
            with urlopen(Request(url, headers={"Range": f"bytes={bounds}"}), timeout=90) as src:
                assert src.status == 206
                start, end, size = map(int, re.findall(r"\d+", src.headers["Content-Range"]))
                data = src.read()
                assert len(data) == end - start + 1
                if not bounds.startswith("-"):
                    assert start == int(bounds.split("-")[0])
                return data, start, size
        except Exception:
            if attempt == 4:
                raise
            time.sleep(3 * (attempt + 1))


def download(kind, count):
    url = f"https://zenodo.org/records/3678171/files/dev_data_{kind}.zip"
    tail, start, size = read_range(url, "-1048576")
    # Sparse file allows ZipFile to parse the central directory without loading the whole archive.
    folder = Path("datasets/raw") / kind
    folder.mkdir(parents=True, exist_ok=True)
    index = folder / "index.part"
    with index.open("wb") as f:
        f.seek(start)
        f.write(tail)
    groups = defaultdict(list)
    with ZipFile(index) as archive:
        for member in archive.infolist():
            match = re.search(r"(?:^|/)test/((normal|anomaly)_id_(\d+)_\d+.wav)$", member.filename)
            if match and member.file_size <= 1024**2:
                groups[(match[2], match[3])].append(member)
    if len(groups) < 6:
        raise ValueError("Expected at least three labeled units")
    # Each ZIP member is independently decompressed and CRC checked by zipfile.
    wanted = sorted([m for g in groups.values() for m in sorted(g, key=lambda x: x.filename)[:count]],
                    key=lambda x: x.header_offset)
    batches = []
    for m in wanted:
        if (folder / Path(m.filename).name).exists():
            continue
        if not batches or m.header_offset - batches[-1][0].header_offset > 3500000 or m.header_offset - batches[-1][-1].header_offset > 600000:
            batches.append([])
        batches[-1].append(m)
    print(kind, len(wanted), "clips in", len(batches), "new ranges", flush=True)

    def batch(items):
        left = items[0].header_offset
        right = min(size - 1, items[-1].header_offset + items[-1].compress_size + 4096)
        data, _, _ = read_range(url, f"{left}-{right}")
        with index.open("r+b") as f:
            f.seek(left)
            f.write(data)
        with ZipFile(index) as archive:
            for m in items:
                samples = archive.read(m.filename)
                if samples[:4] != b"RIFF":
                    raise ValueError("Unexpected container")
                target = folder / Path(m.filename).name
                tmp = target.with_suffix(".part")
                tmp.write_bytes(samples)
                tmp.replace(target)
        print(kind, items[0].filename, len(items), flush=True)
    with ThreadPoolExecutor(3) as pool:
        list(pool.map(batch, batches))
    index.unlink()


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("kind", choices=["fan", "pump"])
    p.add_argument("--count", type=int, default=16, help="clips per label and unit")
    args = p.parse_args()
    download(args.kind, args.count)
