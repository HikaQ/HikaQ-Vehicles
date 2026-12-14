"""Local shading and recessed seam backing for the cinematic game mesh."""
import numpy as np

from aircraft_skin_junctions import _inside_patch
from aircraft_tail_finish import blender_coords, ease, game_coords, unit
from aircraft_tail import FIN_RUDDER_TOP, FIN_SPLIT, fin_edges

REVISION = 'cheek-lighting-and-recessed-reveals-v139'


def _sample_plate(border, edges, count):
    """Keep all boundary edges and the original triangle budget."""
    from mathutils import Vector
    from mathutils.geometry import delaunay_2d_cdt
    # Farthest-point sampling, including distance to edge interiors. Stable
    # chart-space seed order on both sides; no randomised mesh generation.
    (y0,z0), (y1,z1) = border.min(0), border.max(0)
    u, v = np.mgrid[y0:y1:.009, z0:z1:.009]
    pool = np.c_[u.ravel(), v.ravel()]
    pool = pool[_inside_patch(pool, edges, border)]
    distance = np.full(len(pool), np.inf)
    for i, j in edges:
        ray = border[j]-border[i]
        t = np.clip(((pool-border[i])*ray).sum(1)/np.dot(ray,ray), 0., 1.)
        delta = pool-border[i]-t[:, None]*ray
        distance = np.minimum(distance, (delta**2).sum(1))
    samples = []
    for _ in range(count):
        point = pool[distance.argmax()]
        samples.append(point)
        distance = np.minimum(distance, ((pool-point)**2).sum(1))
    chart = np.vstack((border, samples))
    verts, _, faces, src, _, _ = delaunay_2d_cdt(
        [Vector(v) for v in chart], edges, [], 0, 1.e-8)
    if len(verts) != len(chart) or any(len(s) != 1 for s in src):
        raise ValueError('Merged a protected cheek vertex')
    tris = np.array([s[0] for s in src])[np.asarray(faces)]
    return np.array(samples), tris[_inside_patch(chart[tris].mean(1), edges, border)]


def _fair_samples(q, old, normals):
    # Area quadrature over the old patch prevents the densest edge samples
    # dominating the local fit. Reconstruct depth in the original side UV chart.
    bary = (np.eye(3)*.5+1./6.)
    area = np.linalg.norm(np.cross(old[:,1]-old[:,0], old[:,2]-old[:,0]), axis=1)
    samples = (bary@old).reshape(-1,3)
    shade = (bary@normals).reshape(-1,3)
    depth, field = [], []
    for point in q:
        u, v = ((samples[:,1:]-point)/[.097,.132]).T
        weights = np.exp(-.5*(u*u+v*v))*np.repeat(area, 3)
        design = np.column_stack((np.ones_like(u),u,v,u*u,u*v,v*v))
        fit = np.linalg.lstsq(design*np.sqrt(weights[:,None]),
                              samples[:,0]*np.sqrt(weights), rcond=None)[0]
        depth.append(fit[0])
        field.append(weights@shade)
    return np.column_stack((depth,q)), unit(np.array(field))


def retile_cheeks(me):
    """Resample only the two side patches. Reuse vertex, loop and edge slots
    so unrelated faces, paint islands and custom split normals stay intact.
    """
    from collections import Counter
    p = game_coords([v.co[:] for v in me.vertices])
    n = game_coords([a.vector[:] for a in me.corner_normals])
    base = np.array([l.vertex_index for l in me.loops])
    loops = np.array([t.loops[:] for t in me.loop_triangles])
    parents = np.array([t.polygon_index for t in me.loop_triangles])
    region = np.array([r.value for r in me.attributes['skin_region'].data])[parents]
    triangles = base[loops]
    xyz = p[triangles]
    y0, y1 = xyz[:,:,1].min(1), xyz[:,:,1].max(1)
    z0, z1 = xyz[:,:,2].min(1), xyz[:,:,2].max(1)
    plate = (region == 1) & (y0>-.51) & (z0>4.11) & (z1<6.13)
    # An adjoining, unmarked UV island below the canopy. Retain the perimeter
    # of the opening and never interpolate across the two different charts.
    plain = ((region == 4) & (y0>-.66) & (y1<.24) & (z0>3.07) & (z1<4.11)
             & (np.abs(xyz[:,:,0]).max(1)<1.10))
    uv = me.uv_layers.active.data
    for select, sign in ((plate,1), (plate,-1), (plain,1), (plain,-1)):
        mask = select & (xyz[:,:,0].mean(1)*sign>0)
        old, slots = triangles[mask], loops[mask]
        material = 'skin_side' if select is plate else 'skin_plain'
        if any(me.materials[me.polygons[i].material_index].name != material for i in parents[mask]):
            raise ValueError('Patch crosses UV island')
        if not len(old) or any(me.polygons[i].loop_total != 3 for i in parents[mask]):
            raise ValueError('Expected triangulated side patches')
        owners = Counter(me.loops[i].edge_index for i in slots.ravel())
        border = [tuple(me.edges[e].vertices) for e,k in owners.items() if k == 1]
        boundary = np.unique(border)
        inside = np.setdiff1d(old, boundary)
        free = sorted(e for e,k in owners.items() if k == 2)
        if np.intersect1d(inside,triangles[~mask]).size or any(me.edges[i].use_edge_sharp for i in free):
            raise ValueError('Patch includes a protected vertex or crease')
        rim = np.searchsorted(boundary, border).tolist()
        new, faces = _sample_plate(p[boundary,1:], rim, len(inside))
        if len(faces) != len(slots):
            raise ValueError('Unexpected change to cheek face count')
        positions, shading = _fair_samples(new, xyz[mask], n[slots])
        new_faces = np.r_[boundary,inside][faces]
        if sign < 0:
            new_faces = new_faces[:,::-1]
        # Use the old normal from the lower fan at each protected rim vertex.
        lookup = dict(zip(old.ravel(),n[slots].reshape(-1,3)))
        lookup.update(zip(inside,shading))
        indices = {tuple(sorted(e)):me.loops[i].edge_index
                   for row,ls in zip(old, slots)
                   for e,i in zip(zip(row,np.roll(row,-1)),ls)
                   if owners[me.loops[i].edge_index] == 1}
        nfree = 0
        for i, a in zip(inside, blender_coords(positions)):
            me.vertices[i].co = a
        p[inside] = positions
        for row,ls in zip(new_faces, slots):
            for start,end,li in zip(row,np.roll(row,-1),ls):
                key = tuple(sorted((int(start),int(end))))
                if key not in indices:
                    indices[key] = free[nfree]
                    me.edges[free[nfree]].vertices = key
                    nfree += 1
                me.loops[li].vertex_index = int(start)
                me.loops[li].edge_index = indices[key]
                n[li] = lookup[start]
                x,y,z = p[start]
                uv[li].uv = ((z+9.5)/19,(y+1.8)/3.8) if select is plate else ((x+7)/14,(z+9.5)/19)
        if nfree != len(free):
            raise ValueError('Unassigned interior cheek edges')
    # Vertex/loop writes do not invalidate Blender's cached smooth fans.
    # Reconstruct connectivity before encoding any custom normals.
    import bmesh
    bm = bmesh.new()
    bm.from_mesh(me)
    bm.to_mesh(me)
    bm.free()
    me.update()
    me.calc_loop_triangles()
    return n, plate|plain


def finish_cheeks(body):
    """Control the highlight along the lower side of the sharp upper rail.

    The sampled split normals used to turn up into the light under the rail.
    Across adjacent long triangles that put a grazing terminator on alternating
    diagonals. Limit the slope on this side of the crease in chart space. Keep
    fore/aft curvature and the crease's independent upper normal intact.
    """
    me = body.data
    n, tiled = retile_cheeks(me)
    faces = np.array([f.polygon_index for f in me.loop_triangles])
    regions = np.array([r.value for r in me.attributes['skin_region'].data])
    loops = np.array([l.vertex_index for l in me.loops])
    pos = game_coords([v.co[:] for v in me.vertices])[loops]
    x, y, z = pos.T
    chart = np.repeat(regions, [p.loop_total for p in me.polygons])
    plate = (ease((z-3.96)/.39)*ease((6.26-z)/.54)*ease((y+.54)/.22)
             *ease((abs(x)-.42)/.17)*(chart == 1))
    # The first part of the cheek below the cut is on a separate chart.
    # Fade into its rounded underside without touching its upper lip or cap.
    lower = (ease((z-2.97)/.22)*ease((4.20-z)/.52)*ease((1.02-abs(x))/.20)
             *ease((abs(x)-.37)/.14)*ease((y+.74)/.15)*ease((.19-y)/.33)*(chart == 4))
    weight = plate + lower
    active = (weight > 0.) & (n[:, 0]*np.sign(x) > .70)
    # A smooth lower bound on the downward slope avoids a new visible band
    # at the join with the deeper, rounded portion of the same side.
    slope = -n[:, 1]
    limit = np.where(chart == 4, .438+.096*ease((-.19-y)/.38),
                     .210+.045*ease((.21-y)/.39)+.306*ease((.03-y)/.375))
    down = .5*(slope+limit+np.hypot(slope-limit, .074))
    new_y = -slope - weight*(down-slope)
    active &= (abs(new_y-n[:, 1]) > 1.e-5)
    out = n.copy()
    out[active, 1] = new_y[active]
    out[active, 0] = np.sign(x[active])*np.sqrt(
        1.-out[active, 1]**2-out[active, 2]**2)
    # Guard the tiny cut faces at the ends, including non-triangle polygons.
    li = np.array([f.loops[:] for f in me.loop_triangles])
    local = np.isin(loops, loops[li[tiled]])
    geom = game_coords([f.normal[:] for f in me.loop_triangles])
    legal = np.sum(out[li]*geom[:, None, :], axis=2) > .015
    active[np.isin(loops, loops[li[~legal]])] = False
    out[~active] = n[~active]
    if not np.any(active) or not np.all(np.isin(regions[faces[np.any(active[li], axis=1)]], (1,4))):
        raise ValueError('Unexpected exterior normal selection')
    _write_normals(me, blender_coords(out), active|local)
    return int(active.sum())


def _write_normals(me, normals, mask):
    """Keep the exact original split-normal codes outside edited fans."""
    saved = np.empty((len(me.loops), 2), dtype=np.int16)
    me.attributes['custom_normal'].data.foreach_get('value', saved.ravel())
    me.normals_split_custom_set(normals)
    codes = me.attributes['custom_normal'].data
    new = np.empty_like(saved)
    codes.foreach_get('value', new.ravel())
    saved[mask] = new[mask]
    codes.foreach_set('value', saved.ravel())
    me.update()


def _fair_liner(door):
    """Remove folds from the existing inward thickness at tight corners.

    The baked liner and paint surface have corresponding vertex slots. Smooth
    only the local offset, keeping all paint vertices and hinge data fixed.
    """
    door.calc_loop_triangles()
    p = np.array([v.co[:] for v in door.vertices])
    half = len(p)//2
    outer, inner = p[:half], p[half:]
    indices = np.array([loop.vertex_index for loop in door.loops])
    triangles = np.array([face.loops[:] for face in door.loop_triangles])
    normals = np.array([v.vector[:] for v in door.corner_normals])
    geom = np.array([face.normal[:] for face in door.loop_triangles])
    bad = np.min(np.sum(normals[triangles]*geom[:,None,:], axis=2), axis=1) < 0.
    if not bad.any():
        return
    corners = indices[triangles[bad]]
    if corners.min() < half:
        raise ValueError('Unexpected fold on outer bay surface')
    offset = inner-outer
    radius = .025
    distance2 = ((outer[:,None,:]-outer[None,:,:])**2).sum(2)
    weights = np.exp(-distance2/(2*radius**2))
    average = weights@offset/weights.sum(1)[:,None]
    distance = np.sqrt(distance2[:,np.unique(corners-half)].min(1))
    mix = ease((3.-distance/radius)*.5)
    for i in np.flatnonzero(mix > 0.):
        door.vertices[half+i].co = inner[i]+mix[i]*(average[i]-offset[i])
    door.update()
    # Recompute only the cut walls, keeping their crisp split from both skins.
    changed = np.isin(indices, np.flatnonzero(mix > 0.)+half)
    for face in door.polygons:
        if min(face.vertices) < half <= max(face.vertices):
            ids = list(face.loop_indices)
            if changed[ids].any():
                normals[ids] = face.normal[:]
                changed[ids] = True
    _write_normals(door, normals, changed)


def match_bay_shading(body, parts):
    """Restore the paint-side normal match after the final wing-root pass.

    Work in closed, object-local space. Never smooth the thin rim or the
    inside of a door into its outer skin. At a crease choose the nearest
    existing split fan, not a mean of every normal sharing that position.
    """
    from collections import defaultdict
    doors = [o.data for o in parts if o.name.startswith('bay_cover_main_')]
    if len(doors) != 2:
        raise ValueError('Expected the two main bay cover meshes')
    def key(v):
        return tuple(round(x, 5) for x in v.co)
    skin = body.data
    position = np.array([v.co[:] for v in skin.vertices])
    normals = np.array([a.vector[:] for a in skin.corner_normals])
    indices = np.array([l.vertex_index for l in skin.loops])
    geom = np.repeat([f.normal[:] for f in skin.polygons],
                     [f.loop_total for f in skin.polygons], axis=0)
    mask = np.zeros(len(indices), dtype=bool)
    # Non-planar quads can have valid face normals but an inward corner on
    # one of the exported triangles. Constrain both representations together.
    skin.calc_loop_triangles()
    tri_loops = np.array([t.loops[:] for t in skin.loop_triangles])
    tri_geom = np.array([t.normal[:] for t in skin.loop_triangles])
    inward = np.sum(normals[tri_loops]*tri_geom[:,None,:], axis=2) < 0.
    offenders = np.union1d(np.flatnonzero((normals*geom).sum(1) < 0.), tri_loops[inward])
    for i in offenders:
        if mask[i]:
            continue
        group = np.flatnonzero(indices == indices[i])
        group = group[normals[group]@normals[i] > .99999]
        constraints = np.vstack((geom[group],tri_geom[np.isin(tri_loops,group).any(1)]))
        v = normals[i].copy()
        for face in constraints:
            v += max(0., .02-np.dot(v,face))*face
            v /= np.linalg.norm(v)
        if min(constraints@v) <= 0.:
            raise ValueError('Unresolved split normal at wing root')
        normals[group] = v
        mask[group] = True
    boundary = {key(v) for door in doors for v in door.vertices}
    shared = defaultdict(list)
    for i in np.flatnonzero((abs(position[:,0])<3.) & (abs(position[:,1])<4.)):
        k = key(skin.vertices[i])
        if k in boundary:
            shared[k].append(i)
    fans = defaultdict(list)
    for i in np.flatnonzero(np.isin(indices,[v for vs in shared.values() for v in vs])):
        fans[key(skin.vertices[indices[i]])].append(i)
    for door in doors:
        _fair_liner(door)
        old = np.array([a.vector[:] for a in door.corner_normals])
        out = old.copy()
        changed = np.zeros(len(old), dtype=bool)
        matches = defaultdict(list)
        for face in door.polygons:
            if face.material_index != 0:
                continue
            for i in face.loop_indices:
                ids = fans.get(key(door.vertices[door.loops[i].vertex_index]))
                if ids:
                    j = ids[np.argmax(normals[ids]@old[i])]
                    if np.dot(normals[j],old[i]) < .999998:
                        matches[j].append(i)
        for j, ids in matches.items():
            fan = np.flatnonzero(indices == indices[j])
            fan = fan[normals[fan]@normals[j] > .99999]
            v = normals[j]+np.mean(old[ids],axis=0)
            v /= np.linalg.norm(v)
            if min(geom[fan]@v) > .02:
                normals[fan] = v
                mask[fan] = True
            out[ids] = normals[j]
            changed[ids] = True
        _write_normals(door, out, changed)
        door.calc_loop_triangles()
        final = np.array([a.vector[:] for a in door.corner_normals])
        if any(min(final[list(t.loops)]@t.normal) <= 0. for t in door.loop_triangles):
            raise ValueError('Inverted bay-cover normal after liner pass')
    _write_normals(skin, normals, mask)


def build_reveals(mesh, hinges):
    """A thin, closed U-shaped backing inside each animated panel gap.

    Use the existing animation frame so the recessed strip travels with the
    painted panel. The free ends stop shy of the tapered outer silhouette.
    """
    lo, hi = .50, FIN_RUDDER_TOP
    bottom, top = .47, FIN_SPLIT
    for side in ('port', 'starboard'):
        pivot = hinges['rudder_'+side]
        ox, oy, oz, dx, dy, dz = pivot[:6]
        def position(h, d, offset):
            return (ox+(h-oy)*dx/dy+offset, h, oz+(h-oy)*dz/dy+d)
        # Sweep a narrow rectangular section through two mitred corners.
        end_lo = fin_edges(bottom)[1]-fin_edges(bottom)[2]+.008
        end_hi = fin_edges(top)[1]-fin_edges(top)[2]+.008
        rails = [((bottom-.005, end_lo), (lo+.006, end_lo)),
                 ((bottom-.005, .021), (lo+.006, -.021)),
                 ((top+.005, .021), (hi-.006, -.021)),
                 ((top+.005, end_hi), (hi-.006, end_hi))]
        verts = []
        for a, b in rails:
            for uv, offset in ((a,-.0012), (b,-.0012), (b,.0012), (a,.0012)):
                verts.append(position(*uv, offset))
        faces = [(3,2,1,0), (12,13,14,15)]
        for start in (0,4,8):
            for j in range(4):
                a, b = start+j, start+(j+1)%4
                faces.append((a,b,b+4,a+4))
        mesh('rudder_'+side+'_reveal', verts, faces, 'edge')


def finish_exterior(body, mesh, hinges):
    if 'surface_finish_v139' in body:
        raise ValueError('Surface finish already applied')
    body.data.calc_loop_triangles()
    count = finish_cheeks(body)
    build_reveals(mesh, hinges)
    body['surface_finish_v139'] = REVISION
    return count
