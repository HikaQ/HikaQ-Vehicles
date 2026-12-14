"""Straight upper/lower rim boundaries for the drawing's re-entrant strake."""
from collections import Counter
import numpy as np
from aircraft_reference import PLANFORM_NOTCH


def straighten_rims(points,inverse,faces,regions,edge_height,protected=()):
    result=points.copy()
    plane=np.linalg.solve(np.array([[x,z,1.] for x,z in PLANFORM_NOTCH]),
                          np.array([.315,.343,.30365]))
    chart=np.column_stack((np.abs(points[:,0]),points[:,2]))
    walls=[tuple(inverse[j] for j in f) for f,r in zip(faces,regions) if r==5]
    profiles=[]
    for a,b in zip(PLANFORM_NOTCH,PLANFORM_NOTCH[1:]+PLANFORM_NOTCH[:1]):
        a=np.array(a);edge=np.array(b)-a;length=np.linalg.norm(edge)
        t=(chart-a)@edge/(length*length)
        distance=np.abs((chart[:,0]-a[0])*edge[1]-(chart[:,1]-a[1])*edge[0])/length
        selected=[f for f in walls if all(distance[j]<2e-6 for j in f)
                  and -.00001<np.mean(t[list(f)])<1.00001]
        counts=Counter(tuple(sorted((i,j))) for f in selected for i,j in zip(f,f[1:]+f[:1]))
        boundary=np.array([pair for pair,count in counts.items() if count==1],dtype=int)
        assert len(boundary), 'Missing cut-rim profile'
        ts=t[boundary];ys=points[boundary,1]
        profiles.append((a,edge,t,ts,ys,{i for f in selected for i in f}))

    def bounds(profile,s):
        _,_,_,ts,ys,_=profile
        ds=ts[:,1]-ts[:,0]
        valid=(s>=ts.min(axis=1)-1e-7)&(s<=ts.max(axis=1)+1e-7)
        ordinary=valid&(np.abs(ds)>1e-10)
        k=np.clip((s-ts[ordinary,0])/ds[ordinary],0,1)
        hits=list(ys[ordinary,0]+k*(ys[ordinary,1]-ys[ordinary,0]))
        hits.extend(ys[valid&~ordinary].ravel())
        assert hits, ('No cut-rim section',float(s))
        return min(hits),max(hits)

    def target(p,profile,s):
        low,high=bounds(profile,s);depth=high-low
        top=np.dot([abs(p[0]),p[2],1.],plane)
        # Bring the front of the notch back onto the adjoining chine. The old
        # roof plane sat above that rail and exposed a broken-looking step.
        blend=np.clip((p[2]-3.80)/.23,0,1)
        blend=blend**3*(blend*(6*blend-15)+10)
        top+=(edge_height(p[2])-top)*blend
        return top+(p[1]-high)*min(1.,.004/max(depth,1e-12))

    # Carry the same section through the tiny corner band. Compressing only
    # the Boolean wall leaves neighbouring skin vertices criss-crossing it.
    tip=np.array(PLANFORM_NOTCH[2]);profile=profiles[1]
    for i,p in enumerate(points):
        if i in protected:continue
        distance=np.linalg.norm(chart[i]-tip)
        if distance>=.18:continue
        s=np.clip(profile[2][i],profile[3].min(),profile[3].max())
        w=np.clip((.18-distance)/.14,0,1);w=w*w*w*(w*(6*w-15)+10)
        result[i,1]+=w*(target(p,profile,s)-p[1])
    updates={}
    for profile in profiles:
        for i in profile[5]:updates.setdefault(i,[]).append(target(points[i],profile,profile[2][i]))
    for i,values in updates.items():
        if i not in protected:result[i,1]=sum(values)/len(values)
    return result


def support_upper_rim(points,inverse,faces,regions):
    """Keep the smooth upper skin above the thin rim's roof at its acute join.

    Unconstrained curvature fairing can dip below that roof beside the fixed
    aperture. Use a differentiable height envelope, pinning the cut boundaries
    and preserving all planform coordinates. No extra overlapping face is added.
    """
    plane=np.linalg.solve(np.array([[x,z,1.] for x,z in PLANFORM_NOTCH]),
                          np.array([.315,.343,.30365]))
    upper={int(inverse[i]) for f,r in zip(faces,regions) if r==0 for i in f}
    walls={int(inverse[i]) for f,r in zip(faces,regions) if r in (3,5,7) for i in f}
    result=points.copy();count=0
    for i in upper-walls:
        x,y,z=points[i]
        distance=np.linalg.norm(np.array([abs(x),z])-PLANFORM_NOTCH[1])
        w=np.clip((.45-distance)/.20,0,1);w=w**3*(w*(6*w-15)+10)
        if w==0:continue
        roof=np.dot([abs(x),z,1.],plane);d=y-roof
        target=roof+.5*(d+np.sqrt(d*d+.003**2))
        result[i,1]+=w*(target-y);count+=1
    print('UPPER RIM SUPPORT:',count,'vertices; max height change',
          float(np.max(abs(result[:,1]-points[:,1]))),flush=True)
    return result


def separate_inlet_roof(vertices,faces,regions,edge_height):
    """Give the enlarged mouth a supported thin roof instead of overlapping skins."""
    points,inverse=np.unique(np.round(vertices,9),axis=0,return_inverse=True)
    upper={int(inverse[i]) for f,r in zip(faces,regions) if r==0 for i in f}
    lower={int(inverse[i]) for f,r in zip(faces,regions) if r in (1,2,4) for i in f}
    walls={int(inverse[i]) for f,r in zip(faces,regions) if r in (3,5,7) for i in f}
    edges=Counter(tuple(sorted((int(inverse[a]),int(inverse[b])))) for f in faces
                  for a,b in zip(f,f[1:]+f[:1]) if inverse[a]!=inverse[b])
    boundary={i for edge,n in edges.items() if n==1 for i in edge}
    chart=np.array([[x,z,1.] for x,z in PLANFORM_NOTCH])
    old_plane=np.linalg.solve(chart,np.array([.315,.343,.30365]))
    roof_plane=np.linalg.solve(chart,np.array([edge_height(PLANFORM_NOTCH[0][1]),.343,.30365]))
    # Both sides of the cut wall need the same linear height law. The former
    # curved front blend was sampled at different positions by its two skins,
    # leaving a variable-thickness ledge even after each vertex was corrected.
    result=points.copy()
    segments=[(np.array(a),np.array(b)-a) for a,b in zip(PLANFORM_NOTCH,PLANFORM_NOTCH[1:]+PLANFORM_NOTCH[:1])]
    for i,(x,y,z) in enumerate(points):
        if i in boundary or not .7<abs(x)<1.8 or not 3.3<z<4.5 or not .18<y<.6:continue
        q=np.array([abs(x),z])
        distance=min(np.linalg.norm(q-a-np.clip((q-a)@e/(e@e),0,1)*e) for a,e in segments)
        w=np.clip((.10-distance)/.07,0,1);w=w*w*w*(w*(6*w-15)+10)
        old=np.dot((abs(x),z,1),old_plane)
        t=np.clip((z-3.80)/.23,0,1);t=t*t*t*(t*(6*t-15)+10)
        old+=(edge_height(z)-old)*t
        result[i,1]+=w*(np.dot((abs(x),z,1),roof_plane)-old)
    points=result.copy()
    a=np.array(PLANFORM_NOTCH[1]);b=np.array(PLANFORM_NOTCH[2]);edge=b-a
    changed=0;largest=0.
    for i in (upper|lower)-boundary:
        x,y,z=points[i]
        if not .94<abs(x)<1.74 or not 3.3<z<3.98:continue
        q=np.array([abs(x),z]);t=np.clip((q-a)@edge/(edge@edge),0,1)
        distance=np.linalg.norm(q-a-t*edge)
        w=np.clip((.16-distance)/.08,0,1);w=w*w*w*(w*(6*w-15)+10)
        if w==0:continue
        roof=np.dot((abs(x),z,1),roof_plane)
        if i in walls:
            # Use skin ownership, not whichever old height happened to be
            # higher. The enlarged mouth exposed a reversed thin-wall section
            # where the old height-based compression swapped roof and floor.
            target=roof if i in upper else roof-.004
        elif i in upper:
            d=y-roof;target=roof+.5*(d+np.sqrt(d*d+.001**2))
        else:
            ceiling=roof-.004;d=y-ceiling;target=ceiling+.5*(d-np.sqrt(d*d+.001**2))
        result[i,1]+=w*(target-y);changed+=1;largest=max(largest,abs(w*(target-y)))
    print('INLET ROOF CLEARANCE:',changed,'samples; maximum correction',float(largest),flush=True)
    return [tuple(p) for p in result[inverse]]
