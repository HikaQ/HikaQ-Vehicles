"""Original in-game instrument trim. All positions are in final game-model space."""
import json
import math
from pathlib import Path

INSTRUMENT_REVISION = 'satin-display-trim-v112'


def instrument_rig():
    return json.loads((Path(__file__).resolve().parents[1] /
                       'src/main/resources/assets/j35a/models/entity/j35a_cockpit.json').read_text())


def build_instruments(mesh):
    rig = instrument_rig()
    batches = {}

    # A face-local basis for the three different slopes. Positive depth faces
    # the pilot. The centre of each glass face is also the in-game drawing origin.
    def plane(center, degrees):
        a = math.radians(degrees)
        c, s = math.cos(a), math.sin(a)

        def point(x, y, d):
            return center[0]+x, center[1]+c*y+s*d, center[2]+s*y-c*d
        return point

    def outline(x, y, w, h, r=0):
        l, b, u, t = x-w/2, y-h/2, x+w/2, y+h/2
        if not r:
            return [(l,b),(u,b),(u,t),(l,t)]
        return [(l+r,b),(u-r,b),(u,b+r),(u,t-r),(u-r,t),(l+r,t),(l,t-r),(l,b+r)]

    def circle(x, y, radius, count=12):
        return [(x+radius*math.cos(math.tau*i/count), y+radius*math.sin(math.tau*i/count))
                for i in range(count)]

    # Batch fixed components by finish to avoid hundreds of tiny Blender objects.
    # Each shell is closed, with bevels formed by an extra inset outline.
    def solid(material, rings, hollow=False):
        verts, faces = batches.setdefault((section,material), ([],[]))
        start = len(verts)
        n = len(rings[0][1])
        for d, path in rings:
            assert len(path) == n
            verts.extend(point(x,y,d) for x,y in path)
        for i in range(len(rings) if hollow else len(rings)-1):
            a, b = start+i*n, start+((i+1)%len(rings))*n
            for j in range(n):
                k = (j+1)%n
                faces.append((a+j,a+k,b+k,b+j))
        if not hollow:
            faces.extend([tuple(range(start+n-1,start-1,-1)),tuple(range(len(verts)-n,len(verts)))])

    def plate(material, x, y, w, h, d0, d1, radius=0):
        pts = outline(x,y,w,h,radius)
        solid(material, [(d0,pts),(d1,pts)])

    def surround(w, h, rim):
        # Machined outer chamfer, fine lip and recessed black glass.
        base = outline(0,0,w+2*rim,h+2*rim,.009)
        front = outline(0,0,w+2*rim-.007,h+2*rim-.007,.007)
        edge = outline(0,0,w+.004,h+.004,.004)
        hole = outline(0,0,w,h,.003)
        solid('edge', [(-.019,base),(.001,base),(.005,front),(.005,edge),
                       (.002,hole),(-.019,hole)],True)
        plate('display',0,0,w+.001,h+.001,-.010,0,.003)

    def dial(x, y, base, r):
        outside = circle(x,y,r)
        inner = circle(x,y,r*.78)
        solid('metal', [(base,outside),(base+.004,outside)])
        solid('rubber', [(base+.003,inner),(base+.017,inner),(base+.020,circle(x,y,r*.63))])
        plate('marking',x,y+r*.30,.003,r*.52,base+.019,base+.021)

    section = 'heading'
    point = plane(rig['heading_display'],0)
    # Keep the brow below the bottom HUD number at the fixed player eye.
    base = [(-.328,-.020),(.328,-.020),(.325,-.001),(.204,.026),(.138,.037),
            (-.138,.037),(-.204,.026),(-.325,-.001)]
    # Taper the far end back into the old dashboard. A constant section here
    # obscures the pitch digits when projected from the fixed first-person eye.
    rear = [(x,y*.26 if y>0 else y) for x,y in base]
    solid('dark',[(-.142,rear),(-.022,base),(-.015,[(x*.987,y*.94) for x,y in base])])
    surround(.205,.052,.011)
    for sign in (-1,1):
        dial(sign*.135,0,-.016,.015)
        plate('seat_fabric',sign*.193,-.003,.066,.032,-.016,-.012,.005)
        for i in range(3):
            x = sign*(.173+.020*i)
            plate('rubber',x,-.003,.016,.022,-.013,-.007,.002)
            plate('metal',x,.001,.009,.002,-.008,-.006)
        # Short, inclined ribs on the shoulders and fasteners in the outer rim.
        for i in range(4):
            x = sign*(.246+i*.014)
            plate('edge',x,-.007-i*.001,.006,.025-i*.003,-.019,-.012,.002)
        x = sign*.108
        for y in (-.029,.029):
            cap = circle(x,y,.0026,8)
            solid('metal',[(.003,cap),(.0055,cap)])

    section = 'standby'
    point = plane(rig['standby_display'],rig['standby_tilt_degrees'])
    # The sloping pedestal joins the base of the main display without crossing
    # the pilot's leg space. The screen remains inset from the outer cheeks.
    foot = outline(0,-.012,.250,.196,.026)
    top = outline(0,0,.237,.164,.016)
    solid('dark',[(-.120,foot),(-.015,top),(-.009,outline(0,0,.229,.157,.013))])
    surround(.180,.120,.011)
    for sign in (-1,1):
        plate('rubber',sign*.149,-.016,.068,.093,-.130,-.047,.012)
        for j in range(4):
            y = .045-.030*j
            plate('seat_fabric',sign*.108,y,.012,.021,-.010,-.004,.003)
            plate('marking',sign*.108,y,.006,.002,-.005,-.003)
        for i in range(3):
            # Small recessed reliefs on the lower cheeks, beneath the main bezel.
            plate('edge',sign*.162,-.028+i*.019,.052,.006,-.068,-.041,.002)

    section = 'fascia'
    point = plane((0,.65,5.25),0)
    for sign in (-1,1):
        # Under the upper brow, one raised lip with two banks of small switches.
        plate('dark',sign*.272,.165,.245,.030,-.026,.012,.006)
        plate('seat_fabric',sign*.272,.165,.228,.018,.010,.013,.003)
        for i in range(6):
            x = sign*(.180+i*.0365)
            plate('rubber',x,.165,.030,.014,.011,.017,.002)
            plate('metal',x,.165,.014,.002,.016,.018)
        for i in range(4):
            plate('metal',sign*.42276,-.120+i*.078,.009,.0025,.006,.008)
        # Small fasteners sunk into the vertical side rails.
        for h in (-.139,.137):
            pts=circle(sign*.423,h,.004,8)
            solid('edge',[(-.008,pts),(-.002,pts)])

    # Work on the tops of the existing console blocks. Leave both grip sweeps
    # and the three original animated-light positions unobstructed.
    for sign, section in ((1,'left'),(-1,'right')):
        point = plane((sign*.3588,.510,5.095),90)
        plate('seat_fabric',0,0,.111,.322,-.003,.004,.009)
        plate('dark',0,0,.104,.313,.003,.006,.007)
        for i in (-1,0,1):
            z = i*.115
            plate('rubber',0,z,.067,.070,.004,.009,.006)
            plate('metal',0,z+.005,.026,.003,.023,.025)
            for j in range(2+i):
                plate('metal',.006*(j-(i+1)*.5),z-.005,.003,.004,.023,.025)
        for i in (-1,1):
            z = i*.0575
            # Slim pairs of rockers on one side, a row of three on the other.
            count = 2 if sign==1 else 3
            for j in range(count):
                x = .072*((j+.5)/count-.5)
                plate('edge',x,z,.072/count-.004,.028,.005,.015,.003)
                plate('marking',x,z+.005,.009,.003,.014,.016)
        for j in range(6):
            z = -.126+.050*j
            plate('seat_fabric',-sign*.043,z,.011,.030,.005,.009,.002)
        dial(0,-.187,0,.021)

    # A shallow backing plate behind the inclined display meets the original
    # bezel and overlaps the consoles. Nothing protrudes over the keys.
    section = 'bridge'
    point = plane((0,.35,5.265),0)
    plate('dark',0,0,.594,.216,-.067,.002,.024)
    plate('edge',0,.099,.565,.013,-.015,.012,.004)
    for sign in (-1,1):
        x = sign*.228
        plate('rubber',x,-.006,.076,.147,-.003,.006,.011)
        plate('seat_fabric',x,-.006,.068,.139,.005,.009,.009)
        for i in range(5):
            plate('dark',x,.028-i*.016,.044,.010,.008,.011,.003)
            plate('edge',x,.024-i*.016,.041,.002,.010,.012)
        for y in (-.061,.050):
            cap = circle(x,y,.0055)
            solid('metal',[(.008,cap),(.011,cap),(.012,circle(x,y,.0046))])

    for (group,material),(vs,fs) in batches.items():
        mesh('instrument_'+group+'_'+material,vs,fs,material)
