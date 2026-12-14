"""Reference-led large skin facets, with explicit shared crease vertices.

The frontal drawing has a flat floor, oblique cowl sides and shallow wing-root
undersides. These are geometric faces: their lighting must not be produced by
painting a line or by flattening every small triangle in the original skin.
"""
import math
import numpy as np

FLOOR = -.835
FOLD_X = 1.105
SIDE_SLOPE = 1.56
ROOT_X = 1.735
ROOT_SLOPE = -.13
SIDE_OFFSET = FLOOR-SIDE_SLOPE*FOLD_X
ROOT_HEIGHT = FLOOR+SIDE_SLOPE*(ROOT_X-FOLD_X)
def ease(t):
    t=max(0.,min(1.,t))
    return t*t*t*(t*(6*t-15)+10)


def lower_envelope(x):
    x=abs(x)
    return max(FLOOR,min(SIDE_SLOPE*x+SIDE_OFFSET,
                         ROOT_HEIGHT+ROOT_SLOPE*(x-ROOT_X)))


def facet_weight(x,z):
    return ease((z+3.1)/1.5)*ease((4.25-z)/.75)*ease((2.02-abs(x))/.30)


def rebuild_facets(vertices,faces,regions,bays,surface,canopy_at,canopy_sill,
                   outer_width,chine_height):
    """Partition at the actual plane intersections, then project the lower skin.

    Includes the closed wheel-bay covers in the same mesh operation. Shared
    boundaries are split together, preserving closed topology and animations.
    The inlet corners lie outside every clipping half-space and remain fixed.
    """
    import bmesh
    from mathutils import Vector
    bm=bmesh.new()
    verts=[bm.verts.new(p) for p in vertices]
    region=bm.faces.layers.int.new('region')
    bay=bm.faces.layers.int.new('bay')
    bay_names=list(bays)
    for poly,reg in zip(faces,regions):
        f=bm.faces.new([verts[i] for i in poly]);f[region]=reg;f[bay]=0
    for index,name in enumerate(bay_names,1):
        for poly in bays[name]:
            f=bm.faces.new([verts[i] for i in poly]);f[region]=2;f[bay]=index
    bmesh.ops.remove_doubles(bm,verts=list(bm.verts),dist=1e-7)
    bmesh.ops.delete(bm,geom=[v for v in bm.verts if not v.link_faces],context='VERTS')
    # Shared intersections make the bottom/side and side/root corners precise.
    planes=[((0,0,0),(1,0,0)),((0,FLOOR,0),(0,1,0))]
    for side in (-1,1):
        planes.extend([
            ((side*FOLD_X,0,0),(1,0,0)),
            ((side*ROOT_X,0,0),(1,0,0)),
            ((0,SIDE_OFFSET,0),(-side*SIDE_SLOPE,1,0)),
            ((0,ROOT_HEIGHT-ROOT_SLOPE*ROOT_X,0),(-side*ROOT_SLOPE,1,0)),
        ])
    for point,normal in planes:
        bmesh.ops.bisect_plane(bm,geom=list(bm.verts)+list(bm.edges)+list(bm.faces),
                              dist=1e-8,plane_co=Vector(point),plane_no=Vector(normal),
                              clear_inner=False,clear_outer=False)
    lower={v for f in bm.faces if f[region] in (1,2,4) for v in f.verts}
    upper={v for f in bm.faces if f[region]==0 for v in f.verts}
    constrained={v for f in bm.faces if f[region] in (3,5,7) for v in f.verts}
    from mathutils.bvhtree import BVHTree
    bm.verts.index_update();points=[tuple(v.co) for v in bm.verts]
    roof=BVHTree.FromPolygons(points,[tuple(v.index for v in f.verts) for f in bm.faces if f[region]==0])
    changed=0;maximum=0.
    for v in lower-upper-constrained:
        x,y,z=v.co
        weight=facet_weight(x,z)
        target=lower_envelope(x)
        hit,_,_,_=roof.ray_cast(Vector((x,5,z)),Vector((0,-1,0)))
        if hit is not None:target=min(target,hit.y-.025)
        delta=weight*max(0.,target-y)
        if delta>1e-8:
            v.co.y+=delta;changed+=1;maximum=max(maximum,delta)
    # A broad oblique face joins the canopy rail to the forebody chine. Both
    # rails are retained; the longitudinal design curves remain continuous.
    for v in upper-constrained:
        x,y,z=v.co;ax=abs(x)
        if not 3.95<z<6.64:continue
        inner=float(canopy_at(z)[0]);outer=outer_width(z)
        if ax<=inner+1e-6 or ax>=outer-1e-5:continue
        t=(ax-inner)/(outer-inner)
        target=canopy_sill(z)*(1-t)+float(chine_height(z)[0])*t
        weight=ease((z-3.95)/.40)*ease((6.64-z)/.30)
        v.co.y+=(target-y)*weight
    # The inlet lip is a closed four-sided rim authored in aircraft_inlet.
    # Do not project this surrounding skin onto unrelated triangular guide
    # planes: those planes created the upper beak and an outward-flared cowl.
    bmesh.ops.remove_doubles(bm,verts=list(bm.verts),dist=8e-7)
    # Check export triangulation on a copy. Keep the existing smooth-skin
    # polygons for weighted normals; only a clipped polygon with a collinear
    # zero-area ear needs a centre fan. Triangulating all nonplanar skin quads
    # here would change their normal support and introduce new highlight fans.
    origin=bm.faces.layers.int.new('facet_source_polygon')
    for i,f in enumerate(bm.faces):f[origin]=i
    probe=bm.copy();probe_origin=probe.faces.layers.int.get('facet_source_polygon')
    bmesh.ops.remove_doubles(probe,verts=list(probe.verts),dist=1e-5)
    bmesh.ops.triangulate(probe,faces=list(probe.faces))
    bad={f[probe_origin] for f in probe.faces if f.calc_area()<=1e-12}
    probe.free()
    for f in list(bm.faces):
        if f[origin] not in bad or len(f.verts)<=3:continue
        ring=list(f.verts);reg=f[region];tag=f[bay]
        center=bm.verts.new(sum((v.co for v in ring),Vector())/len(ring))
        bm.faces.remove(f)
        for a,b in zip(ring,ring[1:]+ring[:1]):
            new=bm.faces.new((a,b,center));new[region]=reg;new[bay]=tag
    bm.faces.layers.int.remove(origin)
    from aircraft_topology import optimize_skin_edges
    optimize_skin_edges(bm,region,bay,facet_id)
    bm.verts.index_update()
    # Construct the opposite half from the same finished vertices. Independent
    # float-precision bisects otherwise accumulate different last digits.
    out_vertices=[];indices={}
    def index(v,side):
        x,y,z=v.co;x=abs(float(x))
        if x<1e-6:x=0.
        key=(v.index,side if x else 0)
        if key not in indices:
            indices[key]=len(out_vertices);out_vertices.append((side*x,float(y),float(z)))
        return indices[key]
    out_faces=[];out_regions=[];out_bays={name:[] for name in bay_names}
    for f in bm.faces:
        if min(v.co.x for v in f.verts)<-1e-6:continue
        for side in (1,-1):
            poly=tuple(index(v,side) for v in f.verts)
            if side<0:poly=poly[::-1]
            if f[bay]:
                name=bay_names[f[bay]-1];name=(name[0],side)
                out_bays[name].append(poly)
            else:out_faces.append(poly);out_regions.append(f[region])
    bm.free()
    print('REFERENCE FACETS:',changed,'lower vertices; max projection',maximum,flush=True)
    return out_vertices,out_faces,out_regions,out_bays


def facet_id(points):
    """Recognise an actual large plane, separately from UV paint regions."""
    p=np.asarray(points);x=np.abs(p[:,0]);z=p[:,2];y=p[:,1]
    if np.all([facet_weight(a,b)>.999999 for a,b in zip(x,z)]):
        if np.max(abs(y-FLOOR))<2e-6:return 1
        if np.max(abs(y-(SIDE_SLOPE*x+SIDE_OFFSET)))<2e-6:return 2
        if np.max(abs(y-(ROOT_HEIGHT+ROOT_SLOPE*(x-ROOT_X))))<2e-6:return 3
    return 0


def mark_facet_edges(bm):
    """Separate normals at authored facet boundaries, not at triangulation."""
    layer=bm.faces.layers.int.new('skin_facet')
    for face in bm.faces:
        face[layer]=facet_id([(v.co.x,v.co.z,-v.co.y) for v in face.verts])
    count=0
    for edge in bm.edges:
        ids={f[layer] for f in edge.link_faces}
        if len(ids)>1 and max(ids)>0:
            # A facet can end tangentially in a curved aft fairing. Keep that
            # join smooth; only a geometric turn constitutes a design crease.
            if min(ids)>0 or edge.calc_face_angle(0.)>math.radians(2):
                edge.smooth=False;count+=1
    print('REFERENCE FACET EDGES:',count,flush=True)


def shade_facets(body):
    """Keep each authored large plane uniform after local smooth-skin repairs."""
    me=body.data
    if 'skin_facet' not in me.attributes:return
    normals=[tuple(n.vector) for n in me.corner_normals]
    layer=me.attributes['skin_facet'].data
    for f in me.polygons:
        if layer[f.index].value:
            f.use_smooth=False
            for li in f.loop_indices:normals[li]=tuple(f.normal)
    me.normals_split_custom_set(normals)
