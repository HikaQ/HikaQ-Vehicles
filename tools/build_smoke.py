"""Generate the original soft radial airshow-smoke sprite with only Python's standard library."""
import json, math, random, struct, zlib
from pathlib import Path
assets=Path(__file__).resolve().parents[1]/'src/main/resources/assets/j35a'
out=assets/'textures/particle'; out.mkdir(parents=True,exist_ok=True)
size=64; rows=[]; rng=random.Random(35)
for y in range(size):
    row=bytearray([0])
    for x in range(size):
        nx=(x+.5)/size*2-1; ny=(y+.5)/size*2-1; radius=math.sqrt(nx*nx+ny*ny)
        density=max(0,1-radius)**1.5 * (.88+.12*math.sin(nx*13+ny*7)*math.cos(ny*11))
        row.extend([255,255,255,round(255*density)])
    rows.append(row)
def chunk(kind,data): return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data)&0xffffffff)
png=b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',size,size,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(b''.join(rows),9))+chunk(b'IEND',b'')
(out/'airshow_smoke.png').write_bytes(png)
(assets/'particles').mkdir(exist_ok=True)
for color in ['red','yellow','blue']:
    (assets/'particles'/f'{color}_smoke.json').write_text(json.dumps({'textures':['j35a:airshow_smoke']}),encoding='utf-8')
for name in ['skin','skin_side','skin_belly','skin_plain','glass','fin','fin_reverse','radome','fire','petal','exhaust','metal']:
    (assets/'textures/entity'/f'{name}.png.mcmeta').write_text(json.dumps({'texture':{'blur':True,'clamp':False}}),encoding='utf-8')
