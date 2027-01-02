"""Build the small Ponder structure templates and refresh English tutorial text."""
import gzip
import json
import re
from pathlib import Path
from struct import pack

assets = Path("mines/src/main/resources/assets/terra_mines")
out = assets/"ponder"
out.mkdir(exist_ok=True)

# Vanilla structure NBT. Only compound, list, int and UTF-8 string tags are used.
def kind(v):
    return {str:8, int:3, list:9, dict:10}[type(v)]

def encode(v):
    if isinstance(v, str):
        data = v.encode()
        return pack(">H",len(data))+data
    if isinstance(v, int):
        return pack(">i",v)
    if isinstance(v, list):
        return pack(">Bi",kind(v[0]) if v else 0,len(v))+b''.join(map(encode,v))
    return b''.join(bytes([kind(x)])+encode(k)+encode(x) for k,x in v.items())+b'\0'

blocks = {}
def put(x,y,z,name,/,**props):
    state = dict(Name=name if ':' in name else 'minecraft:'+name)
    if props:
        state['Properties']=props
    blocks[x,y,z]=state

def base(n):
    blocks.clear()
    for x in range(n):
        for z in range(n):
            put(x,0,z,'polished_andesite' if x in (0,n-1) or z in (0,n-1) else 'smooth_stone')

def save(name,n,size=None):
    palette=[]
    data=[]
    for pos,state in blocks.items():
        if state not in palette:
            palette.append(state)
        assert all(0<=p<n for p in pos)
        b=dict(pos=list(pos),state=palette.index(state))
        if state['Name'] in ('terra_mines:power_dock','terra_mines:geological_station','terra_mines:mining_station'):
            b['nbt']=dict(id=state['Name'])
        data.append(b)
    root=dict(DataVersion=3955,size=size or [n,n,n],palette=palette,blocks=data,entities=[])
    (out/(name+'.nbt')).write_bytes(gzip.compress(b'\x0a\0\0'+encode(root),mtime=0))

base(13)
for z in range(1,12):
    for x in (3,9):
        put(x,0,z,'yellow_concrete' if z%2 else 'black_concrete')
    put(6,0,z,'polished_andesite')
put(4,1,2,'terra_mines:power_dock',facing='south')
put(3,1,2,'create:shaft',axis='x')
put(2,1,2,'create:creative_motor',facing='east')
save('berth',13)
put(2,1,6,'terra_mines:mining_station',facing='west')
put(3,1,6,'redstone_block')
save('control',13)
put(7,1,7,'terra_mines:geological_station',facing='south')
put(7,1,6,'create:shaft',axis='z')
put(7,1,5,'create:creative_motor',facing='south')
save('geology',13)

# The same template is shown in Ponder and exported for the Schematic Table.
# Leave interior air implicit so the Schematicannon never needs to clear a site.
blocks.clear()
steel='create:industrial_iron_block'
glass='create:industrial_iron_window'
trim='waxed_exposed_cut_copper'
for z in range(9):
    for x in range(11):
        rim=x in (0,10) or z in (0,8)
        pier=x in (0,10) and z in (0,4,8) or x in (1,9,3,7) and z in (0,8)
        aisle=x in (3,7) and 3<=z<=8
        put(x,0,z,steel if rim else 'polished_andesite' if x in (4,5,6) else 'polished_deepslate')
        if aisle:
            put(x,0,z,'black_concrete' if z%2 else 'yellow_concrete')
        put(x,6,z,trim if rim else 'create:framed_glass' if x in (4,5,6) and 2<=z<=6 else steel)
        if not rim: continue
        for y in range(1,6):
            if z==8 and 4<=x<=6 and y<5: continue
            material=steel if pier or y==1 else trim if y==5 else glass
            if pier and y==4: material='yellow_concrete'
            if z==0 and 2<=x<=8:
                material='black_concrete' if 3<=x<=7 and 2<=y<=4 else steel
            put(x,y,z,material)
for x in (1,9):
    for z in (1,7):
        put(x,1,z,'create:andesite_casing')
        put(x,2,z,'lantern',hanging='false')
for x in (2,8):
    for z in (2,3,4,5,6):
        put(x,5,z,'create:metal_girder',z='true')
    for z in (2,6):
        put(x,4,z,'lantern',hanging='true')
    for y in (2,3,4):
        put(x,y,0,'ochre_froglight' if y==3 else 'create:brass_casing')
    put(x,1,2,'create:andesite_casing')
    put(x,2,2,'lantern',hanging='false')
for x in range(3,8):
    put(x,1,2,'create:brass_casing')
    put(x,1,1,steel)
put(4,1,2,'red_concrete')
put(6,1,2,'create:andesite_casing')
put(5,1,2,'terra_mines:mining_station',facing='south')
put(4,2,2,'stone_button',face='floor',facing='south',powered='false')
put(5,5,8,'ochre_froglight')
save('control_room',11,[11,7,9])

base(7)
put(1,2,3,'terra_mines:power_dock',facing='south')
for y,z in ((1,3),(2,2),(3,3)):
    put(1,y,z,'create:item_vault',axis='x')
put(3,4,2,'terra_mines:xl8_unloader',facing='south')
put(3,3,2,'create:item_vault',axis='x')
save('ports',7)

base(9)
for x,z,t in [(2,2,'station'),(2,6,'post'),(6,6,'corner')]:
    put(x,1,z,'terra_mines:xl8_'+t)
put(6,4,2,'terra_mines:xl8_hanger')
for x in range(5,8):
    put(x,5,2,'polished_deepslate')
save('guides',9)

base(9)
for x in range(1,8):
    for z in range(1,8):
        put(x,1,z,'stone' if (x,z) not in [(3,2),(5,3),(6,4)] else 'copper_ore')
save('routes',9)

base(9)
for z in range(1,8):
    put(4,1,z,'create:track',shape='zo')
for y in range(1,6):
    for x in (1,7):
        put(x,y,4,'create:metal_girder',top='true',bottom='true')
for x in range(1,8):
    if x==4: put(x,6,4,"glowstone")
    else: put(x,6,4,'create:metal_girder',x='true',bottom=str(x in (1,7)).lower())
put(2,1,2,'terra_mines:survey_bench')
put(2,1,6,'terra_mines:restoration_bench')
save('track',9)

base(9)
for y in range(1,8):
    put(1,y,3,'create:metal_girder',top='true',bottom='true')
for x in range(2,7):
    for z in range(2,5):
        put(x,1,z,'create:andesite_casing')
put(2,1,3,'terra_mines:girder_drive',facing='west')
put(4,2,2,'create:contraption_controls',facing='south')
put(4,1,4,'create:redstone_contact',facing='south')
for y in (1,6):
    put(4,y,5,'create:redstone_contact',facing='north')
    for x in (2,3,5,6):
        put(x,y,5,'polished_deepslate')
for x in range(2,7):
    put(x,1,6,'terra_mines:elevator_barrier',face='floor',facing='north',extended='false')
    put(x,2,6,'terra_mines:barrier_panel',face='floor',facing='north',height='4')
put(5,2,5,'stone_button',face='floor',facing='north')
save('lift',9)

lang=assets/'lang/en_us.json'
prefix='terra_mines.ponder.'
strings={k:v for k,v in json.loads(lang.read_text()).items() if not k.startswith(prefix)}
java=Path('mines/src/main/java/terramines/client/MinePonder.java').read_text()
for line in java.splitlines():
    literals=re.findall(r'"([^"]*)"',line)
    if 's.title(' in line:
        name,title=literals
        key=prefix+name+'.'
        strings[key+'header']=title
        i=0
    elif 'tip(s,' in line:
        i+=1
        strings[key+'text_'+str(i)]=literals[-1]
    elif '.title("' in line:
        strings[prefix+'tag.mining']=literals[0]
    elif '.description("' in line:
        strings[prefix+'tag.mining.description']=literals[0]
lang.write_text(json.dumps(strings,ensure_ascii=False,indent=2)+'\n')
