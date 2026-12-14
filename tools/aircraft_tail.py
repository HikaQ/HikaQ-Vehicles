"""Original visual tail sections fitted to the supplied three-view drawing."""
import math
import numpy as np
from aircraft_layout import TAIL_ROOT_X, TAIL_ROOT_Y, TAIL_ROOT_FRONT, TAIL_ROOT_BACK, TAIL_PIVOT_Z
from aircraft_reference import FIN_CANT

CONTROL_HINGES={}
FIN_ROOT_X=1.66
FIN_ROOT_Y=.18
FIN_TOP=2.65
FIN_JOIN=.50
FIN_SPLIT=2.36
FIN_RUDDER_TOP=2.34
HINGE_SLOPE=-.68

def thickness_shape(t):
    # Rounded nose and a fine trailing edge. A visual section, not a claimed
    # measured J-35A airfoil. Cosine samples resolve the small edge radii.
    return math.sin(math.pi*t)**.72*(1-.28*t)/.865

def solid_region(mesh,name,grid,selected,mat):
    """Close a connected subset of a two-sided surface, including hinge cuts."""
    import bmesh
    rows,cols,_,_=grid.shape
    vertices=[];faces=[];lookup={}
    def index(row,col,side):
        key=(row,col,side)
        if key not in lookup:lookup[key]=len(vertices);vertices.append(tuple(grid[row,col,side]))
        return lookup[key]
    owners={}
    for row,col in selected:
        q=[(row,col),(row,col+1),(row+1,col+1),(row+1,col)]
        faces.append(tuple(index(*p,0) for p in q))
        faces.append(tuple(index(*p,1) for p in q[::-1]))
        for a,b in zip(q,q[1:]+q[:1]):owners.setdefault(tuple(sorted((a,b))),[]).append((a,b))
    for edge in owners.values():
        if len(edge)==1:
            a,b=edge[0];faces.append((index(*a,0),index(*b,0),index(*b,1),index(*a,1)))
    obj=mesh(name,vertices,faces,mat,True)
    # Keep the end caps and hinge reveals crisp without making the whole
    # curved skin flat. Normals on shallow section strips remain shared.
    bm=bmesh.new();bm.from_mesh(obj.data)
    for e in bm.edges:
        if len(e.link_faces)==2 and e.calc_face_angle(0)>math.radians(48):e.smooth=False
    bm.to_mesh(obj.data);bm.free()
    return obj

def fin_edges(y):
    leading=-2.92-(max(0,y-.18)/(2.65-.18))*2.77
    trailing=float(np.interp(y,[-.03,.20,2.25,2.65],[-5.76,-5.81,-7.05,-6.66]))
    hinge=-5.34+(y-.50)*HINGE_SLOPE
    hinge=max(trailing+.08,min(leading-.10,hinge))
    return leading,trailing,hinge

def build_tail(mesh):
    CONTROL_HINGES.clear()
    heights=np.unique(np.r_[np.linspace(-.03,.47,9),.485,.50,np.linspace(.50,FIN_RUDDER_TOP,23),2.25,FIN_SPLIT,np.linspace(FIN_SPLIT,FIN_TOP,6)])
    # Separate hinge boundaries leave a small physical gap. The fixed tip
    # continues aft over the rudder instead of splitting at the top outline.
    chord=np.r_[np.linspace(0,.70,21),.704,np.linspace(.708,1,10)]
    for side,label in [(1,'port'),(-1,'starboard')]:
        grid=np.empty((len(heights),len(chord),2,3))
        for i,y in enumerate(heights):
            leading,trailing,hinge=fin_edges(y)
            h=(leading-hinge)/(leading-trailing)
            span=max(0,min(1,(y-.18)/(FIN_TOP-.18)))
            thick=.120*(1-span)+.025*span+.07*math.exp(-((y-.10)/.24)**2)
            for j,c in enumerate(chord):
                t=c/.704*h if c<=.704 else h+(c-.704)/(1-.704)*(1-h)
                z=leading+(trailing-leading)*t
                half=.002+thick*.5*thickness_shape(t)
                center=FIN_ROOT_X+FIN_CANT*(y-FIN_ROOT_Y)
                # Unit normal to the canted fin plane, in game coordinates.
                for k,sign in enumerate([-1,1]):
                    grid[i,j,k]=(side*(center+sign*half/math.sqrt(1+FIN_CANT**2)),
                                 y-sign*half*FIN_CANT/math.sqrt(1+FIN_CANT**2),z)
                    # The closed bottom is inside the fuselage. Keep this
                    # section steep at the attachment so it cannot form a
                    # grazing, nearly coincident shell over the body surface.
        fixed=[];rudder=[]
        for i in range(len(heights)-1):
            for j in range(len(chord)-1):
                if chord[j+1]<=.70+1e-8 or heights[i+1]<=.47+1e-8 or heights[i]>=FIN_SPLIT-1e-8:
                    fixed.append((i,j))
                elif chord[j]>=.708-1e-8 and heights[i]>=.50-1e-8 and heights[i+1]<=FIN_RUDDER_TOP+1e-8:
                    rudder.append((i,j))
        solid_region(mesh,'fin_'+label,grid,fixed,'fin')
        solid_region(mesh,'rudder_'+label,grid,rudder,'fin')
        y=.50;hinge=fin_edges(y)[2]
        axis=np.array((side*FIN_CANT,1,HINGE_SLOPE));axis/=np.linalg.norm(axis)
        CONTROL_HINGES['rudder_'+label]=[side*(FIN_ROOT_X+FIN_CANT*(y-FIN_ROOT_Y)),y,hinge,*axis,.22]

        # The full inner chord runs alongside the fixed aft-body flank. A
        # short buried tongue at the visual pivot keeps the moving mesh seated
        # at full deflection. The outer stations retain the clipped tip.
        socket_x = TAIL_ROOT_X - .095
        seam_x = TAIL_ROOT_X + .008
        sections = np.array([
            (socket_x, TAIL_PIVOT_Z+.19, TAIL_PIVOT_Z-.19),
            (TAIL_ROOT_X-.012, TAIL_PIVOT_Z+.205, TAIL_PIVOT_Z-.205),
            (seam_x, TAIL_ROOT_FRONT, TAIL_ROOT_BACK),
            (2.00, -5.41, -8.66),
            (3.79, -6.78, -8.285),
            (4.265, -7.136, -7.870),
        ])
        spans=np.unique(np.r_[sections[:,0],np.linspace(seam_x,4.265,34)])
        chord_t=(1-np.cos(np.linspace(0,math.pi,29)))/2
        plane=np.empty((len(spans),len(chord_t),2,3))
        for i,x in enumerate(spans):
            leading=np.interp(x,sections[:,0],sections[:,1]);trailing=np.interp(x,sections[:,0],sections[:,2])
            span=max(0.,(x-seam_x)/(spans[-1]-seam_x))
            thick=.145*(1-span)+.025*span
            for j,t in enumerate(chord_t):
                z=leading+(trailing-leading)*t
                center=TAIL_ROOT_Y*(1-span)
                half=.0015+thick*.5*thickness_shape(t)
                for k,sign in enumerate([-1,1]):plane[i,j,k]=(side*x,center+sign*half,z)
        solid_region(mesh,'tailplane_'+label,plane,
                     [(i,j) for i in range(len(spans)-1) for j in range(len(chord_t)-1)],'skin')
        CONTROL_HINGES['tailplane_'+label]=[side*TAIL_ROOT_X,TAIL_ROOT_Y,TAIL_PIVOT_Z,1,0,0,-.26]
    return CONTROL_HINGES
