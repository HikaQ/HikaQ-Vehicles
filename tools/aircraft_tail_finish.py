"""Local cosmetic fit of the authored game mesh to the supplied orthographic art.

Coordinates use the exported OBJ basis. Retain the original UVs, intentional
creases, wing cutouts, terminal teeth, light anchors, and animation ranges.
"""
import json
import numpy as np

REVISION = 'registered-aft-colour-break-and-tail-root-v100'
DROP = .106
SHIFT = .340
TAILS = ('tailplane_port', 'tailplane_starboard')


def ease(t):
    t = np.clip(t, 0., 1.)
    return t*t*t*(10.+t*(-15.+6.*t))


def curve(x, keys, values):
    """Shape-preserving cubic on a short set of art controls; flat at ends."""
    a, b = np.asarray(keys), np.asarray(values)
    sec = np.diff(b)/np.diff(a)
    m = np.zeros_like(a, dtype=float)
    same = sec[:-1]*sec[1:] > 0
    m[1:-1][same] = (2*sec[:-1][same]*sec[1:][same] /
                     (sec[:-1][same]+sec[1:][same]))
    i = np.clip(np.searchsorted(a, x)-1, 0, len(a)-2)
    span = a[i+1]-a[i]
    u = np.clip((x-a[i])/span, 0., 1.)
    return (b[i] + u*u*(3.-2.*u)*(b[i+1]-b[i]) +
            span*u*(1.-u)*((1.-u)*m[i]-u*m[i+1]))


def positive(x, radius):
    """Smooth onset, then exactly linear along the exposed straight edges."""
    return np.where(x>radius, x, np.maximum(x+radius, 0.)**2/(4.*radius))


def finish_skin(p):
    x, h, z = np.abs(p[:, 0]), p[:, 1], -p[:, 2]
    # Move the painted cut, linearly into the two straight flanks.
    # Keep the existing tooth pattern underneath the two grey shoulders.
    flank = np.maximum(0., 1.-positive(x-1.58,.065)/.29376)
    shift = SHIFT*ease((z-5.53)/1.02)*flank
    aft = z-shift
    # Re-use the existing paired end rows. The small central grey tongue
    # has distinct sides and a clipped tip in the drawing, not a needle.
    tip = curve(x, [0., .041, .074, .0913, .109, .1271, .1455, .1642, .1833, .20],
                   [7.426, 7.407, 7.383, 7.345, 7.219, 6.903, 6.61, 6.274, 6.224, 6.21])
    old = np.maximum(0., 1.-(x/.20)**2)**2
    end = 6.55+.78*old
    fraction = (tip-6.21)/1.216
    w = ease((z-5.83)/(end-5.83))
    aft += (tip-end+SHIFT)*w
    height = h + w*h*((1.-.89*fraction)/(1.-.90*old)-1.)
    # Lengthen the visible lower contour into the grey cuff. The centre
    # detail sits outside this mask. Move the recessed edges with their skin.
    depth = curve(aft, [2.90, 3.25, 3.9, 4.6, 5.2, 5.7, 5.95, 6.28],
                      [0., .014, .052, .095, .117, .130, .129, .122])
    band = ease((x-.125)/.346)*(1.-ease((x-1.15)/.35))*ease((-h-.09)/.50)
    clear_detail = 1.-(1.-ease((x-.127)/.21))*(1.-ease((z-5.17)/.9))
    collar = (ease((z-3.66)/2.65)*clear_detail*(1.-ease((x-1.89)/.31))
              *(1.-.32*ease((aft-6.27)/.99)*(1.-ease((x-.15)/.18))))
    # Align the moving panel and its stationary seat. Along the rear edge
    # this is a linear shear, so the two original straight edges stay straight.
    ramp = positive(x-1.455,.12)
    seat = np.minimum(1.,ramp/(1.87376-1.455))*ease((z-4.41)/.85)*(1.-ease((x-1.90)/.33))
    # Blend into the seat instead of stacking both offsets at the edge.
    shoulder = 1.-ease((x-1.53)/.30)*(1.-ease((z-4.96)/.29))
    height -= band*depth + (1.-band)*shoulder*(.103*collar*(1.-seat)+DROP*seat)
    # Narrow only the forward notch in the seat; the tongue is untouched.
    tie = ease((x-1.58)/.215)
    dx = tie*curve(z, [5.03,5.14,5.22,5.285,5.345,5.41,5.49],
                      [0.,.021,.047,.049,.027,.006,0.])
    height += tie*curve(z, [5.04,5.206,5.281,5.36,5.48],[0.,.024,.029,.015,0.])
    return np.c_[p[:, 0]+np.sign(p[:, 0])*dx, height, -aft]


def finish_metal(p):
    # Seat the same petal seams under the relocated grey edge. The hidden
    # shadow disc follows the lining. Keep the whole last row of teeth fixed.
    q = p.copy()
    q[:, 2] += SHIFT*ease((p[:, 2]+7.26)/.73)
    q[:, 1] -= .103*curve(-q[:, 2], [6.20, 6.34, 7.16, 7.28], [1.,.92,.06,0.])
    return q


def metal(name):
    return name.startswith(('nozzle_port_', 'nozzle_starboard_', 'nozzle_trailing_lip_',
                            'nozzle_overlap_', 'exhaust_inner_', 'exhaust_depth_'))


def selected(name):
    return name == 'fuselage_blended' or name in TAILS or metal(name)


def register_straight_rims(p, q):
    """Fit the two aft skin edges between their existing end rows.

    The original shoulder softens into the tip. Reuse its transverse
    stations, keeping the interior vertices of each cross section inside
    the upper and lower edges. Leave the seat and moving panels alone.
    """
    z = -p[:, 2]
    for sign in (1., -1.):
        x = sign*p[:, 0]
        rim = (x > 1.53) & (x < 1.89) & (z >= 6.50) & (z > 6.41+6.6*(x-1.58))
        rows = np.unique(z[rim])
        assert len(rows) >= 3 and abs(rows[0]-6.557) < .001 and abs(rows[-1]-8.49) < .001
        first, last = [q[rim & (z == station)] for station in (rows[0], rows[-1])]
        span = last[0, 2]-first[0, 2]
        for station in rows[1:-1]:
            ids = np.flatnonzero(rim & (z == station))
            t = (q[ids[0], 2]-first[0, 2])/span
            q[ids, 0] = (1.-t)*first[0, 0]+t*last[0, 0]
            for extreme in (np.argmin, np.argmax):
                h = (1.-t)*first[extreme(first[:, 1]), 1]+t*last[extreme(last[:, 1]), 1]
                i = ids[extreme(q[ids, 1])]
                if abs(q[i, 1]-h) < .003:
                    q[i, 1] = h


def game_coords(v):
    return np.asarray(v)[:, [0, 2, 1]] * [1., 1., -1.]


def blender_coords(v):
    return v[:, [0, 2, 1]] * [1., -1., 1.]


def area(q, faces):
    a,b,c=q[faces].transpose(1,0,2)
    return np.cross(b-a,c-a)


def unit(a):
    return a/np.maximum(1.e-14, np.linalg.norm(a, axis=1,keepdims=True))


def finish_upper_rim(body):
    """Cut a shallow zigzag into the existing grey edge above each dark sleeve."""
    if 'upper_rim_v102' in body:
        raise ValueError('Upper edge already shaped')
    me = body.data
    p = game_coords([v.co[:] for v in me.vertices])
    x, h, aft = p[:, 0], p[:, 1], -p[:, 2]
    me.calc_loop_triangles()
    faces = np.array([t.vertices[:] for t in me.loop_triangles])
    region = np.array([a.value for a in me.attributes['skin_region'].data])
    tags = region[[t.polygon_index for t in me.loop_triangles]]
    # Only the shared upper skin / end cap seam. Neither the centre extension
    # nor the outside tailplane supports belong to the circular shoulder.
    edge = np.intersect1d(faces[tags == 0], faces[tags == 7])
    station = 6.55 - SHIFT
    edge = edge[(abs(aft[edge]-station) < .001) & (h[edge] > 0.) & (abs(x[edge]) < 1.4)]
    left, right = [ids[np.argsort(abs(x[ids]))] for ids in (edge[x[edge] > 0.], edge[x[edge] < 0.])]
    if not len(left) or len(left) != len(right) or not np.allclose(abs(p[left]), abs(p[right]), atol=1.e-6):
        raise ValueError('Mismatched upper rim samples')

    # Space the notches along the arch, snapping each extremum to a real
    # vertex so that it remains sharp. The count is an artistic choice.
    count, depth = 8, .055
    arc = np.r_[0., np.cumsum(np.linalg.norm(np.diff(p[left, :2], axis=0), axis=1))]
    knots = np.linspace(0., arc[-1], count*2+1)
    anchors = np.argmin(abs(arc[:, None] - knots), axis=0)
    if np.any(np.diff(anchors) <= 0):
        raise ValueError('Too few samples for the upper edge')
    offsets = (np.arange(len(knots)) % 2 - .5)*depth
    offsets[[0, -1]] = 0.  # Join the unmodified corners exactly.
    profile = np.interp(arc, arc[anchors], offsets)
    # Carry the cap and nearby short triangles with the edge. Moving just
    # the border folds a narrow triangle on each side of the upper skin.
    weight = ease((aft-station+.13)/.13)*ease((h+.19)/.32)
    q = p.copy()
    q[:, 2] -= weight*np.interp(abs(x), x[left], profile, left=0., right=0.)
    changed = q[:, 2].astype('f') != p[:, 2]
    touched = changed[faces].any(axis=1)
    before, after = [area(coords, faces[touched]) for coords in (p, q)]
    ratio = np.linalg.norm(after, axis=1)/np.linalg.norm(before, axis=1)
    if (ratio.min() < .45 or np.min(np.sum(unit(before)*unit(after), axis=1)) <= 0.
            or not np.isin(tags[touched], [0, 7]).all()):
        raise ValueError('Invalid upper edge deformation')
    # Keep the authored smooth shading on the exterior and the split at the
    # cut. Only the end faces follow the new facets.
    normals = np.array([n.vector[:] for n in me.corner_normals])
    # A whole-mesh round trip through float normals can re-quantize distant
    # corners. Keep their exact Blender codes outside this one-ring.
    encoded = np.empty((len(me.loops), 2), dtype=np.int16)
    me.attributes['custom_normal'].data.foreach_get('value', encoded.ravel())
    loops = np.array([t.loops[:] for t in me.loop_triangles])
    local = np.zeros(len(me.loops), dtype=bool)
    local[loops[np.isin(tags, [0, 7])]] = True
    local &= np.isin([loop.vertex_index for loop in me.loops], faces[touched])
    cap = tags[touched] == 7
    # A few tall cap triangles reach all the way down to the belly.
    # Fade the facet normal per corner so the underside keeps its shading.
    cap_loops = loops[touched][cap]
    mix = weight[faces[touched][cap]][:, :, None]
    normals[cap_loops] = ((1.-mix)*normals[cap_loops] +
                          mix*blender_coords(unit(after[cap]))[:, None, :])
    me.vertices.foreach_set('co', blender_coords(q).astype('f').ravel())
    me.update()
    me.normals_split_custom_set(normals)
    codes = me.attributes['custom_normal'].data
    new_codes = np.empty_like(encoded)
    codes.foreach_get('value', new_codes.ravel())
    encoded[local] = new_codes[local]
    codes.foreach_set('value', encoded.ravel())
    me.update()
    report = dict(revision='upper-grey-rim-v102', teeth_per_side=count, depth=depth,
                  samples_per_side=len(left), moved_vertices=int(changed.sum()),
                  min_area_ratio=float(ratio.min()))
    body['upper_rim_v102'] = json.dumps(report)
    return report


def fit_mesh(o, warp):
    me = o.data
    p = game_coords([v.co[:] for v in me.vertices])
    q = warp(p)
    if o.name == 'fuselage_blended':
        register_straight_rims(p, q)
    active = np.any(p != q,axis=1)
    me.calc_loop_triangles()
    faces = np.array([tri.vertices[:] for tri in me.loop_triangles])
    li = np.array([tri.loops[:] for tri in me.loop_triangles])
    idx = np.array([loop.vertex_index for loop in me.loops])
    before, after = area(p,faces), area(q,faces)
    ratio = np.linalg.norm(after,axis=1)/np.linalg.norm(before,axis=1)
    if ratio.min() < .08 or np.min(np.sum(unit(before)*unit(after),axis=1)) <= 0:
        raise ValueError('Collapsed or reversed face in '+o.name)
    # Transport authored split normals and tangent breaks with the local
    # surface. This avoids re-shading the entire fuselage or the exterior lip.
    normals = game_coords([n.vector[:] for n in me.corner_normals])
    v = p[active]
    deriv = np.stack([(warp(v+b)-warp(v-b))/.002 for b in .001*np.eye(3)],axis=1)
    normal_map = np.broadcast_to(np.eye(3),(len(p),3,3)).copy()
    normal_map[active] = np.linalg.inv(deriv)
    mapped = unit(np.einsum('ijk,ik->ij',normal_map[idx],normals))
    if o.name=='fuselage_blended':
        region = np.repeat([s.value for s in me.attributes['skin_region'].data],
                           [len(f.vertices) for f in me.polygons])
        # Preserve the long, smooth shading lobes on the flanks. Analytic
        # transport alone exaggerates the stretched triangles below the seat.
        x,y,z = np.abs(p[idx,0]),p[idx,1],-p[idx,2]
        keep = (ease((x-.94)/.37)*(1.-ease((x-1.77)/.13))*
                ease((z-4.5)/.74)*(1.-ease((z-6.50)/.32))*np.isin(region,[0,2]))
        k = (.89*keep)[:,None]
        mapped = unit(mapped*(1.-k)+normals*k)
    new_faces = unit(after)
    # A few pre-existing bevels elsewhere use highly oblique corner normals.
    # Only correct corners on triangles actually displaced by this pass.
    bad = (np.einsum('ijk,ik->ij',mapped[li],new_faces)<0.) & active[faces].any(axis=1)[:,None]
    if bad.any():
        # The terminal cap is triangulated across several rows. Retain
        # normal sidedness on its sharp corners as well as the broad faces.
        ids = li[bad]
        mapped[ids] = unit(mapped[ids]+1.05*new_faces[np.where(bad)[0]])
    me.vertices.foreach_set('co',blender_coords(q).astype('f').ravel())
    me.update()
    me.normals_split_custom_set(blender_coords(mapped))
    return dict(moved=int(active.sum()), min_area_ratio=float(ratio.min()),
                min_jacobian=float(np.linalg.det(deriv).min()), corner_adjustments=int(bad.sum()))


def finish_tail(parts, hinges):
    pieces = {o.name:o for o in parts if selected(o.name)}
    body = pieces['fuselage_blended']
    assert 'tail_finish_v100' not in body
    body_stats = fit_mesh(body,finish_skin)
    metal_stats = [fit_mesh(o,finish_metal) for name,o in pieces.items() if metal(name)]
    for name in TAILS:
        ob=pieces[name]
        for v in ob.data.vertices:
            v.co.z -= DROP
        ob.data.update()
        hinges[name][1] -= DROP
    report = dict(revision=REVISION,body=body_stats,panels=len(metal_stats),
                  petal_min_area_ratio=min(x['min_area_ratio'] for x in metal_stats),
                  petal_min_jacobian=min(x['min_jacobian'] for x in metal_stats),
                  root_y_delta=-DROP,planform_locked=True,texture_coordinates_locked=True,
                  tooth_edges_locked=True,unchanged_effect_anchors=True)
    body['tail_finish_v100'] = json.dumps(report)
    return report

