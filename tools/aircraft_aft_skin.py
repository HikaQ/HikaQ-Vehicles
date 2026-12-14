"""Fair the continuous wing-root/aft skin without moving design boundaries."""
import numpy as np
from aircraft_cowl_junctions import ease,finish_cowl_junctions


def local_weight(p):
    x=np.abs(p[:,0]);z=-p[:,1]
    weight=ease((x-.10)/.20)*ease((3.15-x)/.50)*ease((z+6.38)/.44)*ease((1.70-z)/.55)
    # Preserve the complete fixed socket beside the moving horizontal tail.
    socket=ease((x-1.52)/.14)*ease((-z-4.85)/.35)
    return weight*(1-socket)


def finish_aft_skin(body):
    import bpy,json
    from mathutils.bvhtree import BVHTree
    me=body.data;me.calc_loop_triangles()
    tree=BVHTree.FromPolygons([v.co[:] for v in me.vertices],[t.vertices[:] for t in me.loop_triangles],all_triangles=True)
    anchors=[];sources={}
    for o in bpy.data.objects:
        if o.type!='MESH' or o==body or o.name.startswith('Preview'):continue
        if not o.name.startswith(('fin_','wing_fairing_','tailplane_','bay_cover_','vent_')):continue
        n=0
        for v in o.data.vertices:
            # The saved preview opens the bay doors; their mesh coordinates
            # describe the closed seating perimeter used by the game.
            q=v.co if o.name.startswith('bay_cover_') else o.matrix_world@v.co
            if local_weight(np.array([q[:]]))[0]<1e-8:continue
            hit,normal,index,distance=tree.find_nearest(q)
            if distance<.04:anchors.append(hit[:]);n+=1
        if n:sources[o.name]=n
    # The two halves retain different clipped triangulations. Limit the
    # geometric fit while integrating the shading across the full patch.
    report=finish_cowl_junctions(body,weight_fn=local_weight,protected_points=anchors,displacement_scale=.60,
        revision='fixed-outline-wing-aft-fairing-v98',property_name='aft_skin_v98')
    report.update(attachment_seating_points=len(anchors),protected_attachments=sources,
        control_socket_fixed=True,forebody_and_intakes_fixed=True)
    body['aft_skin_v98']=json.dumps(report)
    return report
