"""Area-integrated normals on narrowly triangulated inlet/strake transitions."""
import numpy as np


def shade_skin_transitions(body, corners, notch):
    """Average a small physical surface neighbourhood, preserving hard cuts.

    A cut can leave a large-angle triangle with almost no area. Extending the
    normal support over the adjoining skin keeps that triangle from creating
    a visible radial highlight. Upper/lower skins and cut walls stay separate.
    No vertex positions, opening edges, UVs or silhouette vertices are moved.
    """
    from mathutils.kdtree import KDTree
    from mathutils import Vector
    me=body.data
    regions=me.attributes['skin_region']
    normals=np.array([tuple(n.vector) for n in me.corner_normals])
    centers=np.array([tuple(f.center) for f in me.polygons])
    areas=np.array([f.area for f in me.polygons])
    face_normals=np.array([tuple(f.normal) for f in me.polygons])
    families=np.array([0 if r.value==0 else 1 if r.value in (1,2,4) else -1 for r in regions.data])
    if 'skin_facet' in me.attributes:
        families[np.array([v.value>0 for v in me.attributes['skin_facet'].data])]=-1
    anchors=[(x,-z,y) for x,y,z in corners]
    anchors.extend((x,-z,.32) for x,z in notch)
    # The aft collar is sampled by unequal swept strips. Integrate its smooth
    # skin normal over physical area too, without blending across the end cap.
    anchors.extend(((1.50,6.25,-.17),(1.50,6.25,.20)))
    anchors=np.array(anchors+ [(-x,y,z) for x,y,z in anchors])
    trees={}
    for family in (0,1):
        ids=np.flatnonzero(families==family);tree=KDTree(len(ids))
        for i in ids:tree.insert(Vector(centers[i]),int(i))
        tree.balance();trees[family]=tree
    incident={};fan_keys={}
    for face in me.polygons:
        family=int(families[face.index])
        if family<0:continue
        for li in face.loop_indices:
            # Preserve Blender's existing sharp-edge fans, including the thin
            # chine band which shares a paint region with the outer cheek.
            # Grouping by paint region alone merged opposite sides of that band.
            vi=me.loops[li].vertex_index
            key=(vi,family,tuple(np.round(normals[li],5)))
            fan_keys[li]=key;incident.setdefault(key,[]).append(face_normals[face.index])
    cache={};changed=0;angles=[]
    for face in me.polygons:
        family=families[face.index]
        if family<0:continue
        for li in face.loop_indices:
            vi=me.loops[li].vertex_index;key=fan_keys[li]
            p=np.array(me.vertices[vi].co)
            distance=float(np.min(np.linalg.norm(anchors-p,axis=1)))
            if family==0:
                # The narrow skin strip around the canopy is sampled much
                # more densely across than along the fuselage. Corner-angle
                # normals inherit this imbalance as rings/triangular patches.
                # Integrate a physical neighbourhood here too, without mixing
                # the sharp chine fan or changing the seal's vertex positions.
                z=-p[1]
                fades=np.clip([(z-3.65)/.20,(6.90-z)/.25,(1.08-abs(p[0]))/.18],0,1)
                fades=fades*fades*(3-2*fades)
                distance=min(distance,.38-.14*float(np.prod(fades)))
            if distance>=.38:continue
            if key not in cache:
                neighbours=trees[family].find_range(Vector(p),.21)
                ids=np.array([i for _,i,d in neighbours],dtype=int)
                if len(ids)<4:cache[key]=None;continue
                squared=np.sum((centers[ids]-p)**2,axis=1)
                weight=areas[ids]*np.exp(-squared/(2*.095**2))
                avg=np.sum(weight[:,None]*face_normals[ids],axis=0)
                length=np.linalg.norm(avg)
                if length<1e-12:cache[key]=None;continue
                avg/=length
                # Use one common normal for this smooth vertex fan. Project it
                # into the incident faces' outward hemispheres rather than
                # skipping individual triangles, which makes new bright seams.
                constraints=np.array(incident[key])
                # Blender encodes split normals with finite precision. A small
                # positive margin prevents a tangent normal rounding inward.
                margin=.003
                for _ in range(200):
                    dot=constraints@avg;j=int(np.argmin(dot))
                    if dot[j]>=margin:break
                    avg+=(margin-dot[j])*constraints[j]
                length=np.linalg.norm(avg)
                cache[key]=None if length<1e-8 or np.min(constraints@avg)<-1e-7 else avg/length
            avg=cache[key]
            if avg is None:continue
            fade=np.clip((.38-distance)/.14,0,1);fade=fade*fade*(3-2*fade)
            normal=normals[li]*(1-fade)+avg*fade
            normal/=np.linalg.norm(normal)
            angles.append(float(np.degrees(np.arccos(np.clip(np.dot(normals[li],normal),-1,1)))))
            normals[li]=normal;changed+=1
    assert np.isfinite(normals).all()
    me.normals_split_custom_set(normals)
    print('TRANSITION NORMALS:',changed,'corners; max adjustment',max(angles,default=0),flush=True)
