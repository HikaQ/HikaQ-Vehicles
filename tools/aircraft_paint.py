"""Surface-unit strokes for the authored, non-square aircraft UV charts.

The union mask is composited once: meeting segments cannot create bright dots
or dark dents at a corner. Widths are in chart/model units, never texture pixels.
"""
import math
import numpy as np


def tail_number_polygons(reverse=False):
    """Original 75 artwork kept entirely forward of the moving rudder seam."""
    shapes=[
        (-5.30,[(-.46,.23),(-.02,.23),(-.10,.14),(-.31,-.27),(-.43,-.27),(-.19,.14),(-.51,.14)]),
        (-5.30,[(.12,.23),(.45,.23),(.37,.14),(.17,.14),(.10,.03),(.24,.02),(.32,-.02),(.36,-.09),
                (.34,-.17),(.28,-.24),(.18,-.28),(.07,-.28),(-.03,-.24),(.02,-.18),(.11,-.22),
                (.20,-.20),(.26,-.15),(.27,-.10),(.23,-.06),(.14,-.04),(-.04,-.04)]),
        (-5.30,[(-.35,.84),(.01,.39),(.13,.39)]),
        (-5.06,[(-.05,-.39),(.07,-.41),(.40,-.87)]),
    ]
    return [[(center+(-x if reverse else x)*.75,1.40+y*.75) for x,y in points] for center,points in shapes]


def stroke_coverage(shape, bounds, points, width):
    h, w = shape
    x0, y0, x1, y1 = bounds
    dx, dy = (x1-x0)/w, (y1-y0)/h
    radius = width/2
    pad = radius + math.hypot(dx, dy)
    if len(points) < 2 or width <= 0:
        return (slice(0, 0), slice(0, 0)), np.empty((0, 0), dtype=np.float32)
    xmin = max(0, math.floor((min(p[0] for p in points)-pad-x0)/dx))
    xmax = min(w, math.ceil((max(p[0] for p in points)+pad-x0)/dx))
    ymin = max(0, math.floor((min(p[1] for p in points)-pad-y0)/dy))
    ymax = min(h, math.ceil((max(p[1] for p in points)+pad-y0)/dy))
    if xmax <= xmin or ymax <= ymin:
        return (slice(0, 0), slice(0, 0)), np.empty((0, 0), dtype=np.float32)
    coverage = np.zeros((ymax-ymin, xmax-xmin), dtype=np.float32)
    yy, xx = np.mgrid[ymin:ymax, xmin:xmax]
    xx = x0+(xx+.5)*dx
    yy = y0+(yy+.5)*dy
    for (ax, ay), (bx, by) in zip(points[:-1], points[1:]):
        length2 = (bx-ax)**2+(by-ay)**2
        t = np.clip(((xx-ax)*(bx-ax)+(yy-ay)*(by-ay))/max(1e-20, length2), 0, 1)
        vx, vy = xx-ax-t*(bx-ax), yy-ay-t*(by-ay)
        distance = np.hypot(vx, vy)
        # Width of one texel projected onto the local stroke normal.
        footprint = (np.abs(vx)*dx+np.abs(vy)*dy)/np.maximum(distance, 1e-20)
        footprint = np.maximum(footprint, min(dx, dy))
        segment = np.clip((radius+.5*footprint-distance)/footprint, 0, 1)
        coverage = np.maximum(coverage, segment)
    return (slice(ymin, ymax), slice(xmin, xmax)), coverage
