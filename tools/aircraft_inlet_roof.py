"""Local descending intake roof, with a shared monotone height deformation.

Apply after the base skin solve and before attachment projection / normals.
The upper lip and original drawing planform are fixed; both skins of the
thin edge follow one height map rather than being cut or translated apart.
"""
from collections import Counter
import numpy as np
from aircraft_reference import PLANFORM_NOTCH,INLET_ROOF_LIP
from aircraft_surfaces import INLET_CORNERS,CHINE_HEIGHT,SHOULDER_GUIDE,outer_width

ROOF_GAP=INLET_ROOF_LIP
EDGE_THICKNESS=.004

def _ease(t):
    t=np.clip(t,0.,1.)
    return t*t*t*(t*(6*t-15)+10)

def finish_inlet_roof(body):
    me=body.data
    p=np.array([(v.co.x,v.co.z,-v.co.y) for v in me.vertices])
    region=me.attributes['skin_region'].data
    upper={i for f in me.polygons if region[f.index].value==0 for i in f.vertices}
    chart=np.column_stack((np.abs(p[:,0]),p[:,2],np.ones(len(p))))
    # Read the actual old roof corners so this pass fits the solved mesh.
    old_heights=[float(CHINE_HEIGHT(PLANFORM_NOTCH[0][1])[0])]
    ids=np.array(sorted(upper))
    for q in PLANFORM_NOTCH[1:]:
        distance=np.linalg.norm(chart[ids,:2]-q,axis=1)
        i=ids[np.argmin(distance)]
        assert distance.min()<2e-5,'Missing roof guide corner'
        old_heights.append(p[i,1])
    old_plane=np.linalg.solve(np.array([[x,z,1.] for x,z in PLANFORM_NOTCH]),old_heights)
    a=PLANFORM_NOTCH[0];inner,outer=INLET_CORNERS[1:3]
    controls=np.array([[a[0],a[1],1.],[inner[0],inner[2],1.],[outer[0],outer[2],1.]])
    plane=np.linalg.solve(controls,[old_heights[0],inner[1]+ROOF_GAP,outer[1]+ROOF_GAP])
    counts=Counter(tuple(sorted((i,j))) for f in me.polygons
                   for i,j in zip(f.vertices,list(f.vertices[1:])+[f.vertices[0]]))
    boundary={i for edge,n in counts.items() if n==1 for i in edge}
    result=p.copy()
    for i,(x,y,z) in enumerate(p):
        if i in boundary or not 2.35<z<4.45 or abs(x)<.72 or abs(x)>1.92:continue
        shoulder=min(outer_width(z),float(SHOULDER_GUIDE(z)[0]))
        weight=float(_ease((abs(x)-shoulder+.12)/.20)*_ease((4.45-z)/.25)*_ease((z-2.35)/.85))
        if weight<=0:continue
        old=float(chart[i]@old_plane)
        roof=float(chart[i]@plane)
        floor=roof-ROOF_GAP
        # The aperture upper edge lies on this floor. Keep its black mouth,
        # its contracting walls and all lower cowl vertices beneath it fixed.
        source_ceiling=old-EDGE_THICKNESS
        target_ceiling=roof-EDGE_THICKNESS
        delta=roof-old
        if delta>=0:
            # At the inboard join the new opening can be above the old roof.
            # Use the old upper sheet as support, not the new aperture floor;
            # otherwise that exact roof corner is incorrectly left behind.
            displacement=delta*float(_ease((y-(old-.06))/.056))
        elif y>=source_ceiling:
            displacement=delta
        else:
            if y<=floor:continue
            # Positive derivative: lower skin cannot cross the roof. The
            # top .004-unit strip translates together and retains thickness.
            ratio=(target_ceiling-floor)/(source_ceiling-floor)
            assert ratio>0
            displacement=(y-floor)*(ratio-1.)
        result[i,1]+=weight*displacement
    assert np.array_equal(result[:,[0,2]],p[:,[0,2]])
    for vertex,y in zip(me.vertices,result[:,1]):vertex.co.z=float(y)
    me.update()
    changed=np.flatnonzero(abs(result[:,1]-p[:,1])>1e-9)
    report={'revision':'outboard-descending-roof-v92','changed_vertices':len(changed),
        'maximum_height_change':float(np.max(abs(result[:,1]-p[:,1]))),
        'old_roof_corner_heights':old_heights,'target_plane':plane.tolist(),
        'planform_unchanged':True,'opening_boundaries_fixed':True,'topology_unchanged':True,
        'affected_bounds':{k:[float(result[changed,j].min()),float(result[changed,j].max())] for j,k in enumerate('xyz')}}
    print('DESCENDING INLET ROOF:',report,flush=True)
    return report


def shade_inlet_roof(body):
    """Keep final thin-strip normal fans outside every incident face.

    Compression can turn one small lower-skin face beyond the old smooth
    normal. Repair only such fans inside the edited roof, after triangulation;
    preserve the deliberate sharp boundary between its upper and lower skin.
    """
    me=body.data
    normals=np.array([tuple(n.vector) for n in me.corner_normals])
    fans={}
    for face in me.polygons:
        for li in face.loop_indices:
            vi=me.loops[li].vertex_index
            p=me.vertices[vi].co
            if not (.72<abs(p.x)<1.92 and 2.35<-p.y<4.45):continue
            key=(vi,tuple(np.round(normals[li],5)))
            fans.setdefault(key,[]).append((li,np.array(face.normal)))
    changed=0
    for entries in fans.values():
        ids=[li for li,n in entries]
        constraints=np.array([n for li,n in entries])
        n=normals[ids[0]].copy()
        if min(constraints@n)>=0:continue
        for _ in range(300):
            dot=constraints@n;j=int(np.argmin(dot))
            if dot[j]>=.004:break
            n+=(.004-dot[j])*constraints[j]
        n/=np.linalg.norm(n)
        assert min(constraints@n)>.002,('Unable to orient intake roof normal fan',
            tuple(me.vertices[me.loops[ids[0]].vertex_index].co),ids,constraints.tolist(),n.tolist())
        normals[ids]=n
        changed+=len(ids)
    if changed:me.normals_split_custom_set(normals)
    print('INLET ROOF NORMALS:',changed,'corners corrected',flush=True)
    return {'corrected_corners':changed,'scope':'edited inlet roof only'}
