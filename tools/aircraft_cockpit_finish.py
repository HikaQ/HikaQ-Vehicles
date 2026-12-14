"""UV islands and original surface finishes for the fixed in-game cockpit."""
import math
import numpy as np
from aircraft_instruments import instrument_rig

# One material batch for the interior. Each island has a mip guard on all sides.
TILE = 256
GUARD = 12
TUB, POWDER, BEZEL, BRUSHED = range(4)
RUBBER, BUTTON, ROCKER, BOOT = range(4,8)
DIAL, SCREW, LEGEND, SLOT = range(8,12)
DECK, RAIL, GRIP, CAP = range(12,16)


def trim_atlas():
    atlas = np.ones((4*TILE,4*TILE,4), dtype=np.float32)
    rng = np.random.default_rng(112)
    axis = np.clip((np.arange(TILE)+.5-GUARD)/(TILE-2*GUARD),0,1)
    x,y = np.meshgrid(2*axis-1,2*axis-1)
    r = np.hypot(x,y)
    angle = np.arctan2(y,x)
    def line(d,w):
        return np.exp(-(d/w)**2)
    def box(u,v,corner=.08):
        a,b = np.abs(x)-u+corner,np.abs(y)-v+corner
        return np.hypot(np.maximum(0,a),np.maximum(0,b))+np.minimum(0,np.maximum(a,b))-corner
    def put(index,rgb,light,grain=2,streak=0):
        row,col = divmod(index,4)
        grain_map = rng.normal(0,grain,x.shape) + rng.normal(0,streak,(TILE,1))
        tile = np.array(rgb)+(light+grain_map)[:,:,None]
        atlas[row*TILE:(row+1)*TILE,col*TILE:(col+1)*TILE,:3]=np.clip(tile/255,0,1)

    edge = np.minimum(1-np.abs(x),1-np.abs(y))
    worn = 12*line(edge,.023) - 6*line(edge-.052,.02)
    satin = 6*y - 4*x*x + 3*np.cos(3*x-y)
    put(TUB,(33,40,46),satin + worn - 13*line(y+1,.5),3.2)
    put(POWDER,(48,58,66),satin + worn - 12*line(edge-.08,.04),4.8)
    put(BEZEL,(64,75,85),satin + 6*y + 19*line(edge,.03)-5*line(edge-.05,.025),3.4,1.4)
    put(BRUSHED,(124,136,144),12*y+17*np.sin(3*x+2*y)+worn,3,5)
    put(RUBBER,(20,25,30),4*y-6*line(edge,.11)+worn*.55,3)
    # Inset rubber key faces with a rounded chamfer and a fine moulded groove.
    rim=box(.83,.83,.18)
    key=11*y-15*np.maximum(0,rim)*6-13*line(rim+.04,.027)+26*line(rim-.025,.028)
    put(BUTTON,(74,84,93),key+3*np.cos(12*x*y),4)
    put(ROCKER,(70,84,93),key-12*line(y+.4,.25)+13*line(y-.57,.10)
        -17*sum(line(y+d,.04) for d in (.35,.52,.69)),3)
    put(BOOT,(20,26,33),worn-16*line(box(.89,.89),.055)+18*line(box(.95,.95),.028),3)
    # Knurled dial face and crossed recess. No lettering or controls copied.
    flutes = np.cos(20*angle)
    put(DIAL,(53,63,71),8*y+16*line(r-.76,.045)-21*line(r-.68,.045)
        +19*flutes*line(r-.90,.16)+6*np.cos(3*angle)*r,3)
    cross = (line(x,.085)+line(y,.085))*np.clip((.63-r)*13,0,1)
    put(SCREW,(115,125,132),18*np.cos(angle-.9)*r-82*cross-38*line(r-.85,.08)
        +15*line(r-.7,.07),3,2)
    put(LEGEND,(171,188,190),satin+10*line(edge,.15),3)
    put(SLOT,(14,19,23),5*y-6*line(y,.42),2)
    # Long console inserts and an opaque gasket along the display rails.
    put(DECK,(44,53,60),3*y+worn-17*line(np.abs(x)-.76,.035)
        +10*line(np.abs(x)-.83,.022)-12*line(x,.4),4)
    put(RAIL,(42,51,60),6*x+worn-15*line(np.abs(x)-.77,.055)
        +12*line(np.abs(x)-.86,.035),3.2,1.4)
    put(GRIP,(46,56,64),7*y-13*line(np.sin(5*math.pi*x),.4)+worn,2)
    put(CAP,(52,65,73),4*y+worn-21*line(box(.84,.91),.036)
        +14*line(box(.91,.95),.025),3)
    return atlas


def trim_object(name):
    # Leave the display substrate, cockpit glazing, pilot and moving parts alone.
    return (name.startswith(('instrument_', 'console_', 'display_softkey_', 'cockpit_sill_'))
            and name!='instrument_screen' and not name.endswith('_display'))


def _tile(name,mat,w,front):
    if name.startswith('console_button_'):
        return BUTTON if front else RUBBER
    if name.startswith('display_softkey_'):
        return ROCKER if front else BOOT
    if name.startswith('instrument_key_rail'):
        return RAIL
    if name.startswith('instrument_bridge_'):
        if mat=='dark':
            return TUB if w>.1 else SLOT
        return {'edge':BEZEL, 'metal':SCREW, 'rubber':BOOT, 'seat_fabric':CAP}[mat]
    if name.startswith(('instrument_left_', 'instrument_right_')):
        if mat=='rubber':
            return DIAL if w<.05 else BOOT
        if mat=='edge':
            return ROCKER if front else RUBBER
        if mat=='dark':
            return DECK
        if mat=='seat_fabric':
            return GRIP if w<.025 else BEZEL
    if name.startswith('instrument_heading_'):
        if mat=='rubber':
            return DIAL if w>.02 else ROCKER
        if mat=='metal' and w<.006:
            return SCREW
        if mat=='dark':
            return POWDER
    if name=='instrument_fascia_rubber':
        return BUTTON
    if name=='instrument_fascia_edge':
        return SCREW
    if name=='instrument_standby_dark':
        return POWDER
    if name.startswith('console_') and mat=='dark':
        return TUB
    return {'dark':TUB, 'edge':BEZEL, 'rubber':RUBBER, 'metal':BRUSHED,
            'marking':LEGEND,'seat_fabric':RUBBER}[mat]


def _islands(data):
    # Several disconnected solids share a single object in the instrument stack.
    # Parameterize them independently so a small knob gets a complete texture.
    links=[[] for _ in data.vertices]
    for e in data.edges:
        a,b=e.vertices
        links[a].append(b)
        links[b].append(a)
    groups=[None]*len(links)
    for i in range(len(links)):
        if groups[i] is not None:
            continue
        ids=[i]
        groups[i]=ids
        for vertex in ids:
            for j in links[vertex]:
                if groups[j] is None:
                    ids.append(j)
                    groups[j]=ids
    return groups


def finish_trim(objects,materials):
    """Project in the local panel axes without moving vertices or changing normals."""
    tilt=instrument_rig()['standby_tilt_degrees']
    for o in objects:
        if not trim_object(o.name):
            continue
        data=o.data
        material=data.materials[0].name
        if material=='cockpit_trim':
            continue
        side=o.name.startswith(('console_', 'instrument_left_', 'instrument_right_', 'cockpit_sill_'))
        angle=90 if side else tilt if o.name.startswith('instrument_standby_') else 0
        c,s=math.cos(math.radians(angle)),math.sin(math.radians(angle))
        def local(p):
            return (-p.x,c*p.z-s*p.y,s*p.z+c*p.y)
        pts=[local(o.matrix_world@v.co) for v in data.vertices]
        normal=o.matrix_world.to_3x3().inverted().transposed()
        groups=_islands(data)
        bounds={}
        uv=data.uv_layers.active.data
        for f in data.polygons:
            ids=groups[f.vertices[0]]
            if ids[0] not in bounds:
                axes=list(zip(*(pts[i] for i in ids)))
                lo=[min(a) for a in axes]
                bounds[ids[0]]=lo,[max(max(a)-b,1.e-7) for a,b in zip(axes,lo)]
            lo,size=bounds[ids[0]]
            n=local(normal@f.normal)
            axis=max(range(3),key=lambda k:abs(n[k]))
            a,b=((2,1),(0,2),(0,1))[axis]
            tile=_tile(o.name,material,size[0],axis==2 and n[2]>0)
            row,col=divmod(tile,4)
            for li in f.loop_indices:
                p=pts[data.loops[li].vertex_index]
                u,v=(p[a]-lo[a])/size[a],(p[b]-lo[b])/size[b]
                inset=GUARD/TILE
                uv[li].uv=((col+inset+u*(1-2*inset))/4,(row+inset+v*(1-2*inset))/4)
        data.materials[0]=materials['cockpit_trim']
        data.update()
