"""Constrained curvature fairing for the original skin.

The photographic outline, inlet mouth, wheel-well openings and upper skin are
fixed where they must be. Cotangent weights account for the irregular triangle
sizes in the inlet chart; a uniform neighbour average would imprint that
topology on the surface.

The pre-cut pass preserves the established chart with its bounded iterative
solve. Final cut-skin fairing uses sparse factorisation, including all fixed
neighbour tangents, so the broad cowl cannot retain solver residuals as dents.
"""
import numpy as np
import os
import subprocess
import tempfile
from pathlib import Path


def conjugate_gradient(apply, rhs, diagonal, iterations=1800, tolerance=1e-5):
    """Solve ``apply(x) = rhs`` for a symmetric positive definite operator."""
    x = np.zeros_like(rhs)
    residual = rhs.copy()
    scale = max(float(np.linalg.norm(rhs)), 1e-12)
    direction = residual / diagonal
    rate = float(residual @ direction)
    if rate <= 0:
        return x
    for iteration in range(iterations):
        product = apply(direction)
        denominator = float(direction @ product)
        if denominator <= 1e-30:
            break
        step = rate / denominator
        x += step * direction
        residual -= step * product
        if float(np.linalg.norm(residual)) <= tolerance * scale:
            break
        preconditioned = residual / diagonal
        updated = float(residual @ preconditioned)
        direction = preconditioned + (updated / rate) * direction
        rate = updated
    print('FAIR SOLVE:',iteration+1,'iterations; residual',float(np.linalg.norm(residual))/scale,flush=True)
    return x


def mirror_map(points, tolerance=9):
    """Index of the opposite-side twin for every point, from the un-faired cloud."""
    key = np.round(np.column_stack([np.abs(points[:, 0]), points[:, 1], points[:, 2]]), tolerance)
    buckets = {}
    for i, row in enumerate(map(tuple, key)):
        buckets.setdefault(row, []).append(i)
    mirror = np.arange(len(points))
    for members in buckets.values():
        if len(members) == 2:
            i, j = members
            mirror[i] = j
            mirror[j] = i
    return mirror


def symmetrise(points, mirror):
    """Average every point with the mirror of its twin so the skin stays exact.

    The iterative solve converges to slightly different port/starboard values;
    the skin is meant to be symmetric, so the pair is averaged after the solve.
    """
    flipped = points[mirror].copy()
    flipped[:, 0] *= -1
    result = points.copy()
    both = (np.abs(points[:, 0]) > 1e-9) & (mirror != np.arange(len(points)))
    result[both] = .5 * (points[both] + flipped[both])
    result[~both] = points[~both]
    return result


def triangulate_skin(points,inverse,faces):
    """Preserve shared polygon subdivisions in the final skin operator."""
    import bmesh
    bm=bmesh.new()
    verts=[bm.verts.new(p) for p in points]
    for face in faces:
        ids=list(dict.fromkeys(int(inverse[j]) for j in face))
        if len(ids)>=3:bm.faces.new([verts[j] for j in ids])
    bmesh.ops.triangulate(bm,faces=list(bm.faces),quad_method='BEAUTY',ngon_method='BEAUTY')
    bm.verts.index_update()
    triangles=np.array([tuple(v.index for v in face.verts) for face in bm.faces])
    bm.free()
    return triangles


def fair_forward_skin(points, inverse, faces, mask, upper_ids, metric_points=None, tether=None, legacy_collar=False,
                      longitudinal_bounds=(-4.30,6.40), relaxation=1.0, triangulate_polygons=False):
    if not triangulate_polygons:
        triangles = np.array([
            (inverse[face[0]], inverse[face[j]], inverse[face[j + 1]])
            for face in faces for j in range(1, len(face) - 1)
        ])
    else:
        # The clipper inserts collinear edge vertices. A corner fan followed
        # by dropping zero-area triangles loses those edge segments, invents
        # solver boundaries, and pins dents along the former patch seam.
        # Triangulate the connected polygon mesh just as the geometry checker
        # does, retaining every shared boundary subdivision.
        triangles=triangulate_skin(points if metric_points is None else metric_points,inverse,faces)
    if legacy_collar and len(upper_ids):
        triangles=triangles[~np.any(np.isin(triangles,upper_ids),axis=1)]
    positions = (points if metric_points is None else metric_points)[triangles]
    double_area = np.linalg.norm(np.cross(positions[:, 1] - positions[:, 0],
                                         positions[:, 2] - positions[:, 0]), axis=1)
    valid = double_area > (1e-14 if triangulate_polygons else 1e-10)
    triangles, positions, double_area = triangles[valid], positions[valid], double_area[valid]
    lo,hi=longitudinal_bounds
    free = (mask > 1e-9) & (points[:, 2] > lo) & (points[:, 2] < hi)
    edges = np.sort(np.vstack([triangles[:, [0, 1]], triangles[:, [1, 2]], triangles[:, [2, 0]]]), axis=1)
    unique, counts = np.unique(edges, axis=0, return_counts=True)
    if triangulate_polygons:
        from collections import Counter
        polygon_edges=Counter()
        for face in faces:
            ids=list(dict.fromkeys(int(inverse[j]) for j in face))
            polygon_edges.update(tuple(sorted((a,b))) for a,b in zip(ids,ids[1:]+ids[:1]) if a!=b)
        expected={edge for edge,count in polygon_edges.items() if count==1}
        actual={tuple(edge) for edge in unique[counts==1]}
        changed=actual.symmetric_difference(expected)
        assert not any(free[i] for edge in changed for i in edge), ('Fairing lost an active boundary sample',
            [[tuple(points[i]) for i in edge] for edge in changed if any(free[i] for i in edge)][:4])
    # Keep the crease vertices, not an arbitrary strip of adjoining triangles.
    # Removing every incident triangle pinned a jagged extra collar at the notch.
    boundary = np.union1d(unique[counts == 1].ravel(), np.asarray(upper_ids,dtype=int))
    free[boundary] = False
    assert np.any(free), 'No skin vertices selected for fairing'

    # Include fixed neighbouring curvature rows to preserve the tangent at the
    # regular body join. Open/crease boundary rows have no cross-edge tangent.
    incident = np.any(free[triangles], axis=1)
    active = np.unique(triangles[incident])
    active = active[~np.isin(active, boundary)]
    index = np.full(len(points), -1)
    index[active] = np.arange(len(active))
    selected = np.any(np.isin(triangles, active), axis=1)
    local_triangles, local_positions, local_areas = triangles[selected], positions[selected], double_area[selected]
    used = np.unique(local_triangles)
    mapping = np.full(len(points), -1)
    mapping[used] = np.arange(len(used))
    mass = np.bincount(triangles.ravel(), weights=np.repeat(double_area / 6, 3), minlength=len(points))
    row_parts, column_parts, value_parts = [], [], []
    for j in range(3):
        a, b = local_triangles[:, j], local_triangles[:, (j + 1) % 3]
        va = local_positions[:, j] - local_positions[:, (j + 2) % 3]
        vb = local_positions[:, (j + 1) % 3] - local_positions[:, (j + 2) % 3]
        cotangent = np.einsum('ij,ij->i', va, vb) / local_areas * .5
        for u, v in [(a, b), (b, a)]:
            keep = index[u] >= 0
            rows, weights = index[u[keep]], cotangent[keep]
            row_parts += [rows, rows]
            column_parts += [mapping[u[keep]], mapping[v[keep]]]
            value_parts += [weights, -weights]
    rows = np.concatenate(row_parts)
    columns_all = np.concatenate(column_parts)
    values = np.concatenate(value_parts)
    values = values / np.sqrt(np.maximum(mass[active[rows]], 1e-9))
    columns = np.flatnonzero(free[used])
    slot = np.full(len(used), -1)
    slot[columns] = np.arange(len(columns))
    entry = slot[columns_all]
    movable = entry >= 0
    tether = 1.0 if tether is None else tether
    diagonal = tether + np.bincount(entry[movable], weights=values[movable] ** 2, minlength=len(columns))

    def normal_operator(x):
        extended = np.concatenate(([0.0], x))
        gradient = np.bincount(rows, weights=values * extended[entry + 1], minlength=len(active))
        return np.bincount(entry[movable], weights=values[movable] * gradient[rows[movable]],
                           minlength=len(columns)) + tether * x

    weighted = values[:, None] * points[used][columns_all]
    gradient = np.column_stack([
        np.bincount(rows, weights=weighted[:, k], minlength=len(active)) for k in range(3)
    ])
    rhs = np.column_stack([
        -np.bincount(entry[movable], weights=values[movable] * gradient[rows[movable], k],
                     minlength=len(columns)) for k in range(3)
    ])
    if legacy_collar:
        delta=np.column_stack([conjugate_gradient(normal_operator,rhs[:,k],diagonal) for k in range(3)])
    else:
        with tempfile.TemporaryDirectory(prefix='j35a-fair-') as directory:
            path = Path(directory)/'system.npz'
            np.savez(path, rows=rows[movable], columns=entry[movable], values=values[movable],
                     shape=(len(active),len(columns)), rhs=rhs, tether=tether)
            subprocess.run([os.environ.get('J35A_ASSET_PYTHON','python'),
                            str(Path(__file__).with_name('aircraft_fairing_solve.py')),str(path)],check=True)
            with np.load(path) as solved:
                delta=solved['delta']
    delta*=relaxation
    displacement = np.linalg.norm(delta, axis=1)
    assert np.isfinite(delta).all() and displacement.max() < .20, ('Excessive skin displacement',float(displacement.max()),legacy_collar,
        points[used[columns[int(displacement.argmax())]]].tolist())
    result = points.copy()
    result[used[columns]] += delta
    assert np.array_equal(result[~free], points[~free]), 'A constrained vertex moved'
    print('SKIN FAIRING:', len(columns), 'vertices; maximum displacement', float(displacement.max()), flush=True)
    return result
