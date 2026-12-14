"""Small authored lamp fixtures at the existing airframe mounting points.

Lens facets and housings are game details, not a claimed reconstruction of
undocumented internal optical hardware. Coordinates: +Z forward, +Y up.
"""
import math
import numpy as np


LENS_MATERIALS = ('landing_light', 'red', 'green', 'landing_light_off', 'red_off', 'green_off')


def _band(d, center, width):
    return np.exp(-np.square((d-center)/width))


def _blend(rgb, mask, target):
    rgb += np.asarray(mask)[..., None]*(np.asarray(target)-rgb)


def lens_albedo(name):
    """Matching lit and unlit maps for the original lens UVs, in sRGB."""
    if name not in LENS_MATERIALS:
        raise ValueError(name)
    lit = not name.endswith('_off')
    size = 256 if name.startswith('landing') else 128
    y, x = (np.mgrid[:size,:size].astype(np.float32)+.5)*(2/size)-1
    r, a = np.hypot(x,y), np.arctan2(y,x)
    # Both off states retain a shaded reflector, a dark seal, and the
    # broken highlight along the top of the glass.
    edge = _band(r, .937, .019)
    if name.startswith('landing'):
        facet = np.cos(20*a+.9*r)
        cup = (.35 + .18*np.cos(2*a-.57) - .084*y
               + .092*facet + .082*_band(facet,.69,.16))
        cup *= .63 + .37*_band(r,.635,.174)
        cup += .24*_band(r,.77,.031) + .15*_band(r,.438,.028)
        cup -= .13*_band(r,.84,.025) + .18*_band(r,.36,.048)
        rgb = cup[...,None]*np.array([.86,.967,1.075])
        _blend(rgb, np.clip((.352-r)*50,0,1), [.07,.10,.135])
        rgb += (_band(r,.285,.019)*.37 + _band(r,.10,.14)*.26)[...,None]
        if lit:
            # Leave visible contrast around the centre even at full light.
            rgb = rgb*.78 + np.array([.18,.155,.123])
            rgb += (_band(r,.43,.235)*.36 + _band(r,.23,.126)*.37)[...,None]*np.array([1.,.871,.612])
            _blend(rgb, np.clip((.343-r)*17,0,1), [1.,.985,.91])
        _blend(rgb, np.clip((r-.86)*24,0,1), [.106,.127,.153])
        rgb += (edge*(.29+.13*np.sin(a+.69)))[...,None]
        reflection = _band(x+.27,0,.382)*_band(y-.59+.31*x*x,0,.061)
        reflection += .58*_band(r,.81,.019)*_band(x-.342,0,.225)*(y<0)
        _blend(rgb, .67*reflection, [.88,.94,.997])
    else:
        red = name.startswith('red')
        # Fluting converges softly at the ends of the coloured capsule.
        ribs = np.cos(10*math.pi*(y+.087*x*x))
        glaze = (.50+.26*_band(r,.06,.60)+.086*y+.048*ribs)
        color = np.array([1.,.079,.044] if red else [.050,.947,.348])
        rgb = color * (glaze*(1.18 if lit else .605))[...,None]
        rgb += np.array([.038,.034,.039])
        if lit:
            core = np.exp(-((x/.45)**2+(y/.465)**2))
            rgb += core[...,None]*np.array([.61,.364,.216] if red else [.33,.54,.30])
        _blend(rgb, np.clip((r-.86)*12,0,1), color*.171+.031)
        rgb += (edge*.175)[...,None]*color
        _blend(rgb, .76*_band(x+.205,0,.126)*_band(y-.23,0,.35), [.97,.99,1.])
        _blend(rgb, .38*_band(r,.745,.052)*_band(x-.43,0,.256), [.71,.855,.93])
    out = np.ones((size,size,4),dtype=np.float32)
    out[:,:,:3] = np.clip(rgb,0,1)
    return out


def pavement_mask():
    """Soft overlapping pools in a single clamped decal. V=0 in-game is near."""
    t,x = np.mgrid[:512,:256].astype(np.float32)
    t = 1-(t+.5)/512
    x = (x+.5)/128-1
    width = .155+.44*t
    lobes = .5*(_band(x,.093+.066*t,width)+_band(x,-.093-.066*t,width))
    direct = lobes*_band(t,.242,.261)
    skirt = _band(x,0,.485)*_band(t,.40,.322)
    alpha = direct*.92 + .34*skirt
    def smooth(z):
        v = np.clip(z,0,1)
        return v*v*(3-2*v)
    alpha *= smooth(t/.163)*smooth((1-t)/.263)*smooth((1-np.abs(x))/.29)
    # UVs can extend beyond the footprint on edge tiles.
    alpha[[0,-1],:] = 0
    alpha[:,[0,-1]] = 0
    out = np.ones((*x.shape,4),dtype=np.float32)
    out[:,:,3] = np.clip(alpha,0,1)
    return out


def landing_lamps(mesh, tube):
    for s in (-1, 1):
        name='gear_nose_light_'+str(s)
        x=s*.10; y=-1.22
        tube(name+'_housing',(x,y,5.160),(x,y,5.195),.062,'dark',24,r2=.062)
        # A separate annular bezel surrounds a shallow convex lens.
        vs=[]; n=24
        for r,z in ((.062,5.195),(.062,5.205),(.0535,5.205),(.0535,5.195)):
            vs.extend((x+r*math.cos(j*math.tau/n),y+r*math.sin(j*math.tau/n),z) for j in range(n))
        fs=[(i*n+j,i*n+(j+1)%n,((i+1)%4)*n+(j+1)%n,((i+1)%4)*n+j) for i in range(4) for j in range(n)]
        mesh(name+'_bezel',vs,fs,'wheel_metal',True)
        vs=[(x,y,5.209)]
        for r,z in ((.023,5.208),(.042,5.207),(.0535,5.204)):
            vs.extend((x+r*math.cos(j*math.tau/n),y+r*math.sin(j*math.tau/n),z) for j in range(n))
        fs=[(0,1+j,1+(j+1)%n) for j in range(n)]
        fs.extend((1+i*n+j,1+(i+1)*n+j,1+(i+1)*n+(j+1)%n,1+i*n+(j+1)%n) for i in range(2) for j in range(n))
        lens=mesh(name+'_lens',vs,fs,'landing_light',True)
        for loop in lens.data.loops:
            p=lens.data.vertices[loop.vertex_index].co
            lens.data.uv_layers.active.data[loop.index].uv=((p.x-x)/.107+.5,(p.z-y)/.107+.5)


def navigation_lamp(mesh,box,s,side,y):
    x=s*5.94;z=-3.43
    box('nav_'+side+'_base',(x,y+.008,z),(.105,.020,.166),'edge',.008)
    # The low rounded lens replaces the previously bare glowing cuboid.
    n=16;vs=[(x,y+.044,z)]
    for angle in (math.pi/6,math.pi/3,math.pi/2):
        vs.extend((x+.043*math.sin(angle)*math.cos(j*math.tau/n),
                   y+.018+.026*math.cos(angle),
                   z+.071*math.sin(angle)*math.sin(j*math.tau/n)) for j in range(n))
    fs=[(0,1+j,1+(j+1)%n) for j in range(n)]
    fs.extend((1+i*n+j,1+i*n+(j+1)%n,1+(i+1)*n+(j+1)%n,1+(i+1)*n+j) for i in range(2) for j in range(n))
    fs.append(tuple(reversed(range(1+2*n,1+3*n))))
    obj=mesh('nav_'+side+'_lens',vs,fs,'red' if s==1 else 'green',True)
    for loop in obj.data.loops:
        p=obj.data.vertices[loop.vertex_index].co
        obj.data.uv_layers.active.data[loop.index].uv=((p.x-x)/.086+.5,(-p.y-z)/.142+.5)
