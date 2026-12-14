"""Original articulated pilot controls. Coordinates shared with runtime via JSON."""
import json, math
from pathlib import Path
from mathutils import Vector

def build_cockpit_rig(mesh,box,tube,ellipsoid):
    data=json.loads((Path(__file__).resolve().parent.parent/'src/main/resources/assets/j35a/models/entity/j35a_cockpit.json').read_text())
    def v(key):return Vector(data[key])
    def arm(side):
        shoulder=v('shoulder_'+side);wrist=v('wrist_'+side)
        axis=wrist-shoulder;length=axis.length;axis.normalize()
        pole=v('elbow_pole');pole=(pole-axis*pole.dot(axis)).normalized()
        u,l=data['upper_arm'],data['forearm'];along=(u*u-l*l+length*length)/(2*length)
        elbow=shoulder+axis*along+pole*math.sqrt(u*u-along*along)
        tube('pilot_upper_'+side,shoulder,elbow,.055,'suit',12)
        ellipsoid('pilot_upper_'+side+'_shoulder',shoulder,(.061,.061,.061),'suit')
        tube('pilot_forearm_'+side,elbow,wrist,.045,'suit',12)
        ellipsoid('pilot_forearm_'+side+'_elbow',elbow,(.055,.055,.055),'suit')
        grip=v(('throttle' if side=='port' else 'stick')+'_grip')
        ellipsoid('pilot_hand_'+side+'_palm',wrist+Vector((0,.006,.028)),(.047,.043,.052),'rubber')
        for i in range(3):
            box('pilot_hand_'+side+'_finger_'+str(i),tuple(grip+Vector((0,-.024+i*.021,-.003))),(.087,.018,.04),'rubber',.006)
        ellipsoid('pilot_hand_'+side+'_thumb',grip+Vector((.04 if side=='port' else -.04,.025,-.025)),(.018,.035,.028),'rubber')
    pivot=v('stick_pivot');grip=v('stick_grip')
    box('console_stick_base',pivot,(.14,.035,.15),'dark',.008)
    tube('cockpit_stick_shaft',pivot,grip-Vector((0,.055,0)),.018,'metal',12)
    box('cockpit_stick_grip',grip,(.048,.13,.065),'dark',.015)
    box('cockpit_stick_thumb_switch',grip+Vector((0,.073,0)),(.035,.018,.028),'edge',.006)
    box('cockpit_stick_trigger',grip+Vector((0,.025,.043)),(.026,.039,.017),'edge',.005)
    pivot=v('throttle_pivot');grip=v('throttle_grip')
    # The guides mount directly on the console. A separate raised plate would
    # intersect the underside of a wide vanilla sleeve near the travel limits.
    for s in (-1,1):box('console_throttle_guide_'+str(s),pivot+Vector((s*.06,.015,0)),(.012,.015,.29),'metal',.003)
    tube('cockpit_throttle_lever',pivot,grip,.017,'metal',10)
    box('cockpit_throttle_handle',grip,(.125,.055,.09),'dark',.013)
    box('cockpit_throttle_switch',grip+Vector((.04,.031,0)),(.025,.015,.035),'edge',.004)
    for side in ('port','starboard'):arm(side)
