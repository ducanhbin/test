"""Refresh the embedded overlay catalog after a verified local EXE change."""

import hashlib
import struct
from pathlib import Path

root = Path(__file__).resolve().parent
catalog_path = root / "assets" / "svbk.hybrion"
exe_path = root / "prebuilt" / "SVBK-Overlay-Windows-x64.exe"
data = bytearray(catalog_path.read_bytes())
assert data[:8] == b"SVBKHYB1"
assert struct.unpack_from(">I", data, 8)[0] == 3
position = 12
found = False
for _ in range(3):
    name_length = struct.unpack_from(">H", data, position)[0]
    position += 2
    name = bytes(data[position : position + name_length]).decode("ascii")
    position += name_length
    size = struct.unpack_from(">Q", data, position)[0]
    position += 8
    digest_position = position
    position += 32
    if name == exe_path.name:
        exe = exe_path.read_bytes()
        assert len(exe) == size
        data[digest_position : digest_position + 32] = hashlib.sha256(exe).digest()
        found = True
assert found and position == len(data)
catalog_path.write_bytes(data)
print("Overlay catalog updated:", hashlib.sha256(exe).hexdigest().upper())
