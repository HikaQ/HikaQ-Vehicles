"""Close-up set dressing for the Minecraft player. Coordinates are final game units."""
from aircraft_canopy import glazing_sill, glazing_width
from aircraft_cockpit_finish import (BEZEL, BOOT, BRUSHED, DECK, GRIP, GUARD,
                                     POWDER, RAIL, RUBBER, SCREW, SLOT, TILE, TUB)
from aircraft_instruments import instrument_rig

REVISION = 'recessed-footwell-and-grip-trim-v113'


def outline(x, y, w, h, r):
    a, b = x-w/2, x+w/2
    c, d = y-h/2, y+h/2
    if not r:
        return [(a,c), (b,c), (b,d), (a,d)]
    assert 0 < r < min(w,h)/2
    return [(a+r,c), (b-r,c), (b,c+r), (b,d-r), (b-r,d), (a+r,d), (a,d-r), (a,c+r)]


class Shells:
    """Closed lofts, batched by animation group, sharing the instrument atlas."""
    def __init__(self):
        self.v, self.f, self.tiles, self.runs = [], [], [], []

    def loft(self, tile, sections):
        n, start = len(sections[0]), len(self.v)
        for section in sections:
            assert len(section) == n
            self.v.extend(section)
        end = len(self.v)
        for k in range(start, end-n, n):
            for i in range(n):
                j = (i+1) % n
                self.f.append((k+i, k+j, k+j+n, k+i+n))
        self.f.extend([tuple(reversed(range(start,start+n))), tuple(range(end-n,end))])
        self.tiles.extend([tile]*(end-start))
        # Anchor the grain along the entire length of a panel. Dividing by
        # individual quad lengths makes the trim look tiled in close-ups.
        span = None
        if len(sections)>2 and all(len({p[2] for p in section})==1 for section in sections):
            span = (sections[0][0][2],sections[-1][0][2])
        self.runs.extend([span]*(end-start))

    def block(self, tile, x, y, z, w, h, length, r=0):
        self.loft(tile, [[(u,v,d) for u,v in outline(x,y,w,h,r)]
                         for d in (z-length/2,z+length/2)])

    def upright(self, tile, x, z, levels):
        self.loft(tile, [[(u,y,v) for u,v in outline(x,z,w,d,r)] for y,w,d,r in levels])

    def emit(self, mesh, name):
        obj = mesh(name, self.v, self.f, 'cockpit_trim')
        data = obj.data
        uv = data.uv_layers.active.data
        guard = GUARD/TILE
        # Project each bevel in its own plane. Long strips get one continuous
        # grain across the front, with separate UV islands on the end caps.
        for face in data.polygons:
            ids = list(face.vertices)
            row, col = divmod(self.tiles[ids[0]], 4)
            normal = face.normal
            axis = max(range(3), key=lambda i: abs((normal.x,normal.z,-normal.y)[i]))
            a,b = ((2,1),(0,2),(0,1))[axis]
            coords = [(self.v[i][a],self.v[i][b]) for i in ids]
            (u0,u1),(v0,v1) = [(min(c),max(c)) for c in zip(*coords)]
            run = self.runs[ids[0]]
            if run and a==2:
                u0,u1 = run
            if run and b==2:
                v0,v1 = run
            for loop,(u,v) in zip(face.loop_indices,coords):
                u = guard+(1-2*guard)*(u-u0)/(u1-u0)
                v = guard+(1-2*guard)*(v-v0)/(v1-v0)
                uv[loop].uv = ((col+u)/4,(row+v)/4)
        data.update()


def footwell(mesh):
    floor = Shells()
    # The block feet end before the slope. Keep a narrow channel between
    # the mats, and a deeper recess under the tilted lower screen.
    floor.block(TUB, 0,.012,5.065,.563,.055,.49,.009)
    floor.block(POWDER, 0,.137,5.285,.559,.245,.052,.021)
    floor.block(RAIL, 0,.081,5.131,.047,.097,.314,.012)
    floor.block(BEZEL, 0,.130,5.136,.023,.005,.297,.002)
    for s in (-1,1):
        x = s*.13
        floor.block(DECK, x,.043,5.064,.193,.017,.415,.006)
        floor.block(POWDER, s*.258,.118,5.053,.048,.185,.441,.017)
        floor.block(RAIL, s*.26,.209,5.062,.026,.013,.415,.004)
        # Sloped shoe pads with an inset rubber face and low, rounded ridges.
        def pad(tile, width, z0, z1, height, depth, r):
            floor.loft(tile, [[(a,b,z) for a,b in outline(
                x,.1+(z-5.015)*.49+height-depth/2,width,depth,r)] for z in (z0,z1)])
        floor.loft(TUB, [[(a,b,z) for a,b in outline(x,(.04+y)/2,.167,y-.04,.009)]
                         for z,y in [(5.011,.099),(5.246,.214)]])
        pad(BEZEL,.180,5.009,5.245,.008,.022,.006)
        pad(BOOT,.159,5.019,5.235,.014,.009,.003)
        for i in range(6):
            z = 5.039+.034*i
            pad(GRIP,.135,z-.008,z+.008,.021,.009,.003)
        for z in (5.029,5.224):
            floor.block(BRUSHED,s*.246,.21,z,.013,.008,.022,.003)
        # A short light pocket sits below the lower fascia.
        floor.block(SLOT,s*.188,.235,5.243,.115,.021,.039,.004)
        floor.block(BEZEL,s*.188,.243,5.225,.121,.007,.009,.003)
    floor.emit(mesh, 'cabin_footwell')


def sides(mesh):
    wall, seat = Shells(), Shells()
    for s in (-1,1):
        # Bridge the console to the *inside* of the existing curved seal. Keep
        # the light-coloured exterior skin behind an uninterrupted dark liner.
        zs = [4.307+i*.100 for i in range(12)]
        def section(z, profile):
            w, h = glazing_width(z), glazing_sill(z)
            return [(s*x,y,z) for x,y in profile(w,h)]
        wall.loft(TUB, [section(z, lambda w,h: [
            (.420,.417), (.436,.405), (w-.018,h-.043),
            (w-.042,h-.043), (.461,.514), (.420,.493)]) for z in zs])
        wall.loft(RUBBER, [section(z, lambda w,h: [
            (w-.049,h-.064), (w-.035,h-.064), (w-.035,h-.047),
            (w-.044,h-.047), (w-.049,h-.052)]) for z in zs])
        # Separate long inlaid strips and small breaks at the panel joints.
        for lo,hi in ((4.35,4.575),(4.581,4.894),(4.900,5.174),(5.180,5.38)):
            def inset(w,h):
                def p(t,offset):
                    return (.461+t*(w-.503)-offset, .514+t*(h-.557))
                return [p(.05,.000),p(.95,.000),p(.95,.008),p(.86,.012),
                        p(.14,.012),p(.05,.008)]
            wall.loft(POWDER, [section(lo+(hi-lo)*i/3,inset) for i in range(4)])
        # Stop at the console corner, before the lowest screen softkey.
        wall.block(RAIL,s*.427,.500,4.815,.033,.041,.824,.008)
        wall.block(BEZEL,s*.421,.521,4.819,.009,.005,.800,.002)
        for z in (4.472,4.789,5.093):
            wall.block(SCREW,s*.428,.523,z,.014,.004,.014,.0015)

        # Inner return on each console, with a narrow highlight on the rim.
        wall.block(POWDER,s*.278,.352,4.944,.021,.198,.677,.009)
        wall.block(RAIL,s*.266,.362,4.968,.009,.129,.547,.004)
        wall.block(BEZEL,s*.266,.447,4.972,.010,.009,.600,.003)
        for z in (4.73,5.204):
            wall.block(SCREW,s*.261,.361,z,.005,.023,.023,.002)
        # Return the liner behind the armrest into the seat shell. The
        # forward edge of this bulkhead clears the wide jacket's shoulder.
        wall.block(TUB,s*.345,.431,4.185,.245,.573,.112,.037)
        wall.block(DECK,s*.343,.426,4.244,.161,.463,.011,.014)
        wall.block(POWDER,s*.344,.326,4.318,.183,.292,.206,.025)
        wall.block(TUB,s*.442,.506,4.274,.060,.342,.101,.017)
        profiles = [(4.394,.246),(4.454,.276),(4.616,.264),(4.742,.229),(4.800,.188)]
        seat.loft(GRIP, [[(a,b,z) for a,b in outline(s*.238,(.164+y)/2,.044,y-.164,min(.010,(y-.164)*.32))]
                         for z,y in profiles])
        seat.loft(BEZEL, [[(a,b,z) for a,b in outline(s*.246,y,.006,.005,.0015)]
                          for z,y in profiles])
    wall.emit(mesh, 'cabin_side_liners')
    seat.emit(mesh, 'cabin_bolster_welts')


def grips(mesh):
    rig = instrument_rig()
    mounting = Shells()
    x,y,z = rig['stick_pivot']
    # The recess stays on the deck. Only the gaiter and palm support rotate.
    mounting.upright(BEZEL,x,z,[(y+.016,.117,.125,.019),(y+.021,.108,.116,.018)])
    mounting.upright(BOOT,x,z,[(y+.020,.098,.106,.016),(y+.024,.098,.106,.016)])
    for s in (-1,1):
        for t in (-1,1):
            mounting.block(SCREW,x+s*.043,y+.021,z+t*.044,.009,.003,.009,.001)
    stick = Shells()
    stick.upright(RUBBER,x,z-.005,[(y+h,w,w,.010) for h,w in [
        (.003,.072),(.030,.072),(.034,.079),(.041,.079),(.045,.063),
        (.049,.068),(.055,.068),(.060,.048),(.066,.048)]])
    stick.upright(BEZEL,x,z-.008,[(y+.065,.052,.052,.011),(y+.072,.048,.048,.011)])
    x,y,z = rig['stick_grip']
    # The underside of a Minecraft palm tilts outwards. Narrow the top
    # towards the shaft to keep the rubber below both widths of sleeve.
    # Follow the original slanted shaft up to the hidden end cap.
    def collar(tile, levels):
        stick.loft(tile, [[(u,y-h,v) for u,v in outline(x,z+(h-.055)*.020/.155,w,w,.012)]
                          for h,w in levels])
    collar(POWDER, [(.114,.045),(.105,.054),(.090,.054),(.073,.045),(.049,.045)])
    collar(GRIP, [(.106,.056),(.098,.059),(.092,.059),(.089,.056)])
    stick.emit(mesh, 'cockpit_stick_palm_support')
    x,y,z = rig['throttle_pivot']
    # A low guide bed fills the gap below the old pair of silver rails.
    mounting.upright(TUB,x,z,[(y-.025,.146,.305,.015),(y-.008,.140,.298,.015)])
    mounting.upright(SLOT,x,z,[(y-.009,.096,.282,.011),(y-.006,.096,.282,.011)])
    for s in (-1,1):
        mounting.block(RAIL,x+s*.06,y-.001,z,.015,.019,.285,.003)
        mounting.block(SCREW,x+s*.043,y-.005,z-.132,.010,.004,.010,.0015)
    mounting.emit(mesh, 'cabin_grip_mounts')
    throttle = Shells()
    throttle.upright(POWDER,x,z,[(y-.016,.048,.051,.008),(y+.050,.040,.046,.008)])
    throttle.upright(BEZEL,x,z,[(y+.042,.045,.050,.008),(y+.052,.045,.050,.008)])
    x,y,z = rig['throttle_grip']
    throttle.upright(RUBBER,x,z,[(y-.112,.039,.040,.009),(y-.099,.042,.045,.010),
                                 (y-.078,.041,.044,.009),(y-.027,.039,.039,.009)])
    throttle.upright(GRIP,x,z,[(y-.102,.046,.050,.010),(y-.092,.048,.048,.010)])
    throttle.emit(mesh, 'cockpit_throttle_palm_support')


def build_cabin(mesh):
    footwell(mesh)
    sides(mesh)
    grips(mesh)
