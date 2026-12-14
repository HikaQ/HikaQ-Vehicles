"""Local fairing of the inlet cowl, preserving cuts and authored hard facets.

The already fitted inlet objects are untouched. Smooth skin is fitted in a
physical neighbourhood, with fixed cut, facet, chine and glazing boundaries.
"""
import numpy as np


def ease(t):
    t=np.clip(t,0.,1.)
    return t*t*t*(t*(6*t-15)+10)


def local_weight(p):
    x=np.abs(p[:,0]);z=-p[:,1]
    return ease((x-.23)/.24)*ease((2.15-x)/.30)*ease((z-2.15)/.40)*ease((5.35-z)/.55)


def finish_cowl_junctions(body, *, weight_fn=None, protected_points=(),
                          displacement_scale=1.,
                          revision='fixed-rim-local-fairing-v97', property_name='cowl_junction_v97'):
    from mathutils.kdtree import KDTree
    from collections import defaultdict
    assert 0.<displacement_scale<=1.
    me=body.data;me.calc_loop_triangles()
    p=np.array([v.co[:] for v in me.vertices]);original=p.copy()
    face_region=np.array([a.value for a in me.attributes['skin_region'].data])
    facet=np.array([a.value for a in me.attributes['skin_facet'].data])
    family=np.where(face_region==0,0,np.where(np.isin(face_region,[1,2,4]),1,-1))
    family[facet>0]=-1
    oldn=np.array([n.vector[:] for n in me.corner_normals])
    oldsharp=[e.use_edge_sharp for e in me.edges]
    normals=np.array([f.normal[:] for f in me.polygons])
    areas=np.array([f.area for f in me.polygons])
    incident=defaultdict(set);edge_faces=defaultdict(list)
    for f in me.polygons:
        for i in f.vertices:incident[i].add(f.index)
        for a,b in zip(f.vertices,list(f.vertices[1:])+[f.vertices[0]]):edge_faces[tuple(sorted((a,b)))].append(f.index)
    hard=set()
    for e in me.edges:
        fs=edge_faces[tuple(sorted(e.vertices))]
        if e.use_edge_sharp or len(fs)!=2 or len({family[f] for f in fs})!=1:hard.update(e.vertices)
    hard.update(i for f in me.polygons if family[f.index]<0 for i in f.vertices)
    weight=(local_weight if weight_fn is None else weight_fn)(p)
    if len(protected_points):
        anchor=KDTree(len(protected_points))
        for i,q in enumerate(protected_points):anchor.insert(q,i)
        anchor.balance()
        distances=np.array([anchor.find(q)[2] if weight[i]>0 else 1. for i,q in enumerate(p)])
        # Keep a narrow seating collar exact, with a continuous transition to
        # the freely fitted skin. This protects existing attached components.
        weight*=ease((distances-.07)/.16)
        hard.update(np.flatnonzero(distances<.07))
    if weight_fn is not None:
        # Retain the complete first face row at the patch boundary. Its
        # triangle geometry supports the untouched outside normal fans.
        hard.update(i for f in me.polygons if any(weight[j]<1e-8 for j in f.vertices) for i in f.vertices)
    # The existing upper roof includes a very thin two-sided edge. Its entire
    # geometry stays fixed; only its surrounding normal support is integrated.
    roof={i for f in me.polygons if face_region[f.index] in (0,5) for i in f.vertices
          if .72<abs(p[i,0])<1.95 and 2.35<-p[i,1]<4.45}
    hard.update(roof)
    from aircraft_surfaces import canopy_at
    for i,(x,y,z) in enumerate(p):
        if 3.83<-y<6.66 and abs(x)<float(canopy_at(-y)[0])+.10:hard.add(i)
    # A clipped face can split only one half of an otherwise mirrored patch.
    # Give coincident left/right feature points the same fixed constraints;
    # otherwise the free partner can move while the attached point stays put.
    mirror=KDTree(len(original))
    for i,q in enumerate(original):mirror.insert(q,i)
    mirror.balance();pairs=[]
    if weight_fn is not None:
        for i,q in enumerate(original):
            if q[0]<=0:continue
            _,j,d=mirror.find(q*[-1,1,1])
            if d>=1e-6:continue
            pairs.append((i,j))
            weight[i]=weight[j]=min(weight[i],weight[j])
            if i in hard or j in hard:hard.update((i,j))
    geometry_stats=[];changed_ids=[]
    for fam in (0,1):
        owned=sorted({i for f in me.polygons if family[f.index]==fam for i in f.vertices})
        # The narrow central keel has tiny clipped triangles beside the fixed
        # flat floor; it is not part of the cowl surface being reshaped.
        geom_weight=weight*(ease((np.abs(p[:,0])-.52)/.26) if fam==1 else 1.)
        owned_set=set(owned);free=[i for i in owned if i not in hard and geom_weight[i]>1e-7]
        tree=KDTree(len(owned));fixed=KDTree(len(owned_set-set(free)))
        for i in owned:tree.insert(p[i],i)
        for i in owned_set-set(free):fixed.insert(p[i],i)
        tree.balance();fixed.balance()
        va=np.zeros(len(p));vn=np.zeros_like(p)
        for f in me.polygons:
            if family[f.index]!=fam:continue
            for i in f.vertices:va[i]+=f.area/len(f.vertices);vn[i]+=np.array(f.normal)*f.area
        vn/=np.maximum(np.linalg.norm(vn,axis=1)[:,None],1e-12)
        fits=[]
        for i in free:
            blend=float(geom_weight[i]*ease(fixed.find(p[i])[2]/.16))
            if blend<1e-6:continue
            radius=.46;near=tree.find_range(p[i],radius)
            ids=np.array([j for _,j,d in near if np.dot(vn[i],vn[j])>.60 and p[i,0]*p[j,0]>0],int)
            if len(ids)<12:continue
            n=vn[i];a=np.cross(n,[0,1,0]);a/=max(np.linalg.norm(a),1e-12);b=np.cross(n,a)
            q=(p[ids]-p[i])/radius;u=q@a;v=q@b;dist=np.sum(q*q,axis=1)
            basis=np.c_[np.ones(len(ids)),u,v,u*u,u*v,v*v]
            w=np.maximum(0,1-dist)**3*va[ids]
            system=basis.T@(basis*w[:,None])
            if np.linalg.cond(system)>1e7:continue
            kernel=np.linalg.solve(system,basis.T*w)[0]
            fits.append((i,ids,kernel,n,blend))
        for _ in range(4):
            old=p.copy()
            for i,ids,kernel,n,blend in fits:
                d=float(kernel@((old[ids]-old[i])@n))
                p[i]+=.75*blend*.025*np.tanh(d/.025)*n
        changed_ids.extend(i for i,_,_,_,_ in fits)
        geometry_stats.append(dict(family=fam,fitted_vertices=len(fits)))
    # Match paired vertices exactly while retaining the original (different)
    # triangulations on the two halves of the lower fairing.
    delta=p-original
    if weight_fn is not None:
        changed_set=set(changed_ids)
        for i,j in pairs:
            if i in hard or j in hard:delta[i]=delta[j]=0.
            elif i in changed_set or j in changed_set:
                d=.5*(delta[i]+delta[j]*[-1,1,1])
                delta[i]=d;delta[j]=d*[-1,1,1]
                changed_set.update((i,j))
        changed_ids=sorted(changed_set)
    else:
        for i in changed_ids:
            if original[i,0]<=0:continue
            _,j,d=mirror.find(original[i]*[-1,1,1])
            if d<1e-6 and j in changed_ids:delta[j]=delta[i]*[-1,1,1]
    # Guard small clipped triangles beside the fixed floor. The fit is not
    # allowed to turn a thin existing triangle inside-out. Fade its local
    # displacement smoothly to zero, including the mirrored neighbourhood.
    tris=np.array([t.vertices[:] for t in me.loop_triangles])
    base_cross=np.cross(original[tris[:,1]]-original[tris[:,0]],original[tris[:,2]]-original[tris[:,0]])
    base_size=np.linalg.norm(base_cross,axis=1)
    safe=np.ones(len(original));guarded=set()
    for guard_pass in range(12):
        p=original+delta*safe[:,None]
        cross=np.cross(p[tris[:,1]]-p[tris[:,0]],p[tris[:,2]]-p[tris[:,0]])
        size=np.linalg.norm(cross,axis=1)
        cosine=np.sum(cross*base_cross,axis=1)/np.maximum(size*base_size,1e-30)
        bad=np.flatnonzero((cosine<.82)|(size<base_size*.70))
        if not len(bad):break
        selected=np.unique(tris[bad]);guarded.update(map(int,selected))
        anchor=KDTree(len(selected)*2)
        for k,i in enumerate(selected):
            anchor.insert(original[i],2*k);anchor.insert(original[i]*[-1,1,1],2*k+1)
        anchor.balance()
        for i in changed_ids:safe[i]=min(safe[i],float(ease(anchor.find(original[i])[2]/.18)))
    else:raise AssertionError('Unable to retain local triangle orientation')
    delta*=safe[:,None]*displacement_scale;p=original+delta
    assert np.max(np.linalg.norm(delta,axis=1))<.08
    for v,q in zip(me.vertices,p):v.co=q
    me.update()
    # Keep every intentional normal split. Within one smooth fan, use area
    # rather than triangle count, so thin triangles cannot cause bright dents.
    centers=np.array([f.center[:] for f in me.polygons]);fn=np.array([f.normal[:] for f in me.polygons]);fa=np.array([f.area for f in me.polygons])
    fans=defaultdict(list)
    # A fan is a topological connected component at a vertex, bounded by the
    # original sharp edges. Rounding old normals to make groups can create
    # accidental extra splits after Blender encodes the new vectors.
    parent=list(range(len(me.loops)))
    def root(i):
        while parent[i]!=i:
            parent[i]=parent[parent[i]];i=parent[i]
        return i
    lookup={(f.index,me.loops[li].vertex_index):li for f in me.polygons for li in f.loop_indices}
    for e in me.edges:
        fs=edge_faces[tuple(sorted(e.vertices))]
        if e.use_edge_sharp or len(fs)!=2:continue
        if family[fs[0]]!=family[fs[1]]:continue
        for vi in e.vertices:
            a=root(lookup[(fs[0],vi)]);b=root(lookup[(fs[1],vi)]);parent[b]=a
    for f in me.polygons:
        if family[f.index]<0:continue
        for li in f.loop_indices:
            i=me.loops[li].vertex_index
            fans[(i,int(family[f.index]),root(li))].append((li,f.index))
    trees={}
    for fam in (0,1):
        ids=np.flatnonzero(family==fam);tree=KDTree(len(ids))
        for j in ids:tree.insert(centers[j],int(j))
        tree.balance();trees[fam]=tree
    new=oldn.copy();edited=0;max_angle=0.
    facet_vertices={i for f in me.polygons if facet[f.index]>0 for i in f.vertices}
    for (i,fam,_),entries in fans.items():
        strength=float(weight[i])
        if strength<1e-6 or i in facet_vertices:continue
        lis=np.array([li for li,j in entries]);fs=np.array([j for li,j in entries])
        seed=oldn[lis[0]]
        near=trees[fam].find_range(p[i],.26)
        ids=np.array([j for _,j,d in near if fn[j]@seed>.45],int)
        if len(ids)<4:continue
        squared=np.sum((centers[ids]-p[i])**2,axis=1)
        weights=fa[ids]*np.maximum(0,1-squared/.26**2)**3
        avg=np.sum(fn[ids]*weights[:,None],axis=0);avg/=max(1e-12,np.linalg.norm(avg))
        n=seed*(1-strength)+avg*strength;n/=np.linalg.norm(n)
        constraints=fn[np.unique(fs)]
        for _ in range(200):
            dots=constraints@n;j=int(np.argmin(dots))
            if dots[j]>=.004:break
            n+=(.004-dots[j])*constraints[j]
        n/=np.linalg.norm(n)
        if min(constraints@n)<.002:continue
        max_angle=max(max_angle,float(np.degrees(np.arccos(np.clip(seed@n,-1,1)))))
        new[lis]=n;edited+=len(lis)
    me.normals_split_custom_set(new)
    if weight_fn is not None:
        # Re-encode after any new split-normal fans have stabilised. This
        # avoids changing untouched normals at the edge of a larger patch.
        me.normals_split_custom_set(new)
    report=dict(revision=revision,changed_vertices=int(np.sum(np.linalg.norm(delta,axis=1)>1e-7)),
        maximum_displacement=float(np.max(np.linalg.norm(delta,axis=1))),fixed_feature_vertices=len(hard),
        displacement_scale=displacement_scale,
        edited_normal_corners=edited,maximum_normal_angle=max_angle,fits=geometry_stats,
        guarded_triangle_vertices=len(guarded),
        topology_unchanged=True,inlet_objects_unchanged=True,roof_geometry_unchanged=True)
    import json
    body[property_name]=json.dumps(report)
    return report
