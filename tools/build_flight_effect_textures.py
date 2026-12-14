"""Original analytic alpha masks for runtime effects; no external image material."""
from pathlib import Path
import math
from PIL import Image
root=Path(__file__).resolve().parents[1]/'src/main/resources/assets/j35a/textures/entity'
root.mkdir(parents=True,exist_ok=True)
Image.new('RGBA',(4,4),(255,255,255,255)).save(root/'effect_white.png')
for name in ('soft','ribbon'):
    image=Image.new('RGBA',(128,128))
    for y in range(128):
        for x in range(128):
            u=(x+.5)/64-1;v=(y+.5)/64-1
            radius=u*u+(v*v if name=='soft' else 0)
            alpha=max(0,1-radius)**2 if name=='ribbon' else max(0,(math.exp(-4*radius)-math.exp(-4))/(1-math.exp(-4)))
            image.putpixel((x,y),(255,255,255,round(alpha*255)))
    image.save(root/f'effect_{name}.png')
print('Wrote three analytic effect masks')
