"""Original J-35A game asset. Run in Blender --background --python this_file.

All geometry is authored here from public photographic proportions. No third-party
aircraft meshes are used. Model coordinates: +Z nose, +Y up, +X port; units metres.
The .blend is editable; OBJ objects preserve the mechanical part names.
"""
import bpy, bmesh, math, json, os, sys
from pathlib import Path
from mathutils import Vector, Matrix, Quaternion
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
OUT = Path(os.environ.get('J35A_ASSET_OUT', ROOT / 'src/main/resources/assets/j35a'))
SRC = Path(os.environ.get('J35A_SOURCE_OUT', ROOT / 'assets-source'))
PREVIEW = Path(os.environ.get('J35A_PREVIEW_OUT', ROOT / 'artifacts/model'))
for p in (OUT/'models/entity', OUT/'textures/entity', SRC, PREVIEW): p.mkdir(parents=True, exist_ok=True)
bpy.ops.object.select_all(action='SELECT')
bpy.ops.object.delete(use_global=False)
MATS = {}
PARTS = []

def pt(p): return (p[0], -p[2], p[1])
sys.path.insert(0,str(Path(__file__).parent))
from aircraft_materials import build_materials
from aircraft_livery import PAINT_REVISION
from aircraft_tail import build_tail, CONTROL_HINGES
from aircraft_layout import VARIANT, WING, AILERON, AILERON_CHORD, wing_point, wing_z, wing_trailing_z, aileron_hinge, aft_z
from aircraft_aft import details as aft_details, nozzle as build_nozzle
from aircraft_reference import ENGINE_CENTER_X, ENGINE_RADIUS_SCALE, COCKPIT_DROP, COCKPIT_WIDTH_SCALE, PILOT_EYE, CANOPY_HINGE, FIN_UV_BOUNDS
from aircraft_surfaces import BODY_STATIONS, CANOPY_STATIONS, BODY, CANOPY, surface, outer_width, canopy_sill, canopy_height, windscreen_join, body_mesh, BAY_HINGES
from aircraft_canopy import glazing_height, glazing_width, rear_join, triangulate_glazing, fit_canopy_aperture
from aircraft_refinement import shade_closed_bays
from aircraft_normals import shade_skin_transitions
from aircraft_facets import mark_facet_edges, shade_facets
from aircraft_gear import build_brace, build_torque
from aircraft_exterior_details import build_wheel, finish_bays
from aircraft_bay_seams import finish_bay_seams
from aircraft_lights import landing_lamps, navigation_lamp
MATS = build_materials(OUT)

def mesh(name, vs, fs, mat='skin', smooth=False, weld=False, face_regions=None):
    d=bpy.data.meshes.new(name); d.from_pydata([pt(v) for v in vs],[],fs); d.update()
    if face_regions is not None:
        assert len(face_regions)==len(d.polygons)
        region=d.attributes.new('skin_region','INT','FACE')
        region.data.foreach_set('value',face_regions)
    bm=bmesh.new(); bm.from_mesh(d)
    if weld: bmesh.ops.remove_doubles(bm,verts=bm.verts,dist=.00001)
    bmesh.ops.delete(bm,geom=[v for v in bm.verts if not v.link_faces],context='VERTS')
    bmesh.ops.recalc_face_normals(bm,faces=bm.faces)
    if name.startswith('bay_cover_'):
        # These are open underside sheets; a local winding solve alone cannot
        # determine which side faces out after the shared facet cuts.
        bm.normal_update()
        if sum(f.normal.z*f.calc_area() for f in bm.faces)>0:
            bmesh.ops.reverse_faces(bm,faces=list(bm.faces))
    if name=='fuselage_blended':
        # The forward chine has distinct upper/lower tangents. Keep the
        # existing rounded shading on the wing and aft-body leading edges.
        for e in bm.edges:
            if len(e.link_faces)==2 and all(-v.co.y>=3.91 and abs(abs(v.co.x)-outer_width(-v.co.y))<.00001 for v in e.verts):
                e.smooth=False
        region_layer=bm.faces.layers.int.get('skin_region')
        if region_layer:
            for e in bm.edges:
                if any(f[region_layer] in (3,5) for f in e.link_faces):e.smooth=False
                # Terminal caps have their own normal fan. Sharing the wide
                # cap's normal with the thin rear skin produces a pinched dent.
                if len({f[region_layer]==7 for f in e.link_faces})>1:e.smooth=False
                # At the front end of the strake cut, the narrow edge ribbon
                # and two clipped corner facets turn away from the cheek.
                # Their paint region is shared, but their smooth normal fan
                # must not be: it would pull the adjoining cheek normal upward
                # and spread a small rim turn into a large triangular highlight.
                center=(e.verts[0].co+e.verts[1].co)*.5
                if (len(e.link_faces)==2
                        and all(f[region_layer] in (1,4) for f in e.link_faces)
                        and 3.95 < -center.y < 4.40 and abs(center.x)<1.0 and center.z>.20
                        and e.calc_face_angle()>math.radians(40)):
                    e.smooth=False
        mark_facet_edges(bm)
    elif name.startswith('bay_cover_'):
        mark_facet_edges(bm)
    bm.to_mesh(d); bm.free()
    o=bpy.data.objects.new(name,d); bpy.context.collection.objects.link(o); o.data.materials.append(MATS[mat]); PARTS.append(o)
    for f in d.polygons: f.use_smooth=smooth
    uv=d.uv_layers.new(name='UVMap')
    for f in d.polygons:
        for li in f.loop_indices:
            p=d.vertices[d.loops[li].vertex_index].co
            uv.data[li].uv=((p.x+7)/14,(-p.y+9.5)/19)
    return o

def box(name,c,size,mat='skin',bevel=0):
    x,y,z=c; a,b,d=[s/2 for s in size]
    vs=[(x+i*a,y+j*b,z+k*d) for i,j,k in [(-1,-1,-1),(1,-1,-1),(1,1,-1),(-1,1,-1),(-1,-1,1),(1,-1,1),(1,1,1),(-1,1,1)]]
    o=mesh(name,vs,[(0,3,2,1),(4,5,6,7),(0,1,5,4),(3,7,6,2),(1,2,6,5),(0,4,7,3)],mat)
    if bevel:
        mod=o.modifiers.new('Edge radii','BEVEL'); mod.width=min(bevel,min(size)*.45); mod.segments=2
    return o

def tube(name,a,b,r,mat='metal',segments=16,r2=None,caps=True):
    a=Vector(a); b=Vector(b); axis=(b-a).normalized(); v=axis.cross(Vector((0,1,0)))
    if v.length<.01: v=axis.cross(Vector((1,0,0)))
    v.normalize(); w=axis.cross(v); vs=[]
    end_radius=r if r2 is None else r2
    edge_width=2*min(r,end_radius)*math.sin(math.pi/segments)
    length=(b-a).length
    rows=max(1,math.ceil(length/(edge_width*4))) if length>edge_width*8 else 1
    for row in range(rows+1):
        t=row/rows;p=a+(b-a)*t;rr=r+(end_radius-r)*t
        vs += [tuple(p+rr*(v*math.cos(j*2*math.pi/segments)+w*math.sin(j*2*math.pi/segments))) for j in range(segments)]
    fs=[(row*segments+i,row*segments+(i+1)%segments,(row+1)*segments+(i+1)%segments,(row+1)*segments+i) for row in range(rows) for i in range(segments)]
    if caps: fs += [tuple(reversed(range(segments))),tuple(range(rows*segments,(rows+1)*segments))]
    o=mesh(name,vs,fs,mat,True)
    if caps:
        for face in o.data.polygons[-2:]: face.use_smooth=False
    if 'wheel' in name:
        bevel=o.modifiers.new('Tyre sidewall radii','BEVEL'); bevel.width=.035; bevel.segments=3
    return o

def line(name,points,r=.008,mat='panel'):
    for i in range(len(points)-1): tube(name+'_'+str(i),points[i],points[i+1],r,mat,6)

def profile_samples(stations,sub):
    values=np.array(stations,dtype=float); axis=-values[:,0]; delta=np.diff(values[:,1:],axis=0)/np.diff(axis)[:,None]
    slopes=np.zeros_like(values[:,1:]); slopes[0]=delta[0]; slopes[-1]=delta[-1]
    for j in range(1,len(stations)-1):
        same=delta[j-1]*delta[j]>0
        slopes[j,same]=2/(1/delta[j-1,same]+1/delta[j,same])
    dense=[]
    for j in range(len(stations)-1):
        h=axis[j+1]-axis[j]
        for i in range(sub):
            t=i/sub; a=values[j,1:]; b=values[j+1,1:]
            v=(2*t**3-3*t*t+1)*a+(t**3-2*t*t+t)*h*slopes[j]+(-2*t**3+3*t*t)*b+(t**3-t*t)*h*slopes[j+1]
            dense.append([values[j,0]*(1-t)+values[j+1,0]*t,*v])
    return dense+[list(values[-1])]

def loft(name,stations,mat='skin',rings=48,sub=5,canopy_cut=False):
    # Stations are z, half-width, upper half-height, lower half-height, centre-y.
    dense=profile_samples(stations,sub); vs=[]
    for z,w,ht,hb,cy in dense:
        for j in range(rings):
            t=2*math.pi*j/rings; co=math.cos(t); si=math.sin(t)
            x=w*math.copysign(abs(co)**.88,co)
            y=cy+(ht if si>=0 else hb)*math.copysign(abs(si)**.83,si)
            if z<0 and si>0 and name=='fuselage': y+=.10*math.exp(-((abs(x)-.95)/.45)**2)*min(1,-z/3)
            vs.append((x,y,z))
    fs=[]
    for i in range(len(dense)-1):
        for j in range(rings):
            hole_width=float(np.interp(dense[i][0],[3.85,4.4,5.15,5.85,6.3,6.4],[.30,.49,.53,.45,.23,.12]))
            if canopy_cut and 3.95<dense[i][0]<6.4 and abs(vs[i*rings+j][0])<hole_width and vs[i*rings+j][1]>.38: continue
            fs.append((i*rings+j,i*rings+(j+1)%rings,(i+1)*rings+(j+1)%rings,(i+1)*rings+j))
    fs += [tuple(reversed(range(rings))),tuple(range((len(dense)-1)*rings,len(dense)*rings))]
    return mesh(name,vs,fs,mat,True)

AIRFRAME=body_mesh(mesh)
from aircraft_skin_junctions import finish_upper_junctions
junction_report=finish_upper_junctions(AIRFRAME)
from aircraft_exterior_refine import refine_aft_junctions
junction_report['aft_fit_v84']=refine_aft_junctions(AIRFRAME)
from aircraft_control_details import finish_tail_root, panel_rim_normals, split_wing_fairing
tail_root_report=finish_tail_root(AIRFRAME)
from aircraft_inlet_roof import finish_inlet_roof
junction_report['intake_roof_v92']=finish_inlet_roof(AIRFRAME)
from aircraft_inlet_join import finish_inlet_join
junction_report['intake_join_v93']=finish_inlet_join(AIRFRAME)
(SRC/'skin_junctions.json').write_text(json.dumps(junction_report,indent=2))
bpy.context.view_layer.update()

def body_y(x,z,upper=True):
    """Project attached details onto the actual rebuilt skin, including the inlet patch."""
    hit,p,normal,index=AIRFRAME.ray_cast(Vector((x,-z,5 if upper else -5)),
                                       Vector((0,0,-1 if upper else 1)))
    if not hit: raise ValueError(('No skin beneath detail',x,z,upper))
    return p.z

def wing(name,outline,thickness=.09,mat='skin'):
    # Slightly cambered upper surface, bevelled leading/trailing edges.
    n=len(outline); normal=Vector((0,0,0))
    for a,b in zip(outline,outline[1:]+outline[:1]): normal+=Vector(a).cross(Vector(b))
    normal.normalize()
    vs=[tuple(Vector(p)-normal*thickness/2) for p in outline]+[tuple(Vector(p)+normal*thickness/2) for p in outline]
    fs=[tuple(reversed(range(n))),tuple(range(n,n*2))]+[(i,(i+1)%n,(i+1)%n+n,i+n) for i in range(n)]
    o=mesh(name,vs,fs,mat); mod=o.modifiers.new('Airfoil edges','BEVEL'); mod.width=thickness*.35; mod.segments=2
    return o

build_tail(mesh)
aft_details(mesh,body_y)
for s,side in ((1,'port'),(-1,'starboard')):
    # Sample the same upper/lower surfaces as the fixed wing. The matching
    # opening is removed from its skin by aircraft_cutouts.subtract_prism.
    grid=[];nx=37;nt=13
    for upper in (True,False):
        for i in range(nx):
            x=AILERON[0][0]+(AILERON[1][0]-AILERON[0][0])*i/(nx-1)
            lead=wing_trailing_z(x)+AILERON_CHORD-.018
            trail=wing_trailing_z(x)
            for j in range(nt):
                z=lead+(trail-lead)*j/(nt-1)
                grid.append((s*x,surface(z,x,upper),z))
    count=nx*nt;faces=[]
    for level in (0,count):
        for i in range(nx-1):
            for j in range(nt-1):
                k=level+i*nt+j;faces.append((k,k+1,k+1+nt,k+nt))
    rim=list(range(nt))+[i*nt+nt-1 for i in range(1,nx)]+list(range(count-2,count-nt-1,-1))+[i*nt for i in range(nx-2,0,-1)]
    faces.extend((a,b,b+count,a+count) for a,b in zip(rim,rim[1:]+rim[:1]))
    panel=mesh('aileron_'+side,grid,faces,'skin',True)
    panel_rim_normals(panel,2*(nx-1)*(nt-1))
    ends=[]
    for x in (AILERON[0][0],AILERON[1][0]):
        z=wing_trailing_z(x)+AILERON_CHORD
        ends.append(np.array((s*x,(surface(z,x,True)+surface(z,x,False))/2,z)))
    axis=ends[1]-ends[0];axis/=np.linalg.norm(axis)
    CONTROL_HINGES['aileron_'+side]=[*ends[0],*axis,-.24]
    build_nozzle(mesh,tube,side,s)
    cx=s*ENGINE_CENTER_X
    for angle in [0,math.pi/2]:
        dx,dy=.63*ENGINE_RADIUS_SCALE*math.cos(angle),.63*ENGINE_RADIUS_SCALE*math.sin(angle)
        plume=mesh('afterburner_'+str(angle)+'_'+side,[(cx-dx,-dy,aft_z(-8.18)),(cx+dx,dy,aft_z(-8.18)),(cx+dx,dy,aft_z(-12.1)),(cx-dx,-dy,aft_z(-12.1))],[(0,1,2,3)],'fire')
        for li in range(4): plume.data.uv_layers.active.data[li].uv=[(0,0),(1,0),(1,1),(0,1)][plume.data.loops[li].vertex_index]
    # Leading edge seam and formation lighting.
    box('formation_'+side,(s*1.7,.20,-1.15),(.025,.055,.65),'marking')
    navigation_lamp(mesh,box,s,side,surface(-3.43,5.94,True))
    # Separate outer sleeve, sliding piston, fixed spindle, and rolling wheel.
    x=s*1.15; z=-1.35
    tube('gear_'+side+'_upper',(x,-.48,z),(x,-.98,z+.14),.085,'gear_paint')
    tube('gear_'+side+'_strut',(x,-.98,z+.14),(x,-1.43,z+.14),.085,'gear_paint')
    tube('gear_'+side+'_piston',(x,-1.24,z+.14),(x,-1.79,z+.14),.052,'metal')
    build_brace(tube,False,s)
    tube('gear_'+side+'_axle',(x-s*.04,-1.79,z+.14),(x+s*.29,-1.79,z+.14),.085)
    build_wheel(mesh,tube,False,s)
    line('gear_'+side+'_brake_line',[(x-s*.05,-.57,z+.06),(x-s*.09,-1.15,z+.10),(x-s*.05,-1.72,z+.14)],.014,'rubber')
    build_torque(tube,False,s)
    # Two visible elongated fairings beneath each wing trailing edge (ZOL 01/02).
    # External shapes only; no undocumented internal mechanism is represented.
    for index,cx in enumerate([3.05,4.65]):
        vs=[]; steps=12
        for z,w,depth in [(-1.70,.008,.008),(-2.05,.075,.08),(-2.43,.105,.14),(-2.76,.065,.09),(-3.02,.008,.008)]:
            # wing_z clamps outside the old wing's chord; three aft stations
            # used to collapse onto one section. Keep the original end points
            # and spread all five fairing sections along the final chord.
            fraction=(-z-1.70)/(3.02-1.70)
            front=wing_z(cx,-1.70)
            z=front+(wing_trailing_z(cx)-front)*fraction
            for j in range(steps+1):
                t=j*math.pi/steps
                x=s*cx+w*.75*math.cos(t)
                # Follow the same wing underside as the fixed skin / moving
                # panel. A constant fallback height made a visible wedge at
                # the joint, and could leave the rear fairing below the wing.
                fixed=z>wing_trailing_z(x)+AILERON_CHORD+.03
                top=body_y(x,z,False) if fixed else surface(z,abs(x),False)
                vs.append((x,top-.008-depth*.25*math.sin(t),z))
        # Split long ruled strips while retaining all five authored sections.
        authored=np.array(vs).reshape(5,steps+1,3);rows=[]
        for first,last in zip(authored,authored[1:]):
            count=max(1,math.ceil(np.max(np.linalg.norm(last-first,axis=1))/.045))
            rows.extend(first+(last-first)*(i/count) for i in range(count))
        rows.append(authored[-1]);vs=[tuple(p) for row in rows for p in row]
        fs=[(i*(steps+1)+j,i*(steps+1)+j+1,(i+1)*(steps+1)+j+1,(i+1)*(steps+1)+j) for i in range(len(rows)-1) for j in range(steps)]
        # Close each top strip separately. One giant cap over the bent rails
        # can triangulate across the curved tip and create a four-face edge.
        fs.extend((i*(steps+1),(i+1)*(steps+1),(i+1)*(steps+1)+steps,i*(steps+1)+steps)
                  for i in range(len(rows)-1))
        fs.extend([tuple(range(steps+1)),tuple(range((len(rows)-1)*(steps+1),len(rows)*(steps+1)))])
        fairing=mesh('wing_fairing_'+side+'_'+str(index),vs,fs,'skin_plain',True)
        PARTS.append(split_wing_fairing(fairing,side,CONTROL_HINGES['aileron_'+side]))

# Single nose wheel: land-based J-35A.
tube('gear_nose_strut',(0,-.4,4.80),(0,-1.40,5.159375),.065,'gear_paint')
build_brace(tube,True,1)
tube('gear_nose_piston',(0,-1.22,5.15),(0,-1.83,5.25),.044)
build_torque(tube,True,1)
tube('gear_nose_axle_bridge',(-.16,-1.66,5.25),(.16,-1.66,5.25),.028,'gear_paint',12)
for s in (-1,1):
    tube('gear_nose_axle_fork_'+str(s),(s*.16,-1.66,5.25),(s*.16,-1.89,5.25),.026,'gear_paint',12)
build_wheel(mesh,tube,True)
landing_lamps(mesh,tube)

# Front and rear glass meet on the internal bow and tilt forward as a unit.
# The front frame is forward at its crown, aft at the sill, unlike a vertical hoop.
nr=40
for name,aft in [('windscreen_glass',False),('canopy_glass',True)]:
    vs=[]; fs=[]; steps=34 if aft else 20
    for i in range(steps+1):
        u=i/steps
        for j in range(nr+1):
            t=math.pi*j/nr; split=windscreen_join(t)
            z=split*(1-u)+rear_join(t)*u if aft else 6.64*(1-u)+split*u
            x=glazing_width(z)*math.cos(t)
            vs.append((x,glazing_height(z,x),z))
    for i in range(steps):
        for j in range(nr):
            fs.append((i*(nr+1)+j,i*(nr+1)+j+1,(i+1)*(nr+1)+j+1,(i+1)*(nr+1)+j))
    glazing=mesh(name,vs,triangulate_glazing(vs,fs),'glass',True,weld=True)
    for li in range(len(glazing.data.loops)):
        p=glazing.data.vertices[glazing.data.loops[li].vertex_index].co
        z=-p.y;width=glazing_width(z)
        theta=math.acos(max(-1.,min(1.,p.x/width))) if width>1e-8 else math.pi*.5
        glazing.data.uv_layers.active.data[li].uv=(theta/math.pi,(z-3.86)/2.78)
# The continuous frame and rubber seals are built with the final cockpit fittings below.
# Cockpit shell, ejection seat, harness, side consoles, large display and HUD combiner.
box('cockpit_floor',(0,.22,4.475),(1.1,.12,1.65),'dark')
# The old full-length flat slab occupied the forward wheel-bay volume.
# Rise under the instrument/windscreen support, keeping the pilot footwell.
# Taper the forward support under the lower glass rail; keep its underside
# height and the rear footwell fixed to retain wheel-bay and pilot clearance.
mesh('cockpit_floor_forward',[(x,y,z) for z,lo,hi,w in [(5.30,.16,.28,.55),(6.25,.86,.90,.44)]
                             for x,y in [(-w,lo),(w,lo),(w,hi),(-w,hi)]],
     [(0,3,2,1),(4,5,6,7),(0,1,5,4),(3,7,6,2),(1,2,6,5),(0,4,7,3)],'dark')
for s in [-1,1]:
    box('console_'+str(s),(s*.46,.65,4.9),(.21,.30,1.0),'dark',.035)
    for n in (4,5,6): box('console_button_'+str(s)+'_'+str(n),(s*.46,.815,4.52+n*.115),(.07,.018,.055),'edge',.008)
coaming=mesh('instrument_coaming',[(-.55,.97,5.35),(.55,.97,5.35),(.41,.97,5.73),(-.41,.97,5.73),
    (-.55,1.11,5.35),(.55,1.11,5.35),(.41,1.11,5.73),(-.41,1.11,5.73)],
    [(0,3,2,1),(4,5,6,7),(0,1,5,4),(3,7,6,2),(1,2,6,5),(0,4,7,3)],'dark')
bevel=coaming.modifiers.new('Coaming edge radii','BEVEL'); bevel.width=.025; bevel.segments=2
box('instrument_bezel',(0,.94,5.31),(1.10,.42,.075),'edge',.025)
box('instrument_screen',(0,.94,5.265),(1.04,.34,.012),'display',.008)
for s in [-1,1]:
    for j in range(4): box('display_softkey_'+str(s)+'_'+str(j),(s*.542,.82+j*.078,5.25),(.026,.025,.014),'rubber',.004)
    # Sit the three caps in the eyebrow below, outside the combiner supports.
    for j in range(3): box('display_status_'+str(s)+'_'+str(j),(s*(.438-j*.056),1.138,5.495),(.033,.011,.018),'metal',.003)
for s in [-1,1]:
    tube('hud_support_'+str(s),(s*.27,1.05,5.48),(s*.27,1.32,5.55),.014,'dark',8)
mesh('hud_combiner',[(-.29,1.13,5.34),(.29,1.13,5.34),(.29,1.43,5.54),(-.29,1.43,5.54)],[(0,1,2,3)],'hud_glass')
# Faceted external chin housing, fitted to the visible side-view location.
# Its interior and the equipment behind the window are not reconstructed.
pod_top=[(x,body_y(x,z,False)+.012,z) for x,z in [(-.15,7.18),(.15,7.18),(.19,6.73),(-.19,6.73)]]
pod_bottom=[(-.12,body_y(0,7.10,False)-.055,7.10),(.12,body_y(0,7.10,False)-.055,7.10),(.14,body_y(0,6.83,False)-.10,6.83),(-.14,body_y(0,6.83,False)-.10,6.83)]
mesh('optical_housing',pod_top+pod_bottom,[(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)],'skin_plain')
mesh('optical_window',pod_bottom,[(0,3,2,1)],'glass')
wing('dorsal_aerial',[(0,surface(-2.7,0)+.006,-2.7),(0,surface(-3.0,0)+.18,-3.0),(0,surface(-3.4,0)+.006,-3.4)],.035,'skin')

# Low-visibility airshow markings, authored as geometry (not copied from photographs).
def text_mesh(name,text,origin,right,up,size,mat='marking'):
    curve=bpy.data.curves.new(name,'FONT'); curve.body=text; curve.size=size; curve.align_x='CENTER'; curve.align_y='CENTER'
    curve.resolution_u=4; curve.extrude=0
    o=bpy.data.objects.new(name,curve); bpy.context.collection.objects.link(o)
    r=Vector(pt(right)); u=Vector(pt(up)); n=r.cross(u).normalized()
    o.matrix_world=Matrix((r,u,n)).transposed().to_4x4(); o.location=pt(origin)
    bpy.context.view_layer.objects.active=o; o.select_set(True); bpy.ops.object.convert(target='MESH'); o.select_set(False)
    o.data.materials.append(MATS[mat]); PARTS.append(o)
    return o
def star_bars(name,origin,right,up,size):
    c=Vector(origin); r=Vector(right).normalized(); u=Vector(up).normalized()
    points=[]
    for i in range(10):
        angle=math.pi/2+i*math.pi/5; rad=size*(.5 if i%2==0 else .205)
        points.append(tuple(c+r*math.cos(angle)*rad+u*math.sin(angle)*rad))
    line(name,points+[points[0]],.014,'marking')
    for s in [-1,1]:
        ps=[(-.45,.095),(-.88,.095),(-.88,-.095),(-.45,-.095)]
        line(name+'_bar'+str(s),[tuple(c+r*(x*s*size)+u*(y*size)) for x,y in ps],.014,'marking')
# The 2024 reference carries its number on the fins. Raised nose numbers and
# untraced rows of dorsal vents are intentionally absent from the corrected skin.

# Seated pilot for exterior shots. The local first-person camera hides only this group.
def ellipsoid(name,c,r,mat):
    vs=[]; fs=[]; rings=12; sides=24
    for j in range(rings+1):
        a=math.pi*j/rings
        for i in range(sides):
            b=2*math.pi*i/sides
            vs.append((c[0]+r[0]*math.sin(a)*math.cos(b),c[1]+r[1]*math.cos(a),c[2]+r[2]*math.sin(a)*math.sin(b)))
    for j in range(rings):
        for i in range(sides): fs.append((j*sides+i,j*sides+(i+1)%sides,(j+1)*sides+(i+1)%sides,(j+1)*sides+i))
    return mesh(name,vs,fs,mat,True,weld=True)
ellipsoid('pilot_torso',(0,.87,4.55),(.26,.35,.16),'suit')
ellipsoid('pilot_helmet',(0,1.22,4.61),(.18,.20,.22),'helmet')
ellipsoid('pilot_visor',(0,1.24,4.805),(.165,.085,.035),'visor')
ellipsoid('pilot_mask',(0,1.15,4.80),(.10,.09,.075),'dark')
for s in [-1,1]:
    tube('pilot_leg_'+str(s),(s*.13,.54,4.65),(s*.20,.36,5.22),.10,'suit',12)
    line('pilot_harness_'+str(s),[(s*.16,1.09,4.71),(s*.11,.66,4.72)],.028,'edge')

# Move cockpit hardware with the calibrated glazing before exporting geometry.
for o in PARTS:
    if o.name.startswith(('cockpit_','seat_','harness_','console_','instrument_','display_','hud_','stick','pilot_')):
        drop=.35 if o.name.startswith('hud_') else COCKPIT_DROP
        for v in o.data.vertices:
            v.co.x*=COCKPIT_WIDTH_SCALE
            v.co.z-=drop

# The articulated rig uses final model coordinates, shared with the Java animator.
from aircraft_cockpit import build_cockpit_rig
build_cockpit_rig(mesh,box,tube,ellipsoid)
from aircraft_cockpit_details import build_cockpit_details,fit_pilot_seat,build_closeup_trim
build_cockpit_details(mesh,box,tube)
build_closeup_trim(mesh,box)
(SRC/'pilot_seat.json').write_text(json.dumps(fit_pilot_seat(PARTS),indent=2))

# Distinct top, side and fin UV projections. Painted markings replace raised intersecting geometry.
for o in PARTS:
    if o.type!='MESH' or not o.data.uv_layers: continue
    body=o.name.startswith(('fuselage','engine_fairing','dsi','intake_fairing','dorsal_spine'))
    if body and o.data.materials[0].name=='skin':
        o.data.materials.append(MATS['skin_side'])
        o.data.materials.append(MATS['radome'])
        o.data.materials.append(MATS['skin_belly'])
        o.data.materials.append(MATS['dark'])
        o.data.materials.append(MATS['skin_plain'])
    horizontal=o.name.startswith(('aileron_','tailplane_')) and '_fairing_' not in o.name
    if horizontal:o.data.materials.append(MATS['skin_belly'])
    fin=o.name.startswith(('fin_','rudder_'))
    if fin:
        o.data.materials.append(MATS['fin_reverse'])
        o.data.materials.append(MATS['fin_inner'])
    for face in o.data.polygons:
        # Material/UV regions are authored with the skin topology. Switching
        # projection per face normal cut panel lines into jagged islands.
        if body and 'skin_region' in o.data.attributes:
            region=o.data.attributes['skin_region'].data[face.index].value
            face.material_index={0:0,1:1,2:3,3:4,4:5,5:5,7:3}[region]
            if region in (3,5):face.use_smooth=False
        if horizontal and face.normal.z<-.25:face.material_index=len(o.data.materials)-1
        if o.name=='fuselage_blended' and -face.center.y>6.95: face.material_index=2
        if fin:
            side=-1 if 'starboard' in o.name else 1
            face.material_index=(1 if side>0 else 0) if face.normal.x*side>.5 else 2
        mat=o.data.materials[face.material_index].name
        for li in face.loop_indices:
            p=o.matrix_world@o.data.vertices[o.data.loops[li].vertex_index].co
            if mat in ['skin','skin_belly']: uv=((p.x+7)/14,(-p.y+9.5)/19)
            elif mat=='skin_side': uv=((-p.y+9.5)/19,(p.z+1.8)/3.8)
            elif mat.startswith('fin'):
                u0,v0,u1,v1=FIN_UV_BOUNDS
                uv=((-p.y-u0)/(u1-u0),(p.z-v0)/(v1-v0))
            else: continue
            o.data.uv_layers.active.data[li].uv=uv

# Export evaluated meshes and matching material textures. Normals and UVs are explicit.
bpy.context.view_layer.objects.active=AIRFRAME
normal_modifier=AIRFRAME.modifiers.new('Area and angle weighted skin normals','WEIGHTED_NORMAL')
normal_modifier.mode='CORNER_ANGLE'
normal_modifier.keep_sharp=True
bpy.ops.object.modifier_apply(modifier=normal_modifier.name)
from aircraft_surfaces import INLET_CORNERS
from aircraft_reference import PLANFORM_NOTCH
shade_skin_transitions(AIRFRAME,INLET_CORNERS,PLANFORM_NOTCH)
shade_closed_bays(AIRFRAME,[part for part in PARTS if part.name.startswith('bay_cover_')])
shade_facets(AIRFRAME)
for part in PARTS:
    if part.name.startswith('bay_cover_'):shade_facets(part)
from aircraft_mesh_cleanup import cleanup_aircraft
cleanup_report=cleanup_aircraft(PARTS)
finish_bays(PARTS,MATS)
(SRC/'bay_seams.json').write_text(json.dumps(finish_bay_seams(PARTS,MATS,OUT),indent=2),encoding='utf-8')
# Bay liners are viewed from their cavity, not from the cockpit above the roof.
# Generic mesh cleanup orients shells outward; flip these intentionally inward.
import bmesh
for part in PARTS:
    if part.name.startswith('wheelwell_'):
        bm=bmesh.new();bm.from_mesh(part.data)
        bmesh.ops.reverse_faces(bm,faces=list(bm.faces))
        bm.to_mesh(part.data);bm.free();part.data.update()
(SRC/'topology_cleanup.json').write_text(json.dumps(cleanup_report,indent=2))
canopy_fit=fit_canopy_aperture(AIRFRAME)
from aircraft_inlet_roof import shade_inlet_roof
junction_report['intake_roof_v92']['normal_guard']=shade_inlet_roof(AIRFRAME)
# Topology cleanup and the final rail fit re-encode custom normals. Restore
# each authored facet at the end so very small triangles stay uniformly lit.
shade_facets(AIRFRAME)
(SRC/'skin_junctions.json').write_text(json.dumps(junction_report,indent=2))
(SRC/'canopy_fit.json').write_text(json.dumps(canopy_fit,indent=2))
from aircraft_inlet_walls import finish_broad_inlets
inlet_walls=finish_broad_inlets(AIRFRAME,mesh,PARTS)
(SRC/'inlet_rebuild.json').write_text(json.dumps(inlet_walls,indent=2))
from aircraft_cowl_junctions import finish_cowl_junctions
(SRC/'cowl_junction.json').write_text(json.dumps(finish_cowl_junctions(AIRFRAME),indent=2))
from aircraft_aft_skin import finish_aft_skin
(SRC/'aft_skin.json').write_text(json.dumps(finish_aft_skin(AIRFRAME),indent=2))
from aircraft_inlet_finish import finish_inlet_skin
inlet_finish=finish_inlet_skin(AIRFRAME,[o for o in PARTS if o.name.startswith('intake_rim_')])
(SRC/'inlet_finish.json').write_text(json.dumps(inlet_finish,indent=2))
from aircraft_tail_finish import finish_tail, finish_upper_rim
tail_finish=finish_tail(PARTS,CONTROL_HINGES)
(SRC/'tail_finish.json').write_text(json.dumps(tail_finish,indent=2))
from aircraft_fin_fit import finish_fins
fin_fit=finish_fins(PARTS,CONTROL_HINGES)
(SRC/'fin_fit.json').write_text(json.dumps(fin_fit,indent=2))
upper_rim = finish_upper_rim(AIRFRAME)
(SRC/'upper_rim.json').write_text(json.dumps(upper_rim,indent=2))
from aircraft_gear_finish import finish_gear, REVISION as GEAR_FINISH_REVISION
finish_gear(PARTS,MATS)
from aircraft_instruments import build_instruments, INSTRUMENT_REVISION
build_instruments(mesh)
from aircraft_cockpit_finish import finish_trim
bpy.context.view_layer.update()
finish_trim(PARTS,MATS)
from aircraft_cockpit_depth import build_cabin, REVISION as CABIN_REVISION
build_cabin(mesh)
from aircraft_surface_finish import finish_exterior, match_bay_shading
from aircraft_highlights import finish_highlights, REVISION as SURFACE_FINISH_REVISION
finish_exterior(AIRFRAME, mesh, CONTROL_HINGES)
match_bay_shading(AIRFRAME, PARTS)
finish_highlights(AIRFRAME)
from aircraft_cockpit_details import build_canopy_lining
build_canopy_lining(mesh,tube)
from aircraft_weapons import split_belly
from aircraft_bay_profile import REVISION as WEAPON_BAY_REVISION
split_belly(AIRFRAME,PARTS)
bpy.context.view_layer.update()
dg=bpy.context.evaluated_depsgraph_get(); vi=1
objpath=OUT/'models/entity/j35a_airframe.obj'
with objpath.open('w',encoding='utf-8') as f:
    f.write('# Original J-35A, generated by tools/build_aircraft.py\nmtllib j35a_airframe.mtl\n')
    for o in PARTS:
        e=o.evaluated_get(dg); me=e.to_mesh(); me.calc_loop_triangles(); uv=me.uv_layers.active
        group='airframe'
        for prefix in ['gear_nose','gear_port','gear_starboard','aileron_port','aileron_starboard','tailplane_port','tailplane_starboard','rudder_port','rudder_starboard']:
            if o.name.startswith(prefix): group=prefix
        if o.name.startswith(('gear_brace_','gear_torque_')): group=o.name
        for side in ('port','starboard','nose'):
            if any(o.name.startswith('gear_'+side+'_'+piece) for piece in ('wheel','hub')):
                group='gear_wheel_'+side
            elif o.name.startswith('gear_'+side+'_axle'):group='gear_axle_'+side
            elif o.name.startswith('gear_'+side+'_piston'):group='gear_lower_'+side
        for side in ('port','starboard'):
            if o.name.startswith(('nozzle_'+side+'_','nozzle_trailing_lip_'+side+'_','nozzle_overlap_'+side+'_')) or o.name in ('exhaust_inner_'+side,'exhaust_liner_'+side,'exhaust_depth_'+side):
                group='engine_nozzle_'+side
        if o.name.startswith('canopy'): group='canopy'
        if o.name.startswith('windscreen'): group='windscreen'
        if o.name.startswith('weapon_'): group=o.name
        if o.name.startswith('harness_worn'): group='harness_worn'
        if o.name.startswith('harness_stowed'): group='harness_stowed'
        if o.name in BAY_HINGES: group=o.name
        if o.name.startswith('pilot'): group='pilot'
        if o.name.startswith('wheelwell_'):group='wheelwell'
        if o.name.startswith('pilot_leg_'):group='pilot_legs'
        for prefix in ['cockpit_stick','cockpit_throttle']+[f'pilot_{piece}_{side}' for side in ('port','starboard') for piece in ('upper','forearm','hand')]:
            if o.name.startswith(prefix):group=prefix
        if o.name.startswith('afterburner'): group='afterburner_port' if o.name.endswith('port') and not o.name.endswith('starboard') else 'afterburner_starboard'
        f.write('\ng '+group+'\n'); active_material=None
        normalmat=e.matrix_world.to_3x3().inverted().transposed()
        # Emit independent corner vertices to preserve intentional hard and smooth edges.
        for tr in me.loop_triangles:
            mat=o.data.materials[tr.material_index].name
            if mat!=active_material: f.write('usemtl '+mat+'\n'); active_material=mat
            for li in tr.loops:
                p=e.matrix_world@me.vertices[me.loops[li].vertex_index].co
                n=(normalmat@me.corner_normals[li].vector).normalized()
                u=uv.data[li].uv if uv else (.5,.5)
                f.write(f'v {p.x:.6f} {p.z:.6f} {-p.y:.6f}\nvt {u[0]:.6f} {u[1]:.6f}\nvn {n.x:.6f} {n.z:.6f} {-n.y:.6f}\n')
            f.write(f'f {vi}/{vi}/{vi} {vi+1}/{vi+1}/{vi+1} {vi+2}/{vi+2}/{vi+2}\n'); vi+=3
        e.to_mesh_clear()
with (OUT/'models/entity/j35a_airframe.mtl').open('w',encoding='utf-8') as f:
    for name,m in MATS.items():
        f.write(f'newmtl {name}\nKd 1 1 1\nd 1\nmap_Kd j35a:entity/{name}\n\n')
(OUT/'models/entity/j35a_airframe.json').write_text(json.dumps({'scale_all':1,'bay_hinges':BAY_HINGES,'control_hinges':CONTROL_HINGES,
    'nozzle_morph':{'center_x':ENGINE_CENTER_X,'root_z':aft_z(-7.12),'tip_z':aft_z(-8.30)},
    'effect_anchors':{'wingtip_port':(6.02,.025,-3.60),'wingtip_starboard':(-6.02,.025,-3.60),
                      'nav_port':(5.94,surface(-3.43,5.94,True)+.050,-3.43),
                      'nav_starboard':(-5.94,surface(-3.43,5.94,True)+.050,-3.43),
                      'exhaust_port':(ENGINE_CENTER_X,0,aft_z(-8.30)),
                      'exhaust_starboard':(-ENGINE_CENTER_X,0,aft_z(-8.30))}},indent=2),encoding='utf-8')
(SRC/'model_manifest.json').write_text(json.dumps({'revision':'whole-topology-v44','gear_revision':'longitudinal-linkage-v53','gear_finish_revision':GEAR_FINISH_REVISION,'mechanical_revision':'rolling-steering-suspension-nozzles-v54','cockpit_revision':'articulated-hotas-v55','cockpit_detail_revision':INSTRUMENT_REVISION,'cabin_finish_revision':CABIN_REVISION,'surface_finish_revision':SURFACE_FINISH_REVISION,'pilot_pose_revision':'fixed-neck-seat-clearance-v70','exterior_detail_revision':'wheel-bay-nozzle-v60','nozzle_revision':'longitudinal-petal-crown-v83','glazing_revision':'forward-hinged-complete-canopy-v146','forebody_revision':'photo-guided-cheek-volume-v83','inlet_revision':'continuous-bottom-inboard-corner-v96','cowl_revision':'fixed-rim-local-fairing-v97','inlet_finish_revision':inlet_finish['revision'],'tail_finish_revision':tail_finish['revision'],'fin_fit_revision':fin_fit['revision'],'upper_rim_revision':upper_rim['revision'],'aft_skin_revision':'fixed-outline-wing-aft-fairing-v98','aft_exterior_revision':'seated-petal-root-wing-saddle-v84','control_seam_revision':'rim-sample-tessellation-v85','nozzle_visual_fit':{'petals_per_engine':24,'tooth_depth':.11,'exact_airframe_count_verified':False},'lights_revision':'lamp-fixtures-v61','paint_revision':PAINT_REVISION,'weapon_bay_revision':WEAPON_BAY_REVISION,'junction_revision':'forebody-rail-collar-v65','control_detail_revision':'moving-fairing-root-clearance-v66','bay_skin_revision':'preserved-door-corner-normals-v67','bay_seam_revision':'moving-door-perimeters-v68','reference':'j35-3view.png','layout':VARIANT,'wing_outline':WING,'units':'model units','axes':'+Z forward, +Y up, +X port','triangles':(vi-1)//3,'parts':len(PARTS),'pilot_eye':PILOT_EYE,'canopy_hinge':CANOPY_HINGE,'gear_ground':-2.19},indent=2),encoding='utf-8')

# Preview scene is kept separate from exported game parts.
for o in PARTS:
    if o.name.startswith('afterburner'): o.hide_render=True
    if o.name in BAY_HINGES:
        h=BAY_HINGES[o.name]; p=Vector(pt(h[:3])); axis=Vector(pt(h[3:6]))
        o.matrix_world=Matrix.Translation(p)@Quaternion(axis,h[6]).to_matrix().to_4x4()@Matrix.Translation(-p)
bpy.ops.mesh.primitive_plane_add(size=200,location=(0,0,-2.20))
ground=bpy.context.object; ground.name='Preview ground'; ground.data.materials.append(MATS['edge'])
world=bpy.context.scene.world; world.use_nodes=True
background=next(n for n in world.node_tree.nodes if n.type=='BACKGROUND')
background.inputs[0].default_value=(.12,.16,.21,1); background.inputs[1].default_value=.6
for name,loc,power,size in [('Key',(-10,-3,15),2400,10),('Fill',(8,-6,8),1700,9),('Rim',(2,10,12),2700,8)]:
    d=bpy.data.lights.new(name,'AREA'); d.energy=power; d.shape='DISK'; d.size=size
    o=bpy.data.objects.new(name,d); bpy.context.collection.objects.link(o); o.location=loc; o.rotation_euler=(Vector((0,0,0))-o.location).to_track_quat('-Z','Y').to_euler()
bpy.ops.object.camera_add(location=(15,-21,12)); cam=bpy.context.object; cam.name='Preview camera'; cam.data.type='ORTHO'; cam.data.ortho_scale=23
cam.rotation_euler=(Vector((0,0,.0))-cam.location).to_track_quat('-Z','Y').to_euler(); bpy.context.scene.camera=cam
scene=bpy.context.scene; scene.render.engine='CYCLES'; scene.cycles.samples=24
scene.render.resolution_x=1600; scene.render.resolution_y=1050; scene.render.resolution_percentage=100
scene.view_settings.view_transform='AgX'
bpy.ops.file.pack_all()
bpy.ops.wm.save_as_mainfile(filepath=str(SRC/'j35a.blend'))
for name,loc,scale in ([] if os.environ.get('J35A_SKIP_PREVIEW') else [('front-quarter',(15,-21,12),23),('top',(0,0,28),22),('side',(25,0,3),22),('rear-quarter',(-14,20,8),22)]):
    cam.location=loc; cam.data.ortho_scale=scale if name!='top' else 30
    cam.rotation_euler=(Vector((0,0,.1))-cam.location).to_track_quat('-Z','Y').to_euler()
    scene.render.filepath=str(PREVIEW/(name+'.png')); bpy.ops.render.render(write_still=True)
print('J35A ASSET:',len(PARTS),'parts,',(vi-1)//3,'triangles')
