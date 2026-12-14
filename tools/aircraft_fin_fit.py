"""Cross-view fit of the vertical tail pieces of the game asset.

This final pass operates on the saved mesh, after the earlier skin and UV
passes. Keep the complete side projection and horizontal tail invariant.
"""
import numpy as np
from aircraft_tail import FIN_ROOT_X, FIN_ROOT_Y, FIN_TOP
from aircraft_reference import FIN_CANT

REVISION = 'balanced-fin-outline-and-root-v101'
# The front drawing is narrower across the tips than the plan drawing.
# Use a small shared shift at the foot, with the rest linear up the blade.
FOOT_SHIFT = .068
TIP_SHIFT = .116
ROOT_FLARE = .18
LEAN = (TIP_SHIFT-FOOT_SHIFT)/(FIN_TOP-FIN_ROOT_Y)
FINS = ('fin_port', 'fin_starboard', 'rudder_port', 'rudder_starboard')


def lateral(y):
    return FOOT_SHIFT + LEAN*(y-FIN_ROOT_Y)


def fit_points(p, sign):
    """Outward move in Blender X, leaving Blender Y/Z exactly as authored."""
    x, h = sign*p[:, 0], p[:, 2]
    # Gently widen the two sides at the seat. Use the same linear map for
    # the moving panel and fixed blade everywhere above the root blend.
    r = x - (FIN_ROOT_X+FIN_CANT*(h-FIN_ROOT_Y))
    u = np.clip((.46-h)/.32, 0., 1.)
    k = ROOT_FLARE*u*u*(3.-2.*u)
    dk = -ROOT_FLARE*6.*u*(1.-u)/.32
    q = p.copy()
    q[:, 0] += sign*(lateral(h) + k*r)
    return q, 1.+k, sign*(LEAN-FIN_CANT*k+r*dk)


def fit_piece(obj, sign):
    mesh = obj.data
    p = np.array([v.co[:] for v in mesh.vertices])
    q, dx, dh = fit_points(p, sign)
    if dx.min() <= 0:
        raise ValueError('Fold in '+obj.name)
    # Transport the split normals with the inverse transpose. Hard edges
    # stay hard and the markings stay at the very same UV coordinates.
    idx = np.array([loop.vertex_index for loop in mesh.loops])
    normals = np.array([n.vector[:] for n in mesh.corner_normals])
    normals[:, 0] /= dx[idx]
    normals[:, 2] -= normals[:, 0]*dh[idx]
    normals /= np.linalg.norm(normals, axis=1, keepdims=True)
    mesh.vertices.foreach_set('co', q.astype('f').ravel())
    mesh.update()
    mesh.normals_split_custom_set(normals)
    return len(p)


def finish_fins(parts, hinges):
    pieces = {o.name: o for o in parts if o.name in FINS}
    if set(pieces) != set(FINS) or any('fin_fit_v101' in o for o in pieces.values()):
        raise ValueError('Expected the four original fin and rudder meshes')
    counts = {}
    for side, sign in [('port', 1), ('starboard', -1)]:
        for name in ('fin_'+side, 'rudder_'+side):
            counts[name] = fit_piece(pieces[name], sign)
            pieces[name]['fin_fit_v101'] = REVISION
        h = hinges['rudder_'+side]
        h[0] += sign*lateral(h[1])
        axis = np.array(h[3:6], dtype=float)
        axis[0] += sign*LEAN*axis[1]
        h[3:6] = (axis/np.linalg.norm(axis)).tolist()
    return dict(revision=REVISION, vertices=counts, foot_shift=FOOT_SHIFT,
                tip_shift=TIP_SHIFT, flare=ROOT_FLARE, side_projection_locked=True,
                uv_locked=True, control_range_unchanged=True)

