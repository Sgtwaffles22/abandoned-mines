"""Bake the Blockbench models into groups of animated textured quads.
Usage: python3 tools/export_xl8.py path/to/models
"""
import base64, itertools, json, math, struct, sys
from pathlib import Path
from PIL import Image, ImageDraw

assets=Path('mines/src/main/resources/assets/terra_mines')
out=assets/'xl8'
out.mkdir(exist_ok=True)
# Cube corner order xyz. Counterclockwise seen from outside.
faces={'west':[2,3,1,0], 'east':[7,6,4,5], 'down':[1,5,4,0], 'up':[2,6,7,3],
       'north':[6,2,0,4], 'south':[3,7,5,1]}

def rotate(p,angles,o):
    result=[a-b for a,b in zip(p,o)]
    for k,angle in enumerate(angles):
        i,j=(k+1)%3,(k+2)%3
        s,c=math.sin(math.radians(angle)),math.cos(math.radians(angle))
        result[i],result[j]=result[i]*c-result[j]*s,result[i]*s+result[j]*c
    return [a+b for a,b in zip(result,o)]

def clearance(model,stem):
    """Adjust local bounds before rotation. Measurements are in Blockbench pixels."""
    # Inset trim where two intersecting cuboids had the same outside plane.
    # Keep each cube closed and its original UVs, including on moving assemblies.
    trim={
        'Toe':'x','Teal header':'z','Stripe':'y','Dial surround':'z',
        'Grab rail':'z','Cable end':'y','Foot':'x','Rib':'xz','Support':'z',
        'Gear recess':'y','Intake cover':'z','Cap':'x',
        'Riser':'x','Vault hoop':'x','Joint':'y','Gear case':'z',
        'Motor':'z','Shoulder':'x','Drive duct':'z','Headlamp mount':'y',
        'Mast':'z','Rod':'y','Hydraulic slide':'z','Andesite frame':'z',
        'Hard face':'y','Spoke face':'yz','Yoke':'x','Glare hood':'x','Front cheek':'z',
    }
    discs={'Wheel web','End return','Idler','Rim','Drum core','Flange','Band',
           'Bearing','Brass roller','Wound cable','Spindle','Center cap','Boss','Pilot cone'}
    bars={}
    for b in model['elements']:
        name=b['name']
        lo,hi=b['from'],b['to']
        def inset(axis,amount):
            lo[axis]+=amount
            hi[axis]-=amount
        for axis in trim.get(name,''):
            inset('xyz'.index(axis),.08)
        if name in discs:
            # Four rotated bars form each octagon. Recess successive cap faces.
            axis=2 if name in ('Spindle','Center cap','Boss','Pilot cone') or (name=='Bearing' and stem=='borer') else 0
            key=(name,tuple(b['origin']))
            bar=bars.get(key,0)
            bars[key]=bar+1
            inset(axis,bar*.055)
        if name in ('Barrel','Safety band','Inner ring','Spoke'):
            # Neighboring segments overlap at the inner radius of each ring.
            step=60 if name=='Spoke' else 15
            if round(b['rotation'][2]/step)%2: inset(2,.08)
        if name=='Fender rivet': inset(0,-.06)
        if name=='Spoke': inset(2,-.18)
        if name=='Track shoe':
            # Leave clearance on the inside of the bend, where the shoe pitch contracts.
            inset(2,.13)
        if name=='Rubber belt':
            inset(0,.32)
            inset(1,.08)
        if name=='Cleat':
            inset(0,.08)
            lo[1]+=.07
        if name=='Tooth':
            # Teeth sit inside all four webs. Stagger the two meshing reductions.
            smaller=stem=='borer' and b['origin'][1]>20 and b['origin'][2]>16
            inset(0,.28 if smaller else .18)
        # Keep the fixed camera behind the blade throughout the vertical stroke.
        if name=='Camera bracket':
            hi[2]-=7.5
            lo[1]-=1
        elif name.startswith('Camera '):
            lo[2]-=7.5
            hi[2]-=7.5
        assert all(x<y for x,y in zip(lo,hi)),name

def bake(name):
    model=json.loads((Path(sys.argv[1])/('Crawler-XL8-'+name+'.bbmodel')).read_text())
    stem=name.lower()
    clearance(model,stem)
    (out/(stem+'.png')).write_bytes(base64.b64decode(model['textures'][0]['source'].split(',')[1]))
    groups={g['uuid']:g for g in model['groups']}
    cubes={b['uuid']:b for b in model['elements']}
    parts={}
    def visit(node):
        g=groups[node['uuid']]
        label=g['name']
        spin=2 if label.endswith('Cutter wheel') else 1 if ' hub ' in label or ' reduction ' in label else 3 if label.startswith('02  Drive reel') else 28 if label.startswith('04  Shaft input') else 0
        pivot=tuple(g['origin']) if spin else (0,0,0)
        part=parts.setdefault((False,spin,pivot),[])
        for key in node['children']:
            if isinstance(key,dict):
                visit(key)
                continue
            b=cubes.pop(key)
            # Store one complete shoe per side. The renderer wraps instances around the hubs.
            name=b['name']
            dest=part
            if name=='Track return':continue
            if stem=='borer':
                if name in ('Rubber belt','End return'):
                    dest=parts.setdefault((False,19,tuple(g['origin'])),[])
                if name in ('Yoke','Warning lip','Hydraulic slide','Guide'):
                    dest=parts.setdefault((False,20,pivot),[])
                if name in ('Bearing','Spindle'):
                    dest=parts.setdefault((False,21,pivot),[])
                if name in ('Transfer port','Socket','Bellows','Port cap') and b['from'][2]<-55:
                    dest=parts.setdefault((False,22 if name in ('Transfer port','Socket') else 23,pivot),[])
            if name in ('Track shoe','Cleat'):
                if b['from'][1]<12 or b['from'][2]>-54:continue
                dest=parts.setdefault((False,8,(math.copysign(24,b['from'][0]),26/3,-166/3)),[])
            elif stem=='dock' and name=='Wound cable':
                # Nine independently depleted wraps, from left flange to right.
                ring=round((b['from'][0]/16+1.255)/.15)
                assert 0<=ring<=8
                dest=parts.setdefault((False,9+ring,pivot),[])
            elif stem=='dock' and name in ('Cable end','Stop'):
                dest=parts.setdefault((False,18,(0,0,0)),[])
            elif name=='Cable end':
                dest=parts.setdefault((False,0,(0,0,0)),[])
            elif name in ('Lens','Work lamp','Amber lens','Beacon','Red lens'):
                axis={'Amber lens':5,'Beacon':5,'Red lens':6}.get(name,4)
                dest=parts.setdefault((False,axis,(0,0,0)),[])
            verts=[rotate(p,b['rotation'],b['origin']) for p in itertools.product(*zip(b['from'],b['to']))]
            for k,(side,order) in enumerate(faces.items()):
                uv=b['faces'][side]['uv']
                u,v,U,V=[q/512 for q in uv]
                normal=rotate([(1 if k%2 else -1) if i==k//2 else 0 for i in range(3)],b['rotation'],[0]*3)
                for idx,(a,bb) in zip(order,[(u,v),(U,v),(U,V),(u,V)]):
                    x,y,z=[q/16 for q in verts[idx]]
                    dest.extend([x,y,z,a,bb]+normal)
                    if name=='Work lamp':
                        # Matching white backup lamps below the two red markers.
                        reverse=parts.setdefault((False,7,(0,0,0)),[])
                        reverse.extend([x+math.copysign(23/48,x),y-1.42,-3.91-(z-2.375)*.55,a,bb,
                                        normal[0],normal[1],-normal[2]])
    for g in model['outliner']:visit(g)
    assert not cubes
    if stem=='borer':
        # Build the rams, shoes and telescoping cargo sleeve with the existing machine atlas.
        def box(axis,material,center,size):
            b=next(c for c in model['elements'] if c['name']==material)
            dest=parts.setdefault((False,axis,(0,0,0)),[])
            verts=list(itertools.product(*[(v-s/2,v+s/2) for v,s in zip(center,size)]))
            for k,(side,order) in enumerate(faces.items()):
                u,v,U,V=[q/512 for q in b['faces'][side]['uv']]
                normal=[(1 if k%2 else -1) if i==k//2 else 0 for i in range(3)]
                for idx,(a,bb) in zip(order,[(u,v),(U,v),(U,V),(u,V)]):
                    dest.extend([*verts[idx],a,bb,*normal])
        for side in (-1,1):
            for y in (1.37,2.02):
                box(0,'Hydraulic slide',(side*.94,y,1.95),(.38,.38,.58))
                box(24,'Guide',(side*.94,y,2.12),(.21,.21,.28))
                box(20,'Brass waist',(side*.94,y,2.16),(.32,.30,.25))
            box(20,'Guide',(side*.94,1.8,2.31),(.16,2.79,.16))
            box(21,'Yoke',(side*.58,1.94,2.45),(1,.28,.22))
            for z in (-3.02,1.42):
                x=side*.78
                box(0,'Hydraulic slide',(x,.43,z),(.4,.43,.42))
                box(25,'Guide',(x,.26,z),(.24,.22,.24))
                box(26,'Warning lip',(x,.23,z),(.58,.14,.58))
                box(26,'Rubber belt',(x,.13,z),(.62,.08,.63))
        box(27,'Bellows',(0,2.42,-3.94),(.46,.46,.12))
        box(23,'Brass waist',(0,2,-3.99),(.62,.62,.1))
        box(23,'Socket',(0,2,-4.04),(.5,.5,.04))
    with (out/(stem+'.mesh')).open('wb') as f:
        f.write(struct.pack('>i',len(parts)))
        for (lift,axis,pivot),data in parts.items():
            f.write(struct.pack('>?B3fi',lift,axis,*[v/16 for v in pivot],len(data)))
            f.write(struct.pack('>%df'%len(data),*data))
for name in ['Dock','Borer']:bake(name)

def icon(name,rows):
    palette=dict(zip('KDTYBWLSR',['#1c1b24','#454250','#197070','#edae33','#af6426','#ffdf80','#6affcf','#9897a2','#d64431']))
    image=Image.new('RGBA',(16,16))
    for y,line in enumerate(rows):
        assert len(line)==16
        for x,c in enumerate(line):
            if c!='.':ImageDraw.Draw(image).point((x,y),palette[c])
    dest=assets/'textures/item'
    dest.mkdir(exist_ok=True,parents=True)
    image.save(dest/(name+'.png'))
icon('crawler_remote',[
'..KK............','..KS............','..KD.......KK...','..KD.......KD...','.KKKKKKKKKKKKK..','.KWWYYYYYYYYBK..','.KSKKKKKKKKKDK..','.KDKTTTTLLTKDK..','.KDKTLLLLTTKDK..','.KDKTTTLTTTKDK..','.KDKKKKKKKKKDK..','.KDSKSKDKRRKDK..','.KDKSKSDKBBKDK..','.KYYKKYYKKYYKK..','.KKKKKKKKKKKKK..','................'])
icon('power_dock',[
'................','................','....KKKKKK......','..KKYWWYBBKKK...','.KYYKBYYKSTTTK..','.KYBKYBBKTSLTK..','KYYBKYBBKTTTTK..','KBSKKYBBKYYYYK..','KBSKKYBBKDSSDK..','.KYBKYBBKDDDDK..','.KYYKBBBKDDDDK..','KKKKKKKKKKKKKKK.','KSYYKKYYKKYYKDK.','KYYKKYYKKYYKKDK.','KKKKKKKKKKKKKKK.','................'])
icon('crawler_drive',[
'................','....KK....KK....','....KS....KS....','..KKKKKKKKKKKK..','..KWWYYYYYYYBK..','..KYKKKYKKKYBK..','..KKSSTTTTSSKK..','.KDTKYYYYKTTTDK.','.KDTKYSDSKTTTDK.','.KDTKYSSSKTTTDK.','..KSTKYYKTTSKK..','..KDDTTTTDDDDK..','..KYYKKYYKKYYK..','..KKKKKKKKKKKK..','................','................'])
icon('xl8',[
'......KKKK......',
'....KSKYYKSK....',
'...KKYKDDKYKK...',
'..KYYDSKKSDYYK..',
'.KKDSDKYYKDSDKK.',
'.SYSDKDYYDKDSYS.',
'KKKDKDSWWSDKDKKK',
'KYDKYYWSSWYYKDYK',
'KYDKYYWSSWYYKDYK',
'KKKDKDSWWSDKDKKK',
'.SYSDKDYYDKDSYS.',
'.KKDSDKYYKDSDKK.',
'..KYYDSKKSDYYK..',
'...KKYKDDKYKK...',
'....KSKYYKSK....',
'......KKKK......'])
