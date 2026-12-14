"""Wheel bays and articulated drag braces for the longitudinal gear animation.

These are game-model clearances, not reverse-engineered aircraft measurements.
Keep hinge/linkage coordinates aligned with LandingGearPose (validated by QA).
"""
import math
import numpy as np


def brace_points(nose,side):
    a=np.array((0,-.32,4.70) if nose else (side*1.15,-.35,-.90))
    b=np.array((0,-1.70,5.25) if nose else (side*1.15,-1.56,-1.25))
    length=.80 if nose else .70
    dy,dz=(b-a)[1:];d=math.hypot(dy,dz)
    h=math.sqrt(length*length-d*d/4)
    sign=-1 if nose else 1
    return [a,(a+b)/2+sign*np.array((0,dz/d*h,-dy/d*h)),b]


def build_brace(tube,nose,side):
    points=brace_points(nose,side)
    name='nose' if nose else ('port' if side>0 else 'starboard')
    for i,part in enumerate(('upper','lower')):
        tube('gear_brace_'+name+'_'+part,points[i],points[i+1],.035 if nose else .04,'gear_paint',12)


def build_torque(tube,nose,side):
    x=0 if nose else side*1.15;z=5.25 if nose else -1.21
    a=np.array((x,-1.20 if nose else -1.18,z-.1 if nose else z));b=np.array((x,-1.74 if nose else -1.63,z))
    length=.30 if nose else .27;d=np.linalg.norm(b-a)
    dy,dz=(b-a)[1:];sign=-1 if nose else 1
    points=[a,(a+b)/2+sign*np.array((0,dz/d,-dy/d))*math.sqrt(length*length-d*d/4),b]
    name='nose' if nose else ('port' if side>0 else 'starboard')
    for i,part in enumerate(('upper','lower')):
        tube('gear_torque_'+name+'_'+part,points[i],points[i+1],.022 if nose else .029,'gear_paint',10)


def recut_bays(vertices,faces,regions,bays):
    """Close the old cutouts and cut longer bays without moving the outer skin.

    Bisect the shared mesh, so bay covers and skin use the same edge vertices.
    Only lower faces inside each local bay neighbourhood are split.
    """
    import bmesh
    bm=bmesh.new()
    vv=[bm.verts.new(p) for p in vertices]
    reg=bm.faces.layers.int.new('skin_region')
    for f,r in zip(faces,regions):
        face=bm.faces.new([vv[i] for i in f]);face[reg]=r
    for ff in bays.values():
        for f in ff:
            face=bm.faces.new([vv[i] for i in f]);face[reg]=2
    bmesh.ops.remove_doubles(bm,verts=list(bm.verts),dist=1e-7)
    # Main-wheel bay follows the side facet, rather than moving into the
    # central belly. Nose wheel remains on the centreline and folds forward.
    specs=[('nose',0,.19,4.48,6.70),('main',.94,1.80,-1.70,.50)]
    for name,inner,outer,rear,front in specs:
        for side in (-1,1):
            for axis,value in ((0,side*inner),(0,side*outer),(2,rear),(2,front)):
                local=[f for f in bm.faces if f[reg]==2 and
                       any(side*v.co.x>=inner-.1 and side*v.co.x<=outer+.1 and rear-.1<=v.co.z<=front+.1 for v in f.verts)]
                edges={e for f in local for e in f.edges}; verts={v for f in local for v in f.verts}
                p=[0.,0.,0.];n=[0.,0.,0.];p[axis]=value;n[axis]=1
                bmesh.ops.bisect_plane(bm,geom=[*verts,*edges,*local],dist=1e-8,
                                      plane_co=p,plane_no=n,clear_inner=False,clear_outer=False)
    bm.verts.index_update();bm.faces.index_update()
    vs=[tuple(v.co) for v in bm.verts];fs=[];rr=[];new_bays={}
    for f in bm.faces:
        ids=tuple(v.index for v in f.verts);p=f.calc_center_median();found=None
        if f[reg]==2:
            for name,inner,outer,rear,front in specs:
                if inner-1e-7<abs(p.x)<outer+1e-7 and rear-1e-7<p.z<front+1e-7:
                    found=(name,1 if p.x>0 else -1);break
        if found:new_bays.setdefault(found,[]).append(ids)
        else:fs.append(ids);rr.append(f[reg])
    bm.free()
    return vs,fs,rr,new_bays
