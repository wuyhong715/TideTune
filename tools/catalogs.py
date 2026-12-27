#!/usr/bin/env python3
"""Build the offline indexes from pinned public metadata. No recordings are fetched."""
import argparse
import csv
import hashlib
import html
import io
import json
import re
import tempfile
import time
import urllib.error
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUTPUT = HERE.parent / "app/src/main/assets/catalogs"
LOC = "https://data.labs.loc.gov/jukebox/metadata.csv"
RAW = "https://raw.githubusercontent.com/zuujis-cc0"
ENTRY = re.compile(
    r'<b><a href="([a-z0-9_-]+)">([^<]+)</a></b><br><sub>by ([^<]+?) · '
    r'<a href="https://opengameart.org/content/\1">source</a></sub>'
)
# Prefer the lossless copy when the same track has multiple containers.
FORMATS = ("flac", "wav", "ogg", "mp3", "opus", "m4a")


def clean(value):
    return " ".join(html.unescape(value).replace("|", " ").split())


def read(path, url, size_limit):
    if path.is_file():
        return path.read_bytes()
    for attempt in range(3):
        request = urllib.request.Request(url, headers={"User-Agent": "TideTune catalog builder/0.2"})
        try:
            with urllib.request.urlopen(request, timeout=45) as response:
                data = response.read(size_limit + 1)
            break
        except (urllib.error.URLError, TimeoutError) as error:
            if attempt == 2 or isinstance(error, urllib.error.HTTPError) and error.code < 500:
                raise
            time.sleep(2 ** attempt)
    if len(data) > size_limit:
        raise ValueError("Unexpectedly large metadata file")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    return data


def jukebox(cache, digest):
    data = read(cache / "jukebox.csv", LOC, 16_000_000)
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError("Review the changed Library of Congress dataset before updating its hash")
    seen = set()
    for row in csv.DictReader(io.StringIO(data.decode("utf-8-sig"))):
        id_ = row["Recording_take_id"]
        year = row["Date"][:4]
        stem = re.search(r":mbrsjukebox:(dlc_victor_[a-z0-9_]+):", row["Preview_url"])
        if (row["Source_collection"] != "National Jukebox" or row["Digitized"] != "True"
                or row["Audio_type"] == "Spoken" or "Ethnic characterizations" in row["Genre"]
                or "audio/mpeg" not in row["Mime_type"].split(" | ") or not row["Title"]
                or not year.isdigit() or not 1900 <= int(year) <= 1922 or not stem
                or not id_.isdigit() or id_ in seen or row["Url"] != f"https://www.loc.gov/item/jukebox-{id_}/"):
            continue
        seen.add(id_)
        performers = []
        for prefix in ("Vocal", "Instrumentalist", "Musical Group", "Performer", "Composer", "names"):
            for key, names in row.items():
                if names and key.startswith("Contributors_" + prefix):
                    performers.extend(names.split(" | "))
            if performers:
                break
        artist = ", ".join(" ".join(reversed(p.split(", ", 1))) for p in list(dict.fromkeys(performers))[:3])
        description = " ".join(part for part in row["Description"].split(" | ") if "Matrix/Take:" not in part)
        keywords = " ".join((row["Genre"], row["Audio_type"], row["Contributors_Composer"],
                             row["Contributors_Musical Group"], row["Language"], description))
        yield id_, stem[1], year, clean(row["Title"]), clean(artist), clean(keywords)


def game(cache, repos):
    unique = {}
    hashes = set()
    for repo, ref in repos.items():
        if not re.fullmatch(r"opengameart-music(?:-[0-9]+)?", repo) or not re.fullmatch("[0-9a-f]{40}", ref):
            raise ValueError("Invalid snapshot")
        root = cache / repo / ref
        url = f"{RAW}/{repo}/{ref}"
        about = read(root / "README.md", url + "/README.md", 3_000_000).decode()
        if "entries licensed CC0" not in about or "creativecommons.org/publicdomain/zero/1.0/" not in about:
            raise ValueError(f"No explicit CC0 declaration for {repo}")
        entries = {slug: (clean(title), clean(artist)) for slug, title, artist in ENTRY.findall(about)}
        table = read(root / "MANIFEST.tsv", url + "/MANIFEST.tsv", 3_000_000).decode()
        for row in csv.DictReader(io.StringIO(table), delimiter="\t"):
            path, size, digest = row["path"], int(row["bytes"]), row["sha256"]
            slug = path.split("/")[0]
            ext = path.rsplit(".", 1)[-1].lower()
            if (slug not in entries or ext not in FORMATS or digest in hashes
                    or not re.fullmatch("[a-f0-9]{64}", digest) or not 32_768 <= size <= 100_000_000
                    or any(part in ("", ".", "..", "__MACOSX") for part in path.split("/"))
                    or re.search(r"[\x00-\x1f\\]", path) or path.startswith(".")
                    or not row["source"].startswith("https://opengameart.org/")):
                continue
            hashes.add(digest)
            title, artist = entries[slug]
            # OGA sometimes appends _0 to just one of several formats of the same track.
            name = re.sub(r"_0$", "", Path(path).stem).replace("_", " ").strip()
            key = (slug, name.lower())
            if key in unique and unique[key][0] <= FORMATS.index(ext):
                continue
            unique[key] = (FORMATS.index(ext), digest, repo, ref, path, size, title, artist, name)

    counts = {}
    for slug, _ in unique:
        counts[slug] = counts.get(slug, 0) + 1
    for (slug, _), (_, digest, repo, ref, path, size, title, artist, name) in unique.items():
        if counts[slug] > 1 and name and name.lower() != title.lower():
            title = f"{clean(name)} · {title}"
        yield digest, repo, ref, path, size, title[:200], artist[:100]


def build(cache, check):
    lock = json.loads((HERE / "catalogs.lock.json").read_text(encoding="utf-8"))
    OUTPUT.mkdir(parents=True, exist_ok=True)
    for name, entries in (("jukebox", jukebox(cache, lock["jukebox_sha256"])),
                          ("game", game(cache, lock["game_commits"]))):
        title_index = 5 if name == "game" else 3
        rows = sorted(entries, key=lambda r: (r[title_index].lower(), r[0]))
        if not rows:
            raise ValueError(f"Missing metadata for {name}")
        text = "".join("\t".join(map(str, row)) + "\n" for row in rows)
        path = OUTPUT / f"{name}.tsv"
        content = text.encode("utf-8")
        if check:
            if path.read_bytes() != content:
                raise ValueError(f"Index differs from the specified metadata: {path}")
        else:
            path.write_bytes(content)
        print(f"{name}: {len(rows)} entries, sha256={hashlib.sha256(content).hexdigest()}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cache", type=Path, help="Reuse a directory of downloaded metadata")
    parser.add_argument("--check", action="store_true", help="Verify existing files without replacing them")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as directory:
        build(args.cache or Path(directory), args.check)
