"""Run from project root to bake XL8 fittings, attachments and inventory miniatures."""
import json
from pathlib import Path
from PIL import Image

assets = Path('mines/src/main/resources/assets/terra_mines')
textures = dict(d='polished_blackstone', k='black_concrete', s='polished_deepslate',
                y='yellow_concrete', b='gold_block', i='iron_block', c='cut_copper',
                t='oxidized_copper', l='sea_lantern', r='red_concrete', a='light_blue_concrete')
textures = {k:'minecraft:block/'+v for k,v in textures.items()}
textures['h'] = 'terra_mines:block/xl8_warning'
textures['particle'] = '#s'
warning = Image.new('RGB',(16,16))
for x in range(16):
    for y in range(16):
        color = (245,171,25) if (x+y//2)%8<4 else (31,28,32)
        shift = (14 if y==0 else -17 if y==15 else ((x*7+y*13)%9)-4)
        warning.putpixel((x,y),tuple(min(255,v+shift) for v in color))
warning.save(assets/'textures/block/xl8_warning.png')

# Flat paint for the gantry. The first 14 rows wrap the crosshead.
# The lower row holds the wide and narrow faces of the four leg guards.
gantry = Image.new('RGB',(80,32),(30,29,35))
def paint_panel(left,top,width,height,header=False):
    for x in range(width):
        for y in range(height):
            edge=min(x,width-1-x)
            if header:
                # Leave clear metal behind both light housings and the gauge.
                stripe=10<=edge<25 and (edge-y//2)%6<3
            else:
                stripe=(x+y//2)%6<3
            color=(247,173,28) if stripe else (31,29,34)
            shade=8 if y==0 else -16 if y==height-1 else (x*5+y*11)%9-4
            gantry.putpixel((x+left,y+top),tuple(v+shade for v in color))
paint_panel(0,0,80,14,True)
paint_panel(0,16,14,14)
paint_panel(16,16,6,14)
gantry.save(assets/'xl8/gantry.png')
parts = []

def box(key,x,y,z,X,Y,Z):
    assert x<X and y<Y and z<Z
    faces = {f:{'texture':'#'+key} for f in 'north south east west up down'.split()}
    if key=='h':
        for f in faces.values():
            f['uv']=[0,0,16,8]
    parts.append(dict(zip(('from','to','faces'),([x,y,z],[X,Y,Z],faces))))

def save(name,kind='item',scale=.84):
    model = dict(parent='minecraft:block/block', textures=textures, elements=parts,
                 display={'gui':dict(rotation=[30,225,0], translation=[0,0,0], scale=[scale]*3)})
    (assets/f'models/{kind}/{name}.json').write_text(json.dumps(model,indent=1)+'\n')
    parts.clear()

def skid(low=1,high=15):
    box('d',low,0,low,high,2,high)
    box('h',low+.1,2,low+.1,high-.1,4,high-.1)
    box('s',low,4,low,high,4.6,high)
    for x in (low+1,high-2):
        for z in (low+1,high-2):
            box('i',x,4.6,z,x+1,5.1,z+1)

def roller(x,z,start,end,r):
    for a,b,k,w in [(start,start+.8,'b',r+.35),(start+.8,end-.8,'c',r),(end-.8,end,'b',r+.35)]:
        box(k,x-w,a,z-w,x+w,b,z+w)
    box('s',x-.6,end,z-.6,x+.6,end+.5,z+.6)

# Funnel the physical cable between opposed rollers at y=10.88.
for name in ('station','post','corner','hanger'):
    if name=='hanger':
        box('s',3,14,3,13,16,13)
        box('h',3.1,12,3.1,12.9,14,12.9)
        for x in (5,11):
            roller(x,8,5,11.5,1.45)
    elif name=='corner':
        skid()
        box('y',2,4.6,2,14,7,14)
        for x in (4,12):
            for z in (4,12):
                roller(x,z,7,13.5,1.65)
    elif name=='post':
        skid(3,13)
        box('y',5,4.6,5,11,8,11)
        box('d',3.5,8,5,12.5,9,11)
        for x in (5.25,10.75):
            roller(x,8,9,13.5,1.25)
    else:
        skid()
        box('y',2,4.6,3,14,9,13)
        box('s',1.8,9,2.8,14.2,9.6,13.2)
        for z in (2.7,13.3):
            box('d',3,5,z-.3,13,8.5,z+.3)
            box('l',4,6,z-.4,6,7.5,z+.4)
            for x in (7,9,11):
                box('i',x,5.7,z-.45,x+.8,7.8,z+.45)
        for x in (3.7,12.3):
            roller(x,8,9.6,13.5,1.45)
        for x in (1.8,14.2):
            box('d',x-.35,5,4,x+.35,8,12)
            for z in (5,7,9):
                box('c',x-.5,5.5,z,x+.5,7.5,z+1)
    save('xl8_'+name,'block')
(assets/'models/item/xl8_relay.json').write_text('{"parent":"terra_mines:block/xl8_station"}\n')

# The stationary shaft socket stays inside the dock block. The reel sits
# 14.5 pixels further in, leaving the upper and rear ports clear for storage.
# Only a shallow foot crosses the gear sweep (x=17.7..20.1, lowest y=7.25).
box('s',.8,0,1,16,2.8,15)
box('d',1.5,2.8,2,15.8,12,14)
box('y',1,12,1.5,15.9,13.5,14.5)
box('s',2,13.5,2.5,15,14.3,13.5)
box('h',2,4,1.7,15,6.5,14.3)
box('d',2.5,7.2,1.6,14.5,11.2,14.4)
for x in (4,6,8,10,12):
    box('i',x,8,1.4,x+.8,10.4,14.6)
for x in (3,13):
    for z in (3.5,11.5):
        box('i',x,14.3,z,x+1,14.8,z+1)
# Flush upper supply hatch and rear rubble collar meet adjacent inventories.
box('d',4.5,14.3,4.5,12.5,15.2,11.5)
box('c',5,15.2,5,12,16,6)
box('c',5,15.2,10,12,16,11)
for x in (5,11):
    box('c',x,15.2,6,x+1,16,10)
box('k',6,15.2,6,11,15.6,10)
box('d',3.5,3,.45,13.5,11,1.4)
box('c',4.5,4,0,12.5,10,.45)
# The power shaft is a Create partial, with its centre at y=z=8.
box('y',1.15,3,3,1.5,12,13)
box('s',1,4,4,1.15,12,12)
box('c',.88,4.5,4.5,1,11.5,11.5)
box('k',.82,5,5,.88,11,11)
box('s',15.8,2,4,21,5.7,12)
box('d',15.8,5.7,5,17.25,10.5,11)
save('power_dock','block')
variants = {'facing='+d:dict(model='terra_mines:block/power_dock',y=y)
            for d,y in zip(['south','west','north','east'],[0,90,180,270])}
(assets/'blockstates/power_dock.json').write_text(json.dumps(dict(variants=variants),indent=2)+'\n')

def spool():
    for x in (2,12):
        box('y',x,4.6,5,x+2,11,11)
        box('d',x-.5,7,6,x+2.5,12,10)
        box('i',x-.75,8,7,x+2.75,10,9)
    for x in (4,11):
        box('s',x,5,3,x+1,13,13)
    box('k',5,6,4,11,12,12)
    for x in (5.1,6.6,8.1,9.6):
        box('c',x,5.7,3.7,x+1.25,12.3,12.3)

skid()
spool()
save('xl8_reel')

# Portable XL8 cell with insulated terminals and a recessed charge indicator.
box('d',2,1,3,14,3,13)
box('y',2.4,3,3.4,13.6,11,12.6)
box('h',2.25,3,3.2,13.75,5,12.8)
box('s',2,11,3,14,13,13)
for x in (3,11):
    box('k',x,5,3.1,x+2,11,12.9)
    box('i',x,13,7,x+2,14,9)
box('c',3,14,7,5,15,9)
box('r',11,14,7,13,15,9)
for z in (3,12.5):
    box('k',5.5,6,z,10.5,10,z+.5)
    for x in (6,7.5,9):
        box('a',x,6.75,z-.1,x+1,9.25,z+.6)
save('xl8_battery',scale=.93)
skid()
spool()
box('d',9,4.6,1.4,14.5,14,4.4)
box('y',9.3,6,1.2,14.2,13,1.4)
box('l',10,9,1,13.5,12,1.2)
box('t',11,14,2,13,15.5,4)
save('power_dock')
skid()
box('s',2,4.6,3,14,13,13)
for x in (3,11):
    box('i',x,4.7,2.7,x+2,13.3,13.3)
box('y',5.2,7,2.5,10.8,11,3)
box('d',6,8,2,10,10,2.5)
box('b',7,8.5,1.8,9,9.5,2)
save('xl8_cargo')
skid()
for x in (4,10):
    box('y',x-1,4.6,5,x+3,10,11)
    box('i',x,10,7,x+2,14,9)
    box('d',x-2,14,6,x+4,16,10)
    box('c',x,6,4,x+2,8,5)
save('xl8_frame')
for x in (2,6,10,14):
    box('d',x-1,1,1,x+1,3,15)
for z in (3,11):
    box('s',1,3,z,15,4.4,z+2)
    box('i',.5,4.4,z+.3,15.5,5.2,z+1.7)
box('h',2,5.2,2,14,7,14)
box('y',3,7,3,13,10,13)
for x in (4,10):
    box('s',x,10,2,x+2,12,14)
    box('b',x+.3,10.3,1.5,x+1.7,11.7,2)
save('xl8_track')
skid()
for z in (3,10):
    box('y',3,4.6,z,13,12,z+3)
    box('d',5,12,z+.25,11,13,z+2.75)
box('s',2,5,6,14,11,10)
for x in (4,6,8,10):
    box('c',x,4.8,6.2,x+1.4,11.5,9.8)
for z in (1,13):
    box('s',5,6,z,11,11,z+2)
    box('i',6.5,7,z-.6,9.5,10,z+2.6)
save('crawler_drive')
for y,r,k in [(1,6,'d'),(3,7,'h'),(5,5,'s'),(7,4,'y'),(9,3,'s'),(11,2,'c'),(13,1,'i')]:
    box(k,8-r,y,8-r,8+r,y+2,8+r)
for x,z in [(2,6),(12,8),(8,2),(6,12)]:
    box('i',x,5,z,x+2,8,z+2)
save('xl8_bit')

# Small tracked chassis with a stepped cutter, seen from the operator's left.
for x in (1,11):
    box('d',x,2,4,x+4,6,16)
    for z in (5,8,11,14):
        box('s',x-.2,2.7,z,x+4.2,5.3,z+1.5)
    box('h',x,6,4,x+4,7.5,16)
box('y',4,5,5,12,10,15)
box('s',5,10,8,11,13,13)
box('a',5.5,10.5,7.8,10.5,12.5,8)
box('y',4,13,7,12,14,14)
for x in (3,11):
    box('l',x,8,5,x+2,10,7)
for z,r,k in [(4,4,'d'),(3,4.5,'y'),(2,3,'s'),(1,2,'c'),(0,1,'i')]:
    box(k,8-r,7-r,z,8+r,7+r,z+1)
save('xl8',scale=.78)
# Screen faces the player in first person. Mirror details on the inventory face.
box('d',2,1,6,14,13,10)
for x in (2,12):
    box('y',x,2,5.8,x+2,12,10.2)
    box('k',x+.4,13,7.4,x+1.6,16,8.6)
for z in (6,10):
    box('t',4,6,z-.25,12,11,z+.25)
    box('a',5,9,z-.3,10,10,z+.3)
    box('h',4,2,z-.25,12,3,z+.25)
    for x,k in [(5,'r'),(7.5,'i'),(10,'l')]:
        box(k,x,4,z-.6,x+1.3,5.3,z+.6)
save('crawler_remote',scale=.9)

# North-facing operator console. Blue-green waveform, recessed keys and an amber status bar.
box('s',0,0,0,16,2,16)
box('h',.1,2,.1,15.9,4,15.9)
box('d',.4,4,.4,15.6,7,15.6)
box('s',0,7,0,16,8,16)
box('k',.5,8,5,15.5,15.8,15.5)
for x in (0,15):
    box('y',x,8,4.8,x+1,16,15.7)
box('d',1,15,4.9,15,16,15.6)
box('t',1.65,8.7,4.85,11.65,14.3,5)
for x,y,w in [(2,10,2),(4,10,.6),(4.6,12,2.6),(7.2,9.5,.6),(7.8,9.5,3.2)]:
    box('a',x,y,4.76,x+w,y+(2.45 if w<1 else .48),4.85)
for x in (12.4,13.7):
    for y,k in [(9,'s'),(10.5,'i'),(12,'y'),(13.5,'l')]:
        box(k,x,y,4.6,x+.8,y+.6,5)
for x in (1,3,5,7,9):
    for z in (1,2.8):
        box('i' if z==1 else 'k',x,8,z,x+1.6,8.48,z+1.2)
box('b',12,8,1,15,8.4,4)
box('r',12.45,8.4,1.45,14.55,9.4,3.55)
for x in (3,6,9,12):
    box('s',x,10,15.5,x+1,14,15.85)
save('mining_station','block',.74)
for model,accent in [('vein','t'),('silk','l'),('fortune','a'),('crusher','c')]:
    skid(2,14)
    box('s',4,4.6,4,12,7,12)
    box(accent,4.2,7,4.2,11.8,8,11.8)
    box('d',4,8,4,12,9,12)
    if model=='crusher':
        for x in (5.5,10.5):
            box('s',x-1.95,9,3,x+1.95,13,13)
            for z in (3.5,6,8.5,11):
                box('i',x-2.25,8.8,z,x+2.25,13.4,z+1.3)
            box('c',x-1,10,2,x+1,12,3)
    elif model=='vein':
        for x,z in [(5,5),(11,5),(5,11),(11,11)]:
            box('c',x-1.4,9,z-1.4,x+1.4,12,z+1.4)
            box('t',x-.7,12,z-.7,x+.7,14,z+.7)
        box('l',7,9,7,9,15,9)
    elif model=='silk':
        for y in (9,11,13):
            box('l',4.4,y,4.4,11.6,y+1,11.6)
            box('i',5,y+1,5,11,y+2,11)
    else:
        for y,r in [(9,2),(10,3),(11,4),(13,3),(14,2)]:
            box('a' if y!=11 else 'b',8-r,y,8-r,8+r,y+(2 if y==11 else 1),8+r)
    save('xl8_'+model)

# Service parts are visually distinct from permanent modules.
box('s',1,3,4,15,7,12)
box('h',1,4,3.9,15,6,4)
for x in (2,7,12):
    box('b',x-1,7,5,x+3,10,11)
    box('i',x,10,6,x+2,14,10)
save('xl8_teeth')
for y in (2,6,10):
    box('d',1,y,3,15,y+3,13)
    box('s',2,y+3,6,14,y+4,10)
    for x in (2,11):
        box('i',x,y+.5,2.5,x+2,y+2.5,3)
box('y',7,1.8,2.8,9,14.2,13.2)
save('xl8_shoes')
for name,accent,h in [('fluid','a',12),('grease','c',9)]:
    box('s',3,1,4,13,h,12)
    box(accent,2.8,3,3.8,13.2,h-1,12.2)
    box('h',2.7,4,3.7,13.3,6,12.3)
    box('i',2.8,h,3.8,13.2,h+1,12.2)
    if name=='fluid':
        box('r',4,13,6,7,15,10)
        for x in (8,11): box('d',x,13,7,x+1,15,9)
        box('d',8,15,7,12,16,9)
    else:
        box('k',7,10,7,9,14,9)
        box('b',5,14,7,12,15,9)
    save('xl8_'+name)

# A seismic recorder on a striped skid. Rear input, chart trace and copper induction coil.
skid()
box('d',2,4.6,2,14,11.5,14)
box('s',1.7,10.8,1.7,14.3,11.8,14.3)
box('s',4,4.75,14,12,11.25,14.5)
box('c',4.75,4.85,14.5,11.25,11.15,14.8)
box('k',5,5,14.8,11,11,14.85)
for x in (1.5,12.5):
    box('y',x,4.65,1.5,x+2,10.8,13.8)
box('k',3.5,5,1.55,12.5,10.5,2)
box('t',4,5.5,1.4,12,10,1.55)
# The placed block gets a live trace and rotating coil from its renderer.
for x in (2.1,12.5):
    for z in (3,6,9,12):
        box('k',x,11.8,z,x+1.4,12.6,z+1)
station_base=parts.copy()
save('geological_station','block',.8)
parts.extend(station_base)
box('i',6,6,14.85,10,10,16)
for x,lo,hi in [(4.3,7,7.5),(5.5,7,9.45),(6.7,6,9.45),(7.9,6,8.4),(9.1,7,8.4),(10.3,7,7.5)]:
    box('l',x,lo,1.3,x+1.2,hi,1.4)
box('s',5.5,11.8,5.5,10.5,15.4,10.5)
for h in (12,13.2,14.4):
    box('c',4.7,h,4.7,11.3,h+.65,11.3)
box('a',6,15.4,6,10,16,10)
save('geological_station','item',.8)

# The intake faces +Z. Keep its centre on the sleeve axis at (8,8).
box('d',1,1,1,15,15,13)
box('s',2,0,2,14,1,14)
box('y',.9,11.5,1.1,15.1,14.5,13.1)
box('h',1,13.5,13.1,15,15.5,15)
box('i',2,2.5,13,14,13.5,14)
box('k',3,3,14,13,13,15)
box('c',4,4,15,12,12,15.5)
box('d',5,5,15.5,11,11,16)
for x in (0,15):
    for z in (1.5,10.5):
        box('s',x+.06,1.5,z,x+.94,15,z+2)
        for y in (2.5,12.5):
            box('i',x,y,z+.5,x+1,y+1,z+1.5)
    # Side discharge arrows show where the receiving inventory goes.
    box('k',x+.22,2,3.5,x+.78,11.5,10.5)
    for y,z,w in [(6.5,6,2),(5.5,4,6),(4.5,5,4),(3.5,6,2)]:
        box('y',x+.12,y,z,x+.88,10 if y==6.5 else y+1,z+w)
    box('h',x+.16,11.5,3.5,x+.84,14.5,10.5)
box('s',2,15,2,14,15.85,12)
for x in (4,6.5,9,11.5):
    box('k',x,15.85,3,x+1,16,11)
box('l',5,8,.5,11,10,1)
save('xl8_unloader','block')
