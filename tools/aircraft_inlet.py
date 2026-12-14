"""Four contracting inlet panels with a reference-sized recessed black mouth."""
from collections import Counter
import numpy as np

# The user approved the filming.92 black opening's dimensions. Keep that
# contour independent of the larger, already-connected filming.93 outer lip.
# Order: lower inner, upper inner, upper outer, lower outer; model coordinates.
REFERENCE_THROAT=np.array([
    (.6403857469558716,-.5005139708518982,2.9779205322265625),
    (1.0426331758499146,.2973099946975708,3.4052979946136475),
    (1.419487476348877,.11836999654769897,3.653026580810547),
    (.9418692588806152,-.6436660289764404,3.176103353500366),
])
INLET_RECESS=.060


def inner_ring(points,corners):
    points=np.asarray(points,dtype=float);corners=np.asarray(corners)
    center=corners.mean(axis=0)
    normal=np.cross(corners[1]-corners[0],corners[2]-corners[0])
    normal/=np.linalg.norm(normal)
    if normal[2]<0:normal=-normal
    # Translate the original black contour without scaling or shearing it.
    # Its front-view centre follows the current opening; recess along Z keeps
    # it inside the cowl rather than extruding sideways through the outer skin.
    retreat=np.array((0.,0.,INLET_RECESS/normal[2]))
    throat=REFERENCE_THROAT-REFERENCE_THROAT.mean(axis=0)+center-retreat
    result=[]
    for p in points:
        hits=[]
        for i,a in enumerate(corners):
            edge=corners[(i+1)%4]-a;t=np.clip((p-a)@edge/(edge@edge),0,1)
            hits.append((np.linalg.norm(p-a-t*edge),i,t))
        distance,i,t=min(hits)
        assert distance<2e-6,'Inner-ring sample must be on an outer boundary edge'
        result.append(throat[i]*(1-t)+throat[(i+1)%4]*t)
    return np.array(result)


def contracting_panel(outer,inner,seam_a,seam_b):
    """One ruled panel between exact straight edges, without a twisted fan.

    The old inner and current outer trapezoids have different aspect ratios
    and slightly different planes. A regular bilinear patch joins both exact
    contours, with an analytic normal field and a hard seam at each corner.
    """
    from aircraft_topology import planar_patch
    a,b=outer[0],outer[-1];c,d=inner[0],inner[-1]
    width=(np.linalg.norm(b-a)+np.linalg.norm(d-c))*.5
    depth=max(np.linalg.norm(c-a),np.linalg.norm(d-b))
    s=lambda p,x,y:np.clip((p-x)@(y-x)/np.dot(y-x,y-x),0,1)
    border=np.concatenate((outer[:-1],seam_b[:-1],inner[:0:-1],seam_a[:0:-1]))
    chart=np.array([(s(p,a,b)*width,0.,0.) for p in outer[:-1]]+
        [(width,s(p,b,d)*depth,0.) for p in seam_b[:-1]]+
        [(s(p,c,d)*width,depth,0.) for p in inner[:0:-1]]+
        [(0.,s(p,a,c)*depth,0.) for p in seam_a[:0:-1]])
    uv,faces=planar_patch(chart,spacing=.035)
    uv=np.array(uv);ss=uv[:,0]/width;tt=uv[:,1]/depth
    points=(1-tt[:,None])*((1-ss[:,None])*a+ss[:,None]*b)+tt[:,None]*((1-ss[:,None])*c+ss[:,None]*d)
    # Restore the exact incoming samples after parameter-chart triangulation.
    lookup={tuple(np.round(p,10)):q for p,q in zip(chart,border)}
    for i,p in enumerate(uv):
        key=tuple(np.round(p,10))
        if key in lookup:points[i]=lookup[key]
    ds=(1-tt[:,None])*(b-a)+tt[:,None]*(d-c)
    dt=(1-ss[:,None])*(c-a)+ss[:,None]*(d-b)
    normals=np.cross(ds,dt);normals/=np.linalg.norm(normals,axis=1)[:,None]
    if normals[:,2].mean()<0:normals=-normals
    return points,faces,normals


def shade_panels(obj,points,normals,labels,side):
    """Retain four distinct panel fans after the common seams are welded."""
    from mathutils.kdtree import KDTree
    me=obj.data
    trees={}
    for panel in sorted(set(labels['panels'])):
        ids=sorted({j for face,label in zip(labels['faces'],labels['panels']) if label==panel for j in face})
        tree=KDTree(len(ids))
        for j in ids:
            x,y,z=points[j];tree.insert((side*x,-z,y),j)
        tree.balance();trees[panel]=tree
    # An open annulus has no enclosed volume from which the generic mesh
    # factory can infer inward-facing cavity walls. Orient it explicitly
    # before assigning the analytic corner normals.
    import bmesh
    from mathutils import Vector
    bm=bmesh.new();bm.from_mesh(me);layer=bm.faces.layers.int['skin_region']
    for f in bm.faces:
        normal=Vector()
        for v in f.verts:
            _,j,_=trees[f[layer]].find(v.co)
            x,y,z=normals[j];normal+=Vector((side*x,-z,y))
        if f.normal.dot(normal)<0:bmesh.ops.reverse_faces(bm,faces=[f])
    bm.to_mesh(me);bm.free();me.update()
    regions=me.attributes['skin_region'].data
    attr=me.attributes.new('inlet_panel','INT','FACE')
    for f in me.polygons:attr.data[f.index].value=regions[f.index].value
    edges={}
    for f in me.polygons:
        for a,b in zip(f.vertices,list(f.vertices[1:])+[f.vertices[0]]):edges.setdefault(tuple(sorted((a,b))),set()).add(attr.data[f.index].value)
    for edge in me.edges:
        if len(edges[tuple(sorted(edge.vertices))])>1:edge.use_edge_sharp=True
    result=[]
    for f in me.polygons:
        panel=attr.data[f.index].value;f.use_smooth=True
        for li in f.loop_indices:
            _,j,d=trees[panel].find(me.vertices[me.loops[li].vertex_index].co)
            assert d<2e-5,'Lost panel corner shading sample'
            x,y,z=normals[j];result.append((side*x,-z,y))
    me.normals_split_custom_set(result)


def mouth_boundary(vertices,faces,corners):
    # Clipping can split a straight boundary edge. Use the finished skin's
    # actual loop, including those new samples, so the blank has no T-junctions.
    points,inverse=np.unique(np.round(vertices,9),axis=0,return_inverse=True)
    counts=Counter()
    for face in faces:
        f=[int(inverse[j]) for j in face]
        counts.update(tuple(sorted((a,b))) for a,b in zip(f,f[1:]+f[:1]) if a!=b)
    parameters={}
    for i,p in enumerate(points):
        if p[0]<=0:continue
        closest=None
        for segment,(a,b) in enumerate(zip(corners,np.roll(corners,-1,axis=0))):
            delta=b-a;t=np.clip(np.dot(p-a,delta)/np.dot(delta,delta),0,1)
            distance=np.linalg.norm(p-(a+t*delta))
            if closest is None or distance<closest[0]:closest=(distance,(segment+t)%4)
        if closest[0]<2e-6:parameters[i]=closest[1]
    edges={edge for edge,count in counts.items() if count==1 and all(i in parameters for i in edge)}
    nodes=sorted({i for edge in edges for i in edge},key=parameters.get)
    expected={tuple(sorted((a,b))) for a,b in zip(nodes,nodes[1:]+nodes[:1])}
    assert len(nodes)>=4 and edges==expected, ('Inlet boundary is not one regular closed loop',len(nodes),len(edges),
        {'missing':[[points[a].tolist(),points[b].tolist()] for a,b in list(expected-edges)[:6]],
         'extra':[[points[a].tolist(),points[b].tolist()] for a,b in list(edges-expected)[:6]]})
    return points[nodes]


def build_inlets(mesh,vertices,faces,corners):
    mouth=mouth_boundary(vertices,faces,corners)
    from aircraft_topology import planar_patch
    corners=np.asarray(corners)
    throat=inner_ring(corners,corners)
    outer_edges=[]
    for a,b in zip(corners,np.roll(corners,-1,axis=0)):
        delta=b-a
        t=np.clip((mouth-a)@delta/np.dot(delta,delta),0,1)
        ids=np.flatnonzero(np.linalg.norm(mouth-(a+t[:,None]*delta),axis=1)<2e-6)
        ids=ids[np.argsort(t[ids])]
        assert t[ids[0]]<1e-5 and t[ids[-1]]>1-1e-5
        outer_edges.append(mouth[ids])
    def sample(a,b):
        count=max(1,int(np.ceil(np.linalg.norm(b-a)/.045)))
        return np.linspace(a,b,count+1)
    # The inner loop is sampled independently. Copying all outer skin samples
    # onto this shorter loop made both the walls and black cap into slivers.
    inner_edges=[sample(a,b) for a,b in zip(throat,np.roll(throat,-1,axis=0))]
    seams=[sample(edge[0],p) for edge,p in zip(outer_edges,throat)]
    wall_vertices=[];wall_faces=[];wall_normals=[];panels=[]
    for i in range(4):
        pv,pf,pn=contracting_panel(outer_edges[i],inner_edges[i],seams[i],seams[(i+1)%4])
        offset=len(wall_vertices);wall_vertices.extend(pv)
        wall_faces.extend(tuple(offset+j for j in f) for f in pf)
        wall_normals.extend(pn);panels.extend([i]*len(pf))
    cap_vertices,cap_faces=planar_patch(np.concatenate([edge[:-1] for edge in inner_edges]))
    for side,name in [(1,'port'),(-1,'starboard')]:
        mirror=lambda points:[(side*x,y,z) for x,y,z in points]
        rim=mesh('intake_rim_'+name,mirror(wall_vertices),wall_faces,'intake_wall',True,weld=True,face_regions=panels)
        shade_panels(rim,wall_vertices,wall_normals,{'faces':wall_faces,'panels':panels},side)
        mesh('intake_blank_'+name,mirror(cap_vertices),cap_faces,'intake_black',False,weld=True)
