"""Trial of the broad contraction walls marked on the frontal reference.

The roof and upper two lip corners remain fixed. The old narrow lower bevel
is extended to the lower cowl; a recessed, unchanged-size throat closes it.
"""
import numpy as np

WALL_RECESS=.20
THROAT_OFFSET_X=-.035
THROAT_OFFSET_Y=.035


def extend_lower_boundary(body, corners):
    from aircraft_inlet import mouth_boundary
    me=body.data
    points=np.array([(v.co.x,v.co.z,-v.co.y) for v in me.vertices])
    faces=[tuple(f.vertices) for f in me.polygons]
    mouth=mouth_boundary(points,faces,corners)
    a,b=corners[3],corners[0]
    direction=b-a
    t=np.clip((mouth-a)@direction/(direction@direction),0,1)
    ids=np.flatnonzero(np.linalg.norm(mouth-a-t[:,None]*direction,axis=1)<2e-6)
    knot=float(t[ids[np.argmin(abs(t[ids]-.58))]])
    plane=np.linalg.lstsq(np.c_[corners[:,:2],np.ones(4)],corners[:,2],rcond=None)[0]
    point=lambda x,y:np.array((x,y,np.array((x,y,1.))@plane))
    lower_outer=point(1.105,-.817)
    lower_inner=point(.645,-.817)
    old_normals=np.array([n.vector[:] for n in me.corner_normals])
    old_face=np.array([f.normal[:] for f in me.polygons])
    result=np.zeros_like(points)
    fixed=np.zeros(len(points),bool);moved_boundary=[]
    for side in (-1,1):
        q=points.copy();q[:,0]*=side
        all_t=np.clip((q-a)@direction/(direction@direction),0,1)
        lower=np.linalg.norm(q-a-all_t[:,None]*direction,axis=1)<2e-6
        for i in np.flatnonzero(lower):
            u=all_t[i]
            target=(lower_outer+(lower_inner-lower_outer)*u/knot if u<=knot
                    else lower_inner+(b-lower_inner)*(u-knot)/(1-knot))
            result[i]=target-q[i];result[i,0]*=side;fixed[i]=True;moved_boundary.append(i)
        # The other three opening edges remain in their exact positions.
        for k in range(3):
            aa,bb=corners[k],corners[k+1];e=bb-aa
            u=np.clip((q-aa)@e/(e@e),0,1)
            on=np.linalg.norm(q-aa-u[:,None]*e,axis=1)<2e-6
            fixed|=on
        # The outboard lower corner moved; its adjacent edge must remain a
        # straight line from the unchanged upper roof corner to the new foot.
        aa,bb=corners[2],corners[3];e=bb-aa
        u=np.clip((q-aa)@e/(e@e),0,1)
        on=np.linalg.norm(q-aa-u[:,None]*e,axis=1)<2e-6
        for i in np.flatnonzero(on):
            result[i]=u[i]*(lower_outer-bb);result[i,0]*=side;fixed[i]=True
    region=me.attributes['skin_region'].data
    forbidden={i for f in me.polygons if region[f.index].value not in (1,2,4) for i in f.vertices}
    free=(abs(points[:,0])>.23)&(abs(points[:,0])<1.90)&(points[:,2]>2.55)&(points[:,2]<4.65)
    free[list(forbidden)]=False
    free&=~fixed
    # A harmonic displacement spreads the lower rim change into the adjacent
    # cowl while all external boundaries and the complete roof remain fixed.
    edges=np.array([e.vertices[:] for e in me.edges])
    src=np.r_[edges[:,0],edges[:,1]];dst=np.r_[edges[:,1],edges[:,0]]
    weights=1/np.maximum(np.linalg.norm(points[src]-points[dst],axis=1),.005)
    totals=np.bincount(src,weights=weights,minlength=len(points))
    active=np.flatnonzero(free)
    for iteration in range(2400):
        nxt=np.column_stack([np.bincount(src,weights=weights*result[dst,k],minlength=len(points)) for k in range(3)])
        nxt[active]/=totals[active,None]
        error=np.max(abs(nxt[active]-result[active]))
        result[active]=nxt[active]
        if error<2e-9:break
    from mathutils.kdtree import KDTree
    tree=KDTree(len(points))
    for i,q in enumerate(points):tree.insert(q,i)
    tree.balance()
    for i in np.flatnonzero((points[:,0]>0)&(np.linalg.norm(result,axis=1)>0)):
        q=points[i]*np.array((-1,1,1));_,j,d=tree.find(q)
        assert d<1e-5,'Unmatched inlet cowl vertex'
        result[j]=result[i]*np.array((-1,1,1))
    changed=np.linalg.norm(result,axis=1)>1e-9
    for i in np.flatnonzero(changed):
        x,y,z=points[i]+result[i];me.vertices[i].co=(x,-z,y)
    me.update();me.calc_loop_triangles()
    # Preserve the existing normal support everywhere except the local cowl.
    delta=np.zeros((len(points),3));total=np.zeros(len(points))
    for f in me.polygons:
        d=np.array(f.normal[:])-old_face[f.index]
        if not np.any(changed[list(f.vertices)]):continue
        for i in f.vertices:delta[i]+=d*f.area;total[i]+=f.area
    mask=total>0;delta[mask]/=total[mask,None]
    normals=old_normals.copy()
    for f in me.polygons:
        if region[f.index].value not in (1,2,4):continue
        if not any(mask[i] for i in f.vertices):continue
        f.use_smooth=True
        for li in f.loop_indices:
            n=normals[li]+delta[me.loops[li].vertex_index]
            normals[li]=n/max(np.linalg.norm(n),1e-12)
    me.normals_split_custom_set(normals)
    retopo=retessellate_lower_cowl(body)
    outline=np.array([corners[0],corners[1],corners[2],lower_outer,lower_inner])
    return outline,{'changed_body_vertices':int(changed.sum()),'maximum_displacement':float(np.max(np.linalg.norm(result,axis=1))),
                    'iterations':iteration+1,'lower_edge_knot':knot,'outline':outline.tolist(),'lower_retopology':retopo}


def retessellate_lower_cowl(body):
    import bmesh
    from collections import Counter
    from mathutils import Vector
    from mathutils.geometry import delaunay_2d_cdt
    from mathutils.bvhtree import BVHTree
    from aircraft_skin_junctions import _inside_patch
    me=body.data;bm=bmesh.new();bm.from_mesh(me)
    bm.faces.ensure_lookup_table();bm.verts.ensure_lookup_table()
    normal=bm.loops.layers.float_vector.new('retained_corner_normal')
    fresh=bm.faces.layers.int.new('new_inlet_cowl')
    uv=bm.loops.layers.uv.active
    for f,old in zip(bm.faces,me.polygons):
        for loop,li in zip(f.loops,old.loop_indices):loop[normal]=me.corner_normals[li].vector
    region=bm.faces.layers.int['skin_region'];facet=bm.faces.layers.int['skin_facet']
    stats=[];field=None
    for side in (1,-1):
        patch=[f for f in bm.faces if f[region] in (1,2,4)
               and all(.32<side*v.co.x<1.45 and 2.61<-v.co.y<3.57 and v.co.z<-.30 for v in f.verts)]
        old=set(v for f in patch for v in f.verts)
        count=Counter(e for f in patch for e in f.edges)
        border=[e for e,n in count.items() if n==1]
        points=sorted({v for e in border for v in e.verts},key=lambda v:v.index)
        slot={v:i for i,v in enumerate(points)}
        edges=[(slot[e.verts[0]],slot[e.verts[1]]) for e in border]
        fixed3=np.array([(side*v.co.x,v.co.z,-v.co.y) for v in points]);tilt=.7
        xy=np.column_stack((fixed3[:,0],fixed3[:,1]+tilt*fixed3[:,2]))
        sample=np.array([(x,y) for x in np.arange(np.ceil(xy[:,0].min()/.03)*.03,xy[:,0].max(),.03)
                       for y in np.arange(np.ceil(xy[:,1].min()/.03)*.03,xy[:,1].max(),.03)])
        sample=sample[_inside_patch(sample,edges,xy)]
        vv,_,ff,orig,_,_=delaunay_2d_cdt([Vector(p) for p in np.vstack((xy,sample))],edges,[],0,1e-8)
        chart=np.array(vv)
        keep=_inside_patch(np.array([chart[list(f)].mean(0) for f in ff]),edges,xy)
        fs=[f for f,k in zip(ff,keep) if k]
        fixed=np.zeros(len(vv),bool);depth=np.zeros(len(vv));mapping={}
        for i,ids in enumerate(orig):
            source=[j for j in ids if j<len(points)]
            assert len(source)<=1,'Merged lower cowl boundary'
            if source:
                j=source[0];fixed[i]=True;depth[i]=fixed3[j,2];mapping[i]=points[j]
        counts=Counter(tuple(sorted((a,b))) for f in fs for a,b in zip(f,f[1:]+f[:1]))
        boundary={e for e,n in counts.items() if n==1}
        actual={tuple(sorted((mapping[a],mapping[b]),key=id)) for a,b in boundary if a in mapping and b in mapping}
        expected={tuple(sorted(e.verts,key=id)) for e in border}
        assert actual==expected and len(boundary)==len(expected),('Changed lower boundary',len(actual),len(expected),len(boundary))
        weights={}
        for f in fs:
            for k in range(3):
                ia,ib,ic=f[k],f[(k+1)%3],f[(k+2)%3]
                a,b=chart[ia]-chart[ic],chart[ib]-chart[ic]
                cot=float(a@b)/max(1e-12,abs(a[0]*b[1]-a[1]*b[0]))
                key=tuple(sorted((ia,ib)));weights[key]=weights.get(key,0)+cot*.5
        links=np.array(list(weights));a,b=links.T;w=np.maximum(0,np.array(list(weights.values())))
        total=np.bincount(np.r_[a,b],weights=np.r_[w,w],minlength=len(vv))
        active={j for f in fs for j in f};free=np.array(sorted(active-set(np.flatnonzero(fixed))))
        lap=np.eye(len(vv));lap[a,b]-=w/np.maximum(total[a],1e-12);lap[b,a]-=w/np.maximum(total[b],1e-12)
        depth[free]=np.linalg.solve(lap[np.ix_(free,free)],-lap[np.ix_(free,fixed)]@depth[fixed])
        if side==1:
            refxy=chart.tolist();refdepth=depth.tolist();reffaces=list(fs)
            chosen=set(patch)
            for face in bm.faces:
                if face in chosen or face[region] not in (1,2,4):continue
                if not all(.20<v.co.x<1.60 and 2.40<-v.co.y<3.80 and v.co.z<-.20 for v in face.verts):continue
                start=len(refxy)
                for v in face.verts:
                    refxy.append((v.co.x,v.co.z-tilt*v.co.y));refdepth.append(-v.co.y)
                for k in range(1,len(face.verts)-1):reffaces.append((start,start+k,start+k+1))
            field=(BVHTree.FromPolygons([(x,y,0) for x,y in refxy],reffaces),np.array(refxy),reffaces,np.array(refdepth))
        else:
            tree,refxy,reffaces,refdepth=field
            for i in free:
                q,n,j,d=tree.find_nearest(Vector((*chart[i],0)))
                tri=np.array(reffaces[j]);a,b,c=refxy[tri]
                st=np.linalg.solve(np.column_stack((b-a,c-a)),np.array(q[:2])-a)
                depth[i]=np.array((1-st.sum(),*st))@refdepth[tri]
        for i in active:
            if i not in mapping:
                x,s=chart[i];z=depth[i];mapping[i]=bm.verts.new((side*x,-z,s-tilt*z))
        for f in patch:bm.faces.remove(f)
        for f in fs:
            poly=[mapping[i] for i in f]
            if side<0:poly.reverse()
            face=bm.faces.new(poly);face[region]=4;face[facet]=0
            face.material_index=5;face.smooth=True;face[fresh]=1
            for l in face.loops:l[uv].uv=((l.vert.co.x+7)/14,(-l.vert.co.y+9.5)/19)
        for e in list(bm.edges):
            if not e.link_faces:bm.edges.remove(e)
        for v in old:
            if v.is_valid and not v.link_edges:bm.verts.remove(v)
        stats.append({'side':side,'removed_faces':len(patch),'added_triangles':len(fs)})
    bm.normal_update()
    for f in bm.faces:
        if f[fresh]:
            for l in f.loops:l[normal]=l.vert.normal
    bm.to_mesh(me);bm.free();me.update()
    me.normals_split_custom_set([a.vector[:] for a in me.attributes['retained_corner_normal'].data])
    me.attributes.remove(me.attributes['retained_corner_normal'])
    return stats


def build_broad_walls(mesh,body,corners,refine_body=True):
    from aircraft_inlet import REFERENCE_THROAT,contracting_panel,shade_panels
    from aircraft_topology import planar_patch
    from collections import Counter
    import json
    if refine_body:
        assert 'inlet_walls_v95' not in body,'The cowl has already been extended'
        outline,report=extend_lower_boundary(body,np.asarray(corners))
    else:
        report=json.loads(body['inlet_walls_v95']);outline=np.array(report['outline'])
    me=body.data;p=np.array([(v.co.x,v.co.z,-v.co.y) for v in me.vertices])
    count=Counter(tuple(sorted((a,b))) for f in me.polygons for a,b in zip(f.vertices,list(f.vertices[1:])+[f.vertices[0]]))
    boundary={i for e,n in count.items() if n==1 for i in e}
    outer=[]
    for a,b in zip(outline,np.roll(outline,-1,axis=0)):
        e=b-a;t=np.clip((p-a)@e/(e@e),0,1)
        ids=[i for i in boundary if np.linalg.norm(p[i]-a-t[i]*e)<2e-6]
        ids=sorted(ids,key=lambda i:t[i]);assert len(ids)>1
        outer.append(p[ids])
    # The dimensions and orientation of the black quadrilateral are retained.
    # Its small frontal adjustment aligns the top nearer to the reference.
    n=np.cross(corners[1]-corners[0],corners[2]-corners[0]);n/=np.linalg.norm(n)
    if n[2]<0:n=-n
    throat=REFERENCE_THROAT-REFERENCE_THROAT.mean(0)+np.asarray(corners).mean(0)+np.array((THROAT_OFFSET_X,THROAT_OFFSET_Y,-WALL_RECESS/n[2]))
    sample=lambda a,b:np.linspace(a,b,max(1,int(np.ceil(np.linalg.norm(b-a)/.045)))+1)
    inners=[sample(a,b) for a,b in zip(throat,np.roll(throat,-1,axis=0))]
    inner_corner=[throat[i] for i in (0,1,2,3,0)]
    seams=[sample(a[0],b) for a,b in zip(outer,inner_corner)]
    vertices=[];faces=[];normals=[];labels=[]
    for k in range(4):
        pv,pf,pn=contracting_panel(outer[k],inners[k],seams[k],seams[(k+1)%5])
        start=len(vertices);vertices.extend(pv);normals.extend(pn)
        faces.extend(tuple(start+i for i in f) for f in pf);labels.extend([k]*len(pf))
    # The complete lower black edge meets one broad bottom panel. Close only
    # the small inboard corner with a planar triangle, instead of putting an
    # arbitrary diagonal fold across the middle of the bottom wall.
    border=np.concatenate((outer[4][:-1],seams[0][:-1],seams[4][:0:-1]))
    pv,pf=planar_patch(border,spacing=.035);pv=np.array(pv)
    normal=np.cross(outline[0]-outline[4],throat[0]-outline[4]);normal/=np.linalg.norm(normal)
    if normal[2]<0:normal=-normal
    start=len(vertices);vertices.extend(pv);normals.extend([normal]*len(pv))
    faces.extend(tuple(start+i for i in f) for f in pf);labels.extend([4]*len(pf))
    cv,cf=planar_patch(np.concatenate([a[:-1] for a in inners]))
    for side,name in ((1,'port'),(-1,'starboard')):
        mirror=lambda ps:[(side*x,y,z) for x,y,z in ps]
        rim=mesh('intake_rim_'+name,mirror(vertices),faces,'intake_wall',True,weld=True,face_regions=labels)
        shade_panels(rim,vertices,normals,{'faces':faces,'panels':labels},side)
        mesh('intake_blank_'+name,mirror(cv),cf,'intake_black',False,weld=True)
    report.update(throat=throat.tolist(),recess=WALL_RECESS,wall_patches=5,semantic_walls=4,
                  wall_revision='continuous-bottom-inboard-corner-v96',bottom_wall_patches=1,
                  inboard_corner_patch='planar triangle',throat_offset_xy=[THROAT_OFFSET_X,THROAT_OFFSET_Y])
    body['inlet_walls_v95']=json.dumps(report)
    return report


def finish_broad_inlets(body,mesh,parts):
    """Final asset-build step, after the outer skin and normals are finished."""
    import bpy
    from aircraft_surfaces import INLET_CORNERS
    order={o.name:i for i,o in enumerate(parts)}
    targets=[o for o in parts if o.name.startswith(('intake_rim_','intake_blank_'))]
    assert len(targets)==4
    for o in targets:
        parts.remove(o);data=o.data;bpy.data.objects.remove(o,do_unlink=True)
        if data.users==0:bpy.data.meshes.remove(data)
    report=build_broad_walls(mesh,body,INLET_CORNERS)
    parts.sort(key=lambda o:order[o.name])
    return report
