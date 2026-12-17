"""Fair the forebody highlights without crossing the sharp upper/lower rail."""
import numpy as np

from aircraft_surface_finish import _write_normals
from aircraft_tail_finish import game_coords, blender_coords, ease, unit

REVISION = 'forebody-reflections-v144'


def _shoulder(me, tri, loops, chart):
    """Fit the upper cowl along its length. Only the vertical coordinate is free."""
    verts = game_coords([v.co[:] for v in me.vertices])
    x,y,z = verts.T
    x = abs(x)
    ids = loops[tri]
    triangles = verts[ids]
    centers = triangles.mean(axis=1)
    cross = np.cross(triangles[:,1]-triangles[:,0], triangles[:,2]-triangles[:,0])
    # Use the local slope coordinates. A vertical fit alone would over-weight
    # nearly horizontal faces and fold at the side of the shoulder.
    ok = ((chart[tri[:,0]] == 0) & (abs(centers[:,0])>1.05) &
          (abs(centers[:,0])<2.45) & (centers[:,2] > -.8) & (centers[:,2]<3.7))
    a,b,c = centers[ok].T
    mass = np.linalg.norm(cross[ok],axis=1)
    a = abs(a)
    weight = (ease((x-1.22)/.28)*ease((2.09-x)/.18)*ease((z-.06)/.36)*
              ease((3.08-z)/.49)*ease((y-.01)/.082)*ease((.64-y)/.24))
    weight[loops[chart!=0]] = 0
    targets = np.flatnonzero(weight>0)
    for j in targets:
        d = ((a-b)-(x[j]-y[j]))/.165
        f = (c-z[j])/.39
        sel = (d*d+f*f < 12)
        t,u = d[sel], f[sel]
        w = mass[sel]*np.exp(-.5*(t*t+u*u))
        design = np.stack([np.ones_like(t),t,u,t*t,t*u],axis=1)
        mat = design.T*w
        offset = np.linalg.solve(mat@design,mat@(a[sel]+b[sel]))
        dy = (offset[0]-x[j]-y[j])/np.clip(1+offset[1]/.165,.6,1.6)
        verts[j,1] += weight[j]*np.clip(dy,-.026,.026)
    # Keep split fans, all cuts and horizontal positions fixed.
    original = game_coords([v.co[:] for v in me.vertices])
    delta = verts[:,1]-original[:,1]
    base = np.linalg.norm(cross,axis=1)
    for _ in range(32):
        points = original[ids].copy()
        points[:,:,1] += delta[ids]
        trial = np.cross(points[:,1]-points[:,0], points[:,2]-points[:,0])
        bad = (trial*cross).sum(1)<.68*base*base
        if not bad.any():break
        delta[ids[bad].ravel()] *= .5
    if bad.any():
        raise ValueError('Cowl fairing would collapse a triangle')
    for j in targets:
        me.vertices[j].co.z += float(delta[j])
    me.update()
    return float(abs(delta).max())


def _fair(position, shade, area, patch, weight, radius, length):
    """Gaussian filter in a stretched metric, sampling by surface area, not vertex density."""
    from mathutils.kdtree import KDTree
    scale = np.array([radius, radius, length])
    ids = np.flatnonzero(patch)
    # Fold left/right samples onto each other so the two highlights agree.
    cells, rev = np.unique(np.rint(position[ids] / scale * 7).astype(int), axis=0, return_inverse=True)
    rev = rev.ravel()
    mass = np.bincount(rev, area[ids])
    def average(a):
        return np.stack([np.bincount(rev, area[ids]*row) for row in a[ids].T], axis=1)/mass[:, None]
    cloud = average(position)/scale
    field = unit(average(shade))
    tree = KDTree(len(cells))
    for j, point in enumerate(cloud):
        tree.insert(point, j)
    tree.balance()
    active = np.flatnonzero(patch & (weight > 0))
    sites, inverse = np.unique(np.round(position[active], 6), axis=0, return_inverse=True)
    filtered = np.empty_like(sites)
    for j, point in enumerate(sites/scale):
        near = tree.find_range(point, 3.5)
        indices = np.array([i for _, i, _ in near], dtype=int)
        r2 = np.array([d*d for _, _, d in near])
        filtered[j] = (mass[indices]*np.exp(-.5*r2)) @ field[indices]
    target = unit(filtered)[inverse.ravel()]
    return active, unit(shade[active]+(target-shade[active])*weight[active,None])


def finish_highlights(body):
    """Apply once, after modelling and before matching the gear doors."""
    if 'reflections_v144' in body:
        raise ValueError('Forebody highlight pass already applied')
    me = body.data
    me.calc_loop_triangles()
    loops = np.array([l.vertex_index for l in me.loops])
    tri = np.array([t.loops[:] for t in me.loop_triangles])
    face = np.array([p.index for p in me.polygons for _ in p.loop_indices])
    chart = np.array([a.value for a in me.attributes['skin_region'].data])[face]
    old = game_coords([v.vector[:] for v in me.corner_normals])
    change = _shoulder(me,tri,loops,chart)
    me.calc_loop_triangles()
    tri = np.array([t.loops[:] for t in me.loop_triangles])
    p = game_coords([v.co[:] for v in me.vertices])[loops]
    n = old
    area = np.array([f.area / f.loop_total for f in me.polygons])[face]
    flip = np.where(p[:,0] < 0, -1., 1.)
    p[:,0] *= flip
    n[:,0] *= flip
    x,y,z = p.T
    nx,ny,nz = n.T
    skin = chart == 0
    lower = np.isin(chart, (1, 4, 2))
    def window(t, lo, hi, fade):
        return ease((t-lo)/fade)*ease((hi-t)/fade)
    zones = [
        # Windscreen base and forebody shoulder. Keep the radome and glazing cut separate.
        (skin & (z>4.8) & (ny>.15) & (nx>.2), window(z,5.18,7.16,.43)*ease((x-.13)/.18)*ease((ny-.15)/.22), .085,.32),
        # Cowl and wing root: never include the underside of the leading edge.
        (skin & (z<3.55) & (x>1.0) & (ny>.12) & (nx>-.04),
         window(z,-.64,3.15,.85)*window(x,1.10,2.48,.43)*ease((ny-.12)/.21), .157,.64),
        # Lower side and curved return into the belly, including the join between paint charts.
        (lower & (z>2.9) & (x>.12) & (x<1.03) & (ny<.04) & (nx>.17),
         window(z,3.18,6.99,.60)*window(x,.17,.93,.19)*ease((.04-ny)/.20)*ease((nx-.17)/.23), .126,.47),
    ]
    result=n.copy()
    mask=np.zeros(len(n), bool)
    for patch, weight, width, length in zones:
        active, values = _fair(p,n,area,patch,weight,width,length)
        result[active] = values
        mask[active] = True
    result[:,0] *= flip
    geom=game_coords([t.normal[:] for t in me.loop_triangles])
    # Never reverse a corner, even on a tiny non-planar cut at a patch boundary.
    unsafe = (result[tri]*geom[:,None,:]).sum(axis=2) <= .02
    mask[np.isin(loops, loops[tri[unsafe]])] = False
    _write_normals(me, blender_coords(result), mask)
    body['reflections_v144'] = REVISION
    return int(mask.sum()), change
