import json,math,random,uuid,io,base64,sys
from pathlib import Path
from PIL import Image
from math import sin,cos,pi
from functools import lru_cache
from itertools import product
out=Path(sys.argv[1])
out.mkdir(exist_ok=True,parents=True)
colors=dict(black='22212a',coal='383742',track='494450',iron='595460',steel='8d8790',blade='b9b6af',edge='e0dacc',brass='e6a549',gold='ffcf70',bronze='a86833',copper='c96a39',oxide='744438',teal='267978',sea='3a9691',deep='1b5157',white='f3e6bf',light='fff1af',orange='ff8d25',mint='7bf3c1',red='bd3732',hazard='e8a537',wood='93623d',dial='efe0b6',plate='1b5157',vent='252430',cable='653128',slate='6b6770')
colors.update(black='191919',coal='292a2b',track='444344',iron='58595c',steel='898988',teal='e8a516',sea='f8bd29',deep='323333',plate='202123',stripe='ffd433',ink='141515',bronze='965826',brass='ca8739',gold='f9c475',slate='646364',edge='e2e2d9',orange='ff6510')
letters={'0':['1111','1001','1001','1001','1001','1111'],'1':['010','110','010','010','010','111']}
seed=random.Random(900)
N=512
atlas=Image.new('RGB',(N,N),'#252330')
shelves=[]
@lru_cache(None)
def tile(m,w,h):
 for shelf in sorted(shelves):
  if h<=shelf[0] and shelf[1]+w+1<=N:break
 else:
  shelf=[h,1,1+sum(t[0]+2 for t in shelves)]
  shelves.append(shelf)
 _,ax,ay=shelf
 shelf[1]+=w+2
 assert ay+h<N
 for y in range(h):
  for x in range(w):
   edge=min(x,y,w-1-x,h-1-y)
   top=min(x,y)<=min(w-1-x,h-1-y)
   c=m
   v=seed.randint(-7,7)
   if m in ('hazard','reverse','chevron'):
    line=abs(x-w//2) if m=='chevron' else w-1-x if m=='reverse' else x
    c='ink' if (line+y)//(6 if w>=26 else 4)%2 else 'stripe'
    if edge==0 and seed.random()<.055:c='iron'
   if m in ('teal','sea'):
    if edge==0 and seed.random()<.09:c='iron'
    if edge==1 and seed.random()<.032:c='bronze'
    if seed.random()<.02:v-=25
   if m=='vent':c='black' if y%4<2 else 'iron' if y%4==2 else 'coal'
   if m=='plate' and w>=10 and h>=8:
    i=x-(w-9)//2;j=y-(h-6)//2
    if 0<=j<6 and ((0<=i<4 and letters['0'][j][i]=='1') or (6<=i<9 and letters['1'][j][i-6]=='1')):c='white'
   if m=='dial':
    dx=x-w//2;dy=h-1-y
    if (dy>h*.6 and (x%3==1 or y==0)) or abs(dx)<2 and dy<2:c='coal'
    if dx>=0 and abs(dx*1.6-dy)<1:c='red'
   if m=='wood':v+=((y//4)*7%20)-9 + (seed.randint(-8,8) if y%4 else -23)
   if m=='cable':v+=(-15,22,0,-7)[x%4]
   if m in ('light','mint','orange'):v+=20 if edge>1 else -18
   if min(w,h)>3:
    if edge==0:v+=28 if top else -29
    if edge==1 and min(w,h)>=9:v+=-10 if top else 6
   if m in ('teal','slate','iron','deep','sea','wood','coal','track') and min(w,h)>=9 and x in (2,w-3) and y in (2,h-3):c='steel';v+=12
   if m in ('brass','bronze','copper','blade','gold','edge','steel'):v+=10 if (x+y*2)//5%4==1 else 0
   atlas.putpixel((ax+x,ay+y),tuple(min(255,max(0,int(colors[c][i:i+2],16)+v)) for i in (0,2,4)))
 a=[ax,ay,ax+w,ay+h];ax+=w+2
 return a
sides=['west','east','down','up','north','south']
def uid():return str(uuid.UUID(int=seed.getrandbits(128),version=4))
def init(name):
 global model,gr
 model={'name':name,'meta':{'format_version':'5.0','model_format':'free','box_uv':False},'model_identifier':name,'resolution':{'width':N,'height':N},'elements':[],'groups':[],'outliner':[]}
 gr={}
scale=4/3
def xyz(p):
 x,y,z=p
 if model['name'].endswith('Dock'):return [scale*v for v in p]
 if head:return [x,y,z+16]
 return [scale*x,scale*y,scale*(z+16)]
def group(name,o=(0,0,0),parent=None):
 id=uid()
 model['groups'].append(dict(uuid=id,name=name,origin=xyz(o),rotation=[0,0,0],color=len(gr)%8,export=True,locked=False,visibility=True,isOpen=False))
 gr[name]=dict(uuid=id,isOpen=False,children=[])
 (gr[parent]['children'] if parent else model['outliner']).append(gr[name])
 return name
def box(g,n,p,d,m,axis=0,angle=0,o=None,**ms):
 if not head or model['name'].endswith('Dock'):
  d=[v*scale for v in d]
 p=xyz(p)
 if o:o=xyz(o)
 a=[x-u/2 for x,u in zip(p,d)];b=[x+u/2 for x,u in zip(p,d)]
 id=uid();gr[g]['children'].append(id)
 rot=[0,0,0];rot[axis]=angle
 faces={}
 for i,f in enumerate(sides):
  w,h=[(d[2],d[1]),(d[0],d[2]),(d[0],d[1])][i//2]
  k=ms.get(f,m)
  faces[f]=dict(uv=tile(k,max(1,round(w)),max(1,round(h))),texture=0)
 model['elements'].append(dict(uuid=id,name=n,type='cube',box_uv=False,**{'from':a},to=b,rotation=rot,origin=list(o or p),autouv=0,color=1,locked=False,visibility=True,export=True,faces=faces))
def disc(g,n,p,r,l,k,m,phase=0):
 # Octagonal cross section. Two intersecting bars per orientation.
 for i,ang in enumerate((0,90,45,135)):
  d=[r*2,r*2,r*2];d[k]=l-i*.015;d[(k+1)%3]*=.41421
  box(g,n,p,d,m,k,ang+phase)
def gear(g,p,r,l,k,m='brass',phase=0,teeth=10):
 disc(g,'Wheel web',p,r*.82,l,k,m)
 for i in range(teeth):
  v=list(p);v[(k+1)%3]+=r*.89
  dim=[r*2.9/teeth]*3;dim[k]=l*.9;dim[(k+1)%3]=r*.39
  box(g,'Tooth',v,dim,m,k,i*360/teeth+phase,p)
def finish():
 f=io.BytesIO();atlas.save(f,format='PNG')
 model['textures']=[dict(name=model['name']+'.png',path='',id='0',uuid=uid(),width=N,height=N,uv_width=N,uv_height=N,visible=True,internal=True,saved=True,source='data:image/png;base64,'+base64.b64encode(f.getvalue()).decode())]
 fn=model['name']
 (out/(fn+'.bbmodel')).write_text(json.dumps(model,separators=(',',':')))
 print(fn,len(model['elements']),len(gr),'atlas',sum(t[0]+2 for t in shelves))
def crawler():
 global head
 head=False
 init('Crawler-XL8-Borer')
 g=group('01  Chassis')
 box(g,'Belly',(0,9,-25),(33,9,72),'coal')
 box(g,'Andesite frame',(0,14,-26),(45,3,74),'iron')
 box(g,'Turntable',(0,17,-24),(39,5,66),'deep')
 box(g,'Rear bumper',(0,14.5,-62.5),(35,4.7,1.5),'coal',north='chevron')
 box(g,'Front cheek',(0,15,9.25),(46,7,3),'hazard')
 for s,side in [(-1,'Port'),(1,'Starboard')]:
  start=len(model['elements'])
  g=group('02  '+side+' track',(s*18,6.5,-25.5))
  box(g,'Rubber belt',(s*18,6.5,-26),(9,10,66),'black')
  for z in (-58,6):disc(g,'End return',(s*18,6.5,z),5,9,0,'black')
  for t in (1,-1):
   for i in range(17):
    z=-58+4*i
    box(g,'Track shoe',(s*18,6.5+t*5.6,z),(11,1.3,3.65),'track')
    box(g,'Cleat',(s*18,6.5+t*6.25,z),(10,.46,1.5),'iron')
   for ang in (36,72,108,144):
    o=(s*18,6.5,-26+t*32)
    box(g,'Track return',(o[0],12.1,o[2]),(11,1.3,3.4),'track',0,t*ang,o)
  for i,z in enumerate(range(-58,7,8)):
   q=group(side+' hub '+str(i+1),(s*22,6.5,z),g)
   end=i in (0,8)
   if end:gear(q,(s*22.6,6.5,z),4.55,1.55,0,'bronze',15,9)
   else:disc(q,'Idler',(s*22.6,6.5,z),3.5,1.55,0,'iron')
   disc(q,'Rim',(s*23.42,6.5,z),3.15 if end else 2.46,.54,0,'brass' if end else 'slate')
   box(q,'Hub',(s*23.70,6.5,z),(.36,2.8,2.8),'coal',0,45)
   box(q,'Nut',(s*23.93,6.5,z),(.14,1.3,1.3),'gold')
  for e in model['elements'][start:]:
   for key in ('from','to','origin'):e[key][2]+=.5*scale
  for grp in model['groups'][-9:]:grp['origin'][2]+=.5*scale
  g=group('03  '+side+' armour')
  box(g,'Fender',(s*21,15.1,-26),(5.6,4,74),'coal')
  box(g,'Safety stripe',(s*23.82,15.1,-26),(.27,3.95,72),'ink',west='reverse',east='hazard')
  for z in (-60,7):box(g,'Bumper',(s*21,15.1,z),(5.98,4.4,3.5),'teal')
  box(g,'Tool locker',(s*17,21,-53),(10,11,17),'teal')
  box(g,'Unit number',(s*22.15,21,-53),(.5,8,13),'plate')
  box(g,'Locker lid',(s*17,27,-53),(10.6,1.2,17.5),'sea')
  for z in (-59,-47):
   box(g,'Latch',(s*22.5,25.5,z),(1,4,1.5),'brass')
  box(g,'Motor',(s*15.5,22,-1),(9,11,20),'iron')
  box(g,'Radiator',(s*15.5,28,-2),(9.5,1.5,15),'deep',up='vent')
  box(g,'Gear recess',(s*20.1,22,-2),(.6,11,19),'black')
  for i,(z,r) in enumerate([(-5.8,5.45),(3,3.95)]):
   q=group(side+' reduction '+str(i+1),(s*21.5,22,z),g)
   gear(q,(s*21.5,22,z),r,2.15,0,'brass' if not i else 'copper',18*i)
   box(q,'Axle',(s*22.8,22,z),(1,3.6,3.6),'bronze',0,45)
   box(q,'Cap',(s*23.42,22,z),(.5,2,2),'blade')
  for z in (-59,-42,-29,-18,-8,8):
   box(g,'Fender rivet',(s*23.92,15.15,z),(.16,1.25,1.25),'steel')
  box(g,'Intake',(s*17,21.5,-16.4),(11.1,11.5,7.5),'deep')
  box(g,'Slats',(s*22.7,21.6,-16.4),(.5,10,6.5),'vent')
  box(g,'Intake cover',(s*17,27.6,-16.4),(11.65,1,7.5),'teal')
  box(g,'Rail',(s*21,30,-52),(1.25,1.25,14),'brass')
  for z in (-58.5,-45.5):box(g,'Foot',(s*21,28.6,z),(1.25,3.6,1.25),'bronze')
 g=group('04  Rear vault and coupling',(0,24,-50.0))
 box(g,'Item vault',(0,24,-50.0),(16,16,16),'slate')
 for x in (-7,7):box(g,'Vault hoop',(x,24,-50.0),(2,16.55,16.55),'coal')
 for y in (17,31):box(g,'Tie',(0,y,-58.15),(15,1.5,.6),'steel')
 box(g,'Cable mount',(-11,19,-60.0),(6,6,5),'iron')
 box(g,'Drive inlet',(-11,19,-62.7),(5,5,1.6),'bronze')
 box(g,'Drive socket',(-11,19,-63.6),(3,3,.8),'black')
 box(g,'Armour',(0,24,-58.8),(12,12,2),'iron')
 box(g,'Transfer port',(0,24,-61.0),(10,10,3),'brass')
 box(g,'Socket',(0,24,-62.7),(8,8,1),'black')
 box(g,'Bellows',(0,24,-63.33),(5,5,.6),'deep')
 box(g,'Port cap',(0,24,-63.74),(3,3,.42),'edge')
 for s in (-1,1):
  box(g,'Cargo bands',(s*4,32,-50.0),(1,1,14),'teal')
  box(g,'Rear marker',(s*17,21,-62.0),(6,4,1.3),'coal')
  box(g,'Red lens',(s*17,21,-62.92),(4,2,.65),'red')
  box(g,'Hose',(s*10,26,-30),(2.5,2.5,54),'copper')
  for z in (-55,-43,-31,-20,-12,-5):box(g,'Joint',(s*10,26,z),(3,3,2),'brass')
 g=group('05  Cooling bay',(0,26,-30))
 box(g,'Lower casing',(0,21,-30),(29,10,24),'deep')
 box(g,'Gear case',(0,28,-30),(17.8,9.8,24),'slate')
 box(g,'Top casting',(0,33.5,-30),(18.5,1.6,23.8),'teal')
 for side,t in [('Port',-1),('Starboard',1)]:
  q=group(side+' radiator',(t*16,23,-32),g)
  box(q,'Heat exchanger',(t*16.6,21.9,-32.2),(10.7,12.6,23.8),'teal')
  box(q,'Side grille',(t*22.12,22,-32.3),(.52,9.8,18.4),'vent')
  box(q,'Cooling fins',(t*16.7,28.45,-32.2),(10,.8,21.5),'deep',up='vent')
  for z in (-42.5,-32,-21.8):
   box(q,'Retaining band',(t*16.7,29,z),(11.3,.9,1.55),'sea')
   box(q,'Rib',(t*22.42,22.4,z),(1.1,13.65,1.55),'teal')
   box(q,'Brass pin',(t*23,26.8,z),(.6,1.5,1.5),'gold')
  for z in (-41,-23.5):
   box(q,'Manifold',(t*22.7,22.1,z),(1.35,7.9,2.4),'bronze')
  for y in (20.35,24.1):
   box(q,'Return pipe',(t*23.37,y,-32.3),(1.1,1.45,17.6),'steel')
   for z in (-39.6,-32,-24.9):
    box(q,'Ferrule',(t*23.29,y,z),(1.4,2.15,1.55),'brass')
  box(q,'Top grille',(t*4.5,34.39,-30),(6.8,.55,19.8),'iron',up='vent')
  box(q,'Pipe',(t*10,31,-30),(2.25,2.25,21.8),'copper')
  for z in (-40,-30,-20):
   box(q,'Pipe flange',(t*10,31,z),(2.85,2.85,1.4),'brass')
   box(q,'Support',(t*10,29,z),(2.2,3,1.4),'deep')
  for z in (-40,-20):
   box(q,'Riser',(t*10,28.3,z),(2.2,5.4,2.2),'copper')
 for z in (-39.9,-20.1):
  box(g,'Crossbar',(0,34.8,z),(16.6,1,1.2),'brass')
 g=group('05  Crawler drive')
 box(g,'Gearbox',(0,26,-13.5),(18,14,8.6),'iron')
 box(g,'Service lid',(0,33.6,-13.5),(18.3,1.3,8.4),'teal')
 for t in (-1,1):
  box(g,'Coolant line',(t*5,34.45,-13.6),(2.5,1.6,9),'copper')
  box(g,'Valve band',(t*5,34.5,-13.6),(3.1,2,2),'brass')
 box(g,'Housing',(0,25,-.5),(22,18,17),'teal')
 box(g,'Brass waist',(0,31,-.5),(22.5,1.4,17.5),'brass')
 box(g,'Top cap',(0,34,-.5),(23,2,18),'deep',up='sea')
 box(g,'Inspection hatch',(0,35.25,-2),(15,1,10),'bronze',up='vent')
 for s in (-1,1):
  box(g,'Shoulder',(s*9,32,-1),(4.5,5,13),'teal')
  box(g,'Reservoir',(s*14,31,3),(5,5,6),'teal')
  box(g,'Cap',(s*14,34,3),(5,1.2,5),'brass')
  box(g,'Drive duct',(s*11,27.5,-10),(3,3,14),'copper')
  box(g,'Riser',(s*11,30,-4),(3,6,3),'copper')
  box(g,'Collar',(s*11,31,-4),(3.75,2,3.75),'bronze')
  box(g,'Headlamp mount',(s*2.95,29,10),(5.85,10,6),'coal')
  box(g,'Brass bezel',(s*2.95,29,13),(5.8,7,2),'brass')
  box(g,'Lens',(s*2.95,29,14.35),(4.6,5,1.3),'light')
  box(g,'Glare hood',(s*2.95,33.5,12.3),(5.89,1.2,7),'teal')
  box(g,'Mast',(s*9,28,7),(3,25,3),'iron')
  box(g,'Rod',(s*9,27,8.8),(1.6,23,1.1),'blade')
 box(g,'Lift tie',(0,39.75,7),(22,2.5,4),'teal')
 box(g,'Warning panel',(0,39.75,9.25),(20,2.55,.65),'chevron')
 box(g,'Beacon base',(0,41.6,7),(6,1.5,5),'black')
 box(g,'Amber lens',(0,44,7),(4,3.5,4),'orange')
 box(g,'Beacon cap',(0,46,7),(5,1,5),'bronze')
 # One rotating rock wheel, grouped around the +Z spindle. The two camera
 # mounts and bearing yoke stay fixed while the complete face turns.
 head=True
 g=group('06  Wheel carrier',(0,31,21))
 box(g,'Yoke',(0,26,20),(44,18,6),'iron')
 box(g,'Warning lip',(0,36,20),(46,3,5),'hazard')
 for s in (-1,1):
  box(g,'Hydraulic slide',(s*15,29,20),(7,29,6),'teal')
  box(g,'Guide',(s*15,40,20),(4,18,3),'steel')
  box(g,'Work lamp',(s*15,47,22),(5,3,2),'light')
 box(g,'Camera bracket',(0,57,22),(5,3,13),'coal')
 box(g,'Camera hood',(0,59.2,28),(8,5,6),'teal')
 box(g,'Camera gasket',(0,59.2,31.5),(6,4,1.4),'black')
 box(g,'Camera lens',(0,59.2,32.45),(3,3,1),'mint')
 disc(g,'Bearing',(0,31,23),15,6,2,'bronze')
 disc(g,'Spindle',(0,31,26),10,6,2,'steel')
 r=group('07  Cutter wheel',(0,31,30),g)
 def radial(name,radius,angle,z,depth,length,width,color,off=0):
  box(r,name,(radius,31+off,z),(length,width,depth),color,2,angle,(0,31,z))
 # Stagger the hard-faced buckets relative to the teeth on the rim.
 for i in range(24):
  a=i*15
  radial('Barrel',24.5,a,30,6.5,6,7.25,'coal')
  radial('Safety band',26,a,33.7,2.0,3.2,6.9,'ink' if i%2 else 'stripe')
  radial('Wear shoe',28.4,a,32,6,3.4,5.3,'iron')
  radial('Carbide knife',29,a,35.8,2,2.5,4.5,'blade')
  radial('Inner ring',22.2,a,33.2,1.2,1.5,5.95,'bronze')
  if i%2==0:
   radial('Socket',23.8,a,35,4,4,4,'track')
   radial('Bolt',23.8,a,37.25,1,2,2,'steel')
 for i in range(6):
  a=i*60
  radial('Spoke',15,a,30.3,6,19,8.2,'iron')
  radial('Spoke face',16,a,34,2,16,6,'teal')
  radial('Flute',16,a,35.4,2,14,2.8,'ink',2.6)
  for j in range(3):
   radial('Tool socket',10.5+j*5,a,36.3,3.7,4.1,4.6,'deep',j-1.5)
   radial('Tool insert',10.5+j*5,a,38.9,2.3,3.2,3.4,'steel',j-1.5)
   radial('Hard face',10.5+j*5,a,40.4,1.4,2.1,3.4,'edge',j-1.5)
  radial('Return vane',18.6,a+27,29.7,4,8,4,'black')
  radial('Return knife',18.6,a+27,32.6,2,6,3,'brass')
 disc(r,'Center cap',(0,31,35),10,8,2,'track')
 disc(r,'Boss',(0,31,39.4),8.3,2.2,2,'teal')
 for i in range(8):radial('Hub stud',7,i*45,41,2,1.6,1.6,'coal')
 for k,size in enumerate([5.6,4.4,3.2,2.1]):
  disc(r,'Pilot cone',(0,31,41+k*1.72),size,1.88,2,['iron','steel','blade','edge'][k],k*19)
 finish()
crawler()
