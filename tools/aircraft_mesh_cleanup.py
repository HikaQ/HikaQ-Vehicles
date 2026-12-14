"""Whole-aircraft diagonal cleanup with fixed vertices and retained shading."""
import math


def triangle_quality(a,b,c):
    den=(a-b).length_squared+(b-c).length_squared+(c-a).length_squared
    return 2*math.sqrt(3)*(b-a).cross(c-a).length/max(den,1e-30)


def repair_cut_ears(bm,normal_layer):
    """Retessellate nearly collinear ears beside a closed control cut.

    Clipping inserts a rim sample on an old skin edge. Float tessellation can
    isolate that sample into an almost zero-width triangle while its neighbour
    spans over it. Keep the sample and both cut-wall edges, and connect it to
    the opposite skin vertex instead. No coordinates or outline edges move.
    """
    import bmesh
    import numpy as np
    region=bm.faces.layers.int.get('skin_region')
    facet=bm.faces.layers.int.get('skin_facet')
    if region is None:return {'repaired':0,'maximum_ear_altitude':0.}
    bm.normal_update()
    uv=bm.loops.layers.uv.active
    repaired=0;maximum=0.
    for face in list(bm.faces):
        if not face.is_valid or len(face.verts)!=3 or face[region] not in (0,2):continue
        if facet and face[facet]:continue
        if not any(other[region]==5 for e in face.edges for other in e.link_faces):continue
        edge=max(face.edges,key=lambda e:(e.verts[1].co-e.verts[0].co).length_squared)
        if not edge.is_manifold:continue
        neighbour=next(f for f in edge.link_faces if f!=face)
        if len(neighbour.verts)!=3 or neighbour[region]!=face[region]:continue
        if neighbour.material_index!=face.material_index or (facet and neighbour[facet]):continue
        a,b=edge.verts;c=next(v for v in face.verts if v not in (a,b))
        d=next(v for v in neighbour.verts if v not in (a,b))
        pa,pb,pc=(np.array(tuple(v.co),dtype=np.float64) for v in (a,b,c))
        delta=pb-pa;length=float(np.linalg.norm(delta))
        if length<1e-5:continue
        altitude=float(np.linalg.norm(np.cross(delta,pc-pa))/length)
        fraction=float(np.dot(pc-pa,delta)/(length*length))
        if altitude>2e-7 or not 1e-5<fraction<1-1e-5:continue
        if any(e.other_vert(c)==d for e in c.link_edges):continue
        if min(triangle_quality(c.co,d.co,v.co) for v in (a,b))<.01:continue
        # Use the healthy face's normal fan at the shared endpoints, while
        # retaining the rim sample's original UV and corner normal.
        shading={loop.vert:tuple(loop[normal_layer]) for f in (face,neighbour) for loop in f.loops}
        texture={loop.vert:tuple(loop[uv].uv) for f in (face,neighbour) for loop in f.loops} if uv else {}
        surface_normal=neighbour.normal.copy()
        out=bmesh.utils.edge_rotate(edge)
        if out is None:continue
        for f in out.link_faces:
            f.normal_update()
            assert f.normal.dot(surface_normal)>.99,'Cut-ear repair reversed a skin face'
            for loop in f.loops:
                loop[normal_layer]=shading[loop.vert]
                if uv:loop[uv].uv=texture[loop.vert]
        repaired+=1;maximum=max(maximum,altitude)
    return {'repaired':repaired,'maximum_ear_altitude':maximum}


def improve_diagonals(bm,normal_layer,height_field=False):
    """Rotate a diagonal only when the worse triangle actually improves."""
    import bmesh
    from mathutils.bvhtree import BVHTree
    from mathutils import Vector
    layers=[bm.faces.layers.int.get(n) for n in ('skin_region','skin_facet')]
    uv_layer=bm.loops.layers.uv.active
    bm.normal_update();changed=0
    reference=BVHTree.FromBMesh(bm)
    for iteration in range(3):
        count=0
        for edge in list(bm.edges):
            if not edge.is_valid or not edge.smooth or not edge.is_manifold:continue
            f,g=edge.link_faces
            if len(f.verts)!=3 or len(g.verts)!=3:continue
            if f.material_index!=g.material_index or any(f[k]!=g[k] for k in layers if k):continue
            if f.normal.dot(g.normal)<math.cos(math.radians(8)):continue
            a,b=edge.verts;c=next(v for v in f.verts if v not in (a,b));d=next(v for v in g.verts if v not in (a,b))
            old=(triangle_quality(a.co,b.co,c.co),triangle_quality(a.co,b.co,d.co))
            if min(old)>.60:continue
            new=(triangle_quality(c.co,d.co,a.co),triangle_quality(c.co,d.co,b.co))
            if min(new)<min(old)*1.04+1e-8 or sum(new)<sum(old):continue
            if any(e.other_vert(c)==d for e in c.link_edges):continue
            distance=max(abs((v.co-f.verts[0].co).dot(f.normal)) for v in g.verts)
            distance=max(distance,max(abs((v.co-g.verts[0].co).dot(g.normal)) for v in f.verts))
            if distance>.0006:continue
            # The new diagonal must divide a convex projected quadrilateral.
            n=f.normal+g.normal
            if (d.co-c.co).cross(a.co-c.co).dot(n)*(d.co-c.co).cross(b.co-c.co).dot(n)>=0:continue
            if height_field and (d.co-c.co).cross(a.co-c.co).z*(d.co-c.co).cross(b.co-c.co).z>=0:continue
            # Corner normals are face-corner data, not merely vertex data.
            # Never merge two distinct hard-edge fans at the same coordinate.
            fn={loop.vert:Vector(loop[normal_layer]) for loop in f.loops}
            gn={loop.vert:Vector(loop[normal_layer]) for loop in g.loops}
            if any((fn[v]-gn[v]).length_squared>1e-10 for v in (a,b)):continue
            texture={}
            if uv_layer:
                ft={loop.vert:loop[uv_layer].uv.copy() for loop in f.loops}
                gt={loop.vert:loop[uv_layer].uv.copy() for loop in g.loops}
                if any((ft[v]-gt[v]).length_squared>1e-12 for v in (a,b)):continue
                texture={**ft,**gt}
            shading={**fn,**gn};valid=True
            for tri in ((c,d,a),(d,c,b)):
                normal=(tri[1].co-tri[0].co).cross(tri[2].co-tri[0].co).normalized()
                if normal.dot(n)<0:normal=-normal
                if min(shading[v].dot(normal) for v in tri)<.01:valid=False
            if not valid:continue
            # Keep the interpolated lighting field, not just vertex normals.
            # A new diagonal can otherwise turn an orderly highlight into a
            # row of scallops despite sub-millimetre geometric displacement.
            def interpolate(point,verts,normals):
                p,q,r=(v.co for v in verts);u=q-p;v=r-p;w=point-p
                uu,uv,vv,wu,wv=u.dot(u),u.dot(v),v.dot(v),w.dot(u),w.dot(v)
                den=uu*vv-uv*uv
                if den<1e-20:return None
                beta=(vv*wu-uv*wv)/den;gamma=(uu*wv-uv*wu)/den
                if min(1-beta-gamma,beta,gamma)<-1e-5:return None
                return (normals[verts[0]]*(1-beta-gamma)+normals[verts[1]]*beta+normals[verts[2]]*gamma).normalized()
            for tri in ((c,d,a),(d,c,b)):
                for weights in ((1/3,1/3,1/3),(.5,.5,0)):
                    point=sum((v.co*w for v,w in zip(tri,weights)),Vector())
                    old_normal=interpolate(point,(a,b,c),fn)
                    if old_normal is None:old_normal=interpolate(point,(a,b,d),gn)
                    new_normal=sum((shading[v]*w for v,w in zip(tri,weights)),Vector()).normalized()
                    if old_normal is None or old_normal.dot(new_normal)<math.cos(math.radians(.3)):valid=False
            if not valid:continue
            # Limit cumulative drift over repeated rotations, not only the
            # difference between each successive pair of small triangles.
            probes=((c.co+d.co+a.co)/3,(c.co+d.co+b.co)/3,(c.co+d.co)/2)
            if any(reference.find_nearest(p)[3]>.0004 for p in probes):continue
            out=bmesh.utils.edge_rotate(edge)
            if out is None:continue
            for face in out.link_faces:
                face.normal_update()
                for loop in face.loops:
                    loop[normal_layer]=shading[loop.vert]
                    if uv_layer:loop[uv_layer].uv=texture[loop.vert]
            count+=1
        changed+=count
        if not count:break
    return changed


def triangulate_exported_faces(bm,me,normal_layer):
    """Use the exact existing render diagonals before improving them.

    A blind BEAUTY split of a twisted quad can move its interior by centimetres
    even though all corner coordinates are unchanged. Preserve the old render
    tessellation first, then apply the bounded local rotation rule above.
    """
    me.calc_loop_triangles();triangles={}
    for tri in me.loop_triangles:triangles.setdefault(tri.polygon_index,[]).append(tri)
    bm.verts.ensure_lookup_table();verts=list(bm.verts)
    layers=list(bm.faces.layers.int.values());uv=bm.loops.layers.uv.active
    for face in list(bm.faces):
        if len(face.verts)==3:continue
        source=triangles[face.index]
        # Retain a warped polygon's original normal support if splitting it
        # would put its existing smooth normals behind one of its tiny ears.
        # Rotating adjacent, sound triangles is still allowed. This prevents
        # a few almost collapsed quad corners from imprinting new highlights.
        unsupported=[tri for tri in source
                     if min(tri.normal.dot(me.corner_normals[li].vector) for li in tri.loops)<.01]
        if unsupported:
            # An almost collinear ear beside a cut needs to reach
            # repair_cut_ears below. Keeping its n-gon lets the render split
            # span across the inserted rim vertex and touch the cut wall.
            import numpy as np
            region=bm.faces.layers.int.get('skin_region')
            repairable=bool(region and face[region] in (0,2)
                            and any(f[region]==5 for e in face.edges for f in e.link_faces))
            for tri in unsupported:
                a,b,c=np.array([tuple(me.vertices[i].co) for i in tri.vertices],dtype=float)
                altitude=np.linalg.norm(np.cross(b-a,c-a))/max(np.linalg.norm(b-a),np.linalg.norm(c-a),np.linalg.norm(c-b),1e-12)
                repairable=repairable and altitude<2e-7
            if not repairable:continue
        labels={layer:face[layer] for layer in layers}
        tex={loop.vert.index:tuple(loop[uv].uv) for loop in face.loops} if uv else {}
        shading={loop.vert.index:tuple(loop[normal_layer]) for loop in face.loops}
        material=face.material_index;smooth=face.smooth
        bm.faces.remove(face)
        for tri in source:
            triangle=tuple(tri.vertices)
            new=bm.faces.new([verts[i] for i in triangle]);new.material_index=material;new.smooth=smooth
            for layer,value in labels.items():new[layer]=value
            for loop in new.loops:loop[normal_layer]=shading[loop.vert.index]
            if uv:
                for loop in new.loops:loop[uv].uv=tex[loop.vert.index]


def cleanup_mesh(obj):
    """Retain original corner-normal fans while improving the triangle layout.

    No surface vertex moves. UVs and semantic face regions are kept; existing
    custom normals are restored at each surviving original corner so that
    changing a diagonal does not recreate faceted highlights on smooth skin.
    """
    import bmesh
    me=obj.data
    if len(me.polygons)<40 or obj.modifiers or obj.name.startswith('intake_'):return None
    original=[tuple(v.co) for v in me.vertices]
    bm=bmesh.new();bm.from_mesh(me)
    normal_layer=bm.loops.layers.float_vector.new('cleanup_corner_normal')
    for face in bm.faces:
        for loop,li in zip(face.loops,me.polygons[face.index].loop_indices):
            loop[normal_layer]=me.corner_normals[li].vector
    triangulate_exported_faces(bm,me,normal_layer)
    cut_ears=repair_cut_ears(bm,normal_layer)
    count=improve_diagonals(bm,normal_layer,height_field=obj.name in ('canopy_glass','windscreen_glass'))
    result=[tuple(loop[normal_layer]) for face in bm.faces for loop in face.loops]
    bm.loops.layers.float_vector.remove(normal_layer)
    bm.to_mesh(me);bm.free();me.update()
    assert original==[tuple(v.co) for v in me.vertices],('Cleanup moved vertices',obj.name)
    me.normals_split_custom_set(result)
    me.calc_loop_triangles()
    return {'name':obj.name,'vertices':len(me.vertices),'triangles':len(me.loop_triangles),'rotated_edges':count,
            'cut_ears':cut_ears,
            'corner_normals_preserved':True,'maximum_local_shading_turn_degrees':.3}


def cleanup_aircraft(parts):
    report=[]
    for obj in parts:
        entry=cleanup_mesh(obj)
        if entry:report.append(entry)
    print('WHOLE AIRCRAFT TOPOLOGY:',len(report),'meshes;',sum(p['rotated_edges'] for p in report),'improved diagonals',flush=True)
    return report
