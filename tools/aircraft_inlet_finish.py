"""Finish the game mesh around the two inlets, without moving either opening.

Coordinates here use the OBJ axes. Apply once after the authored facets and
aft fairing. The saved roof, outer cut, four shared wall seams and black cap
are constraints, not inputs to another smooth-all pass.
"""
import json
import numpy as np

REVISION = 'lip-locked-cheek-and-chevron-v99'


def ease(x):
    x = np.clip(x, 0., 1.)
    return x*x*x*(10. + x*(-15. + 6.*x))


def unit(a):
    return a / np.maximum(1e-14, np.linalg.norm(a, axis=1, keepdims=True))


def obj_coords(vec):
    return np.asarray(vec)[:, [0, 2, 1]] * [1., 1., -1.]


def blender_coords(vec):
    return vec[:, [0, 2, 1]] * [1., -1., 1.]


def wall_albedo(a):
    """Depth ramp, with guard texels so the back never bleeds onto the lip."""
    u = np.arange(a.shape[1]) / (a.shape[1]-1)
    t = np.clip((u-.06)/.88, 0., 1.)
    # Retain the skin colour near the rim. Only shade the recessed return.
    v = np.linspace(0.,1.,len(a))[:,None]
    light = (.65 + .32*ease((v-.18)/.66))*(1. - .50*ease(t))
    a[:, :, :3] = light[:, :, None] * np.array([.48, .515, .55])


def map_returns(body, rims):
    """One depth coordinate across all five patches, including welded edges."""
    assert {o.name for o in rims} == {'intake_rim_port', 'intake_rim_starboard'}
    info = json.loads(body['inlet_walls_v95'])
    outer, inner = np.array(info['outline']), np.array(info['throat'])

    def plane(q):
        return np.linalg.lstsq(np.c_[q[:, :2], np.ones(len(q))], q[:, 2], rcond=None)[0]

    front, back = plane(outer), plane(inner)
    for obj in rims:
        me = obj.data
        p = obj_coords([v.co[:] for v in me.vertices])
        p[:, 0] = abs(p[:, 0])
        xy = np.c_[p[:, :2], np.ones(len(p))]
        depth = np.clip((xy @ front - p[:, 2]) / (xy @ (front - back)), 0., 1.)
        face = np.array([l.vertex_index for l in me.loops])
        # The two faces bordering the cheek share its grey for longer. The
        # bottom corner uses the same map, avoiding a separate diagonal line.
        ix = (p[:, 0] - .54218) - .59626*(p[:, 1]+.49485)
        t = depth**(1. + .46*(1.-ease(ix/.43)))
        # Keep the underside in shadow. Do not paint an artificial bright
        # triangle where the lower and inboard returns meet.
        v = .10 + .80*ease((p[:,1]+.67)/.54)*(1.-ease((ix-.06)/.28))
        uv = np.c_[.06+.88*t, v]
        me.uv_layers.active.data.foreach_set('uv', uv[face].astype('f').ravel())
        me.update()


def _shoulder(x, y, z):
    # Ease the secondary hump behind the tip. This is a vertical displacement
    # only, vanishing before the thin roof and along the lower side wall.
    window = ease((x-1.20)/.51)*ease((y+.18)/.36)
    return window * (-.069*np.exp(-((z-2.55)/.52)**2)
                     + .009*np.exp(-((z-3.22)/.29)**2)) * ease((3.73-z)/.38)*ease((z-1.24)/.52)


def _shape(p):
    x, y, z = abs(p[:, 0]), p[:, 1], p[:, 2]
    shoulder = _shoulder(x, y, z)
    # Pull the relaxed lower cheek clear of the frontal sightline. Keep the
    # chine above, the floor below and the cheek's exact cut points fixed.
    side_start = 2.92268 + .6211*(y+.49485)
    inner = (ease((x-.275)/.25)*ease((1.075-x)/.20)
             * ease((.065-y)/.22)*ease((y+.60)/.30)
             * ease((z-side_start)/.33)*ease((5.48-z)/.94))
    # Continue the broad plane into the side instead of leaving a rounded
    # island in the middle of the chevron. It terminates on the original cut.
    edge_x = 1.61709877 + .57966*(y-.06644813)
    edge_z = 3.85882654 + .60790*(y-.06644813)
    flat_x = 1.105+(y+.835)/1.56
    u = ease((z-2.08)/(edge_z-2.08).clip(.5))
    guide = (1.-u)*flat_x + u*edge_x
    wall = (ease((x-1.035)/.17)*ease((y+.77)/.23)*ease((.15-y)/.17)
            * ease((z-1.87)/.61)*ease((edge_z-z)/.12))
    dx = -.043*inner + .88*wall*.085*np.tanh((guide-x)/.085)
    return np.c_[np.sign(p[:, 0])*dx, shoulder, np.zeros_like(z)]


def _remap_chevrons(me, p, faces, regions, parent):
    # The previous atlas transition crossed the lower stroke. Map a single
    # contiguous patch on each side, stopping well before the unmarked cheek.
    uv = me.uv_layers.active.data
    side = me.materials.find('skin_side')
    assert side >= 0
    centres = p[faces].mean(1)
    x,y,z = abs(centres[:,0]),centres[:,1],centres[:,2]
    patch = np.flatnonzero(np.isin(regions, [1, 2, 4]) & (x>1.10) &
                           (z>2.33) & (z<3.90) & (y>-.68) & (y<.20))
    for j in np.unique(parent[patch]):
        face = me.polygons[j]
        face.material_index = side
        for li in face.loop_indices:
            _, h, pos = p[me.loops[li].vertex_index]
            u = 3.18 + .925*(pos-3.45-.465*(h+.328))
            v = -.28 + .928*(h+.328)
            uv[li].uv = ((u+9.5)/19., (v+1.8)/3.8)
    return len(patch)


def finish_inlet_skin(body, rims):
    """Locally fair the two cheeks, keep every existing edge and face."""
    me = body.data
    assert 'inlet_finish_v99' not in body
    p = obj_coords([v.co[:] for v in me.vertices])
    me.calc_loop_triangles()
    faces = np.array([f.vertices[:] for f in me.loop_triangles])
    parent = np.array([f.polygon_index for f in me.loop_triangles])
    loop_faces = np.repeat(np.arange(len(me.polygons)), [len(f.vertices) for f in me.polygons])
    r = np.array([a.value for a in me.attributes['skin_region'].data])
    regions = r[loop_faces]
    r = r[parent]
    old = obj_coords([n.vector[:] for n in me.corner_normals])
    lis = np.array([f.loops[:] for f in me.loop_triangles])
    # Protect every cut, including the exact perimeter shared with the rims.
    edges, counts = np.unique(np.sort(np.vstack([faces[:, [a,b]] for a,b in
                                  [(0,1),(1,2),(2,0)]]), axis=1), axis=0, return_counts=True)
    fixed = np.zeros(len(p), bool)
    fixed[edges[counts != 2]] = True
    fixed[faces[~np.isin(r, [0,1,2,4])]] = True
    x,y,z = abs(p[:,0]),p[:,1],p[:,2]
    fixed |= (x<.28) | (x>2.10) | (z<1.24) | (z>5.48)
    d = _shape(p)
    d[fixed] = 0.
    # Preserve tiny triangles in the old cut topology as well as the broad
    # facets. Avoid creating unmatched safety regions on the two sides.
    def cross(q):
        a,b,c = q[faces].transpose(1,0,2)
        return np.cross(b-a,c-a)
    start = cross(p)
    raw = d.copy()
    guard = np.ones(len(p))
    for step in range(8):
        q = p+d
        geom = cross(q)
        dots = np.sum(unit(start)*unit(geom),axis=1)
        ratio = np.linalg.norm(geom,axis=1)/np.maximum(np.linalg.norm(start,axis=1),1e-15)
        bad = (ratio < .60) | (dots < .82)
        if not bad.any():
            break
        seeds = p[np.unique(faces[bad])]
        for anchor in seeds:
            radius = np.linalg.norm(np.abs(p)-np.abs(anchor), axis=1)
            guard = np.minimum(guard, ease(radius/.23))
        d = raw * guard[:,None]
    else:
        raise ValueError('Inlet skin displacement inverted a triangle')
    me.vertices.foreach_set('co',blender_coords(q).astype('f').ravel())
    me.update()
    # Keep the original cheek's continuous normal field. A per-triangle
    # displacement derivative here produces a fan of streaks across the cheek.
    normals = old.copy()
    ids = np.array([l.vertex_index for l in me.loops])
    # Analytic transport of the upper shoulder avoids a ripple at the old
    # facet boundary while preserving the explicit break into the side.
    upper = (regions==0) & (x[ids]>1.20) & (z[ids]>1.24) & (z[ids]<3.73)
    u = p[ids[upper]]
    def height(a):
        return _shoulder(abs(a[:,0]),a[:,1],a[:,2])
    grad = np.column_stack([(height(u+h)-height(u-h))/.004 for h in np.eye(3)*.002])
    normals[upper] -= grad*(old[upper,1]/(1.+grad[:,1]))[:,None]
    x,y,z = abs(q[ids,0]),q[ids,1],q[ids,2]
    wall = (ease((x-1.04)/.20)*ease((y+.795)/.21)*ease((z-1.13)/.70)
            *ease((4.-z)/.20)*np.isin(regions,[1,2,4]))
    # The shallow strip under the shoulder has alternating long and short
    # triangles. A mask based on their lateral normals recreates the sawtooth.
    # Blend on position across this strip, leaving upward-facing loops alone.
    strip = (ease((x-1.65)/.056)*ease((y-.03)/.067)
             *ease((2.63-z)/.39)*ease((z+.65)/.89)*(regions==2))
    lateral = ease((old[:,0]*np.sign(q[ids,0])-.15)/.27)
    wall = np.maximum(wall*lateral, strip*ease((-old[:,1]-.1)/.28))
    wall *= 1.-ease((x-1.83)/.15)
    slope = .641 - .061*ease((z-2.12)/1.41) + .20*strip
    side = unit(np.c_[np.sign(q[ids,0]),-slope,.050*np.exp(-((z-2.96)/.54)**2)])
    normals = unit(normals*(1-wall[:,None])+side*wall[:,None])
    # Reduce the specular pinch on the patch just in front of the lower
    # corner. Keep the floor, the cap and the slope break at the lip distinct.
    corner = (ease((x-.36)/.13)*ease((.73-x)/.15)*ease((y+.81)/.17)
              *ease((-.35-y)/.17)*ease((3.33-z)/.24)*ease((z-2.81)/.13)
              *(regions==4))
    cheek = unit(np.c_[np.sign(q[ids,0]),-.49-.39*ease((-.62-y)/.18),
                       .1*ease((3.21-z)/.22)])
    mix = (.66*corner)[:,None]
    normals = unit(normals*(1.-mix)+cheek*mix)
    normal_geom = np.zeros_like(normals)
    normal_geom[lis.ravel()] = np.repeat(unit(geom),3,axis=0)
    # A shared vertex uses the same direction on every triangle of a plane.
    # Never flip an already valid normal on a sliver at the cut.
    invalid = np.sum(normals*normal_geom,axis=1)<.006
    normals[invalid] = old[invalid]
    me.normals_split_custom_set(blender_coords(normals))
    chart = _remap_chevrons(me,q,faces,r,parent)
    map_returns(body,rims)
    stats = dict(revision=REVISION, moved_vertices=int((np.linalg.norm(d,axis=1)>1e-7).sum()),
        fixed_boundary_vertices=int(fixed.sum()),chart_faces=int(chart),
        max_displacement=float(np.linalg.norm(d,axis=1).max()),
        min_triangle_cosine=float(dots.min()),min_relative_area=float(ratio.min()),
        topology_unchanged=True,opening_and_lip_unchanged=True)
    body['inlet_finish_v99']=json.dumps(stats)
    return stats

