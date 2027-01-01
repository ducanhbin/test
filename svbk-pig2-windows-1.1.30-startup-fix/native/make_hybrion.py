#!/usr/bin/env python3
"""Generate versioned integrity catalog for three resources supplied with SVBK."""
from pathlib import Path
from hashlib import sha256
import struct
root=Path(__file__).resolve().parent
files=[root/'prebuilt/SVBK-Overlay-Windows-x64.exe',root/'assets/svbk-assets.bin',root/'assets/attack_dance.wav']
out=bytearray(b'SVBKHYB1'+struct.pack('>I',len(files)))
for p in files:
    name=p.name.encode('ascii');data=p.read_bytes()
    out+=struct.pack('>H',len(name))+name+struct.pack('>Q',len(data))+sha256(data).digest()
(root/'assets/svbk.hybrion').write_bytes(out)
print('Hybrion catalog:',len(out),'bytes,',len(files),'files')
