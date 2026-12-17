"""Shared visual calibration to the user supplied j35-3view.png.

These coordinates fit the drawing, not engineering dimensions of the aircraft.
The top view fixes length/span; the side fixes height; the front fixes cant.
"""
import math

REFERENCE_LENGTH_PX = 2188.0
MODEL_LENGTH = 17.46
PIXELS_PER_UNIT = REFERENCE_LENGTH_PX / MODEL_LENGTH
NOSE_Z = 8.80
NOSE_PIXEL = 1351.0
TOP_CENTER_PIXEL = 843.5
SIDE_NOSE_PIXEL = 2026.0
ENGINE_CENTER_X = .746
ENGINE_RADIUS_SCALE = .91
COCKPIT_DROP = .29
COCKPIT_WIDTH_SCALE = .78
PILOT_EYE = (0, 1.01, 4.50)
CANOPY_HINGE = (0, .65, 6.64)
CANOPY_SWING = math.radians(30)

def canopy_angle(opening):
    t = max(0., min(1., opening))
    return CANOPY_SWING*t*t*(3-2*t)

FIN_UV_BOUNDS = (-8.0, -.20, -2.75, 2.85)

def top_point(pixel_x, pixel_y):
    return ((TOP_CENTER_PIXEL-pixel_y)/PIXELS_PER_UNIT,
            NOSE_Z-(pixel_x-NOSE_PIXEL)/PIXELS_PER_UNIT)

def side_point(pixel_x, pixel_y):
    return ((SIDE_NOSE_PIXEL-pixel_y)/PIXELS_PER_UNIT,
            NOSE_Z-(pixel_x-NOSE_PIXEL)/PIXELS_PER_UNIT)

FIN_CANT = math.tan(math.radians(26.87))
PLANFORM_NOTCH = [top_point(*p) for p in ((1910,740),(2022,713),(1970,641))]

# Retain the user-approved v92 descending roof plane. The opening's upper
# corners now use these same planform corners, separated only by the thin
# skin/lip section; do not fit the aperture and roof as unrelated outlines.
INLET_ROOF_PLANE = (-.3857314916618768, -.13553303934069527, 1.2212125423723192)
INLET_ROOF_LIP = .008
INLET_LIP_SETBACK = .002
