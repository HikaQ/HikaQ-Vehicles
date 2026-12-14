"""Original game artwork for the rolling elements, supports and door liners.

All colours are authored in sRGB in the same orientation as Blender UVs.
No geometry, motion data or outer door UVs are edited by this pass.
"""
import math
import numpy as np


REVISION = 'gear-close-v106'
SIZES = {'tire': (1024, 512), 'wheel_paint': (1024, 512),
         'wheel_metal': (512, 256), 'gear_paint': (512, 512), 'bay_liner': (512, 768)}


def _disk(obj):
    # Two independent planar charts. The old lathe map compressed the whole
    # dish into one narrow strip and distorted circles along its radial edges.
    me = obj.data
    nose = '_nose_' in obj.name
    yz = np.array([(v.co.y, v.co.z) for v in me.vertices])
    yz -= (yz.max(axis=0) + yz.min(axis=0)) / 2
    yz *= .46 / np.linalg.norm(yz, axis=1).max()
    uv = me.uv_layers.active.data
    for loop in me.loops:
        y, z = yz[loop.vertex_index]
        uv[loop.index].uv = ((.25 if nose else .75) - .5*y, .5+z)


def _tube(obj, metal):
    """Unwrap the original tube() rings, including the seam and flat ends."""
    name, me = obj.name, obj.data
    bolt = '_hub_bolt_' in name
    cap = '_hub_cap_' in name
    cable = '_brake_line_' in name
    short = name.startswith(('gear_torque_', 'gear_brace_', 'gear_nose_axle_'))
    plain = short or name.endswith('_upper')
    sides = (6 if bolt or cable else 24 if cap else 10 if name.startswith('gear_torque_')
             else 12 if short else 16)
    rings, remainder = divmod(len(me.vertices), sides)
    assert not remainder and rings >= 2, name
    uv = me.uv_layers.active.data
    for face in me.polygons:
        indices = [divmod(me.loops[i].vertex_index, sides) for i in face.loop_indices]
        end = len({j for j, _ in indices}) == 1
        wrap = any(i == sides-1 for _, i in indices) and any(i == 0 for _, i in indices)
        for li, (j, i) in zip(face.loop_indices, indices):
            if end:
                a = i * math.tau / sides
                if metal:
                    radius = .289 if bolt else .445
                    uv[li].uv = (.25 + .5 * radius * math.cos(a), .5 + radius * math.sin(a))
                else:
                    uv[li].uv = ((.936 if cable else .67) + .007*math.cos(a),
                                 .025 + .005*math.sin(a))
            else:
                u = 1. if wrap and i == 0 else i/sides
                t = j / (rings-1)
                if metal:
                    # The short walls use the shaded end of the chrome strip.
                    if cap or bolt or name.endswith('_axle'):
                        t = .76 + .21*t
                    uv[li].uv = (.515 + .47*u, .02 + .96*t)
                elif cable:
                    uv[li].uv = (.89 + .096*u, .02 + .96*t)
                else:
                    uv[li].uv = (.515 + .34*u if plain else .015 + .47*u, .02 + .96*t)


def _liner(obj):
    # A single projection per inner skin prevents face-dependent axis swaps
    # on a curved door. Project across the slope instead of straight down.
    me = obj.data
    n = len(me.vertices)//2
    assert len(me.vertices) == 2*n and me.materials[1].name == 'bay_liner'
    slope = .69 if '_main_' in obj.name else 0.
    st = np.array([(abs(v.co.x) + slope*v.co.z, -v.co.y) for v in me.vertices[:n]])
    st = .03 + .94 * (st-st.min(axis=0)) / np.ptp(st, axis=0)
    # Even the narrow triangles near the curved edge must face the same
    # way in UV space. Also check the six-decimal precision used by OBJ.
    faces = [tuple(f.vertices) for f in me.polygons if f.material_index == 0]
    a, b, c = np.round(st[faces], 6).transpose(1, 0, 2)
    area = (b[:,0]-a[:,0])*(c[:,1]-a[:,1]) - (b[:,1]-a[:,1])*(c[:,0]-a[:,0])
    assert np.all(area > 0) or np.all(area < 0), obj.name
    uv = me.uv_layers.active.data
    for face in me.polygons:
        if face.material_index != 1:
            continue
        wall = any(i < n for i in face.vertices)
        for i, li in enumerate(face.loop_indices):
            if wall:
                uv[li].uv = ((.006,.006),(.021,.006),(.021,.021),(.006,.021))[i]
            else:
                uv[li].uv = st[me.loops[li].vertex_index-n]


def finish_gear(parts, materials):
    changed = []
    for obj in parts:
        name = obj.name
        if name.startswith('bay_cover_'):
            _liner(obj)
        elif not name.startswith('gear_'):
            continue
        elif name.endswith('_hub'):
            _disk(obj)
        elif '_brake_line_' in name:
            obj.data.materials[0] = materials['gear_paint']
            _tube(obj, False)
        elif obj.data.materials[0].name == 'gear_paint':
            _tube(obj, False)
        elif '_hub_bolt_' in name or '_hub_cap_' in name or name.endswith(('_piston', '_axle')):
            # Keep the generic, non-gear metal texture untouched.
            obj.data.materials[0] = materials['wheel_metal']
            _tube(obj, True)
        else:
            continue
        changed.append(name)
    return sorted(changed)


def _line(x, center, width):
    return np.exp(-np.square((x-center)/width))


def _edge(x, width):
    return np.clip(.5 + x/width, 0, 1)


def _box(x, y, w, h, radius=0.):
    a, b = np.abs(x)-w+radius, np.abs(y)-h+radius
    return np.hypot(np.maximum(a, 0), np.maximum(b, 0)) + np.minimum(np.maximum(a, b), 0) - radius


def _mix(rgb, mask, color):
    rgb += mask[..., None] * (np.asarray(color)-rgb)


def _tyre(u, v, noise):
    # Follow the existing lathe profile. Tread grooves are modelled, with
    # darker roots, worn lands and a fine moulded band on both shoulders.
    t = np.minimum(v, 1-v)
    tread = _edge(t-.218, .09)
    gray = .127 + .047*tread + .018*_line(t,.163,.044) - .042*_line(t,.013,.026)
    gray += .012*noise + .007*np.sin(2*math.pi*(v*107+.20*np.cos(6*math.pi*u)))*tread
    for center in (.35,.5,.65):
        d = np.abs(v-center)
        gray -= .104*_line(d,0,.021) + .04*_line(d,0,.010)
        gray += .016*_line(d,.032,.005)
    for center in (.040, .055, .139, .150, .187):
        gray += .035*_line(t,center,.0035) - .022*_line(t,center-.005,.003)
    ribs = np.cos(math.tau * (96*u + 3*t))
    gray += (.01 + .021*ribs) * _edge(t-.156,.005) * _edge(.182-t,.005)
    # Low-contrast mould marks with a single tiny balance dot, no branding.
    stamp = np.abs((u*4+.17) % 1-.5)
    gray += .030*_edge(.146-stamp,.012)*_edge(.015-np.abs(t-.094),.006)*(
        .22+.78*_edge(np.cos(2*math.pi*76*u),.4))
    rgb = gray[..., None] * np.array([.98, 1., 1.045])
    _mix(rgb, _edge(.013-np.hypot((u-.387)*2.15,t-.105),.003), [.62,.48,.235])
    return rgb


def _hub(u, v, noise):
    x, y = ((u*2)%1-.5)/.46, (v-.5)/.46
    r = np.hypot(x,y)
    n = np.where(u<.5, 6., 8.)
    a = np.arctan2(x,y)
    step = math.tau/n
    # Concentric rim and soft contact shade in the dish.
    tone = .727 + .008*noise - .10*_line(r,.745,.07) - .09*_line(r,.315,.062)
    for pos, width, delta in ((.19,.015,-.35),(.219,.011,.12),(.276,.009,.12),
                              (.307,.012,-.16),(.355,.007,-.08),(.74,.012,-.14),
                              (.812,.013,.14),(.843,.008,-.11),(.902,.019,.055),
                              (.937,.012,-.185),(.962,.013,.15),(.998,.015,-.32)):
        tone += delta*_line(r,pos,width)
    rgb = tone[...,None]*np.array([1.,1.015,.985])
    # Round painted recesses and washers coincide with the mesh's bolt phase.
    for phase, offset, radius in ((.5, .498, .095), (0., np.where(u<.5, 2/3, .6875), .070)):
        angle = (a+(phase+.5)*step)%step-step/2
        dy = r*np.cos(angle)-offset
        d = np.hypot(r*np.sin(angle),dy) / radius
        rgb -= (.23*_line(d,1.07,.32))[...,None]
        rgb += ((.19 + .09*dy/radius)*_line(d,1.13,.115))[...,None]
        if phase:
            _mix(rgb, _edge(.98-d,.09), [.105,.129,.143])
            rgb += (.14*_line(d,.81,.16)*np.clip(.4-dy/radius,0,1))[...,None]
        else:
            _mix(rgb, _edge(.98-d,.09), [.335,.362,.365])
    return rgb


def _metal(u,v,noise):
    r = np.hypot(2*u-.5, v-.5)/.445
    gray = .37 + .012*noise
    for pos,w,delta in ((.31,.033,-.17),(.4,.038,.21),(.56,.04,-.115),
                        (.68,.038,.21),(.727,.022,-.22),(.86,.027,.20),(.975,.034,-.17)):
        gray += delta*_line(r,pos,w)
    s,t = (u-.515)/.47, (v-.02)/.96
    stripes = .106*np.cos(math.tau*3*s)+.061*np.sin(math.tau*5*s)
    shine = .58+stripes+.21*np.maximum(0,np.cos(math.tau*4*s))**12
    shine -= .21*_line(t,.91,.1)+.12*_line(t,.04,.09)+.128*_line(t,.79,.014)
    # The small light bezels keep their existing neutral swatch at U=.5.
    shade = np.where(u<.474,gray,np.where(u>.51,shine,.326))
    return shade[...,None]*np.array([.93,1.,1.054])


def _supports(u,v,noise):
    s,t = np.where(u<.5, (u-.015)/.47, (u-.515)/.34), (v-.02)/.96
    long = u < .5
    a = math.tau*s
    form = .036*np.cos(2*a) + .03*np.sin(3*a) + .044*np.cos(a)**16
    gray = .733 + form + .006*noise
    edge = np.minimum(t,1-t)
    gray -= .212*_line(edge,.011,.044)
    band = np.where(long,.10,.078)
    gray -= .295*_line(edge,band,.013) + .117*_line(edge,band+.017,.02)
    gray += .138*_line(edge,band-.018,.008) + .084*_line(edge,band+.045,.009)
    gray -= .124*_line(edge,.038,.007)
    gray -= long*(.165*_line(t,.23,.009) + .178*_line(t,.73,.008))
    gray += long*(.076*_line(t,.245,.009) + .068*_line(t,.746,.008))
    rgb = gray[...,None]*np.array([.979,1.,1.016])
    # Neutral data plate and a small ochre tab. No text at unreadable sizes.
    dx = (s+.25)%.5-.25
    dist = _box(dx,t-.446,.090,.076,.010)
    _mix(rgb,long*_edge(-dist,.006),[.205,.238,.258])
    _mix(rgb,long*_line(dist,.006,.004),[.452,.484,.48])
    for j,width in enumerate([.067,.045,.062,.04]):
        d = _box(dx+.066-width,t-.411-j*.021,width,.0035)
        _mix(rgb,long*_edge(-d,.004),[.66,.693,.675])
    tab = _box(dx+.011,t-.559,.078,.016,.004)
    _mix(rgb,long*_edge(-tab,.005),[.786,.58,.225])
    # A narrow swatch for the previously solid-black lines on both legs.
    cable = .154 + .043*np.cos(math.tau*2*(u-.89)/.096) + .006*noise
    cable += .266*_edge(.019-np.abs(edge-.08),.009) - .047*_line(edge,.052,.009)
    rgb[u>.873] = cable[u>.873,None]*np.array([.959,1.,1.042])
    return rgb


def _bay(u,v,noise):
    # Inner door only. Recessed fields, a perimeter rail and fastener heads.
    x,y = (u-.03)/.94, (v-.03)/.94
    border = np.minimum(np.minimum(x,1-x)*.58,np.minimum(y,1-y))
    tone = .563 + .007*noise + .008*np.cos(46*y)
    tone -= .11*_line(border,.028,.013) + .14*_edge(.01-border,.012)
    tone += .067*_line(border,.045,.004)
    for center,half in ((.178,.114),(.50,.174),(.822,.114)):
        d = _box((x-.5)*.58,y-center,.224,half,.033)
        tone -= .102*_edge(-d,.02)+.176*_line(d,-.006,.008)
        tone += .094*_line(d,.006,.005)
        tone += .044*_line(d,-.024,.004)
    for xx in [.067,.933]:
        for yy in (.053,.18,.31,.50,.69,.82,.947):
            d = np.hypot(.58*(x-xx),y-yy)
            tone -= .22*_line(d,.005,.0025)
            tone += .119*_line(d,.008,.002)
    for yy in [.309,.691]:
        d = _box((x-.5)*.58,y-yy,.221,.007,.006)
        tone -= .149*_line(d,.001,.003)
        tone += .104*_edge(-d,.003)
    return tone[...,None]*np.array([.954,1.,.982])


def albedo(name):
    width, height = SIZES[name]
    v,u = np.mgrid[:height,:width].astype(np.float32)
    v = (v+.5)/height
    u = (u+.5)/width
    noise = np.random.default_rng(106).standard_normal((height,width),dtype=np.float32)
    out = np.ones((height,width,4), dtype=np.float32)
    paint = dict(tire=_tyre, wheel_paint=_hub, wheel_metal=_metal,
                 gear_paint=_supports, bay_liner=_bay)
    out[:,:,:3] = paint[name](u, v, noise)
    return np.clip(out,0,1)
