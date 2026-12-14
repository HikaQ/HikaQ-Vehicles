"""Exact vertical-prism cutouts in the shared skin, with closed cut walls.

Retain every boundary vertex so cutouts do not introduce T junctions. The
operation is used for the re-entrant shoulder notch and the moving wing panels.
"""
import math
from collections import Counter, defaultdict
import numpy as np

def subtract_prism(vertices, faces, regions, polygon, wall_region=4):
    vertices=list(vertices)
    polygon=[tuple(p) for p in polygon]
    area=sum(a[0]*b[1]-b[0]*a[1] for a,b in zip(polygon,polygon[1:]+polygon[:1]))
    if area<0:polygon.reverse()
    edges=list(zip(polygon,polygon[1:]+polygon[:1]))
    xmin=min(p[0] for p in polygon);xmax=max(p[0] for p in polygon)
    zmin=min(p[1] for p in polygon);zmax=max(p[1] for p in polygon)
    keys={}
    def key(p):return tuple(round(float(c),8) for c in p)
    for i,p in enumerate(vertices):keys.setdefault(key(p),i)
    def index(p):
        k=key(p)
        if k not in keys:keys[k]=len(vertices);vertices.append(tuple(float(c) for c in p))
        return keys[k]
    def distance(p,e):
        a,b=e
        return ((b[0]-a[0])*(p[2]-a[1])-(b[1]-a[1])*(abs(p[0])-a[0]))/math.dist(a,b)
    def split(poly,e):
        inside=[];outside=[]
        for a,b in zip(poly,poly[1:]+poly[:1]):
            da,db=distance(a,e),distance(b,e)
            ia,ib=da>=-1e-10,db>=-1e-10
            (inside if ia else outside).append(a)
            if ia!=ib:
                t=da/(da-db);p=tuple(a[k]+(b[k]-a[k])*t for k in range(3))
                inside.append(p);outside.append(p)
        return inside,outside
    def append_poly(poly,reg):
        ids=[]
        for p in poly:
            j=index(p)
            if not ids or ids[-1]!=j:ids.append(j)
        if len(ids)>1 and ids[0]==ids[-1]:ids.pop()
        if len(set(ids))<3:return
        vec=np.array([vertices[j] for j in ids]);a=vec[0]
        if sum(np.linalg.norm(np.cross(vec[k]-a,vec[k+1]-a)) for k in range(1,len(vec)-1))<1e-12:return
        result.append(tuple(ids));labels.append(reg)
    result=[];labels=[]
    for f,reg in zip(faces,regions):
        p=[vertices[j] for j in f]
        xx=[abs(v[0]) for v in p];zz=[v[2] for v in p]
        if max(xx)<xmin-1e-9 or min(xx)>xmax+1e-9 or max(zz)<zmin-1e-9 or min(zz)>zmax+1e-9:
            result.append(f);labels.append(reg);continue
        remaining=p
        first=len(result)
        for edge in edges:
            if len(remaining)<3:break
            remaining,outside=split(remaining,edge)
            append_poly(outside,reg)
        if len(remaining)<3:
            result[first:]=[f];labels[first:]=[reg]

    # Clipping may subdivide an original edge on only one of its two faces.
    # Propagate every inserted point to the neighbour before building walls.
    # Without this step, apparently sealed panels retained hidden T junctions.
    from mathutils import Vector
    from mathutils.kdtree import KDTree
    kd=KDTree(len(vertices))
    for j,p in enumerate(vertices):kd.insert(Vector(p),j)
    kd.balance()
    refined=[]
    for f in result:
        ring=[]
        for a,b in zip(f,f[1:]+f[:1]):
            ring.append(a)
            pa=Vector(vertices[a]);pb=Vector(vertices[b]);delta=pb-pa
            length=delta.length
            if length<1e-8:continue
            mid=(pa+pb)*.5;between=[]
            for point,j,_ in kd.find_range(mid,length*.5+2e-6):
                if j==a or j==b:continue
                t=(point-pa).dot(delta)/(length*length)
                if 1e-7<t<1-1e-7 and (point-(pa+delta*t)).length<2e-6:
                    between.append((t,j))
            ring.extend(j for _,j in sorted(between))
        refined.append(tuple(dict.fromkeys(ring)))
    result=refined
    canonical=[keys[key(v)] for v in vertices]
    counts=Counter()
    for f in result:
        for a,b in zip(f,f[1:]+f[:1]):
            a,b=canonical[a],canonical[b]
            if a!=b:counts[tuple(sorted((a,b)))]+=1
    boundary=[e for e,n in counts.items() if n==1]
    for side in (-1,1):
        for plane in edges:
            selected=[]
            for a,b in boundary:
                pa,pb=vertices[a],vertices[b]
                if pa[0]*side<0 or pb[0]*side<0:continue
                if abs(distance(pa,plane))>2e-6 or abs(distance(pb,plane))>2e-6:continue
                mid=tuple((pa[k]+pb[k])/2 for k in range(3))
                if all(distance(mid,e)>-2e-6 for e in edges):selected.append((a,b))
            links=defaultdict(set)
            for a,b in selected:links[a].add(b);links[b].add(a)
            # Adjacent cut planes meet along a vertical line. Join the top
            # and bottom chain endpoints there before triangulating a wall;
            # capping each open chain alone merely fills a sliver of skin.
            ends=[v for v in links if len(links[v])==1]
            for a in ends:
                if len(links[a])!=1:continue
                matches=[b for b in ends if b!=a and len(links[b])==1
                         and math.hypot(vertices[a][0]-vertices[b][0],vertices[a][2]-vertices[b][2])<2e-6]
                if matches:
                    b=min(matches,key=lambda b:abs(vertices[a][1]-vertices[b][1]))
                    links[a].add(b);links[b].add(a)
            todo=set(links)
            while todo:
                seed=todo.pop();component={seed};stack=[seed]
                while stack:
                    for nxt in links[stack.pop()]:
                        if nxt not in component:
                            component.add(nxt);todo.discard(nxt);stack.append(nxt)
                ends=[v for v in component if len(links[v])==1]
                assert all(len(links[v])<=2 for v in component), 'Branching cut wall'
                assert len(ends) in (0,2), ('Unclosed cut wall',len(ends),polygon)
                start=ends[0] if ends else seed
                ring=[start];prev=None;now=start
                while True:
                    ns=[v for v in links[now] if v!=prev]
                    if not ns:break
                    nxt=ns[0]
                    if nxt==start:break
                    ring.append(nxt);prev,now=now,nxt
                    assert len(ring)<=len(component)
                if len(ring)<3:continue
                from mathutils.geometry import tessellate_polygon
                # The cross-section is concave near the intake shoulder and
                # wing root. A centre fan crosses that outline and intersects
                # the skin even though its edges are closed.
                vectors=[Vector(vertices[j]) for j in ring]
                ids={tuple(v):j for v,j in zip(vectors,ring)}
                for tri in tessellate_polygon([vectors]):
                    face=tuple(ring[v] if isinstance(v,int) else ids[tuple(v)] for v in tri)
                    a,b,c=[np.array(vertices[j]) for j in face]
                    if np.linalg.norm(np.cross(b-a,c-a))>1e-12:
                        result.append(face);labels.append(wall_region)
    return vertices,result,labels
