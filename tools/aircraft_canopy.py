"""Glass crown, lower rail and slanted rear trim fitted to the supplied drawing.

The filming.85 nose ahead of the windshield, planform and cockpit hinge stay
fixed. Only the existing upper shoulder beside the aperture follows the rail.
"""
import math
import numpy as np
from aircraft_surfaces import CANOPY, Profile, canopy_sill, smootherstep, outer_width, forebody_edge

# Same leading point as filming.85. Keep the front rise straight, then join
# shoulder, crown and rear descent with continuous first and second derivatives.
# Coefficients are a fair cubic fit to the supplied drawing's upper glass edge,
# registered by full airframe length and nose position (not local glass scaling).
# The lower glass rails are intentionally independent of this upper-edge fit.
FRONT_Z=6.64
FRONT_HEIGHT=.65
RAMP_END_Z=5.65
RAMP_SLOPE=.482719773121156
# (start z, end z, cubic, quadratic, linear, constant), t = start z - z.
ROOF_SEGMENTS=(
    (5.65,5.38,-1.032975060978003,0.,.482719773121156,1.127892575389944),
    (5.38,5.10,.921855476267541,-.836709799392176,.256808127285270,1.237894866007427),
    (5.10,4.76,-.045864164431707,-.062351199327441,.005071047643777,1.264439664789980),
    (4.76,4.34,.127171460349839,-.109132647047782,-.053233460123799,1.257153377227789),
    (4.34,4.02,-.221148119964253,.051103392993015,-.077605746826801,1.224966204190963),
    (4.02,3.85,1.164673630945726,-.161198802172668,-.112836277764290,1.198118771053883),
)


def glazing_roof(z):
    if z>=RAMP_END_Z:
        return FRONT_HEIGHT+(FRONT_Z-z)*RAMP_SLOPE
    for start,end,a,b,c,d in ROOF_SEGMENTS:
        if z>=end:
            t=start-z
            return ((a*t+b)*t+c)*t+d
    return 1.18


RAIL_SLOPE=(.758-.590)/(5.30-4.26)
RAIL_POINTS=((6.64,.65),(6.31,.558),(5.30,.590),
             (4.28,.590+(5.30-4.28)*RAIL_SLOPE))
_BACK_LENGTH=4.28-3.85
_BACK_DELTA=RAIL_POINTS[-1][1]-canopy_sill(4.28)
_D=.0001
_BACK_FIRST=_BACK_LENGTH*(RAIL_SLOPE+(canopy_sill(4.28+_D)-canopy_sill(4.28-_D))/(2*_D))
_BACK_SECOND=-_BACK_LENGTH**2*(canopy_sill(4.28+_D)-2*canopy_sill(4.28)+canopy_sill(4.28-_D))/_D**2


def glazing_sill(z):
    """Low forward rail, then an orderly rising aft rail; rounded line joins."""
    old=canopy_sill(z)
    if not 3.85<z<6.64:return old
    if z<4.28:
        # The oblique glass termination is cut by rear_join, not by raising
        # the entire aperture rail to that line. Keep the painted rear frame
        # on the existing spine with a small C2 fade back to its old support.
        t=(4.28-z)/_BACK_LENGTH
        h0=1-10*t**3+15*t**4-6*t**5
        h1=t-6*t**3+8*t**4-3*t**5
        h2=.5*(t*t-3*t**3+3*t**4-t**5)
        return old+_BACK_DELTA*h0+_BACK_FIRST*h1+_BACK_SECOND*h2
    a=[-p[0] for p in RAIL_POINTS];h=[p[1] for p in RAIL_POINTS]
    slopes=[(y1-y0)/(x1-x0) for x0,x1,y0,y1 in zip(a,a[1:],h,h[1:])]
    u=-z;value=h[0]+slopes[0]*(u-a[0]);radius=.025
    for i in range(1,len(a)-1):
        d=u-a[i]
        if d<=-radius:hinge=0.
        elif d>=radius:hinge=d
        else:
            t=(d+radius)/(2*radius)
            hinge=2*radius*(t**6-3*t**5+2.5*t**4)
        value+=(slopes[i]-slopes[i-1])*hinge
    # Preserve the old windshield/nose junction, including its incoming tangent.
    weight=smootherstep((6.64-z)/.20)*smootherstep((z-3.85)/.10)
    return old+(value-old)*weight


GLAZING_WIDTH=Profile([(6.64,0),(6.50,.180),(6.35,.365),(6.20,.423),
    (5.95,.465),(5.50,.542),(5.10,.559),(4.70,.542),(4.35,.510),
    (4.20,.510),(4.00,.250),(3.85,0)])


def glazing_width(z):
    """Glass inside the original aperture; the narrow painted rim is separate."""
    outer=float(CANOPY(z)[0])
    weight=smootherstep((z-4.28)/.30)*smootherstep((6.64-z)/.15)
    return outer+(min(outer,float(GLAZING_WIDTH(z)[0]))-outer)*weight


def glazing_height(z,x):
    width=glazing_width(z)
    sill=glazing_sill(z)
    if width<=0 or abs(x)>=width:return sill
    # One rounded crown with progressively steeper sides. The polynomial is
    # concave throughout, so it cannot create inflected shelves at the sill.
    # Fade to the existing front tip and rear cut; side roof/sill stay fixed.
    r=abs(x)/width
    power=.62+.20*smootherstep((z-5.45)/.70)
    old=max(0,1-r*r)**power
    section=1-.50*r*r-.50*r**4
    weight=smootherstep((z-4.28)/.40)*smootherstep((6.50-z)/.65)
    return float(sill+max(0,glazing_roof(z)-sill)*(old+(section-old)*weight))


def rear_join(t):
    """One straight rear cut in side projection, not a vertical cross-section."""
    front,back=4.28,3.99
    low,high=glazing_sill(front),glazing_roof(back)
    if abs(math.sin(t))<1e-9:return front
    if abs(math.cos(t))<1e-9:return back
    def f(z):
        x=glazing_width(z)*math.cos(t)
        line=low+(front-z)*(high-low)/(front-back)
        return glazing_height(z,x)-line
    lo,hi=back,front
    for _ in range(40):
        mid=(lo+hi)*.5
        if f(mid)>0:hi=mid
        else:lo=mid
    return (lo+hi)*.5


def triangulate_glazing(vertices,quads):
    """Split the glass height field without folding a concave projected cell.

    The swept front/rear boundaries produce a few concave cells in plan view.
    A 3-D beauty split can put a small triangle outside those cells. Choose
    only diagonals that retain the upward, non-overlapping x/z chart.
    """
    points=np.asarray(vertices,dtype=float);faces=[]
    for q in quads:
        choices=[]
        for indices in (((0,1,2),(0,2,3)),((0,1,3),(1,2,3))):
            triangles=[tuple(q[k] for k in t) for t in indices]
            crosses=[np.cross(points[b]-points[a],points[c]-points[a]) for a,b,c in triangles]
            if any(n[1]>1e-10 for n in crosses):continue
            quality=[]
            for (a,b,c),n in zip(triangles,crosses):
                den=sum(float(np.dot(points[u]-points[v],points[u]-points[v])) for u,v in ((a,b),(b,c),(c,a)))
                quality.append(float(np.linalg.norm(n))/max(den,1e-30))
            choices.append((min(quality),triangles,crosses))
        assert choices,'Folded glass chart cell'
        _,triangles,crosses=max(choices,key=lambda item:item[0])
        # The input grid runs clockwise from above. Reverse it explicitly;
        # collapsed cells at the nose point do not produce exported faces.
        faces.extend(tuple(reversed(t)) for t,n in zip(triangles,crosses) if np.linalg.norm(n)>1e-12)
    return faces


def fit_canopy_aperture(body):
    """Transport only the upper rail shoulder; the nose is an exact fixed set."""
    from mathutils import Vector
    me=body.data
    old=np.array([v.co[:] for v in me.vertices]);new=old.copy()
    normals=np.array([n.vector[:] for n in me.corner_normals])
    regions=me.attributes['skin_region'].data
    upper={i for f in me.polygons if regions[f.index].value==0 for i in f.vertices}
    other={i for f in me.polygons if regions[f.index].value!=0 for i in f.vertices}
    def mapped(p):
        x,bz,y=p;z=-bz
        if not 3.85<z<6.64:return np.array(p)
        width=float(CANOPY(z)[0]);edge=min(outer_width(z),forebody_edge(z))-.012
        if abs(x)>=edge:return np.array(p)
        weight=smootherstep((edge-abs(x))/max(1e-6,edge-width))
        delta=glazing_sill(z)-canopy_sill(z)
        return np.array((x,bz,y+delta*weight))
    selected={i for i in upper-other if 3.85<-old[i,1]<6.64}
    jac={};eps=1e-5
    for i in selected:
        p=old[i];new[i]=mapped(p)
        if np.linalg.norm(new[i]-p)<1e-10:continue
        cols=[]
        for axis in (0,1):
            d=np.zeros(3);d[axis]=eps
            cols.append((mapped(p+d)-mapped(p-d))/(2*eps))
        cols.append(np.array((0.,0.,1.)))
        j=np.column_stack(cols);assert abs(np.linalg.det(j)-1)<1e-8
        jac[i]=np.linalg.inv(j).T
    for f in me.polygons:
        if regions[f.index].value!=0:continue
        for li in f.loop_indices:
            vi=me.loops[li].vertex_index
            if vi in jac:
                n=jac[vi]@normals[li];normals[li]=n/np.linalg.norm(n)
    for v,p in zip(me.vertices,new):v.co=Vector(p)
    me.update();me.normals_split_custom_set(normals)
    nose=-old[:,1]>=6.64
    assert np.array_equal(old[nose],new[nose]),'Nose changed'
    assert np.array_equal(old[:,:2],new[:,:2]),'Planform changed'
    moved=np.linalg.norm(new-old,axis=1)
    report=dict(revision='lower-rail-slanted-rear-v89',nose_baseline='filming.85',
                nose_skin_deformation=False,aperture_deformation=True,
                scope='upper cockpit shoulder only, behind the unchanged windshield nose junction',
                changed_vertices=int(np.count_nonzero(moved>1e-7)),maximum_shift=float(moved.max()),
                local_z_interval=[3.85,6.64],upper_skin_only=True,topology_unchanged=True,planform_unchanged=True)
    print('CANOPY RAIL FIT:',report,flush=True)
    return report
