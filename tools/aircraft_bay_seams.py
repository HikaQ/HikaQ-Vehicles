"""Paint moving door perimeters without adding geometry or changing normals.

The chart is measured on the existing outer door skin. Distance to its real
3-D boundary keeps the line narrow on the steep main-door shoulder as well
as the flatter belly. The two nose doors contribute half a line at their
shared centre joint. No copy of the outline is painted on the fixed fuselage.
"""
from collections import Counter

import bpy
import numpy as np

from aircraft_materials import png


def _surface(obj):
    me = obj.data
    outer = [p for p in me.polygons if p.material_index == 0]
    edges = Counter(tuple(sorted(e)) for p in outer for e in p.edge_keys)
    boundary = sorted(e for e, count in edges.items() if count == 1)
    assert boundary and all(count <= 2 for count in edges.values()), obj.name
    xyz = np.array([(abs(v.co.x), -v.co.y, v.co.z) for v in me.vertices])
    me.calc_loop_triangles()
    triangles = [tuple(t.vertices) for t in me.loop_triangles
                 if me.polygons[t.polygon_index].material_index == 0]
    ids = sorted({v for p in outer for v in p.vertices})
    bounds = np.array([xyz[ids, :2].min(axis=0), xyz[ids, :2].max(axis=0)])
    return xyz, triangles, boundary, bounds


def _gutter(rgb, valid):
    """Extend the painted edge into the UV margin to avoid filtering halos."""
    mask = valid.copy()
    for _ in range(80):
        if mask.all():
            return rgb
        total = np.zeros_like(rgb)
        count = np.zeros(mask.shape, dtype=np.uint8)
        for source, target in [((slice(None, -1), slice(None)), (slice(1, None), slice(None))),
                               ((slice(1, None), slice(None)), (slice(None, -1), slice(None))),
                               ((slice(None), slice(None, -1)), (slice(None), slice(1, None))),
                               ((slice(None), slice(1, None)), (slice(None), slice(None, -1)))]:
            total[target] += rgb[source] * mask[source][..., None]
            count[target] += mask[source]
        fill = ~mask & (count > 0)
        rgb[fill] = total[fill] / count[fill, None]
        mask[fill] = True
    assert mask.all(), 'Incomplete texture gutter'
    return rgb


def _paint(xyz, triangles, boundary, bounds, size, nose):
    width, height = size
    lo, hi = bounds
    span = hi - lo
    # Three percent of the atlas is reserved for filtering beyond the edge.
    u = lo[0] + ((np.arange(width) + .5) / width - .03) / .94 * span[0]
    v = lo[1] + ((np.arange(height) + .5) / height - .03) / .94 * span[1]
    xx, yy = np.meshgrid(u, v)
    points = np.zeros((height, width, 3))
    valid = np.zeros((height, width), dtype=bool)
    footprint = np.zeros((height, width))
    dx, dy = span / (.94 * np.array(size))
    for ids in triangles:
        p = xyz[list(ids)]
        minimum = np.maximum(0, np.floor(((p[:, :2].min(axis=0) - lo) / span * .94 + .03) * size - .5).astype(int))
        maximum = np.minimum(size, np.ceil(((p[:, :2].max(axis=0) - lo) / span * .94 + .03) * size + .5).astype(int))
        x0, y0 = minimum; x1, y1 = maximum
        if x1 <= x0 or y1 <= y0:
            continue
        matrix = np.column_stack((p[1, :2] - p[0, :2], p[2, :2] - p[0, :2]))
        assert abs(np.linalg.det(matrix)) > 1e-12, 'Folded or degenerate exterior chart'
        inverse = np.linalg.inv(matrix)
        delta = np.stack((xx[y0:y1, x0:x1] - p[0, 0], yy[y0:y1, x0:x1] - p[0, 1]), axis=-1)
        ab = delta @ inverse.T
        inside = (ab[..., 0] >= -1e-7) & (ab[..., 1] >= -1e-7) & (ab.sum(axis=-1) <= 1 + 1e-7)
        positions = p[0] + ab[..., 0, None] * (p[1] - p[0]) + ab[..., 1, None] * (p[2] - p[0])
        points[y0:y1, x0:x1][inside] = positions[inside]
        valid[y0:y1, x0:x1] |= inside
        gradient = np.column_stack((p[1] - p[0], p[2] - p[0])) @ inverse
        footprint[y0:y1, x0:x1][inside] = np.sqrt(np.sum((gradient[:, 0] * dx)**2) + np.sum((gradient[:, 1] * dy)**2))
    assert valid.sum() > width * height * .85, 'Unexpected door chart holes'
    samples = points[valid]
    aa = footprint[valid]
    coverage = np.zeros(len(samples))
    for ia, ib in boundary:
        a, b = xyz[[ia, ib]]
        edge = b - a
        t = np.clip((samples - a) @ edge / (edge @ edge), 0, 1)
        distance = np.linalg.norm(samples - a - t[:, None] * edge, axis=1)
        # The centre is shared by both nose doors, unlike the other edges.
        seam = .0025 if nose and max(a[0], b[0]) < 1e-6 else .005
        coverage = np.maximum(coverage, np.clip((seam + aa * .5 - distance) / aa, 0, 1))
    a = np.ones((height, width, 4), dtype=np.float32)
    a[:, :, :3] = (.48, .515, .55)
    a[:, :, :3][valid] *= (1 - .22 * coverage[:, None])
    a[:, :, :3] = _gutter(a[:, :, :3], valid)
    return a, {'texture_size': list(size), 'boundary_segments': len(boundary),
               'inside_line_width': .005, 'shared_nose_half_width': .0025 if nose else None,
               'darkening_factor': .78, 'mapped_pixels': int(valid.sum()),
               'max_surface_pixel_footprint': float(aa.max())}


def finish_bay_seams(parts, materials, out):
    doors = [p for p in parts if p.name.startswith('bay_cover_')]
    report = {'revision': 'moving-door-perimeters-v68', 'added_geometry': False, 'doors': {}}
    for kind, size in [('main', (512, 1024)), ('nose', (128, 1024))]:
        pair = sorted((p for p in doors if f'_{kind}_' in p.name), key=lambda p: p.name)
        assert len(pair) == 2
        xyz, triangles, boundary, bounds = _surface(pair[0])
        texture, data = _paint(xyz, triangles, boundary, bounds, size, kind == 'nose')
        key = 'bay_' + kind + '_skin'
        path = out / 'textures/entity' / (key + '.png')
        png(path, texture)
        image = bpy.data.images.load(str(path), check_existing=False)
        image.colorspace_settings.name = 'sRGB'
        material = materials['skin_plain'].copy()
        material.name = key
        nodes = [n for n in material.node_tree.nodes if n.type == 'TEX_IMAGE']
        assert len(nodes) == 1
        nodes[0].image = image
        materials[key] = material
        reference = sorted(map(tuple, np.round(xyz[sorted({i for t in triangles for i in t})], 5)))
        for obj in pair:
            other, ts, _, other_bounds = _surface(obj)
            assert np.allclose(bounds, other_bounds, atol=1e-6)
            assert sorted(map(tuple, np.round(other[sorted({i for t in ts for i in t})], 5))) == reference, 'Asymmetric door chart'
            me = obj.data
            me.materials[0] = material
            for face in me.polygons:
                if face.material_index != 0:
                    continue
                for li in face.loop_indices:
                    p = other[me.loops[li].vertex_index, :2]
                    me.uv_layers.active.data[li].uv = tuple(.03 + .94 * (p - bounds[0]) / (bounds[1] - bounds[0]))
            report['doors'][obj.name] = dict(data, material=key, chart_bounds=bounds.tolist())
    return report
