"""Fair the final cut skin, preserving the reference outline and all openings."""
import numpy as np
from collections import Counter
from aircraft_fairing import fair_forward_skin, mirror_map, symmetrise
from aircraft_reference import PLANFORM_NOTCH
from aircraft_cut_rims import straighten_rims, support_upper_rim


def refine_cut_skin(vertices, faces, regions, outer_width, edge_height, bay_faces=()):
    points, inverse=np.unique(np.round(vertices,9),axis=0,return_inverse=True)
    from mathutils.kdtree import KDTree
    kd=KDTree(len(points))
    for i,p in enumerate(points):kd.insert(p,i)
    kd.balance()
    canonical=np.arange(len(points))
    for i,p in enumerate(points):
        near=[j for _,j,_ in kd.find_range(p,1e-5)]
        canonical[i]=min(near)
    for _ in range(8):canonical=canonical[canonical]
    retained,new_inverse=np.unique(canonical,return_inverse=True)
    points=points[retained];inverse=new_inverse[inverse]
    metric=points.copy()
    twins=mirror_map(points,tolerance=6)
    assert not np.any((twins==np.arange(len(points)))&(np.abs(points[:,0])>1e-9)), 'Unpaired cut-skin vertex'
    # The enlarged inlet now reaches the outer cowl edge. Its four straight
    # boundary lines are not part of the thin strake wall and must not be
    # compressed together with that wall's thickness near the tip.
    counts=Counter(tuple(sorted((int(inverse[a]),int(inverse[b])))) for f in faces
                   for a,b in zip(f,f[1:]+f[:1]) if inverse[a]!=inverse[b])
    opening={i for edge,n in counts.items() if n==1 for i in edge
             if abs(points[i,0])>.2 and 2.5<points[i,2]<4.5 and points[i,1]<.5}
    points=straighten_rims(metric,inverse,faces,regions,edge_height,opening)
    upper=set(inverse[j] for f,r in zip(faces,regions) if r==0 for j in f)
    tip=np.array(PLANFORM_NOTCH[2])
    # Free the complete patch across its former grid/chart seam. Exact mouth,
    # and canopy boundary loops are constrained by the solver. Closed bay faces
    # participate too, so their moving covers follow the same final surface.
    mask=np.array([float(-3.1<z<7.70 and .18<abs(x)<2.75) for x,y,z in points])
    # Keep the thin swept corner as one coherent section, including its edge
    # band. Freeing that band independently lets the two skins cross at the tip.
    for i,(x,y,z) in enumerate(metric):
        if np.linalg.norm(np.array([abs(x),z])-tip)<.065:mask[i]=0
        # The mouth now reaches the thin outer lip. Its adjacent outside skin
        # must keep the authored support, not relax across the open edge.
        if 3.15<z<3.95 and outer_width(z)-abs(x)<.10:mask[i]=0
    for i in upper:
        x,y,z=points[i]
        if not(2.0<z<7.65 and .18<abs(x)):mask[i]=0
    chine=[i for i in upper if abs(abs(points[i,0])-outer_width(points[i,2]))<1e-6]
    smooth_faces=[f for f,r in zip(faces,regions) if r not in (3,5)]+list(bay_faces)
    result=fair_forward_skin(points,inverse,smooth_faces,mask,chine,metric_points=metric,
                             longitudinal_bounds=(-3.1,7.70))
    # Fair the cheek in a regular oblique chart metric. The former
    # intrinsic metric carried the old inlet patch's folded corner tangents
    # into the solution, even where its positional residual was tiny.
    lower_faces=[f for f,r in zip(faces,regions) if r in (1,2,4,7)]+list(bay_faces)
    chart=np.column_stack((result[:,0],result[:,1]+.70*result[:,2],.10*result[:,2]))
    cheek=np.array([float(4.50<z<6.45 and .23<abs(x)<1.80) for x,y,z in result])
    cheek[list(upper)]=0
    result=fair_forward_skin(result,inverse,lower_faces,cheek,[],metric_points=chart,tether=2.,
                             longitudinal_bounds=(4.50,6.45),relaxation=.75,triangulate_polygons=True)
    # The post-warp lower tail was outside all previous fairing masks. Resolve
    # its longitudinal ripples while fixing the upper tail-root attachment and
    # the terminal collar in front of the nozzle.
    tail=np.array([float(-6.36<z<-3.0 and .24<abs(x)<2.2 and y<.10) for x,y,z in points])
    tail[list(upper)]=0
    result=fair_forward_skin(result,inverse,smooth_faces,tail,chine,metric_points=metric,tether=5.,
                             longitudinal_bounds=(-6.36,-3.0))
    # Use the final planform as the metric on the aft outside skin. The old
    # warped 3D metric retained a short inward fold ahead of the exhaust collar.
    # A planar chart fairs only height, preserving the calibrated straight rim.
    lower_skin=[f for f,r in zip(faces,regions) if r in (1,2,4)]
    collar=np.array([float(-7.70<z<-4.70 and .92<abs(x)<1.80 and y<.10)
                     for x,y,z in result])
    chart=np.column_stack((result[:,0],np.zeros(len(result)),result[:,2]))
    collar_result=fair_forward_skin(result,inverse,lower_skin,collar,[],metric_points=chart,
        tether=30.,longitudinal_bounds=(-7.70,-4.70),triangulate_polygons=True)
    assert np.max(abs(collar_result[:,[0,2]]-result[:,[0,2]]))<1e-5, 'Aft planform drift'
    result[:,1]=collar_result[:,1]
    result=support_upper_rim(result,inverse,faces,regions)
    result=symmetrise(result,twins)
    return [tuple(p) for p in result[inverse]]


def shade_closed_bays(body, covers):
    """Match the actual final skin normal across movable closed bay panels."""
    from mathutils import Vector
    objects=[body,*covers]
    key=lambda p:tuple(round(float(c),5) for c in p)
    panel_keys={key(v.co) for obj in covers for v in obj.data.vertices}
    totals={k:Vector() for k in panel_keys}
    for obj in objects:
        me=obj.data
        for face in me.polygons:
            ids=face.vertices
            for j,vi in enumerate(ids):
                p=me.vertices[vi].co;k=key(p)
                if k not in totals:continue
                a=me.vertices[ids[j-1]].co-p;b=me.vertices[ids[(j+1)%len(ids)]].co-p
                if a.length>1e-9 and b.length>1e-9:totals[k]+=face.normal*a.angle(b)
    for obj in objects:
        me=obj.data
        normals=[tuple(n.vector) for n in me.corner_normals]
        for i,loop in enumerate(me.loops):
            k=key(me.vertices[loop.vertex_index].co)
            if k in totals and totals[k].length>1e-9:normals[i]=tuple(totals[k].normalized())
        me.normals_split_custom_set(normals)
