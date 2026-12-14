"""Local photo-constrained exterior fits; retain design edges and cut rims.

The displacement is a visual fit, not a measured DSI section. One continuous
field acts on the existing connected skin, with no added fairing or plate.
"""
from collections import Counter
import math


def ease(t):
    t=max(0.,min(1.,t))
    return t*t*t*(t*(6*t-15)+10)


def refine_forebody_cheeks(vertices,faces,regions,bays,chine_height,belly_depth):
    lower={i for f,r in zip(faces,regions) if r in (1,4) for i in f}
    fixed={i for f,r in zip(faces,regions) if r not in (1,4) for i in f}
    fixed.update(i for group in bays.values() for f in group for i in f)
    edges=Counter(tuple(sorted((a,b))) for f in faces for a,b in zip(f,f[1:]+f[:1]))
    fixed.update(i for edge,count in edges.items() if count!=2 for i in edge)
    result=list(vertices);count=0;maximum=0.
    for i in lower-fixed:
        x,y,z=vertices[i]
        if not 3.70<z<6.25:continue
        top=float(chine_height(z)[0]);depth=float(belly_depth(z)[0])
        t=max(0.,min(1.,(top-y)/(top+depth)))
        # The visible bump sits under the upper chine, not at belly mid-height.
        # Zero value and derivative at both ends preserve the adjoining folds.
        section=(729/16)*t*t*(1-t)**4
        weight=ease((6.25-z)/.90)*ease((z-3.70)/.80)*ease((abs(x)-.30)/.28)
        amount=.090*section*weight
        if amount<1e-9:continue
        result[i]=(x+math.copysign(amount,x),y-.20*amount,z)
        count+=1;maximum=max(maximum,amount)
    print('FOREBODY CHEEK VOLUME:',count,'vertices; max lateral shift',maximum,flush=True)
    return result


def refine_aft_junctions(body):
    """Fit the existing aft skin to the petal roots and fair the wing saddle.

    No overlaid cuff is added. The skin retains its topology, planform, tail
    root seating edge and lower reference facets. These are visual-fit curves,
    not measured J-35A dimensions.
    """
    import numpy as np
    from mathutils import Vector
    from mathutils.bvhtree import BVHTree
    from mathutils.kdtree import KDTree
    from aircraft_reference import ENGINE_CENTER_X
    me=body.data;me.calc_loop_triangles()
    p=np.array([(v.co.x,v.co.z,-v.co.y) for v in me.vertices])
    triangles=[tuple(t.vertices) for t in me.loop_triangles]
    tree=BVHTree.FromPolygons([v.co.copy() for v in me.vertices],triangles,all_triangles=True)
    region=me.attributes['skin_region'].data
    facet=me.attributes['skin_facet'].data
    upper={i for f in me.polygons if region[f.index].value==0 for i in f.vertices}
    outer_skin={i for f in me.polygons if region[f.index].value in (0,1,2,4) for i in f.vertices}
    protected={i for f in me.polygons if facet[f.index].value or region[f.index].value in (3,5)
               for i in f.vertices}
    # The terminal cap deforms with its skin so this cannot open a new crack.
    # Tail-root attachment, cockpit and control cut boundaries remain fixed.
    result=p.copy();collar_changes=[];saddle_changes=[]
    def ease(t):
        t=max(0.,min(1.,t));return t*t*t*(t*(6*t-15)+10)
    def top(x,z):
        hit=tree.ray_cast(Vector((x,-z,3)),Vector((0,0,-1)))[0]
        return None if hit is None else hit.z
    def bridge(x,z):
        front,rear=-4.35,-6.15
        a,b=top(x,front),top(x,rear)
        if a is None or b is None:return None
        t=(front-z)/(front-rear)
        # Endpoint slopes come from the surrounding skin, with monotone
        # limiting so the bridge itself cannot introduce an extra hump.
        aa,bb=top(x,front+.10),top(x,rear-.10)
        sec=(b-a)/(front-rear)
        m0=(a-aa)/.10 if aa is not None else sec
        m1=(bb-b)/.10 if bb is not None else sec
        if abs(sec)<1e-8:m0=m1=0.
        else:
            m0=math.copysign(min(abs(m0),3*abs(sec)),sec) if m0*sec>0 else 0.
            m1=math.copysign(min(abs(m1),3*abs(sec)),sec) if m1*sec>0 else 0.
        h=front-rear
        return (2*t**3-3*t*t+1)*a+(t**3-2*t*t+t)*h*m0+(-2*t**3+3*t*t)*b+(t**3-t*t)*h*m1
    for i,(x,y,z) in enumerate(p):
        if i in protected:continue
        ax=abs(x)
        if i in upper and 1.08<ax<1.86 and -6.15<z<-4.35:
            target=bridge(x,z)
            if target is not None:
                weight=ease((ax-1.08)/.25)*ease((1.86-ax)/.22)
                weight*=ease((-z-4.35)/.45)*ease((z+6.15)/.40)
                # Only remove the inward pinch, leaving convex skin intact.
                delta=max(0.,target-y)*weight
                result[i,1]+=delta
                if delta>1e-7:saddle_changes.append(delta)
        # Carry the painted nacelle over the fixed petal root. The taper
        # follows each engine's own axis; outside it, the original flank and
        # the narrow connection to the horizontal tail remain unchanged.
        if i in outer_skin and -6.62<z<-5.05 and ax>.16 and ax<1.34:
            dx=abs(ax-ENGINE_CENTER_X);radius=.592+.018*(z+6.50)
            if dx<radius:
                target=math.sqrt(max(0.,radius*radius-dx*dx))
                weight=ease((-z-5.05)/.90)*ease((z+6.62)/.08)
                weight*=ease((ax-.16)/.04)*ease((1.34-ax)/.04)
                # Smooth positive envelope, with a finite-radius join. It
                # never lowers the existing body or shrinks the belly floor.
                h=abs(result[i,1]);k=.028;d=max(0.,k-abs(h-target))/k
                joined=max(h,target)+d*d*k/4
                delta=(joined-h)*weight*ease(abs(y)/.12)
                result[i,1]+=math.copysign(delta,y)
                if delta>1e-7:collar_changes.append(delta)
    # Ray samples on opposite triangulations can differ slightly. Apply the
    # same displacement to existing mirrored twins instead of amplifying that
    # sampling error into asymmetric skin. Unchanged reference points stay put.
    twins=KDTree(len(p))
    for i,co in enumerate(p):twins.insert(Vector(co),i)
    twins.balance()
    for i,co in enumerate(p):
        if co[0]<=0:continue
        _,j,distance=twins.find(Vector((-co[0],co[1],co[2])))
        if distance>=1e-5:continue
        delta=.5*((result[i,1]-p[i,1])+(result[j,1]-p[j,1]))
        if i in protected or j in protected:delta=0.
        result[i,1]=p[i,1]+delta;result[j,1]=p[j,1]+delta
    for v,y in zip(me.vertices,result[:,1]):v.co.z=float(y)
    assert max(collar_changes,default=0.)<.13,'Excessive fixed-cowl change'
    me.update()
    report=dict(collar_vertices=len(collar_changes),collar_max_shift=max(collar_changes,default=0.),
                saddle_vertices=len(saddle_changes),saddle_max_shift=max(saddle_changes,default=0.),
                planform_unchanged=bool(np.array_equal(p[:,[0,2]],result[:,[0,2]])))
    print('AFT JUNCTION FIT:',report,flush=True)
    return report
