#!/usr/bin/env python3
"""Minimal, dependency-free replacement for Android's `zipalign`.

Rewrites a zip/APK so that every *stored* (uncompressed) entry starts on an
`alignment`-byte boundary, padding the local header's extra field as needed.
That is what the platform needs in order to mmap entries such as
resources.arsc and classes.dex directly.

Usage: zipalign.py [-a 4] input.apk output.apk [--check]
"""

from __future__ import annotations

import argparse
import struct
import sys
import zipfile
import zlib

# Extra-field id used by Android's own zipalign for alignment padding.
ALIGNMENT_EXTRA_ID = 0xD935
LOCAL_HEADER = struct.Struct("<4sHHHHHIIIHH")
CENTRAL_HEADER = struct.Struct("<4sHHHHHHIIIHHHHHII")
EOCD = struct.Struct("<4sHHHHIIH")
ZIP64_LOCATOR = struct.Struct("<4sIQI")
ZIP64_EOCD = struct.Struct("<4sQHHIIQQQQ")


def _padding_bytes(current_len: int, alignment: int) -> tuple[int, bytes]:
    """Number of extra-field bytes to append so data starts aligned."""
    if alignment <= 1:
        return 0, b""
    pad = (-current_len) % alignment
    if pad == 0:
        return 0, b""
    if pad < 4:  # an extra-field record needs a 4-byte header
        pad += alignment
    return pad, struct.pack("<HH", ALIGNMENT_EXTRA_ID, pad - 4) + b"\x00" * (pad - 4)


def _compress(data: bytes, method: int) -> bytes:
    if method == zipfile.ZIP_STORED:
        return data
    compressor = zlib.compressobj(zlib.Z_DEFAULT_COMPRESSION, zlib.DEFLATED, -15)
    return compressor.compress(data) + compressor.flush()


def _strip_alignment_extra(extra: bytes) -> bytes:
    """Drop previously added alignment records so offsets can be recomputed."""
    out = bytearray()
    i = 0
    while i + 4 <= len(extra):
        (tag,) = struct.unpack_from("<H", extra, i)
        (size,) = struct.unpack_from("<H", extra, i + 2)
        end = i + 4 + size
        if end > len(extra):
            break
        if tag != ALIGNMENT_EXTRA_ID:
            out += extra[i:end]
        i = end
    if i < len(extra):  # trailing junk, keep it verbatim
        out += extra[i:]
    return bytes(out)


def _matches(name: str, patterns: list[str]) -> bool:
    return any(name == p or name.endswith(p) for p in patterns)


def align(src: str, dst: str, alignment: int = 4, store: list[str] | None = None) -> None:
    store = store or []
    with zipfile.ZipFile(src) as zin, open(dst, "wb") as out:
        entries = []

        for info in zin.infolist():
            raw = zin.read(info.filename)
            is_dir = info.filename.endswith("/")
            method = zipfile.ZIP_STORED if is_dir else info.compress_type
            # Entries the platform mmaps must be stored uncompressed (and aligned).
            if not is_dir and _matches(info.filename, store):
                method = zipfile.ZIP_STORED
            if method not in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED):
                raise SystemExit(f"unsupported compression method {method}: {info.filename}")

            payload = b"" if is_dir else _compress(raw, method)
            crc = zlib.crc32(raw) & 0xFFFFFFFF
            name = info.filename.encode("utf-8")
            extra = _strip_alignment_extra(info.extra or b"")

            offset = out.tell()
            target = alignment if method == zipfile.ZIP_STORED else 1
            pad_len, pad = _padding_bytes(offset + LOCAL_HEADER.size + len(name) + len(extra), target)
            extra = extra + pad

            flags = 0  # no data descriptor: crc and sizes are known up front
            out.write(
                LOCAL_HEADER.pack(
                    b"PK\x03\x04",
                    20,             # version needed
                    flags,
                    method,
                    info.date_time[3] * 32 + info.date_time[4],  # crude but stable time
                    (info.date_time[0] - 1980) * 512 + info.date_time[1] * 32 + info.date_time[2],
                    crc,
                    len(payload),
                    len(raw),
                    len(name),
                    len(extra),
                )
            )
            out.write(name)
            out.write(extra)
            out.write(payload)

            entries.append((info, name, payload, method, crc, len(raw), offset, extra))

        cd_start = out.tell()
        for info, name, payload, method, crc, raw_size, offset, extra in entries:
            out.write(
                CENTRAL_HEADER.pack(
                    b"PK\x01\x02",
                    20,                 # version made by (MS-DOS, 2.0)
                    20,                 # version needed
                    0,                  # flags
                    method,
                    info.date_time[3] * 32 + info.date_time[4],
                    (info.date_time[0] - 1980) * 512 + info.date_time[1] * 32 + info.date_time[2],
                    crc,
                    len(payload),
                    raw_size,
                    len(name),
                    len(extra),
                    0,                  # comment length
                    0,                  # disk number
                    0,                  # internal attributes
                    (info.external_attr or 0) & 0xFFFFFFFF,
                    offset,
                )
            )
            out.write(name)
            out.write(extra)

        cd_size = out.tell() - cd_start
        out.write(
            EOCD.pack(
                b"PK\x05\x06",
                0, 0,
                len(entries), len(entries),
                cd_size,
                cd_start,
                0,
            )
        )


def check(path: str, alignment: int = 4) -> int:
    bad = 0
    with zipfile.ZipFile(path) as z:
        raw = open(path, "rb").read()
        for info in z.infolist():
            if info.compress_type != zipfile.ZIP_STORED:
                continue
            # Recover the reported local-header offset from the central directory.
            hdr_off = info.header_offset
            name_len, extra_len = struct.unpack_from("<HH", raw, hdr_off + 26)
            data_off = hdr_off + LOCAL_HEADER.size + name_len + extra_len
            ok = data_off % alignment == 0
            print(f"{'ok  ' if ok else 'BAD '} {data_off:>8}  {info.filename}")
            bad += 0 if ok else 1
    return bad


def main() -> int:
    ap = argparse.ArgumentParser(description="zipalign replacement")
    ap.add_argument("-a", "--alignment", type=int, default=4)
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--store", default="", help="comma-separated names/suffixes to force uncompressed")
    ap.add_argument("src")
    ap.add_argument("dst", nargs="?")
    args = ap.parse_args()

    if args.check:
        return 1 if check(args.src, args.alignment) else 0
    if not args.dst:
        ap.error("output path required")
    store = [s.strip() for s in args.store.split(",") if s.strip()]
    align(args.src, args.dst, args.alignment, store)
    return 0


if __name__ == "__main__":
    sys.exit(main())
