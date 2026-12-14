"""Rebuild the cowl beside the shared roof/mouth corner in one regular chart."""
from collections import Counter
import numpy as np


def finish_inlet_join(body):
    import bmesh
    from mathutils import Vector
    from mathutils.geometry import delaunay_2d_cdt
    from aircraft_skin_junctions import _inside_patch
    from aircraft_surfaces import outer_width
    bm=bmesh.new();bm.from_mesh(body.data);bm.verts.ensure_lookup_table()
    region=bm.faces.layers.int['skin_region'];facet=bm.faces.layers.int['skin_facet']
    removed=added=0
    for side in (1,-1):
        # This is the outer cowl only. The inner cheek, authored front facets,
        # mouth's four boundary edges, and both thin roof rails remain exact.
        # Reusing the former interior points would retain the crossed fan left
        # by stretching the old cowl to the now-shared outer roof corner.
        patch=[f for f in bm.faces if f[region] in (1,4) and not f[facet]
               and all(1.30<side*v.co.x<2.15 and 2.7<-v.co.y<3.98 for v in f.verts)]
        old=set(v for f in patch for v in f.verts)
        count=Counter(e for f in patch for e in f.edges)
        boundary=[e for e,n in count.items() if n==1]
        points=sorted({v for e in boundary for v in e.verts},key=lambda v:v.index)
        slot={v:i for i,v in enumerate(points)}
        edges=[(slot[e.verts[0]],slot[e.verts[1]]) for e in boundary]
        fixed3=np.array([(side*v.co.x,v.co.z,-v.co.y) for v in points])
        tilt=.70
        xy=np.column_stack((fixed3[:,0],fixed3[:,1]+tilt*fixed3[:,2]))
        sample=np.array([(x,y) for x in np.arange(xy[:,0].min()+.02,xy[:,0].max(),.04)
                        for y in np.arange(xy[:,1].min()+.02,xy[:,1].max(),.04)])
        sample=sample[_inside_patch(sample,edges,xy)]
        vv,_,ff,orig,_,_=delaunay_2d_cdt([Vector(p) for p in np.vstack((xy,sample))],edges,[],0,1e-8)
        chart=np.array(vv)
        keep=_inside_patch(np.array([chart[list(f)].mean(axis=0) for f in ff]),edges,xy)
        fs=[f for f,k in zip(ff,keep) if k]
        fixed=np.zeros(len(vv),dtype=bool);depth=np.zeros(len(vv));mapping={}
        for i,ids in enumerate(orig):
            sources=[j for j in ids if j<len(points)]
            assert len(sources)<=1,'Merged inlet join boundary samples'
            if sources:
                j=sources[0];fixed[i]=True;depth[i]=fixed3[j,2];mapping[i]=points[j]
        counts=Counter(tuple(sorted((a,b))) for f in fs for a,b in zip(f,f[1:]+f[:1]))
        new_boundary={e for e,n in counts.items() if n==1}
        actual={tuple(sorted((mapping[a],mapping[b]),key=lambda v:v.index)) for a,b in new_boundary
                if a in mapping and b in mapping}
        expected={tuple(sorted(e.verts,key=lambda v:v.index)) for e in boundary}
        if actual!=expected or len(new_boundary)!=len(expected):
            print('MISSING BOUNDARY',[[list(v.co) for v in e] for e in expected-actual],flush=True)
            print('EXTRA BOUNDARY',[[chart[i].tolist() for i in e] for e in new_boundary if not all(i in mapping for i in e)],flush=True)
        assert actual==expected and len(new_boundary)==len(expected),('Inlet chart boundary changed',len(actual),len(expected),len(new_boundary))
        weights={}
        for f in fs:
            for k in range(3):
                ia,ib,ic=f[k],f[(k+1)%3],f[(k+2)%3]
                a,b=chart[ia]-chart[ic],chart[ib]-chart[ic]
                cot=float(a@b)/max(1e-12,abs(a[0]*b[1]-a[1]*b[0]))
                key=tuple(sorted((ia,ib)));weights[key]=weights.get(key,0)+cot*.5
        links=np.array(list(weights));a,b=links.T;w=np.maximum(0.,np.array(list(weights.values())))
        total=np.bincount(np.r_[a,b],weights=np.r_[w,w],minlength=len(vv))
        active={j for f in fs for j in f};free=np.array(sorted(active-set(np.flatnonzero(fixed))))
        lap=np.eye(len(vv));lap[a,b]-=w/np.maximum(total[a],1e-12);lap[b,a]-=w/np.maximum(total[b],1e-12)
        depth[free]=np.linalg.solve(lap[np.ix_(free,free)],-lap[np.ix_(free,fixed)]@depth[fixed])
        for i in active:
            if i not in mapping:
                x,s=chart[i];z=depth[i];mapping[i]=bm.verts.new((side*x,-z,s-tilt*z))
        removed+=len(patch)
        for f in patch:bm.faces.remove(f)
        for f in fs:
            poly=[mapping[i] for i in f]
            # Chart positive winding is the lower/outside face on the port side.
            if side<0:poly.reverse()
            face=bm.faces.new(poly);c=face.calc_center_median()
            face[region]=4 if 2.70<-c.y<4.62 and abs(c.x)<outer_width(-c.y)-.28 else 1
            face[facet]=0;face.smooth=True;added+=1
        for e in list(bm.edges):
            if not e.link_faces:bm.edges.remove(e)
        for v in old:
            if v.is_valid and not v.link_edges:bm.verts.remove(v)
    bm.normal_update();bm.to_mesh(body.data);bm.free();body.data.update()
    report={'removed_polygons':removed,'added_triangles':added,'opening_and_outer_boundary_fixed':True}
    print('INLET JOIN RETOPOLOGY:',report,flush=True)
    return report
