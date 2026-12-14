"""Constrained topology cleanup; reference edges and vertex positions stay fixed."""
import math
import numpy as np


def planar_patch(boundary, spacing=.045):
    """Fill one convex plane with local triangles and an exact sampled border.

    The existing skin may contribute unevenly spaced boundary vertices. They
    must all survive; dropping them would leave T-junctions at the inlet lip.
    Interior samples limit the reach of those short edges instead of connecting
    every one to a remote corner or a common central pole.
    """
    from mathutils import Vector
    from mathutils.geometry import delaunay_2d_cdt
    border=np.asarray(boundary,dtype=float)
    origin=border.mean(axis=0)
    _,_,axes=np.linalg.svd(border-origin,full_matrices=False)
    frame=axes[:2];xy=(border-origin)@frame.T
    winding=np.sum(xy[:,0]*np.roll(xy[:,1],-1)-xy[:,1]*np.roll(xy[:,0],-1))
    edges=np.roll(xy,-1,axis=0)-xy
    length=np.linalg.norm(edges,axis=1)
    assert np.min(length)>1e-6,'Repeated planar patch boundary vertex'
    sign=1 if winding>0 else -1
    def clearance(p):
        delta=p-xy
        return np.min(sign*(edges[:,0]*delta[:,1]-edges[:,1]*delta[:,0])/length)
    points=[tuple(p) for p in xy]
    # A staggered grid avoids the long straight diagonal fans of a centre fill.
    for row,y in enumerate(np.arange(xy[:,1].min()+spacing*.5,xy[:,1].max(),spacing*math.sqrt(3)/2)):
        for x in np.arange(xy[:,0].min()+spacing*(.5+.5*(row%2)),xy[:,0].max(),spacing):
            if clearance((x,y))>spacing*.30:points.append((x,y))
    constraints=[(i,(i+1)%len(border)) for i in range(len(border))]
    verts,_,faces,original,_,_=delaunay_2d_cdt([Vector(p) for p in points],constraints,[],0,1e-8)
    uv=np.asarray(verts)
    result=origin+uv@frame
    # Restore all shared 3D coordinates after float32 chart triangulation.
    for i,ids in enumerate(original):
        source=next((j for j in ids if j<len(border)),None)
        if source is not None:result[i]=border[source]
    assert all(any(j in ids for ids in original) for j in range(len(border))),'Lost seam sample'
    # The unconstrained convex hull can include float32 slivers just outside
    # a sampled straight border. Keep strictly interior triangles; restoring
    # the exact border would collapse those exterior slivers to zero area.
    faces=[tuple(f) for f in faces if clearance(uv[list(f)].mean(axis=0))>1e-6]
    return [tuple(p) for p in result],faces


def optimize_skin_edges(bm,region,bay,facet_id):
    """Improve diagonals only within almost coplanar smooth triangle patches.

    No vertex is collapsed, moved or introduced. Material boundaries, wheel
    bays, openings, reference facets and real folds are excluded. The strict
    plane-distance test also prevents a new diagonal from cutting a corner
    across a curved panel even when its two face normals are close.
    """
    import bmesh
    from mathutils.bvhtree import BVHTree
    bm.normal_update();bm.verts.index_update()
    positions=[tuple(v.co) for v in bm.verts]
    selected={f for f in bm.faces if len(f.verts)==3 and not f[bay]
              and f[region] in (0,1,2,4)
              and all(0<=v.co.x<2.7 and -7.7<v.co.z<7.2 for v in f.verts)
              and facet_id([tuple(v.co) for v in f.verts])==0}
    edges=[]
    for edge in bm.edges:
        pair=list(edge.link_faces)
        if len(pair)!=2 or any(f not in selected for f in pair):continue
        a,b=pair
        if a[region]!=b[region] or edge.calc_face_angle(0)>math.radians(3):continue
        distance=max(abs((v.co-a.verts[0].co).dot(a.normal)) for v in b.verts)
        distance=max(distance,max(abs((v.co-b.verts[0].co).dot(b.normal)) for v in a.verts))
        if distance<.0001:edges.append(edge)
    original=BVHTree.FromPolygons(positions,[tuple(v.index for v in f.verts) for f in bm.faces])
    result=bmesh.ops.beautify_fill(bm,faces=list(selected),edges=edges,method='ANGLE') if edges else {'geom':[]}
    changed=[f for f in result['geom'] if isinstance(f,bmesh.types.BMFace)]
    assert positions==[tuple(v.co) for v in bm.verts],'Topology cleanup moved a reference vertex'
    maximum=0.
    for f in changed:
        probes=[f.calc_center_median()]+[(e.verts[0].co+e.verts[1].co)*.5 for e in f.edges]
        for p in probes:
            hit=original.find_nearest(p)
            assert hit[0] is not None
            maximum=max(maximum,hit[3])
    assert maximum<.001,('Diagonal cleanup changed the skin envelope',maximum)
    bm.normal_update()
    print('SKIN TOPOLOGY:',len(edges),'eligible edges;',len(changed),'reoriented faces; maximum sampled shift',maximum,flush=True)
