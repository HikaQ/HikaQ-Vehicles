"""Exterior control-surface seams and clearance in authored game coordinates.

These are visual model clearances, not measured aircraft mechanisms.
"""
import math


def finish_tail_root(body):
    """Remove the loft's small overshoot into the moving root's outer skin.

    Keep a monotonic cross-section, rather than clamping vertices together.
    Only the fixed aft flank changes; hinge, tail outline and nose stay exact.
    """
    from aircraft_layout import TAIL_ROOT_X, transition
    changed=0;maximum=0.
    for v in body.data.vertices:
        x,z=abs(v.co.x),-v.co.y
        if x<=1.74 or z>=-5.15:continue
        weight=transition((-z-5.15)/.15)*transition((x-1.74)/.06)
        radius=.009
        # Smooth upper bound: strictly increasing below TAIL_ROOT_X.
        t=(TAIL_ROOT_X-x)/radius
        target=TAIL_ROOT_X-radius*(max(t,0)+math.log1p(math.exp(-abs(t))))
        delta=weight*(target-x)
        v.co.x=math.copysign(x+delta,v.co.x)
        if abs(delta)>1e-7:changed+=1;maximum=max(maximum,abs(delta))
    body.data.update()
    report={'changed_vertices':changed,'maximum_inward_shift':maximum}
    print('TAIL ROOT CLEARANCE:',report,flush=True)
    return report


def panel_rim_normals(obj, skin_faces):
    """Separate thin cut-wall normals from the two aerodynamic skins."""
    import bmesh
    bm=bmesh.new();bm.from_mesh(obj.data)
    for edge in bm.edges:
        if len(edge.link_faces)==2:
            a,b=edge.link_faces
            if (a.index<skin_faces)!=(b.index<skin_faces):edge.smooth=False
            elif a.index>=skin_faces and edge.calc_face_angle(0)>math.radians(40):edge.smooth=False
    bm.to_mesh(obj.data);bm.free();obj.data.update()


def split_wing_fairing(obj, side, hinge, gap=.060):
    """Split the external fairing at the actual swept aileron hinge.

    The forward half remains on the fixed wing; the aft half follows the panel.
    Closed cut faces and a swept clearance gap prevent two thin shells crossing.
    """
    import bpy,bmesh
    from mathutils import Vector
    # Blender coordinates: X span, Y aft, Z up. Positive normal points forward.
    pivot=Vector((hinge[0],-hinge[2],hinge[1]))
    axis=Vector((hinge[3],-hinge[5],hinge[4]))
    normal=Vector((axis.y,-axis.x,0)).normalized()
    if normal.y>0:normal=-normal
    # The authoring grid closes each top strip and both tips individually.
    base=bmesh.new();base.from_mesh(obj.data)
    # Cut actual triangles; clipping a long twisted quad can produce an
    # ambiguous polygon diagonal when the exporter triangulates it later.
    bmesh.ops.triangulate(base,faces=list(base.faces))
    assert all(e.is_manifold for e in base.edges),'Fairing must be closed before splitting'
    bmesh.ops.recalc_face_normals(base,faces=list(base.faces))
    result=[]
    for moving in (False,True):
        bm=base.copy()
        cut=pivot+normal*(-gap/2 if moving else gap/2)
        bmesh.ops.bisect_plane(bm,geom=list(bm.verts)+list(bm.edges)+list(bm.faces),
            dist=1e-7,plane_co=cut,plane_no=normal,
            clear_outer=moving,clear_inner=not moving)
        boundary=[e for e in bm.edges if len(e.link_faces)==1]
        faces=bmesh.ops.holes_fill(bm,edges=boundary,sides=0)['faces']
        # The cut loop includes collinear samples from the longitudinal roof.
        # A centre fan keeps every shared segment and avoids zero-area ears.
        for f in faces:
            ring=list(f.verts);center=bm.verts.new(sum((v.co for v in ring),Vector())/len(ring))
            bm.faces.remove(f)
            for a,b in zip(ring,ring[1:]+ring[:1]):
                cap=bm.faces.new((a,b,center));cap.smooth=False
        bmesh.ops.recalc_face_normals(bm,faces=list(bm.faces))
        for e in bm.edges:
            if len(e.link_faces)==2 and e.calc_face_angle(0)>math.radians(40):e.smooth=False
        bmesh.ops.triangulate(bm,faces=list(bm.faces))
        if moving:
            suffix=obj.name.rsplit('_',1)[-1]
            me=bpy.data.meshes.new('aileron_'+side+'_fairing_'+suffix)
            target=bpy.data.objects.new(me.name,me);bpy.context.collection.objects.link(target)
            for mat in obj.data.materials:me.materials.append(mat)
        else:target=obj
        bm.to_mesh(target.data);bm.free();target.data.update()
        result.append(target)
    base.free()
    return result[1]
