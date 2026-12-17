"""Original low-contrast surface artwork for the six aircraft UV charts.

The large shapes follow the supplied drawing and the existing game mesh.
Tint, small panel breaks and painted dots are artistic details for close-ups.
No separate decals or geometry are needed.
"""
import math
import numpy as np
from aircraft_layout import TAIL_ROOT_X, wing_trailing_z, wing_z, AILERON_CHORD
from aircraft_reference import top_point, FIN_UV_BOUNDS
from aircraft_tail import fin_edges
from aircraft_bay_profile import REAR, FRONT, perimeter

PAINT_REVISION = 'belly-door-seams-v148'
PLAN = (-7., -9.5, 7., 9.5)
SIDE = (-9.5, -1.8, 9.5, 2.0)
CHARTS = {'skin': PLAN, 'skin_belly': PLAN, 'skin_side': SIDE,
          'fin': FIN_UV_BOUNDS, 'fin_reverse': FIN_UV_BOUNDS, 'fin_inner': FIN_UV_BOUNDS}


def finish_coat(a, bounds):
    """A few levels of non-repeating mottling, stable across all mip levels."""
    h, w = a.shape[:2]
    x0, y0, x1, y1 = bounds
    rng = np.random.default_rng(104)
    for scale, amount in ((.42, .0034), (.12, .0021), (.038, .0012)):
        nx, ny = math.ceil((x1-x0)/scale), math.ceil((y1-y0)/scale)
        field = rng.uniform(-amount, amount, (ny+1, nx+1)).astype('f')
        def samples(length, count):
            t = (np.arange(length, dtype='f')+.5)*(count/length)
            i = t.astype(int)
            r = t-i
            return i, (r*r*(3.-2.*r)).astype('f')
        x, u = samples(w, nx)
        y, v = samples(h, ny)
        # Keep only a strip of the interpolated field at full resolution.
        rows = field[:, x]*(1.-u) + field[:, x+1]*u
        for start in range(0, h, 128):
            sl = slice(start, start+128)
            tone = rows[y[sl]]*(1.-v[sl,None]) + rows[y[sl]+1]*v[sl,None]
            a[sl,:,:3] += tone[:,:,None]


class Panels:
    """Apply each join once and mirror the artwork in chart space."""
    def __init__(self, paint, sign=1):
        self.paint = paint
        self.sign = sign

    def line(self, points, width=.011, shade=.82):
        path = [(self.sign*x, y) for x, y in points]
        self.paint.stroke(path, width+.014, 1.038)
        self.paint.stroke(path, width, shade)

    def tone(self, points, factor):
        self.paint.fill([(self.sign*x, y) for x, y in points], factor, relative=True)

    def patch(self, points, factor=.965, width=.010, shade=.84):
        self.tone(points, factor)
        self.line([*points, points[0]], width, shade)

    def panel(self, x, y, w, h, bevel, factor=.963, width=.010):
        a, b, c, d = x-w/2, x+w/2, y-h/2, y+h/2
        r = min(bevel, .49*w, .49*h)
        self.patch([(a+r,c),(b-r,c),(b,c+r),(b,d-r),
                    (b-r,d),(a+r,d),(a,d-r),(a,c+r)], factor, width)

    def rivets(self, *points):
        # A single antialiased coverage mask per dot, no raised geometry.
        for x,y in points:
            self.paint.stroke([(self.sign*x,y)]*2, .019, .71)

    def outline(self, *pixels):
        return [top_point(*p) for p in pixels]


def dorsal(p):
    # The upper chart ends at the chine. Never continue a top panel by
    # projecting it across the forebody's separate side chart.
    for s in (-1,1):
        m = Panels(p,s)
        m.line([(.14,6.89),(.33,6.78),(.41,6.81),(.54,6.66)])
        m.line([(.54,6.42),(.625,5.86),(.66,5.08),(.65,4.49)], .009,.87)
        m.patch([(.66,4.34),(.69,4.17),(.75,4.10),(.736,4.39)], .86,.009)
        m.line(m.outline((1932,779),(2056,777),(2056,695),(2071,683),
                         (2169,683),(2169,673),(2207,673),(2207,777),(2221,791),
                         (2211,800),(2221,810),(2211,820),(2221,830),(2211,843.5)))
        m.tone(m.outline((2056,777),(2056,695),(2071,683),(2169,683),(2169,777)), .964)
        m.patch(m.outline((2081,702),(2123,702),(2129,710),(2129,764),(2121,772),
                          (2078,772),(2066,760),(2073,751),(2066,741),(2073,731),(2066,721)),1.052)
        m.panel(.86,2.423,.55,.22,.04,.978)
        m.rivets((.62,2.68),(.62,3.015),(1.058,2.68),(1.058,3.015))
        m.tone(m.outline((2207,673),(2372,673),(2372,643),(2446,643),
                         (2446,776),(2207,777)),1.036)
        m.line(m.outline((2207,673),(2372,673),(2372,643),(2446,643),
                         (2446,762),(2439,773),(2446,783),(2439,793),(2446,803),(2446,843.5)))
        m.line(m.outline((2446,643),(2446,605),(2451,598))+[(2.05,.225)])
        for px,py in ((2322,710),(2410,676),(2584,697),(2655,697)):
            m.patch(m.outline(*[(px+dx,py+dy) for dx,dy in
                                [(0,-13),(11,-7),(11,7),(0,13),(-11,7),(-11,-7)]]),.945,.010,.78)
        m.panel(1.59,-2.22,.19,.21,.025,.94)
        m.line([(.68,.01),(.68,-1.45),(.75,-1.56),(.75,-2.02),(.84,-2.11),
                (1.22,-2.11),(1.28,-2.17),(1.28,-2.69)],.009,.862)
        m.patch([(.44,-2.46),(.55,-2.36),(.91,-2.36),(.86,-2.52),
                 (.90,-2.92),(.49,-2.92),(.44,-2.86)],.96)
        m.panel(.79,-3.57,.79,.435,.063,.947,.013)
        m.rivets((.51,-3.412),(1.08,-3.412),(.51,-3.73),(1.08,-3.73))
        m.line([(.38,-3.99),(.98,-3.99),(1.18,-4.13),(1.29,-4.13)],.009,.87)
        m.tone([(.32,-4.36),(1.12,-4.36),(1.31,-4.55),(1.31,-5.57),(.32,-5.57)],.968)
        m.line([(.32,-4.35),(1.12,-4.35),(1.31,-4.55),(1.31,-5.57),(.32,-5.57),
                (.32,-4.35)],.010,.86)
        m.line([(.29,-5.89),(1.25,-5.89)],.012,.826)
        m.panel(.73,-4.64,.19,.34,.042,.953)
    m = Panels(p)
    m.line([(-.53,3.17),(.53,3.17)])
    m.panel(0,2.866,.185,.256,.057,.926)
    for center,w,h in ((2.29,.24,.23),(.65,.42,.46),(-1.27,.34,.35)):
        m.panel(0,center,w,h,.10,.954,.011)
    m.panel(0,-3.01,.49,1.16,.068,.958)
    m.panel(0,-4.89,.245,.625,.05,.936)
    m.rivets((-.17,-2.56),(.17,-2.56),(-.17,-3.46),(.17,-3.46))


def wing(m, underside):
    # Follow the actual fixed/moving split. The line stops short of the
    # real gap so it cannot read as a second black cut.
    lead = [(2.05,.225),(6.12,-3.264)]
    def on_lead(x):
        (x0,z0),(x1,z1) = lead
        return (x, z0+(x-x0)*(z1-z0)/(x1-x0))
    m.tone([*lead,(6.12,-2.91),(2.05,.34)],1.052)
    m.line(lead,.014,.80)
    def rear(x):
        return wing_trailing_z(x) + AILERON_CHORD + .085
    m.tone([(2.25,-4.89),(2.25,-4.27),(5.37,-3.59),(5.37,-4.21)],.964)
    m.line([(2.36,rear(2.36)),(5.30,rear(5.30))],.010,.85)
    m.line([(5.39,-4.13),(5.39,-3.55),(5.86,-3.12)],.011,.84)
    m.tone([(5.39,-4.13),(5.39,-3.55),(5.86,-3.12),(6.13,-3.26),
            (6.13,-3.67),(5.41,-4.19)],.946)
    m.line([(5.945,-3.145),(5.945,-3.78)],.011,.84)
    if underside:
        m.line([(2.11,-.21),(2.11,-2.88),(2.34,-3.1),(2.34,-4.12)],.010,.88)
        m.panel(2.45,-2.33,.31,.75,.07,1.035)
    else:
        # Join the shoulder and the trailing inset without crossing any
        # of the three small panels. Do not draw shared borders twice.
        start = (1.795, top_point(2446,605)[1])
        inner = [start,(1.60,-.136),(1.60,-.841),(1.795,-1.036),
                 (1.795,-2.78),(2.008,-3.052),(2.008,-3.816),(2.36,rear(2.36))]
        outer = [(3.36,rear(3.36)), (3.36,-1.16), on_lead(3.062)]
        m.tone(inner+outer+[(2.05,.225),top_point(2451,598),top_point(2446,605)],.977)
        m.line(inner,.010,.86)
        m.line(outer,.010,.86)
        m.patch(m.outline((2481,594),(2529,536),(2544,550),(2527,572),(2545,585),
                          (2528,603),(2544,616),(2530,632)),1.034,.012)
        m.panel(2.13,-1.02,.21,.13,.032,.92)
        m.panel(2.22,-1.46,.34,.13,.052,.94)
        m.panel(2.66,-1.21,.235,.235,.085,.946)
        m.panel(2.77,-3.08,.402,.121,.045,1.048)
        m.line([(3.36,-2.22),(3.59,-2.46),on_lead(5.182)],.009,.87)
        m.panel(4.09,-2.795,.34,.106,.038,.939)
        m.panel(4.69,-3.099,.166,.156,.066,.934)
        m.rivets((3.46,-1.35),(3.46,-1.46),(4.87,-2.57),(4.87,-2.68),
                 (5.298,-3.45),(2.38,-4.06))
    m.paint.star((m.sign*4.1,wing_z(4.1,-1.44)),.66,reverse=(m.sign>0)==underside)
    m.line([(TAIL_ROOT_X-.009,-5.30),(TAIL_ROOT_X-.009,-8.41)],.013,.81)
    m.line([(2.026,-5.59),(4.081,-7.159),(4.081,-7.785),
            (3.72,-8.105),(2.026,-8.456),(2.026,-5.59)],.010,.84)
    m.tone([(2.026,-8.456),(3.72,-8.105),(4.081,-7.785),(4.24,-7.86),
            (3.71,-8.29),(2.,-8.65)],.958)


def belly(p):
    # One outline shared by both doors, with one straight meeting seam.
    m = Panels(p)
    outline = perimeter()
    m.tone(outline, .975)
    m.line([*outline,outline[0]], .016, .605)
    m.line([(0, REAR), (0, FRONT)], .014, .64)
    for s in (-1,1):
        m = Panels(p,s)
        m.line([(.80,REAR),(.80,-2.60),(.92,-2.78),(1.273,-2.78)],.010,.865)
        m.panel(1.105,-.62,.337,1.18,.065,.963)
        m.panel(1.105,-1.866,.337,1.022,.065,.963)
        m.line([(.32,-5.88),(1.27,-5.88)],.012,.824)
        m.panel(.72,-4.87,.35,.65,.087,.953)
    m = Panels(p)
    m.panel(0,-3.75,.338,.49,.056,.964)


def flank(p):
    m = Panels(p)
    m.line([(6.80,-.14),(6.59,-.405),(6.63,-.483),(6.552,-.57)],.012,.81)
    m.line([(6.48,-.126),(6.35,-.034),(5.68,.024),(5.41,.122)],.009,.86)
    m.patch([(5.553,-.127),(5.357,-.098),(5.29,-.20),(5.34,-.411),
             (5.503,-.435),(5.572,-.331)],.945)
    m.panel(5.089,-.282,.152,.18,.052,1.038)
    m.line([(4.906,.08),(4.788,-.171),(4.867,-.318),(4.704,-.57)],.010,.862)
    m.line([(4.643,-.573),(4.772,-.32),(4.701,-.165),(4.813,.079)],.009,.87)
    m.rivets((6.396,-.105),(6.28,-.098),(4.54,-.429),(4.41,-.429))
    p.star((5.96,-.27),.42)
    p.stroke([(3.18,-.10),(2.87,-.28),(3.18,-.46)],.030,1.214)
    for z,y,length in [(6.80,-.11,.19),(2.92,-.02,.45)]:
        p.formation_strip(z,y,length)


def fin(p, name):
    m = Panels(p)
    m.tone([(-8,2.4),(-3,2.4),(-3,3),(-8,3)],1.083)
    m.line([(-5.45,2.4),(-6.94,2.4)],.012,.82)
    edge = [(fin_edges(y)[0]-.10,y) for y in (.26,2.39)]
    m.tone([*edge,(-5.37,2.39),(-2.97,.26)],1.05)
    if name=='fin_reverse':
        # Leave a small break around the tip of the mirrored 75 stencil.
        for a,b in ((.26,1.93),(2.073,2.39)):
            m.line([(fin_edges(y)[0]-.10,y) for y in (a,b)],.011,.83)
    else:
        m.line(edge,.011,.83)
    m.line([(-3.67,.48),(-4.83,.48),(-5.001,.354),(-5.71,.354)],.012,.836)
    m.line([(-5.58,2.287),(-6.48,2.287)],.010,.86)
    m.tone([(-5.43,.52),(-6.63,2.31),(-6.97,2.31),(-5.986,.52)],.963)
    m.panel(-4.267,.68,.49,.166,.042,.94)
    m.rivets((-4.058,.525),(-4.165,.525),(-5.93,2.326),(-6.022,2.326))
    if name!='fin_inner':
        p.tail_number(name=='fin_reverse')
        p.fill([(-5.32,1.84),(-4.89,1.46),(-4.86,1.48),(-5.29,1.86)],(.60,.584,.425))
        for t in (.35,.69):
            z=-5.305+.43*t; y=1.85-.38*t
            p.stroke([(z-.014,y-.012),(z+.014,y+.012)],.012,.72)


def draw_livery(p, name):
    finish_coat(p.a, p.bounds)
    if name in ('skin','skin_belly'):
        for sign in (-1,1):
            wing(Panels(p,sign), name=='skin_belly')
        (dorsal if name=='skin' else belly)(p)
    elif name=='skin_side':
        flank(p)
    else:
        fin(p,name)

