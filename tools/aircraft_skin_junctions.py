"""Fair local upper-skin junctions without rounding design edges or moving cuts.

The final projected chart is used after all layout warps and Boolean cuts.
Only height is solved: inlet/wing planform, canopy rails and moving-part rims
remain hard constraints. The lower reference facets are not part of this pass.
"""
import numpy as np


def _inside_patch(centers, edges, xy):
    inside=np.zeros(len(centers),dtype=bool)
    x,z=centers.T
    for ia,ib in edges:
        a,b=xy[ia],xy[ib]
        if abs(b[1]-a[1])<1e-12:continue
        cross=((a[1]>z)!=(b[1]>z))&(x<(b[0]-a[0])*(z-a[1])/(b[1]-a[1])+a[0])
        inside^=cross
    return inside


def _patch_mask(p):
    x=np.abs(p[:,0]);z=p[:,2]
    inlet=(x>.56)&(x<1.68)&(z>3.10)&(z<4.34)
    wing=(x>.82)&(x<2.85)&(z>-5.18)&(z<1.65)
    tail=(x>.75)&(x<1.86)&(z>-6.42)&(z<-4.60)
    # Continue the chart around the windshield sill and aft canopy shoulder.
    # The actual glazing/rail boundary and the first adjoining face row stay
    # fixed in _retopologize, so this only relaxes the surrounding outer skin.
    forebody=(x>.025)&(x<1.70)&(z>1.60)&(z<7.45)
    from aircraft_surfaces import canopy_at
    # The seal/latch fittings occupy a finite collar outside the open rail,
    # rather than just its boundary vertices. Keep that seating strip intact.
    for i in np.flatnonzero(forebody & (z>3.83) & (z<6.66)):
        if x[i]<float(canopy_at(z[i])[0])+.08:forebody[i]=False
    return inlet|wing|tail|forebody


def _retopologize(body):
    import bmesh
    from mathutils import Vector
    from mathutils.geometry import delaunay_2d_cdt
    from collections import Counter
    bm=bmesh.new();bm.from_mesh(body.data);bm.verts.ensure_lookup_table()
    region=bm.faces.layers.int['skin_region'];facet=bm.faces.layers.int['skin_facet']
    p=np.array([(v.co.x,v.co.z,-v.co.y) for v in bm.verts])
    selected=_patch_mask(p);all_free=set();removed=0;added=0
    # Retain the original first row of faces against a chine or cut. A planar
    # Delaunay solve can otherwise change the normal support of a sharply
    # turning boundary into a sawtooth strip, despite identical edge positions.
    collar={v for f in bm.faces if f[region]!=0 or f[facet] for v in f.verts}
    # The cockpit opening has no adjoining outer-skin face. Its first row
    # supports the glazing seal and latch tabs, so preserve that row too.
    collar.update(v for e in bm.edges if len(e.link_faces)!=2 for v in e.verts)
    for side in (1,-1):
        patch=[f for f in bm.faces if f[region]==0 and not f[facet]
               and all(selected[v.index] and side*v.co.x>0 and v not in collar for v in f.verts)]
        points=sorted({v for f in patch for v in f.verts},key=lambda v:v.index)
        slot={v:i for i,v in enumerate(points)}
        counts=Counter(tuple(sorted((slot[e.verts[0]],slot[e.verts[1]]))) for f in patch for e in f.edges)
        boundary=[e for e,n in counts.items() if n==1]
        xy=np.array([(v.co.x,-v.co.y) for v in points])
        vv,_,ff,original,_,_=delaunay_2d_cdt([Vector(v) for v in xy],boundary,[],0,1e-8)
        coords=np.array(vv);centers=np.array([coords[list(f)].mean(axis=0) for f in ff])
        keep=_inside_patch(centers,boundary,xy)
        # Reuse the exact old vertices. All cut/boundary samples are retained,
        # so the replacement cannot leave a T junction at the unchanged skin.
        remap=[]
        for sources in original:
            assert sources,'Unexpected new junction intersection'
            assert len(sources)==1,'Overlapping junction chart vertices'
            remap.append(points[sources[0]])
        # Float-rounding can turn three collinear boundary samples into an
        # almost zero-width exterior ear. Reject it before face construction.
        boundary_ids={j for e in boundary for j in e}
        for i,f in enumerate(ff):
            if not keep[i] or not all(original[j][0] in boundary_ids for j in f):continue
            a,b,c=xy[[original[j][0] for j in f]]
            cross=abs((b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0]))
            longest=max(np.linalg.norm(b-a),np.linalg.norm(c-a),np.linalg.norm(c-b))
            if cross/max(longest,1e-12)<1e-6:keep[i]=False
        new_counts=Counter(tuple(sorted((original[a][0],original[b][0])))
                           for f,k in zip(ff,keep) if k for a,b in zip(f,f[1:]+f[:1]))
        assert max(new_counts.values())==2,'Overlapping junction triangles'
        assert {e for e,n in new_counts.items() if n==1}==set(boundary),'Junction boundary changed'
        retained={i for f,k in zip(ff,keep) if k for i in f}
        assert all(any(j in original[i] for i in retained) for e in boundary for j in e),'Lost junction boundary sample'
        free={v.index for v in points}-{points[i].index for e in boundary for i in e}
        all_free.update(free)
        removed+=len(patch)
        for f in patch:bm.faces.remove(f)
        for f,k in zip(ff,keep):
            if not k:continue
            poly=[remap[i] for i in f]
            a,b,c=[v.co for v in poly]
            if (b-a).cross(c-a).z<0:poly.reverse()
            face=bm.faces.new(poly);face[region]=0;face[facet]=0;face.smooth=True;added+=1
    bm.normal_update();bm.to_mesh(body.data);bm.free();body.data.update()
    print('JUNCTION RETOPOLOGY:',removed,'polygons ->',added,'triangles',flush=True)
    return all_free,removed,added


def finish_upper_junctions(body):
    from aircraft_fairing import mirror_map, symmetrise
    from mathutils.kdtree import KDTree
    free,removed,added=_retopologize(body)
    me=body.data
    p=np.array([(v.co.x,v.co.z,-v.co.y) for v in me.vertices])
    reg=me.attributes['skin_region'].data
    faces=[tuple(f.vertices) for f in me.polygons if reg[f.index].value==0]
    owned={i for f in faces for i in f}
    other={i for f in me.polygons if reg[f.index].value!=0 for i in f.vertices}
    # Cut edges and the thin chine belong to separate normal fans. Keep all
    # their shared positions exact, not just the corners of the opening.
    fixed=owned&other
    mask=np.zeros(len(p));mask[list(free)]=1
    mask[list(set(range(len(p)))-owned)]=0
    mask[list(fixed)]=0
    # A physical-area weighted quadratic fit preserves broad section curvature
    # without inheriting the ill-conditioned vertical ears of the old mesh.
    # C2 blending to the fixed collar keeps the neighbouring tangent intact.
    chart=np.column_stack((p[:,0],p[:,2],np.zeros(len(p))))
    tree=KDTree(len(owned))
    for i in owned:tree.insert(chart[i],i)
    tree.balance()
    fixed_tree=KDTree(len(owned-free))
    for i in owned-free:fixed_tree.insert(chart[i],i)
    fixed_tree.balance()
    area=np.zeros(len(p))
    for f in faces:
        xy=p[list(f)][:,[0,2]]
        a=.5*abs(np.sum(xy[:,0]*np.roll(xy[:,1],-1)-xy[:,1]*np.roll(xy[:,0],-1)))
        for i in f:area[i]+=a/len(f)
    result=p.copy();fits=[]
    for i in np.flatnonzero(mask):
        distance=fixed_tree.find(chart[i])[2]
        t=min(1.,distance/.30);blend=t*t*t*(t*(t*6-15)+10)
        if blend<1e-7:continue
        radius=.48
        near=tree.find_range(chart[i],radius)
        ids=np.array([j for _,j,d in near],dtype=int)
        q=(chart[ids,:2]-chart[i,:2])/radius
        d2=np.sum(q*q,axis=1)
        weight=np.maximum(0,1-d2)**3*area[ids]
        basis=np.column_stack((np.ones(len(ids)),q[:,0],q[:,1],q[:,0]**2,q[:,0]*q[:,1],q[:,1]**2))
        system=basis.T@(basis*weight[:,None])
        if np.linalg.cond(system)>1e9:continue
        kernel=np.linalg.solve(system,basis.T*weight)[0]
        fits.append((i,ids,kernel,blend))
    for _ in range(3):
        old=result[:,1].copy()
        for i,ids,kernel,blend in fits:
            delta=float(kernel@old[ids]-old[i])
            result[i,1]+=.80*blend*.08*np.tanh(delta/.08)
    assert np.max(abs(result[:,1]-p[:,1]))<.15,'Excessive junction change'
    result=symmetrise(result,mirror_map(p,tolerance=6))
    result[:,[0,2]]=p[:,[0,2]]
    result[mask==0]=p[mask==0]
    delta=result[:,1]-p[:,1]
    for v,y in zip(me.vertices,result[:,1]):v.co.z=float(y)
    me.update()
    report={'changed_vertices':int(np.sum(abs(delta)>1e-7)),
            'maximum_height_change_model_units':float(np.max(abs(delta))),
            'planform_unchanged':bool(np.array_equal(result[:,[0,2]],p[:,[0,2]])),
            'fixed_junction_vertices':len(fixed),'removed_polygons':removed,'added_triangles':added}
    print('UPPER JUNCTIONS:',report,flush=True)
    return report
