"""Original filming-seat and canopy trim, calibrated to the vanilla player rig.

Final model coordinates. These are game fittings, not claimed real J-35A hardware.
"""
import math
from mathutils import Vector
from aircraft_surfaces import CANOPY, windscreen_join
from aircraft_canopy import glazing_height as canopy_height, glazing_sill as canopy_sill, glazing_width, rear_join
from aircraft_reference import CANOPY_HINGE


def build_canopy_lining(mesh, tube):
    """Inner faces exposed when the whole canopy tilts up. Keep the glass outline."""
    def section(name, rows):
        n=len(rows[0])
        faces=[(i*n+j,i*n+(j+1)%n,(i+1)*n+(j+1)%n,(i+1)*n+j)
               for i in range(len(rows)-1) for j in range(n)]
        faces.extend([tuple(range(n)),tuple(range(len(rows)*n-1,(len(rows)-1)*n-1,-1))])
        mesh(name,[p for row in rows for p in row],faces,'edge')

    # Chamfered rails sit just inside the glazing. Span the join continuously
    # so the bow and the small locking tabs always have a solid lower edge.
    for side, suffix in [(1,'port'),(-1,'starboard')]:
        rows=[]
        for i in range(81):
            z=4.28+(6.56-4.28)*i/80
            w=glazing_width(z)
            h=canopy_sill(z)
            height=min(.046,.76*(canopy_height(z,w-.024)-h))
            rows.append([(side*(w-dx),h+dh,z) for dx,dh in (
                (.003,.001),(.024,height),(.039,height),(.045,height-.006),
                (.045,.005),(.040,.001))])
        section('canopy_lower_rail_'+suffix,rows)

    # Return the side rails up the inside of the painted rear frame.
    rows=[]
    for j in range(41):
        t=math.pi*j/40
        z=rear_join(t)
        x=glazing_width(z)*math.cos(t)
        y=canopy_height(z,x)
        outward=Vector((math.cos(t),math.sin(t),0))
        # At the side the frame runs aft and up, then levels at the crown.
        back=Vector((0,.60*math.cos(t)**2,-1)).normalized()
        rows.append([tuple(Vector((x,y,z))-outward*inset+back*depth)
                     for inset,depth in ((.006,.006),(.043,.006),(.052,.015),
                                         (.052,.044),(.011,.044))])
    section('canopy_aft_return',rows)

    # Short tapered foot inside the pointed nose, seated on a fixed pin.
    rows=[]
    for i in range(10):
        z=6.64-.014*i
        h=canopy_sill(z)
        w=max(.012,glazing_width(z)-.011)
        rows.append([(-w,h+.001,z),(-.67*w,h+.004+.002*i,z),
                     (.67*w,h+.004+.002*i,z),(w,h+.001,z)])
    section('windscreen_pivot_foot',rows)
    _,y,z=CANOPY_HINGE
    tube('cockpit_canopy_pin',(-.03,y,z),(.03,y,z),.009,'edge',12)


def fit_pilot_seat(parts):
    """Recline the upper seat to clear a head rotating about a fixed neck.

    Only seat-backed fittings follow this offset. Worn belts and controls retain
    their calibrated player contacts. Coordinates here are Blender X/-Z/Y.
    """
    changed={}
    for obj in parts:
        if not (obj.name in ('seat_shell','seat_back_pad') or obj.name.startswith(
                ('seat_headrest_','seat_back_piping_','seat_belt_anchor_','harness_stowed_shoulder_'))):
            continue
        offsets=[]
        for vertex in obj.data.vertices:
            t=max(0,min(1,(vertex.co.z-.58)/.23))
            offset=.11*t*t*(3-2*t)
            vertex.co.y+=offset
            offsets.append(offset)
        obj.data.update()
        changed[obj.name]={'max_rearward':max(offsets),'min_rearward':min(offsets)}
    return changed


def build_cockpit_details(mesh, box, tube):
    def sweep(name, points, width, depth, material, seed=(0, 0, 1)):
        """One continuous oval section; no capped cylinders at every bend."""
        points=[Vector(p) for p in points];vertices=[];faces=[];sides=8
        for i,p in enumerate(points):
            tangent=(points[min(i+1,len(points)-1)]-points[max(0,i-1)]).normalized()
            across=tangent.cross(Vector(seed))
            if across.length<.01:across=tangent.cross(Vector((1,0,0)))
            across.normalize();normal=tangent.cross(across).normalized()
            for j in range(sides):
                t=2*math.pi*j/sides
                vertices.append(tuple(p+across*(width*math.cos(t))+normal*(depth*math.sin(t))))
        for i in range(len(points)-1):
            for j in range(sides):faces.append((i*sides+j,i*sides+(j+1)%sides,(i+1)*sides+(j+1)%sides,(i+1)*sides+j))
        faces.extend([tuple(reversed(range(sides))),tuple(range((len(points)-1)*sides,len(points)*sides))])
        obj=mesh(name,vertices,faces,material,True)
        for f in obj.data.polygons[-2:]:f.use_smooth=False
        return obj

    def strap(name,points,width=.035):
        # Rectangular webbing with a visible edge, following a continuous centreline.
        points=[Vector(p) for p in points];vertices=[];faces=[]
        for i,p in enumerate(points):
            tangent=(points[min(i+1,len(points)-1)]-points[max(0,i-1)]).normalized()
            across=tangent.cross(Vector((0,0,1)))
            if across.length<.01:across=Vector((1,0,0))
            across.normalize();normal=across.cross(tangent).normalized()
            for a,b in [(-1,-1),(1,-1),(1,1),(-1,1)]:vertices.append(tuple(p+across*(a*width/2)+normal*(b*.003)))
        for i in range(len(points)-1):
            for j in range(4):faces.append((i*4+j,i*4+(j+1)%4,(i+1)*4+(j+1)%4,(i+1)*4+j))
        faces.extend([(3,2,1,0),tuple(range(len(vertices)-4,len(vertices)))])
        return mesh(name,vertices,faces,'webbing')

    # Separate shell, upholstery, lumbar pad and headrest. The upper fixtures
    # receive their shared recline in fit_pilot_seat, including seams/anchors.
    box('seat_shell',(0,.56,4.20),(.48,.91,.13),'edge',.032)
    box('seat_base',(0,.115,4.51),(.49,.13,.56),'dark',.023)
    box('seat_back_pad',(0,.565,4.265),(.30,.59,.07),'seat_fabric',.027)
    box('seat_lumbar_pad',(0,.355,4.353),(.355,.16,.055),'seat_fabric',.020)
    for s in (-1,1):
        box('seat_headrest_pad_'+str(s),(s*.085,.915,4.285),(.165,.22,.075),'seat_fabric',.025)
        box('seat_headrest_shell_'+str(s),(s*.18,.915,4.23),(.047,.23,.09),'edge',.012)
        box('seat_rail_'+str(s),(s*.242,.47,4.11),(.043,1.00,.065),'metal',.008)
        box('seat_rail_channel_'+str(s),(s*.242,.47,4.151),(.016,.89,.008),'dark',.003)
        box('seat_side_bolster_'+str(s),(s*.240,.205,4.58),(.035,.065,.35),'seat_fabric',.012)
        for y in (.17,.42,.72,.94):
            tube('seat_rail_bolt_'+str(s)+'_'+str(y),(s*.242,y,4.15),(s*.242,y,4.162),.012,'edge',8)
        # Upholstery seams are shallow, continuous piping, not raised large ribs.
        sweep('seat_back_piping_'+str(s),[(s*.123,.29,4.302),(s*.13,.38,4.303),(s*.13,.75,4.303),(s*.12,.83,4.300)],.0025,.0025,'stitch')

    # Cushion slopes down with the seated block legs. Its top stays below the
    # trousers instead of intersecting the thighs as the old horizontal box did.
    profiles=[(4.32,.245,.18),(4.38,.262,.211),(4.48,.254,.216),(4.65,.208,.216),(4.79,.170,.207),(4.84,.153,.180)]
    vertices=[];faces=[]
    for z,y,w in profiles:
        for x,dy in [(-w,-.044),(-w,-.014),(-w+.016,0),(w-.016,0),(w,-.014),(w,-.044),(w-.016,-.055),(-w+.016,-.055)]:
            vertices.append((x,y+dy,z))
    for i in range(len(profiles)-1):
        for j in range(8):faces.append((i*8+j,i*8+(j+1)%8,(i+1)*8+(j+1)%8,(i+1)*8+j))
    faces.extend([tuple(reversed(range(8))),tuple(range(len(vertices)-8,len(vertices)))])
    mesh('seat_cushion',vertices,faces,'seat_fabric',True)
    for s in (-1,1):
        sweep('seat_cushion_piping_'+str(s),[(s*(w-.018),y+.001,z) for z,y,w in profiles],.0024,.0024,'stitch')

    # Occupied and empty-seat belts are separate visual states. They use no
    # simulation, so replay seeking derives them directly from the pilot state.
    for s in (-1,1):
        strap('harness_worn_shoulder_'+str(s),[(s*.074,.68,4.605),(s*.070,.65,4.610),(s*.051,.53,4.621),(s*.025,.465,4.640)],.027)
        strap('harness_worn_lap_'+str(s),[(s*.183,.49,4.515),(s*.184,.49,4.605),(s*.11,.483,4.637),(s*.027,.465,4.640)],.030)
        box('harness_worn_adjuster_'+str(s),(s*.06,.585,4.623),(.036,.036,.010),'metal',.004)
        box('harness_worn_adjuster_slot_'+str(s),(s*.06,.585,4.630),(.022,.010,.004),'dark',.002)
        strap('harness_stowed_shoulder_'+str(s),[(s*.123,.80,4.31),(s*.128,.66,4.312),(s*.102,.48,4.313),(s*.17,.30,4.390),(s*.19,.24,4.51)])
        box('harness_stowed_tab_'+str(s),(s*.19,.238,4.535),(.044,.016,.057),'metal',.006)
        box('seat_belt_anchor_'+str(s),(s*.125,.80,4.295),(.07,.035,.026),'edge',.004)
    box('harness_worn_buckle',(0,.465,4.644),(.076,.058,.018),'edge',.009)
    tube('harness_worn_release',(0,.465,4.653),(0,.465,4.663),.020,'metal',12)
    box('harness_worn_release_mark',(0,.465,4.668),(.021,.005,.003),'marking',.001)

    # Preserve the calibrated glass. Sweep its existing perimeter once, then
    # add a narrow rubber seal and small latch fittings without bulging the skin.
    bow=[]
    for j in range(41):
        t=math.pi*j/40;z=windscreen_join(t);x=glazing_width(z)*math.cos(t)
        bow.append((x,canopy_height(z,x)+.006,z))
    sweep('windscreen_bow',bow,.013,.009,'edge')
    sweep('canopy_bow_seal',[(x,y-.003,z-.013) for x,y,z in bow],.008,.006,'rubber')
    for s,side in [(1,'port'),(-1,'starboard')]:
        for name,lo,hi in [('windscreen_sill',5.42,6.64),('canopy_frame',3.85,5.42)]:
            points=[];seals=[];rim=[]
            for i in range(43):
                # End the black trim at the glass/rear-frame joint.
                end=4.28 if name=='canopy_frame' else lo
                z=hi+(end-hi)*i/42
                inside=glazing_width(z);outside=float(CANOPY(z)[0]);y=canopy_sill(z)
                points.append((s*inside,y+.004,z))
                rim.extend([(s*inside,y+.002,z),(s*outside,y+.002,z)])
                z=hi+(lo-hi)*i/42
                seals.append((s*float(CANOPY(z)[0]),canopy_sill(z)-.005,z))
            faces=[(i*2,i*2+1,(i+1)*2+1,(i+1)*2) for i in range(42)]
            if s<0:faces=[tuple(reversed(f)) for f in faces]
            mesh(name+'_'+side,rim,faces,'skin_plain',True,weld=True)
            sweep(name+'_glass_seal_'+side,points,.004,.004,'rubber',seed=(0,1,0))
            sweep('cockpit_seal_'+name+'_'+side,seals,.009,.007,'rubber',seed=(0,1,0))
        for i,z in enumerate((4.37,4.93,5.25)):
            x=s*(float(CANOPY(z)[0])-.008);y=canopy_sill(z)
            box('cockpit_latch_base_'+side+str(i),(x,y-.022,z),(.033,.035,.070),'dark',.005)
            box('canopy_latch_tab_'+side+str(i),(x,y-.006,z),(.027,.017,.040),'metal',.003)
    # The aft frame follows the slanted glass termination in side projection.
    # Its skin-coloured surface closes back to the original aperture tip.
    points=[];vertices=[];faces=[];nr=40;steps=10
    for i in range(steps+1):
        u=i/steps
        for j in range(nr+1):
            t=math.pi*j/nr;join=rear_join(t);z=join*(1-u)+3.86*u
            x=float(CANOPY(z)[0])*math.cos(t)
            vertices.append((x,canopy_height(z,x),z))
            if i==0:points.append((x,canopy_height(z,x)+.001,z))
    for i in range(steps):
        for j in range(nr):faces.append((i*(nr+1)+j,i*(nr+1)+j+1,(i+1)*(nr+1)+j+1,(i+1)*(nr+1)+j))
    mesh('canopy_aft',vertices,faces,'skin',True)
    sweep('canopy_aft_seal',points,.005,.004,'rubber')

    # A satin face on the outside of the moving bow. Use the same transported
    # section as the bow so the highlight continues around both corners.
    face=[]
    for i,p in enumerate(bow):
        tangent=Vector(bow[min(i+1,40)])-Vector(bow[max(i-1,0)])
        outward=tangent.cross(Vector((0,0,1))).normalized()
        face.append(Vector(p)+outward*.0118)
    sweep('windscreen_bow_inlay',face,.0037,.0044,'metal')


def build_closeup_trim(mesh,box):
    """Game interior in final model coordinates. No movement of the glazing or the eye."""
    def strip(name,rings,material,smooth=False):
        n=len(rings[0])
        assert all(len(r)==n for r in rings)
        faces=[(i*n+j,i*n+(j+1)%n,(i+1)*n+(j+1)%n,(i+1)*n+j)
               for i in range(len(rings)-1) for j in range(n)]
        faces.extend([tuple(reversed(range(n))),tuple(range((len(rings)-1)*n,len(rings)*n))])
        return mesh(name,[v for r in rings for v in r],faces,material,smooth)

    # Carry the underside of the display into a continuous, chamfered dash.
    # The slightly wider last shoulder encloses the old footwell's upper corners.
    profile=[(5.32,.400,.708),(5.46,.377,.733),(5.665,.343,.784),
             (5.715,.338,.793),(5.76,.337,.785),(5.90,.339,.742),
             (6.08,.351,.687),(6.23,.357,.646),(6.26,.355,.638),
             (6.30,.344,.611),(6.35,.301,.566)]
    rings=[]
    for z,w,y in profile:
        rings.append([(x,h,z) for x,h in [(-w,.458),(-w,y-.038),(-w+.012,y-.015),
                      (-w+.035,y),(w-.035,y),(w-.012,y-.015),(w,y-.038),(w,.458)]])
    strip('instrument_dash_shell',rings,'dark')
    for side in (-1,1):
        suffix=str(side)
        # A thin seam and two flush, recessed-looking strips break up the
        # black ramp. The small insets follow the same slope as the surface.
        def band(x0,x1,z0,z1):
            return [[(side*x,.785-(z-5.76)*.307+dy,z) for x,dy in
                     [(x0,-.003),(x0,.002),(x1,.002),(x1,-.003)]] for z in (z0,z1)]
        strip('instrument_dash_bead_'+suffix,band(.275,.281,5.765,6.073),'edge')
        for i in range(5):
            z=5.825+.026*i
            strip('instrument_grille_'+suffix+'_'+str(i),band(.142,.244,z,z+.009),'seat_fabric')
        box('instrument_eyebrow_'+suffix,(side*.298,.830,5.495),(.147,.032,.063),'edge',.009)
        box('instrument_cap_inset_'+suffix,(side*.298,.844,5.495),(.129,.009,.037),'rubber',.003)
        box('hud_support_foot_'+suffix,(side*.2106,.83,5.51),(.050,.032,.092),'edge',.007)

        # Recess the trim into the fixed tub. It stays below the glass seal
        # throughout the moving panel's travel, including the open shot.
        rails=[]
        for i in range(61):
            z=4.285+i*(6.305-4.285)/60
            w=glazing_width(z);h=canopy_sill(z)
            rails.append([(side*(w-dx),h-dy,z) for dx,dy in
                          [(.004,.013),(.036,.013),(.044,.022),(.044,.058),(.004,.058)]])
        strip('cockpit_sill_liner_'+suffix,rails,'seat_fabric')
        for i,z in enumerate((4.37,4.93,5.25,5.42)):
            w=glazing_width(z);h=canopy_sill(z)
            box('cockpit_sill_foot_'+suffix+'_'+str(i),(side*(w-.024),h-.015,z),
                (.037,.021,.059 if i<3 else .080),'edge',.005)
            box('cockpit_sill_inset_'+suffix+'_'+str(i),(side*(w-.024),h-.005,z),
                (.016,.006,.031 if i<3 else .045),'metal',.002)
    build_softkey_rails(box)


def build_softkey_rails(box):
    """Bridge the gap from both original key columns to the sides of the bezel."""
    for side in (-1, 1):
        box('instrument_key_rail_'+str(side), (side*.422,.647,5.281),
            (.042,.318,.054), 'dark', .007)
