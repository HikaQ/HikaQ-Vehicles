"""Conservative reconstruction of visible aft-belly shapes in 2024 photos.

The openings have shallow, closed visual recesses. Their equipment functions
and the engine's internal construction are deliberately not inferred.
"""
import math
from aircraft_reference import ENGINE_CENTER_X, ENGINE_RADIUS_SCALE
import numpy as np
from aircraft_layout import aft_z, TAIL_ROOT_X, TAIL_ROOT_Y, TAIL_ROOT_BACK, root_section_half_height, transition

OPENINGS = [(s*.90,-4.43,.055,.145,'oval') for s in [-1,1]] + [
    (s*.83,-5.50,.055,.040,'rectangle') for s in [-1,1]] + [(0,-6.08,.080,.080,'rectangle')]

def recesses(vertices, faces, regions, sample):
    from mathutils import Vector
    from mathutils.geometry import delaunay_2d_cdt
    # The generator welds the two belly halves only at object creation. Use
    # shared vertex IDs here as well so a centreline patch has one boundary.
    canonical={};lookup={}
    for i,p in enumerate(vertices):
        key=tuple(round(v,8) for v in p);lookup[i]=canonical.setdefault(key,i)
    faces=[tuple(dict.fromkeys(lookup[j] for j in f)) for f in faces]
    def inside(p,ring):
        x,z=p;hit=False
        for a,b in zip(ring,ring[1:]+ring[:1]):
            if (a[1]>z)!=(b[1]>z) and x<(b[0]-a[0])*(z-a[1])/(b[1]-a[1])+a[0]:hit=not hit
        return hit
    for cx,cz,rx,rz,kind in OPENINGS:
        print('AFT RECESS',cx,cz,flush=True)
        chosen={i for i,f in enumerate(faces) if regions[i]==2
                and all(vertices[j][1]<-.15 for j in f)
                and abs(sum(vertices[j][0] for j in f)/len(f)-cx)<rx+.13
                and abs(sum(vertices[j][2] for j in f)/len(f)-cz)<rz+.15}
        assert chosen, ('Missing recess patch',cx,cz)
        edges={}
        for i in chosen:
            f=faces[i]
            for a,b in zip(f,f[1:]+f[:1]):edges.setdefault(tuple(sorted((a,b))),[]).append((a,b))
        links=[v[0] for v in edges.values() if len(v)==1]
        neighbors={}
        for a,b in links:neighbors.setdefault(a,[]).append(b);neighbors.setdefault(b,[]).append(a)
        assert all(len(v)==2 for v in neighbors.values()), 'Recess boundary must be one ring'
        ring=[links[0][0]];previous=None
        while True:
            nxt=next(v for v in neighbors[ring[-1]] if v!=previous)
            if nxt==ring[0]:break
            previous,now=ring[-1],nxt;ring.append(now)
            assert len(ring)<=len(links)
        assert len(ring)==len(links)
        rim=[]
        if kind=='oval':
            rim=[(cx+rx*math.cos(t*math.tau/32),cz+rz*math.sin(t*math.tau/32)) for t in range(32)]
        else:
            rim=[(cx+rx*x,cz+rz*z) for x,z in [(-.8,-1),(.8,-1),(1,-.8),(1,.8),(.8,1),(-.8,1),(-1,.8),(-1,-.8)]]
        outer=[(vertices[i][0],vertices[i][2]) for i in ring]
        assert all(inside(p,outer) for p in rim), 'Recess exceeds selected patch'
        n=len(outer);m=len(rim);points=outer+rim
        constraints=[(start+j,start+(j+1)%length) for start,length in [(0,n),(n,m)] for j in range(length)]
        # Boundary and opening are sufficient for these small, shallow patches.
        # Retaining nearly collinear interior grid samples can make the CDT
        # split an outer edge without splitting the neighbouring body face.
        old_ids=[]
        points.extend((vertices[i][0],vertices[i][2]) for i in old_ids)
        vv,ee,ff,orig,edge_ids,_=delaunay_2d_cdt([Vector(p) for p in points],constraints,[],0,1e-5)
        print('AFT RECESS CDT',len(points),len(vv),len(ff),flush=True)
        remap={};rim_ids={}
        for j,(p,ids) in enumerate(zip(vv,orig)):
            source=next((k for k in ids if k<len(points)),None)
            if source is not None and source<n:idx=ring[source]
            elif source is not None and source>=n+m:idx=old_ids[source-n-m]
            else:
                x,z=points[source] if source is not None else p
                idx=len(vertices);vertices.append((x,sample(z,x,False),z))
            remap[j]=idx
            if source is not None and n<=source<n+m:rim_ids[source-n]=idx
        keep=[i for i in range(len(faces)) if i not in chosen]
        faces=[faces[i] for i in keep];regions=[regions[i] for i in keep]
        patch_start=len(faces)
        # Classify whole constrained components, not every triangle centroid.
        # Float rounding can put a very thin boundary triangle's centroid just
        # outside the original ring and leave a crack along an otherwise intact
        # edge. The largest-area member gives a stable classification.
        blocked={tuple(sorted(e)) for e,ids in zip(ee,edge_ids) if ids}
        adjacency=[[] for _ in ff];owners={}
        for i,f in enumerate(ff):
            for a,b in zip(f,f[1:]+f[:1]):
                e=tuple(sorted((a,b)))
                if e in blocked:continue
                if e in owners:
                    j=owners[e];adjacency[i].append(j);adjacency[j].append(i)
                else:owners[e]=i
        remaining=set(range(len(ff)))
        while remaining:
            seed=remaining.pop();group=[seed];todo=[seed]
            while todo:
                for j in adjacency[todo.pop()]:
                    if j in remaining:remaining.remove(j);group.append(j);todo.append(j)
            def area(i):
                a,b,c=[vv[j] for j in ff[i]];return abs((b-a).cross(c-a))
            f=ff[max(group,key=area)];center=tuple(sum(vv[j][k] for j in f)/len(f) for k in range(2))
            if inside(center,outer) and not inside(center,rim):
                for i in group:
                    if area(i)<1e-8:continue
                    faces.append(tuple(remap[j] for j in ff[i]));regions.append(2)
        assert len(rim_ids)==m
        # Blender's CDT may omit a nearly collinear constrained middle vertex.
        # Reinsert it into the patch's bordering triangle so the original body
        # retains exactly the same shared edge segmentation.
        refined=[];pending=[]
        for f in faces[patch_start:]:
            a,b,c=[np.array([vertices[j][0],vertices[j][2]]) for j in f]
            u,v=b-a,c-a;twice_area=abs(u[0]*v[1]-u[1]*v[0])
            if twice_area>max(np.linalg.norm(u),np.linalg.norm(v))*1e-6:pending.append(f)
        while pending:
            f=pending.pop();split=False
            for k,(a,b) in enumerate(zip(f,f[1:]+f[:1])):
                if a not in ring or b not in ring:continue
                pa=np.array([vertices[a][0],vertices[a][2]]);pb=np.array([vertices[b][0],vertices[b][2]])
                d=pb-pa;den=float(d@d);between=[]
                if den<1e-12:continue
                for j in ring:
                    if j in f:continue
                    p=np.array([vertices[j][0],vertices[j][2]]);t=float((p-pa)@d)/den
                    if 1e-5<t<1-1e-5 and np.linalg.norm(p-(pa+t*d))<1e-5:between.append((t,j))
                if between:
                    chain=[a]+[j for _,j in sorted(between)]+[b];opposite=f[(k+2)%3]
                    pending.extend((u,v,opposite) for u,v in zip(chain,chain[1:]));split=True;break
            if not split:refined.append(f)
        faces[patch_start:]=refined;regions[patch_start:]=[2]*len(refined)
        lower=[]
        for j in range(m):
            x,y,z=vertices[rim_ids[j]];lower.append(len(vertices));vertices.append((x,y+.045,z))
        for j in range(m):
            k=(j+1)%m;faces.append((rim_ids[j],rim_ids[k],lower[k],lower[j]));regions.append(3)
        faces.append(tuple(lower));regions.append(3)
        from collections import Counter
        counts=Counter(tuple(sorted((a,b))) for f in faces[patch_start:] for a,b in zip(f,f[1:]+f[:1]))
        actual={e for e,c in counts.items() if c==1}
        expected={tuple(sorted((a,b))) for a,b in zip(ring,ring[1:]+ring[:1])}
        assert actual==expected, ('Recess boundary segmentation changed',cx,cz,
            {'extra':[[vertices[j] for j in e] for e in actual-expected],
             'missing':[[vertices[j] for j in e] for e in expected-actual]})
    return vertices,faces,regions

def termination(vertices, upper_vertices, section_width, rim_fractions=None):
    """Shape the existing skin's terminal rows; no floating overlap fairing.

    A narrow central extension and restrained lower shroud cutback replace the
    old straight full-width cap. This pass shapes the underside only. The upper
    edge is cut after the final tail fit in aircraft_tail_finish.
    """
    result=[]
    rim_fractions={} if rim_fractions is None else rim_fractions
    for index,(x,y,z) in enumerate(vertices):
        original_z = z
        tooth = 0.
        t=max(0.,min(1.,(-z-6.65)/.60));w=t*t*(3-2*t)
        if w:
            central=max(0.,1-(abs(x)/.20)**2)**2
            tooth=(1-abs(((abs(x)-.28)/.115)%2-1))*.055 if .32<abs(x)<1.55 and y<-.12 else 0.
            z-=w*(.19+central*.78+tooth)
            y=y*(1-w*central*.90)
        q=max(0.,min(1.,(2.25-abs(x))/.35));inboard=q*q*(3-2*q)
        # Preserve the entire main-wing trailing edge. Applying the old aft
        # translation inside that edge folded rows back through the new cutout.
        z += (aft_z(z)-z)*inboard*transition((-original_z-5.05)/2.20)
        # Carry the existing upper, lower and side strips out to the root.
        # The narrow aft end grows from the same skin as the painted nacelle,
        # so there is no stacked plate intersecting the engine or the tail.
        if original_z < -5.15 and abs(x) > 1.29:
            width = section_width(original_z)
            # Begin aft of the last main-wing row. That row rapidly narrows
            # spanwise and has already been sheared by the wing layout.
            reach = transition((-original_z-5.15)/.50)
            across = max(0., min(1., (abs(x)-1.29)/(width-1.29)))
            blend = reach * transition(across)
            # At the terminal section the inboard station ends by the nozzle;
            # the outboard station sweeps back alongside the moving inner edge.
            travel = max(0., min(1., (-original_z-5.04)/(7.25-5.04)))
            x = math.copysign(abs(x) + (TAIL_ROOT_X-width)*blend, x)
            # Only extend skin outside the metal nozzle's collar. Measuring
            # this in the final cross-section keeps the visible petals clear.
            outboard = max(0., min(1., (abs(x)-1.58)/(TAIL_ROOT_X-1.58)))
            cap_front = -6.49
            terminal = w * transition((abs(x)-1.40)/.18)
            # The serrations end at the collar. Keep longitudinal spacing
            # between the last skin rings as they turn into the straight edge.
            z += tooth*terminal
            z += (TAIL_ROOT_BACK-cap_front) * travel**3 * outboard * reach
            height = root_section_half_height(z)
            # The three intermediate chine samples belong between the two
            # skins. Treating all of them as lower-skin samples collapsed
            # this ribbon and pulled the adjacent normals into a sharp dent.
            sign = rim_fractions.get(index,1 if index in upper_vertices else -1)
            rim_y = TAIL_ROOT_Y + sign*height
            y += (rim_y-y)*blend
            # Upper and lower edges of the exposed rear face are straight
            # 3D segments, so both remain straight in a perspective belly view.
            edge_y = TAIL_ROOT_Y*outboard + sign*(.235*(1-outboard)+.008*outboard)
            y += (edge_y-y)*terminal
        result.append((x,y,z))
    return result

def details(mesh,body_y):
    outline=[(x,aft_z(z)) for x,z in [(-.10,-5.34),(.10,-5.34),(.12,-5.57),(.065,-5.72),(-.065,-5.72),(-.12,-5.57)]]
    upper=[(x,body_y(x,z,False)+.006,z) for x,z in outline]
    lower=[(x*.70,body_y(x,z,False)-(.085 if z>-5.6 else .025),z) for x,z in outline]
    n=len(outline)
    mesh('aft_belly_faceted_housing',upper+lower,
         [(j,(j+1)%n,(j+1)%n+n,j+n) for j in range(n)]+[tuple(range(n,2*n))],'skin_plain')

def nozzle(mesh,tube,side,sign):
    # Exterior visual fit, not an engineering reconstruction: photographs do
    # not resolve an authoritative petal count. Keep the established 24-fold
    # layout, but give every petal a straight-sided chevron and matching liner.
    cx=sign*ENGINE_CENTER_X
    authored_mesh,authored_tube=mesh,tube
    def point(p):return (cx+(p[0]-cx)*ENGINE_RADIUS_SCALE,p[1]*ENGINE_RADIUS_SCALE,aft_z(p[2]))
    def mesh(name,vs,fs,*args,**kwargs):return authored_mesh(name,[point(p) for p in vs],fs,*args,**kwargs)
    def tube(name,a,b,r,mat='metal',segments=16,r2=None,caps=True):
        return authored_tube(name,point(a),point(b),r*ENGINE_RADIUS_SCALE,mat,segments,
                             None if r2 is None else r2*ENGINE_RADIUS_SCALE,caps)
    def radial_shading(obj,inward=False):
        # An open patch's normal sign is ambiguous to the generic mesh helper.
        # Establish the actual side of the metal before exporting split normals.
        import bmesh
        bm=bmesh.new();bm.from_mesh(obj.data)
        bm.normal_update()
        faces=[]
        for face in bm.faces:
            center=face.calc_center_median()
            dot=face.normal.x*(center.x-cx)+face.normal.z*center.z
            if (dot>0)==inward:faces.append(face)
        bmesh.ops.reverse_faces(bm,faces=faces)
        bm.to_mesh(obj.data);bm.free();obj.data.update()
    def mapped_uv(obj,vertices,petal=None):
        for face in obj.data.polygons:
            indices=[obj.data.loops[li].vertex_index for li in face.loop_indices]
            angles=[math.atan2(vertices[k][1],vertices[k][0]-cx)/math.tau%1 for k in indices]
            seam=max(angles)-min(angles)>.5
            for li,k,u in zip(face.loop_indices,indices,angles):
                if petal is not None:u=(petal%4+.008+.984*(k%5)/4)/4
                elif seam and u<.5:u+=1
                obj.data.uv_layers.active.data[li].uv=(u,min(1,max(0,(-vertices[k][2]-7.12)/1.18)))
    # Closed visual depth sits behind the grey body's terminal cap, so that
    # cap cannot appear as a bright disc through the opening. No internal
    # engine mechanism is claimed from the available exterior photographs.
    # The closure reaches into the inner sheet thickness and shares the
    # nozzle's deformation group. A small fixed disc would leave a bright
    # annulus through the cavity; a large fixed disc could pierce a closed lip.
    tube('exhaust_depth_'+side,(cx,0,-7.70),(cx,0,-7.72),.589,'dark',48)
    inner_vertices=[];inner_faces=[]
    for i in range(24):
        a=i*math.tau/24;b=(i+.97)*math.tau/24;vs=[]
        # The fixed root is seated just beneath the painted cowl. Its previous
        # radius exceeded the surrounding skin and showed a raised open step.
        sections=[(-7.12,.648),(-7.40,.642),(-7.56,.615),(-7.82,.582),(-8.19,.53412)]
        for row,(z,r) in enumerate(sections):
            for j in range(5):
                t=a+(b-a)*j/4
                if row==len(sections)-1:
                    # Two straight cut edges, rather than a shallow sine wave.
                    # Interpolate between valley / tip / valley in 3D so each
                    # half of the tooth stays a line even in very close views.
                    anchors=[]
                    for u,tip in [(0,-8.19),(.5,-8.30),(1,-8.19)]:
                        rr=.52+(tip+8.30)*(.615-.52)/.74
                        angle=a+(b-a)*u
                        anchors.append(np.array((cx+rr*math.cos(angle),rr*math.sin(angle),tip)))
                    start,end=(anchors[0],anchors[1]) if j<=2 else (anchors[1],anchors[2])
                    vs.append(tuple(start+(end-start)*((j if j<=2 else j-2)/2)))
                else:
                    # A restrained longitudinal crown gives each overlapping
                    # sheet its own broad surface. It tapers to zero at the
                    # fixed root and the straight exit cuts, without corrugating
                    # the complete cylinder or introducing separate loose ribs.
                    run=max(0.,min(1.,(-z-7.12)/1.07))
                    crown=.012*math.sin(math.pi*run)**2*math.sin(math.pi*j/4)**4
                    rr=r+crown
                    vs.append((cx+rr*math.cos(t),rr*math.sin(t),z))
        authored=np.array(vs).reshape(len(sections),5,3);rows=[]
        for first,last in zip(authored,authored[1:]):
            count=max(1,math.ceil(np.max(np.linalg.norm(last-first,axis=1))/.10))
            rows.extend(first+(last-first)*(k/count) for k in range(count))
        rows.append(authored[-1]);vs=[tuple(p) for row in rows for p in row]
        faces=[(row*5+j,row*5+j+1,(row+1)*5+j+1,(row+1)*5+j) for row in range(len(rows)-1) for j in range(4)]
        o=mesh('nozzle_'+side+'_'+str(i),vs,faces,'petal',True)
        radial_shading(o);mapped_uv(o,vs,i)
        # A thin return follows the same chevron. There is no circular liner
        # extending aft of the valleys to fill in the sawtooth silhouette.
        inside=[]
        for x,y,z in vs:
            radius=math.hypot(x-cx,y);ratio=(radius-.018)/radius
            inside.append((cx+(x-cx)*ratio,y*ratio,z+.006))
        offset=len(inner_vertices);inner_vertices.extend(inside)
        inner_faces.extend(tuple(offset+k for k in reversed(f)) for f in faces)
        n=len(vs);last=n-5
        # Close each metal sheet's four borders. Separate normal fans retain
        # the thin machined edge without denting the long outer petal surface.
        edge_faces=[(last+j,last+j+1,n+last+j+1,n+last+j) for j in range(4)]
        edge_faces += [(j+1,j,n+j,n+j+1) for j in range(4)]
        for row in range(len(rows)-1):
            k=row*5
            edge_faces.extend([(k,k+5,n+k+5,n+k),(k+9,k+4,n+k+4,n+k+9)])
        edge=mesh('nozzle_trailing_lip_'+side+'_'+str(i),vs+inside,edge_faces,'exhaust')
        # Re-map using the retained coordinates because unused vertices are
        # removed by mesh(). These edges are dark, with no stretched panel UV.
        for loop in edge.data.loops:edge.data.uv_layers.active.data[loop.index].uv=(.5,.9)
        q=(i+.92)*math.tau/24;r=(i+1.08)*math.tau/24
        # Recessed overlap seals finish ahead of the tooth valleys. They cover
        # the narrow longitudinal joints but cannot turn the exit into a ring.
        strip=[(cx+radius*math.cos(t),radius*math.sin(t),z)
            for z,radius in zip(np.linspace(-7.14,-8.15,12),np.linspace(.636,.515,12)) for t in [q,r]]
        seal=mesh('nozzle_overlap_'+side+'_'+str(i),strip,
             [(2*j,2*j+1,2*j+3,2*j+2) for j in range(11)],'exhaust',True)
        radial_shading(seal);mapped_uv(seal,strip)
    inner=mesh('exhaust_inner_'+side,inner_vertices,inner_faces,'exhaust',True)
    radial_shading(inner,True);mapped_uv(inner,inner_vertices)
