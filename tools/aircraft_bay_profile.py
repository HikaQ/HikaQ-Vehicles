"""Game outline in the belly UV chart (transverse x, noseward z).

The tooth count and depth are visual choices, not measured airframe data.
The cut, its two moving halves and the paint must agree at every corner.
"""
HALF_WIDTH = .80
REAR, FRONT = -2.0, 2.33
TEETH = 4  # per short edge of one door
DEPTH = .078
STEP = HALF_WIDTH / (2 * TEETH)
REVISION = 'flush-serrated-bay-v148'


def setback(x):
    phase = abs(x) / STEP % 2
    return DEPTH * min(phase, 2 - phase)


def perimeter():
    xs = [i*STEP for i in range(-2*TEETH, 2*TEETH+1)]
    return ([(x, REAR+setback(x)) for x in xs] +
            [(x, FRONT-setback(x)) for x in reversed(xs)])
