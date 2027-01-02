"""Check XL8 equipment clearance and Ponder assets from the repository root."""
import gzip
import json
import re
import struct
from pathlib import Path
from PIL import Image

assets = Path('mines/src/main/resources/assets/terra_mines')
client = Path('mines/src/main/java/terramines/client')
renderer = (client/'CrawlerRenderer.java').read_text()
assert 'DRUM_X = 1.6 + 14.5 / 16' in renderer, 'Update the clearance check for the new drum offset'
# The input column occupies pixels [0,16]. Drum rotation preserves x.
with (assets/'xl8/dock.mesh').open('rb') as mesh:
    for _ in range(struct.unpack('>i',mesh.read(4))[0]):
        _,axis,x,y,z,n = struct.unpack('>?B3fi',mesh.read(18))
        vertices = struct.unpack('>%df'%n,mesh.read(4*n))
        xs = [v*16 + 8 + 1.6*16 + 14.5 for v in vertices[::8]]
        slide = .6*16 if axis == 18 else 0
        assert 16 < min(xs)-slide and max(xs)+slide < 80, (axis,min(xs),max(xs))
    assert not mesh.read(1)

# A solid casing here would hide the lower gear teeth and the motor input.
for part in json.loads((assets/'models/block/power_dock.json').read_text())['elements']:
    x,y,z = part['to']
    assert x <= 16 or y < 6 or (x < 17.5 and y < 16), part
for name in ('station','corner','post','hanger'):
    model = json.loads((assets/f'models/block/xl8_{name}.json').read_text())
    gap = 1 if name in ('station','corner') else 3
    for part in model['elements']:
        for i in (0,2):
            assert gap <= part['from'][i] < part['to'][i] <= 16-gap
        low,high = (5,16) if name=='hanger' else (0,14)
        assert low <= part['from'][1] < part['to'][1] <= high
print('PASS dock sweep, input and vault clearances, cable guide bounds')

# Both long sides of the charge gauge and both widths of the post wraps
# must have paint in the texture itself, including at the original resolution.
with Image.open(assets/'xl8/gantry.png') as atlas:
    assert atlas.size==(80,32)
    for bounds in ((10,0,25,14),(55,0,70,14),(0,16,14,30),(16,16,22,30)):
        band=atlas.crop(bounds)
        dark,light=band.getextrema()[0]
        assert dark<60 and light>210, bounds
    # Compare the silhouettes without the per-pixel metal grain.
    paint=atlas.getchannel("R").point(lambda value: 255 if value>128 else 0)
    assert paint.crop((0,0,40,14)).tobytes()==paint.crop((40,0,80,14)).transpose(Image.Transpose.FLIP_LEFT_RIGHT).tobytes()
print('PASS gantry crosshead and leg textures')

java = (client/'MinePonder.java').read_text()
lang = json.loads((assets/'lang/en_us.json').read_text())
storyboards = re.findall(r'addStoryBoard\("([^"]+)", MinePonder::(\w+)',java)
for structure,method in storyboards:
    data = gzip.decompress((assets/'ponder'/(structure+'.nbt')).read_bytes())
    assert data.startswith(b'\x0a\0\0') and b'palette' in data and b'blocks' in data
    scene = java.split('void '+method+'(')[1].split('\n  }')[0]
    key,title = re.search(r's.title\("([^"]+)","([^"]+)"',scene).groups()
    prefix = 'terra_mines.ponder.' + key + '.'
    assert lang[prefix+'header'] == title
    tips = re.findall(r'tip\(s,.*?"([^"]+)"',scene)
    assert tips
    for i,tip in enumerate(tips,1):
        assert lang[prefix+'text_'+str(i)] == tip
items = set(re.findall(r'"(\w+)"',java.split('ITEMS = List.of(')[1].split(');')[0]))
linked = set(re.findall(r'id\("(\w+)"\)',java.split('void registerScenes(')[1].split('\n  }')[0]))
assert items == linked, items ^ linked
print('PASS',len(items),'items,',len(storyboards),'storyboards and English text')

# Keep the custom console out of the renderer's legacy railway-casing substitutions.
aliases=(client/'CageRenderer.java').read_text().split('void aliases(')[1].split('var state =')[0]
assert 'id.getPath().equals("mining_station")' in aliases
assert "hazard_stripes" in aliases
assert 'id.getPath().startsWith("xl8_")' in aliases, 'Keep XL8 blocks out of the railway casing fallback'
unloader = 'terra_mines:block/xl8_unloader'
assert json.loads((assets/'models/item/xl8_unloader.json').read_text())['parent'] == unloader
states=json.loads((assets/'blockstates/xl8_unloader.json').read_text())['variants']
for i,direction in enumerate(('south','west','north','east')):
    assert states['facing='+direction] == dict(model=unloader, y=i*90)
variants=json.loads((assets/'blockstates/mining_station.json').read_text())['variants']
for i,direction in enumerate(['north','east','south','west']):
    entry=variants['facing='+direction]
    assert entry['model']=='terra_mines:block/mining_station' and entry['y']==90*i
for name in ('block/geological_station','item/geological_station','block/mining_station','item/xl8_vein','item/xl8_silk','item/xl8_fortune','item/xl8_crusher','item/xl8_battery','block/xl8_unloader','item/xl8_teeth','item/xl8_shoes','item/xl8_fluid','item/xl8_grease'):
    model=json.loads((assets/('models/'+name+'.json')).read_text())
    for part in model['elements']:
        assert all(0<=start<end<=16 for start,end in zip(part['from'],part['to']))
        assert all(face['texture'][1:] in model['textures'] for face in part['faces'].values())
for mode in ('state','cargo','rate','progress','service'):
    assert lang['terra_mines.display_source.'+mode].startswith('XL8 ')
assert len(items)==26
for item in items:
    root=assets.parents[1]/'data/terra_mines/recipe'
    for sub in ('','mechanical_crafting'):
        recipe=json.loads((root/sub/(item+'.json')).read_text())
        assert recipe['result']['id']=='terra_mines:'+item
print('PASS station orientations, kit bounds, Display Link labels and both recipe sets')
