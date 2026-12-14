"""Rebuild the paint atlases and refresh packed source images without remeshing.

Run with Blender --background --python tools/refresh_aircraft_paint.py.
Use J35A_ASSET_OUT / J35A_SOURCE_OUT to stage the result before promotion.
"""
from pathlib import Path
import json, os, sys
import bpy

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(Path(__file__).parent))
from aircraft_materials import build_materials
from aircraft_livery import CHARTS, PAINT_REVISION
OUT=Path(os.environ.get('J35A_ASSET_OUT',ROOT/'src/main/resources/assets/j35a'))
SRC=Path(os.environ.get('J35A_SOURCE_OUT',ROOT/'assets-source'))
(OUT/'textures/entity').mkdir(parents=True,exist_ok=True)
SRC.mkdir(parents=True,exist_ok=True)
build_materials(OUT)
bpy.ops.wm.open_mainfile(filepath=str(ROOT/'assets-source/j35a.blend'))
refreshed=set()
for image in bpy.data.images:
    filename=Path(image.filepath).name
    if image.source!='FILE' or Path(filename).stem not in CHARTS:continue
    source=OUT/'textures/entity'/filename
    data=source.read_bytes()
    image.filepath_raw='//../src/main/resources/assets/j35a/textures/entity/'+filename
    image.pack(data=data,data_len=len(data))
    refreshed.add(source.stem)
if refreshed!=set(CHARTS):
    raise RuntimeError(f'Missing packed paint charts: {set(CHARTS)-refreshed}')
bpy.ops.wm.save_as_mainfile(filepath=str(SRC/'j35a.blend'),relative_remap=False)
manifest=json.loads((ROOT/'assets-source/model_manifest.json').read_text())
manifest['paint_revision']=PAINT_REVISION
(SRC/'model_manifest.json').write_text(json.dumps(manifest,indent=2))
print('J35A paint refreshed:',len(refreshed),'images; geometry and UVs retained')
