"""Cut the finished belly, preserving the original UVs and split normals.

Both leaves are solid. The recessed stationary lip and the bevels come from
the exact edges produced by the cut. Only the racks, hinges and removable
loads are instanced in game.
"""
import bpy
import bmesh

from aircraft_bay_profile import HALF_WIDTH, REAR, FRONT, STEP, TEETH, setback

LINER_CHART = (0, REAR, HALF_WIDTH, FRONT)


def paint_liner(p):
    """Mirrored pressed panels. Edges sample two solid strips at the atlas end."""
    from aircraft_livery import Panels
    m = Panels(p)
    for a,b in ((-1.84,-.85),(-.79,1.12),(1.18,2.17)):
        r = .071
        poly = [(.122,a+r),(.122,b-r),(.122+r,b),(.56,b),(.64,b-.08),
                (.64,a+.08),(.56,a),(.122+r,a)]
        m.patch(poly,.88,.011,.54)
        m.panel(.381,(a+b)/2,.41,b-a-.14,.059,1.075,.008)
        for z in (a+.053,b-.053):
            for x in (.21,.55):
                for width,factor in ((.024,.55),(.015,1.85),(.006,.55)):
                    p.stroke([(x,z)]*2,width,factor)
    for x in (.073,.685):
        m.line([(x,-1.83),(x,2.16)],.012,.68)
    for i in range(21):
        z = -1.76+i*.192
        m.rivets((.045,z),(.715,z))
    for z in (-1.375,.165,1.705):
        m.panel(.605,z,.092,.245,.022,.72,.008)
        m.panel(.174,z,.069,.141,.016,.76,.008)
        p.fill([(.15,z-.035),(.19,z-.035),(.19,z+.035),(.15,z+.035)],(.76,.565,.21))
    for z in (-1.52,1.85):
        m.panel(.315,z,.10,.198,.01,.39)
        for i in range(5):
            x = .286+.014*i
            p.stroke([(x,z-.067),(x,z+(.021 if i==2 else .063))],.005,2.3)
    # Constant-colour samples for the light bevel and the dark return.
    p.a[:32,:192,:3] = (.52,.55,.56)
    p.a[:32,192:,:3] = (.20,.24,.265)


def _bisect(edit, faces, point, axis):
    edges = {e for face in faces for e in face.edges}
    vertices = {v for e in edges for v in e.verts}
    bmesh.ops.bisect_plane(edit, geom=list(vertices)+list(edges)+faces,
                           plane_co=point, plane_no=axis, dist=1e-6)


def _cut(edit):
    # Split the local end bands at every change of slope. Within each strip
    # the tooth edge is a single plane, even where it crosses several triangles.
    def nearby():
        return {face for v in edit.verts if v.co.z < -.68 and abs(v.co.x) < 1.05
                and REAR-.32 < -v.co.y < FRONT+.32 for face in v.link_faces}

    for i in range(-2*TEETH,2*TEETH+1):
        x = i*STEP
        full = i in (-2*TEETH,0,2*TEETH)
        faces = [f for f in nearby() if (full or any(-v.co.y < REAR+.18 or
                 -v.co.y > FRONT-.18 for v in f.verts)) and
                 min(v.co.x for v in f.verts) < x and max(v.co.x for v in f.verts) > x]
        _bisect(edit,faces,(x,0,0),(1,0,0))

    for end,sign in ((FRONT,-1),(REAR,1)):
        band = [f for f in nearby() if any(abs(-v.co.y-end)<.19 for v in f.verts)]
        strips = {}
        for f in band:
            i = int((f.calc_center_median().x + HALF_WIDTH) // STEP)
            if 0 <= i < 4*TEETH:
                strips.setdefault(i,[]).append(f)
        for i,faces in strips.items():
            x = i*STEP-HALF_WIDTH
            slope = sign*(setback(x+STEP)-setback(x))/STEP
            _bisect(edit,faces,(x,-end-sign*setback(x),0),(slope,1,0))

    # A strip can end in the middle of a neighbouring triangle's edge.
    # Resolve the extra collinear corners here so the OBJ tessellator
    # cannot choose an edge-only triangle, especially on the flat belly.
    split = [f for f in nearby() if len(f.verts)>3]
    bmesh.ops.triangulate(edit,faces=split,quad_method='BEAUTY',ngon_method='BEAUTY')
    doors = {1: [], -1: []}
    for f in edit.faces:
        x,y,h = f.calc_center_median()
        if h < -.7 and abs(x)<HALF_WIDTH and REAR+setback(x)<-y<FRONT-setback(x):
            assert all(abs(v.co.x)<=HALF_WIDTH+1e-5 and
                       REAR+setback(v.co.x)-1e-5 <= -v.co.y <= FRONT-setback(v.co.x)+1e-5
                       for v in f.verts), [tuple(v.co) for v in f.verts]
            doors[1 if x>0 else -1].append(f)
    return doors


def _lining(edit, material, moving):
    uv = edit.loops.layers.uv.active
    custom = edit.loops.layers.float_vector['skin_normal']

    def face(points, sample=None):
        f = edit.faces.new(points)
        f.material_index = material
        f.normal_update()
        assert f.normal.length > .99
        for loop in f.loops:
            x,y,_ = loop.vert.co
            loop[uv].uv = sample if sample else (abs(x)/HALF_WIDTH,(-y-REAR)/(FRONT-REAR))
            loop[custom] = f.normal

    def rim(a,b,c,d,light):
        face([b,a,c,d], (.25 if light else .75,.007))

    boundary = []
    for e in edit.edges:
        if not e.is_boundary:
            continue
        loop = e.link_loops[0]
        a,b = loop.vert,loop.link_loop_next.vert
        if not moving:
            # Only the serrated end walls need returns. The long sides
            # meet the existing stationary hinge rails in the renderer.
            x,y,h = (a.co+b.co)*.5
            end = FRONT-setback(x) if y<0 else REAR+setback(x)
            if h > -.78 or abs(x) >= HALF_WIDTH or abs(y+end) > 1e-5:
                continue
        boundary.append((a,b))

    edge_verts = {v for pair in boundary for v in pair}
    mid,inner = {},{}
    center = (FRONT+REAR)*.5
    if moving:
        # A thin edge widens into the inner skin. The setback along z
        # clears the mating teeth as the two leaves swing apart.
        original = list(edit.faces)
        for v in list(edit.verts):
            x,y,h = v.co
            s = -1 if x < 0 else 1
            if abs(x)<1e-6:
                s = 1 if v.link_faces[0].calc_center_median().x>0 else -1
            dx = s*(.012-abs(x)*.030)
            dy = (y+center)*-.016
            inner[v] = edit.verts.new((x+dx,y+dy,h+.030))
            if v in edge_verts:
                mid[v] = edit.verts.new((x+dx*.15,y+dy*.40,h+.011))
        for f in original:
            face([inner[v] for v in reversed(list(f.verts))])
    else:
        for v in edge_verts:
            x,y,h = v.co
            end,s = (-FRONT,-1) if y<0 else (-REAR,1)
            mid[v] = edit.verts.new((x,y+s*.008,h+.017))
            inner[v] = edit.verts.new((x,end+s*.012,-.788))
    for a,b in boundary:
        rim(a,b,mid[a],mid[b],moving)
        rim(mid[a],mid[b],inner[a],inner[b],not moving)
    if moving:
        assert all(e.is_manifold and e.is_contiguous for e in edit.edges)


def split_belly(body, parts):
    mesh = body.data
    mesh.calc_loop_triangles()
    area = sum(t.area for t in mesh.loop_triangles)
    bm = bmesh.new()
    bm.from_mesh(mesh)
    # A temporary corner layer interpolates the original paint normals at cuts.
    normal = bm.loops.layers.float_vector.new('skin_normal')
    for f in bm.faces:
        for loop,index in zip(f.loops,mesh.polygons[f.index].loop_indices):
            loop[normal] = mesh.corner_normals[index].vector

    doors = _cut(bm)
    material = len(mesh.materials)
    mesh.materials.append(bpy.data.materials['bay_door'])

    def finish(edit,target,moving):
        _lining(edit,material,moving)
        layer = edit.loops.layers.float_vector['skin_normal']
        normals = [tuple(loop[layer].normalized()) for face in edit.faces for loop in face.loops]
        edit.loops.layers.float_vector.remove(layer)
        edit.to_mesh(target)
        target.update()
        target.normals_split_custom_set(normals)
        edit.free()
        target.calc_loop_triangles()
        return sum(t.area for t in target.loop_triangles if t.material_index != material)

    surface = 0
    bm.faces.index_update()
    for sign,name in ((1,'weapon_port'),(-1,'weapon_starboard')):
        faces = doors[sign]
        assert faces and all(f.normal.z < -.9 for f in faces)
        keep = {f.index for f in faces}
        child = bm.copy()
        bmesh.ops.delete(child, geom=[f for i,f in enumerate(child.faces) if i not in keep],
                         context='FACES')
        door = bpy.data.meshes.new(name)
        for mat in mesh.materials:
            door.materials.append(mat)
        surface += finish(child,door,True)
        obj = bpy.data.objects.new(name,door)
        bpy.context.collection.objects.link(obj)
        parts.append(obj)
    bmesh.ops.delete(bm, geom=doors[1]+doors[-1], context='FACES')
    surface += finish(bm,mesh,False)
    assert abs(surface-area)<.0001, (area,surface)
    print('Weapon doors: closed surface area error',abs(surface-area))
