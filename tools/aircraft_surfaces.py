"""Original continuous outer skin: shared canopy sill, dorsal line and blended wing roots.

Coordinates are authored game units, +Z forward. The supplied j35-3view.png
sets the current proportions; these are not measured engineering dimensions.
"""
import math
import os
import numpy as np
from aircraft_fairing import fair_forward_skin, mirror_map, symmetrise
from aircraft_layout import WING, ROOT_SHIFT, TIP_SHIFT, AILERON_INNER, AILERON_OUTER, AILERON_CHORD, wing_trailing_z
from aircraft_aft import recesses, termination
from aircraft_reference import ENGINE_CENTER_X, ENGINE_RADIUS_SCALE, PLANFORM_NOTCH
from aircraft_cutouts import subtract_prism
from aircraft_refinement import refine_cut_skin
from aircraft_inlet import build_inlets
from aircraft_layout import aileron_cutout


class Profile:
    def __init__(self, stations):
        self.v=np.array(stations,dtype=float)
        self.axis=-self.v[:,0]
        delta=np.diff(self.v[:,1:],axis=0)/np.diff(self.axis)[:,None]
        self.slopes=np.zeros_like(self.v[:,1:])
        self.slopes[0]=delta[0]; self.slopes[-1]=delta[-1]
        for j in range(1,len(stations)-1):
            same=delta[j-1]*delta[j]>0
            self.slopes[j,same]=2/(1/delta[j-1,same]+1/delta[j,same])

    def __call__(self,z):
        a=-z
        if a<=self.axis[0]: return self.v[0,1:].copy()
        if a>=self.axis[-1]: return self.v[-1,1:].copy()
        j=int(np.searchsorted(self.axis,a)-1)
        h=self.axis[j+1]-self.axis[j]; t=(a-self.axis[j])/h
        return ((2*t**3-3*t*t+1)*self.v[j,1:]+(t**3-2*t*t+t)*h*self.slopes[j]
                +(-2*t**3+3*t*t)*self.v[j+1,1:]+(t**3-t*t)*h*self.slopes[j+1])


# z, half width, upper height, lower height. The deck rises into the aft canopy
# termination and descends continuously to the engines, instead of an added hump.
# Nose stations shortened by 13.2 percent ahead of z=6.50: the silhouette match
# put the model nose about 0.35 m long against the press photographs.
BODY_STATIONS=[
    (8.80,.014,.022,.022),(8.50,.15,.145,.16),(7.93,.36,.35,.35),(7.28,.54,.52,.49),
    (6.89,.58,.61,.57),(6.64,.61,.65,.61),(6.50,.63,.70,.63),(6.20,.66,.78,.66),
    (5.85,.69,.84,.71),(5.15,.72,.92,.77),(4.55,.74,1.04,.82),
    (4.20,.82,1.20,.85),(4.00,.92,1.19,.86),(3.85,1.15,1.18,.87),
    (3.50,1.32,1.155,.88),(2.70,1.40,1.065,.90),
    (1.25,1.65,.92,.90),(-.30,1.88,.74,.89),(-2.0,1.95,.59,.82),
    (-3.70,1.90,.50,.70),(-5.15,1.80,.38,.58),(-6.65,1.68,.23,.43),
    (-7.25,1.59,.20,.34)]
BODY=Profile(BODY_STATIONS)

# z, half width, absolute roof height. Both tips meet the same evaluated skin.
CANOPY_STATIONS=[
    (6.64,0,.65),(6.35,.39,.82),(5.95,.49,1.10),
    (5.50,.575,1.245),(5.10,.595,1.265),(4.70,.57,1.26),
    (4.20,.51,1.20),(4.00,.25,1.19),(3.85,0,1.18)]
CANOPY=Profile(CANOPY_STATIONS)
# The photographed sill is nearly straight through the occupied cockpit.
# It must not inherit the low point of a circular fuselage cross-section.
CANOPY_SILL=Profile([(6.64,.65),(6.35,.64),(5.95,.65),(5.50,.67),
                     (5.10,.70),(4.70,.70),(4.35,.73),(4.20,.74),
                     (4.00,1.05),(3.85,1.18)])
# A continuous inboard shoulder guide, independent of the planform's V cut.
# Using the cut's instantaneous width for every cross-section created a ridge
# across the whole shoulder when the re-entrant tip ended.
SHOULDER_GUIDE=Profile([(7.50,.50),(6.64,.61),(5.85,.74),(4.55,.79),
                       (4.20,.87),(3.91,.90),(3.85,.941),(3.50,1.025),
                       (3.445,1.041),(3.10,1.22),(2.70,1.40),
                       (2.00,1.70),(1.50,1.82)])
# Top view: behind the canopy the fuselage stays narrow (0.80-0.95 m half
# width), then the wing-root leading edge breaks out to 1.63 m at z=3.72 and
# grows to the wing. That break is the pair of sharp tips the drawing shows;
# the old profile flared smoothly from z=4.30 and rounded the corner away.
CHINE=Profile([(6.95,.61),(6.40,.70),(5.85,.74),(5.20,.77),(4.55,.79),
               (4.35,.81),(4.15,.84),(3.91,.90),(3.86,1.62),
               (3.60,1.65),(3.44,1.67),(3.20,1.69),
               (2.82,1.72),(1.96,1.81),(1.10,1.88),(-1.0,1.85),(-7.25,0)])
CHINE_HEIGHT=Profile([(7.28,0),(6.95,0),(6.40,.06),(5.85,.13),(5.20,.22),(4.80,.28),
                      (4.45,.315),(3.50,.29),(2.45,.20),(1.25,.10),(-.5,0),(-7.25,0)])
ENGINE=Profile([(-1.15,.02),(-2.2,.52),(-3.7,.73),(-5.65,.73),(-6.80,.68),(-7.25,.65)])
COWL=Profile([(5.85,0),(4.5,.80),(3.25,.95),(1.25,.97),(-.5,.90),(-2.5,.4),(-3.7,0)])

# Transverse upper envelope read from the frontal drawing. The dorsal centre
# is adjusted to each longitudinal station; the shallow valley between spine
# and shoulder prevents the former deeply pinched longitudinal channels.
UPPER_SECTION=Profile([(-x,y) for x,y in
    [(0,1.10),(.18,1.10),(.30,1.00),(.45,.80),(.55,.765),(.70,.80),
     (.83,.81),(1.00,.785),(1.20,.695),(1.40,.56),(1.60,.405),(1.90,.21),(2.20,.12)]])

# Depth of the broad lower facet in the authored game model.
BELLY_DEPTH = Profile([(6.64,.61),(6.50,.63),(5.85,.71),(4.50,.80),(3.60,.88),
                       (2.25,.90),(.25,.89),(-1.90,.87),(-3.90,.74),
                       (-5.30,.66),(-6.60,.59),(-7.25,.55)])
INTAKE_FRONT=5.85
# End the inlet fitting region ahead of the thin wing root. Its oblique chart
# must not supply the grazing-angle wing surface behind this section.
INTAKE_REAR=2.70
INTAKE_COLUMNS=72
INTAKE_INNER_COLUMN=26
BAY_HINGES={}


def smoothstep(t):
    t=max(0,min(1,t)); return t*t*(3-2*t)


def smootherstep(t):
    t=max(0,min(1,t)); return t*t*t*(t*(6*t-15)+10)


def canopy_at(z):
    if z>6.64 or z<3.85: return (0,float(BODY(z)[1]))
    return CANOPY(z)


def wing_width(z):
    hits=[]
    for (x1,z1),(x2,z2) in zip(WING,WING[1:]+WING[:1]):
        if min(z1,z2)<=z<=max(z1,z2) and abs(z2-z1)>1e-8:
            hits.append(x1+(x2-x1)*(z-z1)/(z2-z1))
    return max(hits,default=0)


def outer_width(z):
    w=BODY(z)[0]
    # The nose and chine share a continuous width. The former hard switch at
    # z=6.95 widened the skin by 0.036 units in one row and made a folded seam.
    chine=w+(max(w,float(CHINE(z)[0]))-w)*smootherstep((7.28-z)/.64)
    return max(w,wing_width(z),chine)

def forebody_edge(z):
    """The inner re-entrant outline is a skin edge, not a thick sliced block."""
    hits=[]
    for (x1,z1),(x2,z2) in zip(PLANFORM_NOTCH,PLANFORM_NOTCH[1:]+PLANFORM_NOTCH[:1]):
        if min(z1,z2)<=z<=max(z1,z2) and abs(z2-z1)>1e-8:
            hits.append(x1+(x2-x1)*(z-z1)/(z2-z1))
    if hits:return min(outer_width(z),min(hits))
    return outer_width(z)


def smoothmax(a,b,k=.09):
    d=max(0,k-abs(a-b))/k
    return max(a,b)+d*d*k/4


def rounded_fold(offset, radius):
    # Integral of a linear turn in slope. Beyond the small corner radius
    # adjoining facets stay planar under raking light.
    if offset <= -radius:
        return 0.
    if offset >= radius:
        return offset
    return (offset+radius)**2/(4*radius)


def belly_fairing(z, x, y, outer):
    if z >= 6.50 or z <= -7.16 or x >= outer:
        return y
    depth = float(BELLY_DEPTH(z)[0])
    # The long break starts at the inside corner of the inlet lip and tapers
    # in plan view to the point at which the two aft shoulders separate.
    edge = 1.15 + .024*(z-3.60)
    shoulder = smoothmax(y, -.13-.035*math.exp(-((x-1.45)/1.2)**2), .045)
    floor = -depth + .008*x*x
    flank = floor + .51*rounded_fold(x-edge,.060) + 1.08*rounded_fold(x-edge-.48,.087)
    # The frontal drawing has a broad flat floor followed by one steeper
    # outside facet. The previous two shallow turns made the cowl bulbous.
    frontal_flank = floor + 1.52*rounded_fold(x-1.075,.065)
    frontal_weight = smootherstep((3.15-z)/.60)*smootherstep((z+4.20)/1.10)
    flank += (frontal_flank-flank)*frontal_weight
    middle = -smoothmax(-flank,-shoulder,.13)
    if z > 3.0:
        # The narrow forebody facet meets the broader floor on an oblique
        # line between the nose keel and each lower inlet corner.
        nose = floor + .48*rounded_fold(x-.405,.055) + .38*rounded_fold(x-.81,.09)
        front_edge = 3.09 + .79*(x-.41)
        rise = nose-middle
        if rise > 1e-5:
            diagonal = rounded_fold(z-front_edge,.04)
            middle += rise*(-math.expm1(-1.00*diagonal/rise))
    if z < -4.20:
        # Only the short aft section divides into separate exhaust fairings.
        # Keep the inner and outer shoulders legible until the round cuffs.
        t = smootherstep((-4.20-z)/1.40)
        run = max(0.,min(1.,(-4.20-z)/3.05))
        inner = .12+.22*run
        outer_fold = 1.61-.23*run
        inside = .75*(.38-rounded_fold(x-inner,.04)+rounded_fold(x-inner-.38,.14))
        outside = .37*rounded_fold(x-outer_fold+.41,.14)+1.72*rounded_fold(x-outer_fold,.045)
        lower = -depth + inside + outside
        middle += (-smoothmax(-lower,-shoulder,.15)-middle)*t
    join = smootherstep((6.50-z)/.83)*smootherstep((z+7.16)/.75)
    if z > 3.0:
        # Preserve the side of the forward inlet above its lower lip.
        join *= 1-smoothstep((x-1.23)/.58)*smootherstep((z-3.0)/.7)
    return y + (middle-y)*join*smootherstep((outer-x)/.28)


def aft_outer_face(point, source):
    # The tail-root warp sweeps the outside rows aft by different amounts.
    # Fit the short outer folds in the final planform so they meet the cuffs.
    x,y,z = point
    width = abs(x)
    if not -6.56 < z < -4.12 or not 1.05 < width < 1.84 or y > 0:
        return point
    sx,_,sz = source
    weight = smootherstep((-4.12-z)/.54)*smootherstep((z+6.31)/.24)
    weight *= smootherstep((sz+7.02)/.37)
    weight *= smootherstep((width-1.05)/.24)*smootherstep((1.84-width)/.16)
    weight *= smootherstep((outer_width(sz)-abs(sx))/.13)
    # Fade the warp out at the waterline. Without this the rows just below y=0
    # took the full offset while the row above stayed put, leaving a crease
    # along the whole aft flank.
    weight *= smootherstep((0.0-y)/.16)
    edge = 1.638 + .061*(z+4.46)
    offset = width-edge
    ramp = -.17 + .30*offset - 1.82*rounded_fold(-offset,.034)
    lower = -float(BELLY_DEPTH(sz)[0]) + .28*rounded_fold(width-1.08,.12)
    target = smoothmax(ramp,lower,.19)
    return (x,y+(target-y)*weight,z)


def base_surface(z,x,upper=True):
    x=abs(x); w,ht,hb=BODY(z); outer=outer_width(z)
    extend=smoothstep((outer-w)/.65)
    # Rounded inboard volume fades continuously into the wing, with no flat root plate.
    span=.84 if upper else .96
    # Round the upper shoulder only ahead of the inlet: the mouth's upper corner
    # sits at z=4.35, so the change fades out before it and the patch stays put.
    power=3.5-(1.15*smootherstep((z-4.60)/0.90) if upper else 0.0)
    edge=math.exp(-(1/span)**power)
    raw=math.exp(-(x/(w*span))**power)
    closed=max(0,(raw-edge)/(1-edge))
    volume=closed*(1-extend)+raw*extend
    chord=max(0,1-((z+.15+(ROOT_SHIFT+TIP_SHIFT)*.5)/(3.15+(TIP_SHIFT-ROOT_SHIFT)*.5))**2)
    camber=(.025+.095*chord*max(0,1-x/6))*extend
    y=(camber+(ht-camber)*volume) if upper else (-camber*.55-(hb-camber*.55)*volume)
    # The chine is above the cheek. The inlet occupies the side below it, not
    # a free-standing box under a zero-height wing plate.
    chine_y=float(CHINE_HEIGHT(z)[0])
    if upper:
        shoulder=chine_y*math.exp(-(max(0,x-1.6)/.95)**4)
        y=smoothmax(y,shoulder,.060)
    elif outer>0:
        edge_y=chine_y*math.exp(-(max(0,outer-1.6)/.95)**4)
        y+=edge_y*(x/outer)**5
        # With the narrow forebody there is no wing-plate camber left at the
        # chine, so both outer rows converge on the same height and the seam
        # band collapses into degenerate faces. Keep a 2 cm physical edge for
        # the band to bridge, tapering away outside the forebody.
        y-=.020*smootherstep((z-3.20)/.30)*smootherstep((4.70-z)/.30)*(x/outer)**5
    if not upper and -3.7<z<5.85:
        # A broad smooth shoulder avoids concentrating the cowl-to-wing turn
        # into a few cells. The centreline and outer edge retain zero influence.
        weight=math.exp(-((x-1.45)/.95)**2)*(1-math.exp(-(x/.6)**2))*(1-math.exp(-((outer-x)/.45)**2))
        depth=y+float(COWL(z)[0])
        y-=(depth+math.sqrt(depth*depth+.06**2))*.5*weight
    if not upper and 2.50<z<6.30:
        # Filming.18: the flank between the nose and the inlet fills out gradually
        # instead of stepping straight into the cowl. Amplitude fades at the keel,
        # at the chine edge and beyond the inlet, so the flat ventral facet, the
        # chine line and the mouth rim keep their authored positions.
        fraction=x/outer
        lateral=(math.exp(-((fraction-.62)/.22)**2)*smootherstep((fraction-.02)/.14)
                 *smootherstep((.985-fraction)/.06))
        along=smootherstep((6.30-z)/1.35)*smootherstep((z-4.30)/.50)
        below=smootherstep((chine_y-y)/.09)
        y-=.030*lateral*along*below
    if z<-1.15:
        r=float(ENGINE(z)[0])*ENGINE_RADIUS_SCALE; dx=abs(x-ENGINE_CENTER_X)
        tail_weight=smootherstep((-z-3.15)/.35)*smootherstep((z+7.25)/.50)
        if dx<r or tail_weight>0 and dx<r*1.18:
            arc=math.sqrt(max(0,1-(dx/r)**2))
            engine_y=-.04+r*(.93 if upper else -.79)*arc
            blend=smoothstep((-z-1.15)/2.0)
            joined=(smoothmax(y,engine_y) if upper else -smoothmax(-y,-engine_y)) if dx<r else y
            if tail_weight:
                # Resolve the almost vertical outer shoulder into a C2 taper.
                # The old square-root termination produced under-sampled ribs
                # as adjacent longitudinal rows crossed the engine envelope.
                u=dx/r
                if u>.68:
                    t=(u-.68)/.50
                    a=math.sqrt(1-.68**2);b=-.68/a*.50;c=-.50**2/(a**3)/2
                    d=-10*a-6*b-3*c;e=15*a+8*b+3*c;f=-6*a-3*b-c
                    arc=max(0,a+b*t+c*t*t+d*t**3+e*t**4+f*t**5)
                rounded=smoothmax(y,-.04+r*.93*arc) if upper else -smoothmax(-y,.04+r*.79*arc)
                joined=joined*(1-tail_weight)+rounded*tail_weight
            y=y*(1-blend)+joined*blend
    y=y if upper else belly_fairing(z,x,y,outer)
    # Front drawing: wing roots sit above the tip datum. Apply the same
    # height to both skins so the section thickness is unchanged.
    y+=.23*smootherstep((x-1.55)/.60)*(1-smoothstep((x-1.85)/4.28))*extend
    return float(y)


def surface(z,x,upper=True):
    y=base_surface(z,x,upper)
    if upper and 1.50<z<7.50:
        # Section curvature does not collapse as the glazing narrows aft.
        # The sill is evaluated from this same surface, not added as a raised
        # collar. Its roof endpoints and the chine remain reference constraints.
        boundary=min(outer_width(z),float(SHOULDER_GUIDE(z)[0]))
        t=min(1,abs(x)/max(.001,boundary))
        edge=float(CHINE_HEIGHT(z)[0])*math.exp(-(max(0,abs(x)-1.6)/.95)**4)
        width=float(canopy_at(z)[0])
        sill=float(CANOPY_SILL(z)[0]) if 3.85<=z<=6.64 else float(BODY(z)[1])
        power=1+1.8*smootherstep((6.2-z)/1.6)
        height=edge+(sill-edge)/max(.05,(1-(width/boundary)**2)**power)
        weight=smootherstep((z-1.50)/(3.85-1.50))*smootherstep((7.50-z)/(7.50-6.64))
        section=edge+(height-edge)*(1-t*t)**power
        # Keep the inlet-side roof and its incoming tangent. Only the narrow
        # dorsal section needs the steeper falloff; carrying it into the cut
        # corner would push the upper roof through the fixed mouth rim.
        outside_height=edge+(sill-edge)/max(.05,1-(width/boundary)**2)
        outside=edge+(outside_height-edge)*(1-t*t)
        section=outside+(section-outside)*(1-smootherstep((abs(x)-.62)/.28))
        y+=(section-y)*weight
    if upper and -3.0<z<3.25:
        # A narrow dorsal spine sits between two rounded shoulders in front
        # projection. Shape that actual transverse section, keeping its
        # centre height and outer chine fixed instead of expanding the outline.
        x=abs(x)
        center=base_surface(z,0,True)
        if z>1.50:
            boundary=min(outer_width(z),float(SHOULDER_GUIDE(z)[0]))
            width=float(canopy_at(z)[0]);edge=float(CHINE_HEIGHT(z)[0])
            sill=float(CANOPY_SILL(z)[0]) if 3.85<=z<=6.64 else float(BODY(z)[1])
            power=1+1.8*smootherstep((6.2-z)/1.6)
            peak=edge+(sill-edge)/max(.05,(1-(width/boundary)**2)**power)
            w=smootherstep((z-1.50)/(3.85-1.50))*smootherstep((7.50-z)/(7.50-6.64))
            center+=(peak-center)*w
        target=float(UPPER_SECTION(-x)[0])+(center-1.10)*math.exp(-(x/.34)**4)
        # The shoulders must not rise above the established side-view roof.
        capped=-smoothmax(-target,-center,.025)
        target+=(capped-target)*smootherstep(x/.30)
        weight=smootherstep((z+3.0)/1.80)*smootherstep((3.25-z)/.55)
        weight*=smootherstep((outer_width(z)-x)/.35)
        weight*=smootherstep((2.20-x)/.45)
        y+=(target-y)*weight
    return float(y)


def canopy_sill(z):
    w,roof=canopy_at(z)
    return surface(z,w,True)


def canopy_height(z,x):
    w,roof=canopy_at(z); sill=canopy_sill(z)
    if w<=0 or abs(x)>w: return sill
    # Rounded crown and continuously descending shoulders. The former fourth-
    # power section was flat across the top, then collapsed into broad low
    # shelves at each rail. Keep both rails and the maximum roof height fixed.
    power=.62+.20*smootherstep((z-5.45)/.70)
    return float(sill+max(0,roof-sill)*max(0,1-(x/w)**2)**power)


def windscreen_join(t):
    return 5.42+.28*math.sin(t)**1.15


def lower_point(z,u):
    x=belly_span_x(z,u)
    y=surface(z,x,False)
    # Build the thin outer lip before fitting the opening. Leaving the old
    # thick lower edge here made the enlarged mouth cross its own chart border;
    # compressing it only later also folded the adjacent outside skin.
    edge=outer_width(z)
    w=smootherstep((u-.82)/.14)*smootherstep((z-3.0)/.3)*smootherstep((4.2-z)/.3)
    y+=w*max(0.,surface(z,edge,True)-.004-surface(z,edge,False))
    return np.array((x,y,z),dtype=float)


def span_x(z,u,inner=0):
    outer=outer_width(z)
    original=inner+(outer-inner)*u**1.15
    # Keep the fuselage samples on inboard rails as the swept wing widens and
    # narrows. Scaling every column by the wing tip pulled the belly diagonally
    # across the trailing-edge corner and produced long sliver triangles.
    core=min(outer*.96,max(float(BODY(z)[0])+.30,2.20))
    rail=inner+(core-inner)*(u*2)**1.15 if u<=.5 else core+(outer-core)*(u*2-1)
    blend=smoothstep((1.25-z)/1.5)*smoothstep((z+4.8+TIP_SHIFT)/1.4)
    return original*(1-blend)+rail*blend


def upper_span_x(z,u,inner=0):
    return span_x(z,u,inner)


def upper_surface(z,x):
    return surface(z,x,True)


def belly_span_x(z,u):
    if not -.55 < z < INTAKE_REAR:
        return span_x(z,u)
    # Keep the rows through the fairing independent of wing span. Interpolate
    # between the existing inlet chart and the fixed main-gear bay columns.
    t = smootherstep((INTAKE_REAR-z)/(INTAKE_REAR+.55))
    outer = outer_width(z)
    body_width = float(BODY(z)[0])
    fraction = .92 + (.50-.92)*t
    fore = max(body_width, float(CHINE(z)[0]))*.92**1.15
    aft = min(outer*.96, max(body_width+.30, 2.20))
    anchor = fore+(aft-fore)*t
    if u <= fraction:
        return anchor*(u/fraction)**1.15
    ratio = (u**1.15-fraction**1.15)/(1-fraction**1.15)
    ratio += ((u-fraction)/(1-fraction)-ratio)*t
    return anchor + (outer-anchor)*ratio


def mesh_rows():
    anchors=sorted(set([v[0] for v in BODY_STATIONS]+[v[0] for v in CANOPY_STATIONS]
        +[float(v[0]) for v in CHINE.v]+[v[1] for v in WING]
        +[INTAKE_FRONT,INTAKE_REAR,5.70,4.50,-.60,-2.05]),reverse=True)
    rows=[]
    for a,b in zip(anchors,anchors[1:]):
        step=.14
        # CHINE jumps from 1.00 to 1.63 m between z=3.76 and 3.72. In one
        # 0.04 m row every quad is a >14:1 sliver, which shades as radial
        # wrinkles at the tip root and reads as a square vertical step in plan.
        # Sample that break-out finely: the tip endpoints stay exactly where
        # they are, but the break-out becomes a legible steep diagonal.
        if 3.86 <= b and a <= 3.91:
            step=.005
        rows.extend(float(z) for z in np.linspace(a,b,max(1,math.ceil((a-b)/step))+1)[:-1])
    rows=[round(z,6) for z in rows+[anchors[-1]]]
    # The V-notch inboard edge closes from ~1.09 m onto the outer silhouette in
    # about 0.06 m. Give that closure its own rows, otherwise the whole move
    # happens inside one sheared quad band and shades as radial wrinkles.
    return sorted(set(rows),reverse=True)


def _compute_inlet_corners():
    from aircraft_reference import INLET_ROOF_PLANE,INLET_ROOF_LIP,INLET_LIP_SETBACK
    # One shared pair of upper corner stations joins the descending roof to
    # the aperture's inboard and outboard edges. The old independent .1445 /
    # 1.455 corner left a broad grey tongue between the two apparent tips.
    xi,zi=PLANFORM_NOTCH[1];xo,zo=PLANFORM_NOTCH[2]
    # A tiny setback on the solid side is the thin lip's finite section. It
    # avoids a tangent Boolean on the open cut edge, not a separate grey cowl.
    edge=np.array((xo-xi,zo-zi));setback=np.array((edge[1],-edge[0]))/np.linalg.norm(edge)*INLET_LIP_SETBACK
    xi,zi=np.array((xi,zi))+setback;xo,zo=np.array((xo,zo))+setback
    h=lambda x,z:float(np.dot((x,z,1.),INLET_ROOF_PLANE))-INLET_ROOF_LIP
    top_inner=np.array((xi,h(xi,zi)));top_outer=np.array((xo,h(xo,zo)))
    # Keep the lower opening centre at its approved station; parallel bases
    # and the same 0.8 taper retain a true, inward-narrowing trapezoid.
    bottom_center=np.array((.772,-.606));half_base=(top_outer-top_inner)*.40
    control=np.array([top_inner,top_outer,bottom_center])
    depth_plane=np.linalg.solve(np.column_stack((control,np.ones(3))),[zi,zo,3.088661005959773])
    front=np.array([bottom_center-half_base,top_inner,top_outer,bottom_center+half_base])
    return np.column_stack((front,np.column_stack((front,np.ones(4)))@depth_plane))

INLET_CORNERS = _compute_inlet_corners()


def inlet_edge(segment,t):
    """Straight, coplanar sides; independent of the changing cowl normal."""
    return INLET_CORNERS[segment]*(1-t) + INLET_CORNERS[(segment+1)%4]*t


# Keep the outer cowl away from a near-singular projection: .20 compressed
# its length into a narrow chart strip and generated 1.6 m sliver triangles.
INLET_CHART_TILT=.70


def inlet_patch(boundary):
    """Fit a connected skin around the opening in an oblique coordinate chart.

    Constrained triangles retain both exact boundaries. A minimum-curvature
    depth field and sampled incoming tangents guide the cowl transition.
    """
    from mathutils import Vector
    from mathutils.geometry import delaunay_2d_cdt
    outer=np.array([lower_point(z,u) for segment,t,z,u in boundary])
    mouth=np.array([inlet_edge(segment,t) for segment,t,z,u in boundary])
    def inside(p,ring):
        x,y=p; hit=False
        for a,b in zip(ring,np.roll(ring,-1,axis=0)):
            if (a[1]>y)!=(b[1]>y) and x<(b[0]-a[0])*(y-a[1])/(b[1]-a[1])+a[0]: hit=not hit
        return hit
    # An oblique chart keeps the rear cowl tangent representable as a depth field.
    # A pure front chart becomes singular where the belly runs parallel to Z.
    tilt=INLET_CHART_TILT
    def project(p): return (p[0],p[1]+tilt*p[2])
    outer_xy=np.array([project(p) for p in outer]); mouth_xy=np.array([project(p) for p in mouth])
    n=len(outer); boundary3=np.concatenate((outer,mouth)); points=[project(p) for p in boundary3]
    edges=[(start+i,start+(i+1)%n) for start in [0,n] for i in range(n)]
    # Only pin the actual rims. Interior collars sampled from the old cowl
    # conflicted with the narrower reference opening and imprinted creases.
    # Incoming tangents are resolved on the welded skin by the fairing pass.
    fixed3=boundary3
    for x in np.arange(min(outer_xy[:,0])+.035,max(outer_xy[:,0]),.07):
        for y in np.arange(min(outer_xy[:,1])+.035,max(outer_xy[:,1]),.07):
            if inside((x,y),outer_xy) and not inside((x,y),mouth_xy): points.append((x,y))
    v,_,faces,original,_,_=delaunay_2d_cdt([Vector(p) for p in points],edges,[],0,1e-7)
    xy=np.array(v); fs=[]
    # The CDT keeps both boundary rings as hard constraints, so no triangle
    # crosses them. Classify each triangle on its own; group-level voting used
    # to discard whole cowl patches when one centroid landed in the aperture.
    for f in faces:
        p=np.mean(xy[f],axis=0)
        if inside(p,outer_xy) and not inside(p,mouth_xy): fs.append(tuple(f))
    fixed=np.full(len(v),False); z=np.full(len(v),3.5)
    for i,ids in enumerate(original):
        source=next((j for j in ids if j<len(fixed3)),None)
        if source is not None: fixed[i]=True;z[i]=fixed3[source,2]
    weights={}
    for f in fs:
        for j in range(3):
            ia,ib,ic=f[j],f[(j+1)%3],f[(j+2)%3]
            axy,bxy=xy[ia]-xy[ic],xy[ib]-xy[ic]
            cot=float(np.dot(axy,bxy))/max(1e-12,abs(axy[0]*bxy[1]-axy[1]*bxy[0]))
            key=tuple(sorted((ia,ib))); weights[key]=weights.get(key,0)+cot*.5
    links=np.array(list(weights)); a=links[:,0]; b=links[:,1]
    w=np.maximum(0.,np.array(list(weights.values())))
    totals=np.bincount(np.concatenate((a,b)),weights=np.concatenate((w,w)),minlength=len(v))
    free=(~fixed)&(totals>0)
    # Solve a depth field over a constrained, non-overlapping oblique chart.
    lap=np.zeros((len(v),len(v)),dtype=float)
    lap[np.arange(len(v)),np.arange(len(v))]=1
    lap[a,b]-=w/np.maximum(totals[a],1e-12)
    lap[b,a]-=w/np.maximum(totals[b],1e-12)
    # A positive-weight harmonic field obeys the boundary range and cannot
    # develop the small overshooting saddles of the old curvature solve.
    matrix=lap[np.ix_(free,free)];rhs=-lap[np.ix_(free,fixed)]@z[fixed]
    z[free]=np.linalg.solve(matrix+np.eye(matrix.shape[0])*1e-10,rhs)
    vs=[(p[0],p[1]-tilt*zi,float(zi)) for p,zi in zip(xy,z)]
    # Restore the exact 3D boundary rather than float-rounded CDT coordinates.
    for i,ids in enumerate(original):
        source=next((j for j in ids if j<2*n),None)
        if source is not None: vs[i]=tuple(boundary3[source])
    assert all(any(j in ids for ids in original) for j in range(2*n)), 'Lost boundary vertex'
    return vs,fs,[tuple(p) for p in mouth]


def refine_tail_skin(vertices,faces,regions):
    """Resolve the upper tail-root intersection without changing the forward skin.

    Shared edge splits are inserted into neighbouring faces as well, so the
    local refinement cannot leave T-junctions or cracks in the fuselage.
    """
    for _ in range(2):
        chosen={i for i,f in enumerate(faces) if len(f)==4 and regions[i]==0
                and all(vertices[j][2]<-3.15 for j in f)
                and all(vertices[j][2]>-5.1 for j in f)
                and 1.22<abs(sum(vertices[j][0] for j in f)/4)<1.75}
        midpoints={}
        def sample(indices):
            x=sum(vertices[j][0] for j in indices)/len(indices)
            z=sum(vertices[j][2] for j in indices)/len(indices)
            index=len(vertices);vertices.append((x,surface(z,x,True),z));return index
        for i in chosen:
            f=faces[i]
            for a,b in zip(f,f[1:]+f[:1]):
                key=tuple(sorted((a,b)))
                if key not in midpoints:midpoints[key]=sample(key)
        refined=[];labels=[]
        for i,f in enumerate(faces):
            if i in chosen:
                center=sample(f)
                mids=[midpoints[tuple(sorted((a,b)))] for a,b in zip(f,f[1:]+f[:1])]
                for k in range(4):
                    refined.append((f[k],mids[k],center,mids[(k-1)%4]));labels.append(regions[i])
            else:
                ring=[]
                for a,b in zip(f,f[1:]+f[:1]):
                    ring.append(a)
                    mid=midpoints.get(tuple(sorted((a,b))))
                    if mid is not None:ring.append(mid)
                refined.append(tuple(ring));labels.append(regions[i])
        faces,regions=refined,labels
    return vertices,faces,regions


def body_mesh(mesh):
    cache=os.environ.get('J35A_FACET_INPUT')
    if cache:
        import json
        from pathlib import Path
        data=json.loads(Path(cache).read_text())
        assert np.allclose(data.get('inlet_corners',np.zeros((4,3))),INLET_CORNERS,atol=1e-8), 'Stale inlet geometry cache'
        return finalize_body(mesh,data['vertices'],data['faces'],data['regions'],
                             {(name,int(side)):faces for name,side,faces in data['bays']})
    # Include every planform corner and canopy station in the longitudinal grid.
    rows=mesh_rows()
    columns=INTAKE_COLUMNS; cut=INTAKE_INNER_COLUMN; vs=[]; fs=[]; regions=[]
    front=rows.index(INTAKE_FRONT); rear=rows.index(INTAKE_REAR)
    strips={}; bays={}; BAY_HINGES.clear()
    for upper in [True,False]:
        for side in [-1,1]:
            key=(upper,side); start=len(vs); strips[key]=start
            for z in rows:
                inner=float(canopy_at(z)[0]) if upper else 0
                outer=outer_width(z)
                for j in range(columns+1):
                    x=upper_span_x(z,j/columns,inner) if upper else belly_span_x(z,j/columns)
                    vs.append((side*x,upper_surface(z,x) if upper else lower_point(z,j/columns)[1],z))
            for i in range(len(rows)-1):
                if not upper and rows[i] <= INTAKE_REAR and rows[i+1] >= -.600001:
                    # The wing widens rapidly here. Join physically adjacent
                    # samples across the rows, even when their column indices
                    # differ, so long diagonals cannot cut across the highlight.
                    front_row = start+i*(columns+1)
                    back_row = front_row+columns+1
                    # The last bands turn onto the leading edge. Retain their
                    # matching columns so one edge normal cannot fan out across
                    # a strip of wing when the planform sweeps outwards.
                    end = min(next(j for j in range(columns+1)
                                   if abs(vs[row+j][0]) >= min(2.23,abs(vs[row+columns][0])-.14))
                              for row in (front_row,back_row))
                    end = min(end,columns-5)
                    fj = bj = 0
                    while fj < end or bj < end:
                        a, b = front_row+fj, back_row+bj
                        if bj == end or (fj < end
                                and math.dist(vs[a+1],vs[b]) < math.dist(vs[a],vs[b+1])):
                            fs.append((a,a+1,b))
                            fj += 1
                        else:
                            fs.append((a,b+1,b))
                            bj += 1
                        regions.append(2)
                    for j in range(end,columns):
                        a, b = front_row+j, back_row+j
                        fs.append((a,a+1,b+1,b))
                        regions.append(2)
                    continue
                for j in range(columns):
                    if not upper and front<=i<rear and j>=cut: continue
                    a=start+i*(columns+1)+j; b=a+columns+1
                    if not upper:
                        name='nose' if rows[i]<=5.70001 and rows[i+1]>=4.49999 and j<columns*10//36 else 'main' if rows[i]<=-.59999 and rows[i+1]>=-2.05001 and columns*8//36<=j<columns*15//36 else None
                        if name:
                            bays.setdefault((name,side),[]).append((a,a+1,b+1,b))
                            continue
                    fs.append((a,a+1,b+1,b))
                    regions.append(0 if upper else 1 if rows[i+1]>=INTAKE_REAR and j>=cut else 2)
    band={}
    for side in [-1,1]:
        top=strips[(True,side)]; bottom=strips[(False,side)]
        for i in range(len(rows)):
            upper_edge=vs[top+i*(columns+1)+columns]
            lower_edge=vs[bottom+i*(columns+1)+columns]
            step=lower_edge[1]-upper_edge[1]
            bulge=0.0
            ring=[]
            for t in (.25,.5,.75):
                y=upper_edge[1]+step*t
                x=side*(abs(upper_edge[0])+bulge*math.sin(math.pi*t))
                index=len(vs); vs.append((x,y,upper_edge[2])); ring.append(index)
            band[(side,i)]=ring
        for i in range(len(rows)-1):
            a=top+i*(columns+1)+columns; b=bottom+i*(columns+1)+columns
            a_next=top+(i+1)*(columns+1)+columns; b_next=bottom+(i+1)*(columns+1)+columns
            rings0=[a,*band[(side,i)],b]; rings1=[a_next,*band[(side,i+1)],b_next]
            for k in range(4):
                fs.append((rings0[k],rings0[k+1],rings1[k+1],rings1[k]))
                regions.append(1 if rows[i+1]>=INTAKE_REAR else 2)
    # Section strips also support the non-planar aft shroud termination. A
    # single giant n-gon would fan across its centre extension and engine lobes.
    for i in [0,len(rows)-1]:
        for side in [-1,1]:
            top=strips[(True,side)]+i*(columns+1)
            bottom=strips[(False,side)]+i*(columns+1)
            for j in range(columns-1):
                fs.append((top+j,top+j+1,bottom+j+1,bottom+j));regions.append(7)
            ring=[top+columns-1,top+columns,*band[(side,i)],bottom+columns]
            for k in range(len(ring)-1):
                fs.append((bottom+columns-1,ring[k],ring[k+1]));regions.append(7)
    # Map the four sides of the removed rectangular patch to the four inlet edges.
    boundary=[]
    boundary += [(0,(j-cut)/(columns-cut),rows[front],j/columns) for j in range(cut,columns)]
    boundary += [(1,(i-front)/(rear-front),rows[i],1) for i in range(front,rear)]
    boundary += [(2,(columns-j)/(columns-cut),rows[rear],j/columns) for j in range(columns,cut,-1)]
    boundary += [(3,(rear-i)/(rear-front),rows[i],cut/columns) for i in range(rear,front,-1)]
    pv,pf,mouth=inlet_patch(boundary)
    for side in [-1,1]:
        offset=len(vs)
        vs.extend((side*x,y,z) for x,y,z in pv)
        fs.extend(tuple(offset+i for i in face) for face in pf)
        regions.extend([1]*len(pf))
    # Fair the *joined* cheek/cowl, including its old cut boundary. Doing this
    # before welding avoids a smooth patch ending against an unfared body row.
    # Upper silhouette and the entire inlet mouth remain exact constraints.
    points,inverse=np.unique(np.round(np.array(vs),9),axis=0,return_inverse=True)
    mirror=mirror_map(points)
    assert np.all(points[:,0]*points[mirror,0]<=0), 'Missing mirrored source vertex'
    edges=set()
    for f in fs:
        for a,b in zip(f,f[1:]+f[:1]):
            a,b=inverse[a],inverse[b]
            if a!=b: edges.add(tuple(sorted((a,b))))
    links=np.array(sorted(edges)); a,b=links[:,0],links[:,1]
    weights=1/np.maximum(.015,np.linalg.norm(points[a]-points[b],axis=1))
    total=np.bincount(np.r_[a,b],weights=np.r_[weights,weights],minlength=len(points))
    mask=np.array([smoothstep((z+4.4)/1.4)*smoothstep((6.50-z)/.60)*smoothstep((abs(x)-.24)/.22)
                   *(1-smoothstep((abs(x)-2.2)/.6)) for x,y,z in points])
    # Keep the thin leading/trailing edge in place. Relaxing points across the
    # swept trailing corner can fold neighbouring rows over one another.
    mask*=np.array([smootherstep((outer_width(z)-abs(x))/.45) for x,y,z in points])
    # These regular ventral rows already sample the authored surface. Uneven
    # relaxation across the swept wing would imprint the mesh spacing on it.
    mask*=np.array([1-smootherstep((2.9-z)/.85)*smootherstep((z+3.30)/.60)*
                    smootherstep((2.55-abs(x))/.25) for x,y,z in points])
    # Fair both the canopy shoulder and its aft transition. Pinning the high
    # shoulder while freeing only its lower edge left ribs behind the canopy.
    # Keep the silhouette, centreline and glazing rail constrained.
    upper_ids=np.unique(inverse[:2*len(rows)*(columns+1)])
    keep=np.array([2.0 < z < 6.45 and .25 < abs(x) < outer_width(z)-0.10
                   and -.35 < y < 1.5 for x,y,z in points])
    mask[upper_ids]=np.where(keep[upper_ids],mask[upper_ids],0)
    chine_ids=upper_ids[np.abs(np.abs(points[upper_ids,0])-np.array([outer_width(z) for z in points[upper_ids,2]]))<0.02]
    mouth_keys={tuple(np.round((side*x,y,z),9)) for side in [-1,1] for x,y,z in mouth}
    for i,p in enumerate(points):
        if tuple(p) in mouth_keys or total[i]==0: mask[i]=0
    # The glazing, frame and skin share this exact rail, including where it
    # passes through the relaxed forebody shoulder band.
    for side in (-1,1):
        start=strips[(True,side)]
        for row,z in enumerate(rows):
            if 3.85<=z<=6.64:mask[inverse[start+row*(columns+1)]]=0
    for _ in range(28):
        for step in [.48,-.50]:
            average=np.column_stack([np.bincount(np.r_[a,b],weights=np.r_[weights*points[b,j],weights*points[a,j]],minlength=len(points))/np.maximum(total,1e-12) for j in range(3)])
            points+=(average-points)*(step*mask[:,None])
    points=symmetrise(fair_forward_skin(points,inverse,fs,mask,chine_ids,tether=20.,legacy_collar=True),mirror)
    # Keep this joined solution: projecting the lip surroundings back onto
    # the old belly function recreated a rippled ring around the new opening.
    vs=[tuple(p) for p in points[inverse]]
    vs,fs,regions=refine_tail_skin(vs,fs,regions)
    vs,fs,regions=recesses(vs,fs,regions,surface)
    upper_vertices={j for face,region in zip(fs,regions) if region==0 for j in face}
    rim_fractions={index:1-2*t for ring in band.values() for index,t in zip(ring,(.25,.5,.75))}
    terminated=termination(vs, upper_vertices, outer_width,rim_fractions)
    vs=[p if i in upper_vertices else aft_outer_face(p,vs[i]) for i,p in enumerate(terminated)]
    vs,fs,regions=subtract_prism(vs,fs,regions,PLANFORM_NOTCH,5)
    vs,fs,regions=subtract_prism(vs,fs,regions,aileron_cutout(),5)
    vs=refine_cut_skin(vs,fs,regions,outer_width,lambda z:float(CHINE_HEIGHT(z)[0]),
                       [f for faces in bays.values() for f in faces])
    # Classify the finished surface, after the mouth and cut rims are faired.
    # Side artwork belongs on the outside cowl, not across the inner cheek.
    for i,face in enumerate(fs):
        if regions[i] == 1:
            center=np.mean([vs[j] for j in face],axis=0)
            if 2.70 < center[2] < 4.62 and abs(center[0]) < outer_width(center[2]) - 0.28:
                regions[i]=4
    cache=os.environ.get('J35A_FACET_CACHE')
    if cache:
        import json
        from pathlib import Path
        Path(cache).write_text(json.dumps({'inlet_corners':INLET_CORNERS.tolist(),'vertices':vs,'faces':fs,'regions':regions,
                              'bays':[[name,side,faces] for (name,side),faces in bays.items()]}))
    return finalize_body(mesh,vs,fs,regions,bays)


def finalize_body(mesh,vs,fs,regions,bays):
    BAY_HINGES.clear()
    from aircraft_facets import rebuild_facets
    from aircraft_cut_rims import separate_inlet_roof
    vs=separate_inlet_roof(vs,fs,regions,lambda z:float(CHINE_HEIGHT(z)[0]))
    vs,fs,regions,bays=rebuild_facets(vs,fs,regions,bays,surface,canopy_at,
                                     canopy_sill,outer_width,CHINE_HEIGHT)
    from aircraft_gear import recut_bays
    vs,fs,regions,bays=recut_bays(vs,fs,regions,bays)
    from aircraft_exterior_refine import refine_forebody_cheeks
    vs=refine_forebody_cheeks(vs,fs,regions,bays,CHINE_HEIGHT,BELLY_DEPTH)
    for i,face in enumerate(fs):
        if regions[i] in (1,4):
            center=np.mean([vs[j] for j in face],axis=0)
            regions[i]=4 if 2.70<center[2]<4.62 and abs(center[0])<outer_width(center[2])-.28 else 1
    body=mesh('fuselage_blended',vs,fs,'skin',True,weld=True,face_regions=regions)
    # Recessed closed wheel-well shells share the exact cut edges. The covers
    # export in the closed position and get their hinge animation from metadata.
    for (name,side),faces in bays.items():
        ids=sorted({i for f in faces for i in f}); remap={old:i for i,old in enumerate(ids)}
        rim=[vs[i] for i in ids]; nbay=len(rim)
        roof=[(x,min(.58 if name=='nose' else .43,surface(z,x,True)-.04),z) for x,y,z in rim]
        mapped=[tuple(remap[i] for i in f) for f in faces]
        shell=[tuple(nbay+i for i in f) for f in mapped]
        owners={}
        for f in mapped:
            for a,b in zip(f,f[1:]+f[:1]): owners.setdefault(tuple(sorted((a,b))),[]).append((a,b))
        for links in owners.values():
            if len(links)!=1: continue
            a,b=links[0]
            if name=='nose' and abs(rim[a][0])+abs(rim[b][0])<1e-8: continue
            shell.append((a,b,nbay+b,nbay+a))
        side_name='port' if side>0 else 'starboard'
        mesh('wheelwell_'+name+'_'+side_name,rim+roof,shell,'dark',False,weld=True)
        group='bay_cover_'+name+'_'+side_name
        mesh(group,rim,mapped,'skin_plain',True,weld=True)
        front_z=max(p[2] for p in rim); rear_z=min(p[2] for p in rim)
        hinge_a=max((p for p in rim if p[2]==front_z),key=lambda p:abs(p[0]))
        hinge_b=max((p for p in rim if p[2]==rear_z),key=lambda p:abs(p[0]))
        axis=np.array(hinge_b)-hinge_a;axis/=np.linalg.norm(axis)
        BAY_HINGES[group]=[float(v) for v in (*hinge_a,*axis,-side*1.43)]
    build_inlets(mesh,vs,fs,INLET_CORNERS)
    return body
