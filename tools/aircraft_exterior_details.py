"""Close-up wheel and bay finishes; original game approximation from exterior photos.

Keep wheel centres, rolling radii and the existing motion envelopes. Small tyre
grooves and hub recesses are visual details, not claimed factory measurements.
"""
import math


def lathe(mesh, name, center, profile, material, segments=48):
    """Closed annular X-axis section, with a deliberate UV seam per ring."""
    cx,cy,cz=center;vertices=[]
    for x,r in profile:
        vertices.extend((cx+x,cy+r*math.cos(i*math.tau/segments),cz+r*math.sin(i*math.tau/segments)) for i in range(segments))
    count=len(profile)
    faces=[(j*segments+i,j*segments+(i+1)%segments,((j+1)%count)*segments+(i+1)%segments,((j+1)%count)*segments+i)
           for j in range(count) for i in range(segments)]
    obj=mesh(name,vertices,faces,material,True)
    for face in obj.data.polygons:
        ring=face.index//segments;angle=face.index%segments
        for li in face.loop_indices:
            index=obj.data.loops[li].vertex_index;j,i=divmod(index,segments)
            u=(angle+(1 if i==(angle+1)%segments else 0))/segments
            v=j/(count-1) if ring<count-1 else .5
            obj.data.uv_layers.active.data[li].uv=(u,v)
    return obj


def build_wheel(mesh,tube,nose,side=1):
    name='nose' if nose else ('port' if side>0 else 'starboard')
    center=(0,-1.89,5.25) if nose else (side*1.37,-1.79,-1.21)
    radius=.30 if nose else .40; half=.13 if nose else .14
    # Rounded shoulders and three quiet circumferential grooves. The radius
    # at the tread lands stays identical to the physics and rolling animator.
    section=[(-.91,.60),(-1,.66),(-.99,.78),(-.91,.89),(-.75,.965),(-.55,1),
             (-.36,1),(-.30,.988),(-.24,1),(-.06,1),(0,.988),(.06,1),
             (.24,1),(.30,.988),(.36,1),(.55,1),(.75,.965),(.91,.89),
             (.99,.78),(1,.66),(.91,.60)]
    lathe(mesh,'gear_'+name+'_wheel',center,[(x*half,r*radius) for x,r in section],'tire')
    # Recessed dish, retaining flange, bearing boss and open axle bore.
    # Fork inner faces sit at X=±.134; the front hub and cap must remain inside
    # that opening while the wheel rotates independently of the fork.
    depth=.128 if nose else .15; hub=.18 if nose else .24
    face=[(1,1),(1.015,.94),(1.015,.82),(.88,.75),(.88,.32),(1.015,.28),(1.015,.20),(.84,.18)]
    profile=[(-x*depth,r*hub) for x,r in reversed(face)]+[(x*depth,r*hub) for x,r in face]
    lathe(mesh,'gear_'+name+'_hub',center,profile,'wheel_paint',48)
    for s in (-1,1):
        count=6 if nose else 8;bolt_radius=.12 if nose else .165
        for i in range(count):
            t=i*math.tau/count; cy=center[1]+bolt_radius*math.cos(t);cz=center[2]+bolt_radius*math.sin(t)
            a=center[0]+s*depth*.89;b=center[0]+s*depth*.96
            tube(f'gear_{name}_hub_bolt_{s}_{i}',(a,cy,cz),(b,cy,cz),.011 if nose else .013,'wheel_metal',6)
        # The centre cover is kept inside the old hub envelope, clear of fork.
        a=center[0]+s*depth*.92;b=center[0]+s*depth*1.025
        tube(f'gear_{name}_hub_cap_{s}',(a,center[1],center[2]),(b,center[1],center[2]),hub*.19,'wheel_metal',24)


def _bake_door_thickness(obj, modifier):
    """Retain the shared outer-skin normals when adding the inward liner.

    Solidify recomputes normals along its new rim, even when the original
    sheet has custom normals matching the fuselage. Keep those face-corner
    fans, use their reverse on the liner, and give the thin cut walls their
    own normals. Geometry, UVs and the inward offset remain unchanged.
    """
    import bpy
    me=obj.data
    vertex_count=len(me.vertices)
    positions=[v.co.copy() for v in me.vertices]
    faces=[tuple(p.vertices) for p in me.polygons]
    normals=[{me.loops[li].vertex_index:me.corner_normals[li].vector.copy()
              for li in p.loop_indices} for p in me.polygons]
    face_count=len(faces)
    bpy.context.view_layer.objects.active=obj
    bpy.ops.object.modifier_apply(modifier=modifier.name)
    me=obj.data
    assert len(me.vertices)==2*vertex_count, 'Unexpected door thickness topology'
    assert all((me.vertices[i].co-p).length<1e-8 for i,p in enumerate(positions)), 'Outer door surface moved'
    result=[None]*len(me.loops)
    for p in me.polygons:
        if p.index<2*face_count:
            source=p.index%face_count
            assert set(v%vertex_count for v in p.vertices)==set(faces[source]), 'Door face correspondence lost'
            outward=p.index<face_count
            for li in p.loop_indices:
                n=normals[source][me.loops[li].vertex_index%vertex_count]
                result[li]=tuple(n if outward else -n)
        else:
            # The narrow thickness wall must not round the surrounding skin.
            p.use_smooth=False
            for li in p.loop_indices:result[li]=tuple(p.normal)
    me.normals_split_custom_set(result)
    me.update()
    print('BAY SKIN NORMALS:',obj.name,face_count,'outer faces preserved',flush=True)


def finish_bays(parts,materials):
    """Texture existing cavity walls and add an inward-only door thickness.

    No cables, equipment or guessed internal mechanism intrude into the swept
    wheel volume. The original exterior cover surface remains the outer skin.
    """
    for obj in parts:
        if obj.name.startswith('wheelwell_'):
            obj.data.materials[0]=materials['bay_liner']
        elif obj.name.startswith('bay_cover_'):
            obj.data.materials.append(materials['bay_liner'])
            solid=obj.modifiers.new('Door inner skin','SOLIDIFY')
            # The nose fork already passes close to the opened doors. Keep
            # that liner thinner than the main doors, within the swept gap.
            solid.thickness=.0015 if '_nose_' in obj.name else .008;solid.offset=-1
            solid.material_offset=1;solid.material_offset_rim=1
            solid.use_even_offset=True
        else:continue
        # Local panel chart, so details do not inherit the 19 m fuselage UV.
        bounds=[(min(v.co[a] for v in obj.data.vertices),max(v.co[a] for v in obj.data.vertices)) for a in range(3)]
        for face in obj.data.polygons:
            axis=max(range(3),key=lambda a:abs(face.normal[a]))
            axes=[a for a in range(3) if a!=axis]
            for li in face.loop_indices:
                p=obj.data.vertices[obj.data.loops[li].vertex_index].co
                obj.data.uv_layers.active.data[li].uv=tuple(.03+.94*(p[a]-bounds[a][0])/max(bounds[a][1]-bounds[a][0],.001) for a in axes)
        if obj.name.startswith('bay_cover_'):
            _bake_door_thickness(obj,solid)
