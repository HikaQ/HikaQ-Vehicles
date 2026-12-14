"""Shared visual layout, fitted to several 2024 J-35A photographs.

These are authored game coordinates, not claimed airframe measurements. Wing
trials preserve the nose and cockpit; the integrated version also corrects the
tail/nozzle ordering. All wing attachments use the same planform transform.
"""
import os
import math

VARIANT = os.environ.get('J35A_LAYOUT', 'integrated')
TRIALS = {'baseline': (0., 0.), 'moderate': (.55, 1.55), 'balanced': (.65, 2.05), 'integrated': (.65, 1.50)}
ROOT_SHIFT, TIP_SHIFT = TRIALS[VARIANT]
NOZZLE_FORWARD = .89

# Game-model seam shared by the fixed aft flank and the moving tail. Both
# sides use the same section. These are visual fitting coordinates.
TAIL_ROOT_X = 1.88
TAIL_ROOT_Y = .035
TAIL_ROOT_FRONT = -5.30
TAIL_ROOT_BACK = -8.43
TAIL_PIVOT_Z = -6.384

def transition(value):
    t = max(0., min(1., value))
    return t*t*t*(t*(t*6-15)+10)

def root_section_half_height(z):
    chord = max(0., min(1., (TAIL_ROOT_FRONT-z)/(TAIL_ROOT_FRONT-TAIL_ROOT_BACK)))
    return .023 + .077 * math.sin(math.pi*chord)**.8 * (1-.24*chord)

def aft_z(z):
    t=max(0.,min(1.,(-z-3.15)/(7.25-3.15)))
    return z+NOZZLE_FORWARD*t*t*(3-2*t)

NOZZLE_EXIT_Z=aft_z(-8.30)
ORIGINAL_WING = [(1.15,2.90),(1.65,2.65),(6.10,-1.65),(6.30,-2.30),
                 (5.95,-2.36),(2.39,-2.47),(1.65,-3.05)]

WING = [(1.85,1.45),(1.98,.40),(6.13,-2.90),(6.13,-3.67),
        (5.40,-4.20),(2.00,-4.95),(1.85,-5.05)]

def _span_bounds(poly, x):
    hits=[]
    for (a,b),(c,d) in zip(poly,poly[1:]+poly[:1]):
        if min(a,c)<=abs(x)<=max(a,c) and abs(c-a)>1e-9:
            hits.append(b+(d-b)*(abs(x)-a)/(c-a))
    return (max(hits), min(hits)) if hits else None

def wing_trailing_z(x):
    """Trailing edge z at a span station in the final planform."""
    bounds=_span_bounds(WING, x)
    return bounds[1] if bounds else WING[-1][1]

def wing_z(x, z):
    old=_span_bounds(ORIGINAL_WING, x)
    new=_span_bounds(WING, x)
    if old and new:
        chord=max(0.,min(1.,(old[0]-z)/max(.001,old[0]-old[1])))
        return new[0]+(new[1]-new[0])*chord
    t=max(0.,min(1.,(abs(x)-1.65)/(5.82-1.65)))
    return z-(ROOT_SHIFT+(TIP_SHIFT-ROOT_SHIFT)*t)

# Moving panels are cut OUT OF the full planform, rather than appended aft.
AILERON_INNER, AILERON_OUTER = 2.25, 5.37
AILERON_CHORD = .62
AILERON_GAP = .018
def _aileron_edge(x, inset):
    return wing_trailing_z(x) + AILERON_CHORD - inset
AILERON = [(AILERON_INNER,0,_aileron_edge(AILERON_INNER,AILERON_GAP)),
           (AILERON_OUTER,0,_aileron_edge(AILERON_OUTER,AILERON_GAP)),
           (AILERON_OUTER,0,wing_trailing_z(AILERON_OUTER)),
           (AILERON_INNER,0,wing_trailing_z(AILERON_INNER))]

def aileron_cutout():
    a,b=AILERON_INNER-AILERON_GAP,AILERON_OUTER+AILERON_GAP
    return [(a,_aileron_edge(a,0)),(b,_aileron_edge(b,0)),
            (b,wing_trailing_z(b)-.15),(a,wing_trailing_z(a)-.15)]

def wing_point(p, side=1):
    x,y,z = p
    return (side*x,y,wing_z(x,z))

def aileron_hinge(side):
    a=(side*AILERON[0][0],AILERON[0][1],AILERON[0][2])
    b=(side*AILERON[1][0],AILERON[1][1],AILERON[1][2])
    axis=[b[i]-a[i] for i in range(3)]; length=math.sqrt(sum(v*v for v in axis))
    return [*a,*(v/length for v in axis),-.24]
