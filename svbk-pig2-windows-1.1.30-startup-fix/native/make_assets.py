#!/usr/bin/env python3
import json, struct, zipfile
from io import BytesIO
from pathlib import Path
from PIL import Image
root=Path(__file__).resolve().parent
with zipfile.ZipFile(root.parent/'input/original-1.0.4.jar') as z:
    names=['head','hust','title']
    images=[]
    for name in names:
        im=Image.open(BytesIO(z.read('assets/guardianvillager/textures/entity/'+name+'.png'))).convert('RGBA')
        assert im.width<=1024 and im.height<=1024
        if name=='head':
            # Shared face for in-game fallback and external model: pale glowing
            # white eyes, original skin, red hood opening and red outer faces.
            for yy in range(14,15):
                for xx in (9,10,13,14):
                    im.putpixel((xx,yy),(250,250,245,255))
            for yy in range(0,8):
                for xx in range(8,16):
                    shade=((xx*3+yy*5)%11)-5
                    im.putpixel((xx,yy),(159+shade,20+shade//3,36+shade//3,255))
            for yy in range(8,18):
                for left,right in ((0,8),(16,24),(24,32)):
                    for xx in range(left,right):
                        shade=((xx*7+yy*3)%13)-6
                        im.putpixel((xx,yy),(145+shade,18+shade//3,34+shade//3,255))
            for yy in range(8,18):
                for xx in range(8,16):
                    if yy==8 or xx in (8,15):
                        shade=12 if xx in (8,15) else 0
                        im.putpixel((xx,yy),(166+shade,21,39,255))
            # y=48..63 is unused by the original face: dedicated red fabric
            # for the external hood's crown, brim, sides and back.
            for yy in range(48,64):
                for xx in range(0,40):
                    grain=((xx*11+yy*7)%11)-5
                    light=13 if yy<56 else (-9 if xx<8 else 0)
                    im.putpixel((xx,yy),(158+grain+light,19+grain//3,37+grain//3,255))
            for xx in range(8,18):
                im.putpixel((xx,49),(194,41,57,255))
            png=BytesIO();im.save(png,format='PNG')
            (root/'assets'/'head-redhood.png').write_bytes(png.getvalue())
        images.append((im.width,im.height,im.tobytes()))
    bones=json.loads(z.read('assets/guardianvillager/animations/attack_dance.animation.json'))['animations']['animation.hust.attack_dance']['bones']
    tracks=[]
    for name in ('right_hand','left_hand','step','attitude','wrists'):
        keys=[(float(t), *map(float,v)) for t,v in bones[name]['position'].items()]
        assert len(keys)==125 and all(keys[i][0]<keys[i+1][0] for i in range(124)) and abs(keys[-1][0]-30.981)<.005
        tracks.append(keys)
out=bytearray(b'SVBKAS01')
for w,h,rgba in images:
    out+=struct.pack('<III',w,h,len(rgba))+rgba
for keys in tracks:
    out+=struct.pack('<I',len(keys))
    for key in keys: out+=struct.pack('<ffff',*key)
(root/'assets'/'svbk-assets.bin').write_bytes(out)
print('Packed SVBK red hood, white eyes and 5 original animation tracks:',len(out),'bytes')
