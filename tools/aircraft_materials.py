"""Authored aircraft paint and material atlases, in explicit sRGB for Blender and Minecraft."""
import math, struct, zlib
import bpy
import numpy as np
import aircraft_gear_finish as gear_finish
from aircraft_lights import LENS_MATERIALS, lens_albedo, pavement_mask
from aircraft_livery import CHARTS, draw_livery
from aircraft_paint import stroke_coverage, tail_number_polygons

def png(path,a):
    pixels=(np.clip(a[::-1],0,1)*255+.5).astype(np.uint8)
    h,w,_=pixels.shape
    def chunk(kind,data):
        return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data)&0xffffffff)
    rows=b''.join(b'\0'+row.tobytes() for row in pixels)
    path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(rows,7))+chunk(b'IEND',b''))

class Paint:
    def __init__(self,a,bounds,metric=False):
        self.a=a; self.bounds=bounds; self.height,self.width=a.shape[:2]; self.size=self.width; self.metric=metric
    def point(self,p):
        x0,y0,x1,y1=self.bounds
        return ((p[0]-x0)/(x1-x0)*self.width,(p[1]-y0)/(y1-y0)*self.height)
    def stroke(self,points,width=.012,factor=.84):
        if self.metric:
            region,coverage=stroke_coverage(self.a.shape[:2],self.bounds,points,width)
            self.a[region][:,:,:3]*=1+coverage[:,:,None]*(factor-1)
            return
        x0,y0,x1,y1=self.bounds; radius=width*self.size/(x1-x0)/2
        for start,end in zip(points[:-1],points[1:]):
            ax,ay=self.point(start); bx,by=self.point(end)
            xmin=max(0,int(min(ax,bx)-radius-2)); xmax=min(self.size,int(max(ax,bx)+radius+3))
            ymin=max(0,int(min(ay,by)-radius-2)); ymax=min(self.size,int(max(ay,by)+radius+3))
            if xmax<=xmin or ymax<=ymin: continue
            yy,xx=np.mgrid[ymin:ymax,xmin:xmax]
            t=np.clip(((xx-ax)*(bx-ax)+(yy-ay)*(by-ay))/max(.01,(bx-ax)**2+(by-ay)**2),0,1)
            d=np.hypot(xx-ax-t*(bx-ax),yy-ay-t*(by-ay))
            coverage=np.clip(radius+.7-d,0,1)[:,:,None]
            self.a[ymin:ymax,xmin:xmax,:3]*=1+coverage*(factor-1)
    def panel(self,points):
        closed=points+[points[0]]
        if self.metric:self.stroke(closed,.010,.88)
        else:self.stroke(closed,.037,1.065); self.stroke(closed,.010,.90)
    def fill(self,points,color,relative=False):
        """Antialiased authored polygon, keeping sharp painted corners."""
        pts=[self.point(p) for p in points]
        xmin=max(0,int(min(p[0] for p in pts))-1);xmax=min(self.width,int(max(p[0] for p in pts))+2)
        ymin=max(0,int(min(p[1] for p in pts))-1);ymax=min(self.height,int(max(p[1] for p in pts))+2)
        if xmin>=xmax or ymin>=ymax:return
        yy,xx=np.mgrid[ymin:ymax,xmin:xmax];coverage=np.zeros(xx.shape)
        for ox,oy in [(.25,.25),(.75,.25),(.25,.75),(.75,.75)]:
            inside=np.zeros(xx.shape,dtype=bool);px=xx+ox;py=yy+oy
            for (ax,ay),(bx,by) in zip(pts,pts[1:]+pts[:1]):
                if abs(by-ay)<1e-10:continue
                inside^=((ay>py)!=(by>py))&(px<(bx-ax)*(py-ay)/(by-ay)+ax)
            coverage+=inside*.25
        alpha=coverage[:,:,None]
        pixels=self.a[ymin:ymax,xmin:xmax,:3]
        if relative:
            pixels*=1+(color-1)*alpha
        else:
            pixels[:]=pixels*(1-alpha)+np.asarray(color)*alpha
    def star(self,center,size,reverse=False):
        cx,cy=center; points=[]
        for i in range(10):
            t=math.pi/2+i*math.pi/5; r=size*(.5 if i%2==0 else .205)
            points.append((cx+math.cos(t)*r,cy+math.sin(t)*r))
        self.stroke(points+[points[0]],size*.030,1.206)
        for s in [-1,1]:
            pts=[(-.45,.095),(-.88,.095),(-.88,-.095),(-.45,-.095)]
            self.stroke([(cx+s*x*size,cy+y*size) for x,y in pts],size*.029,1.206)
        # Original vector strokes of the visible 八一 marking, not copied image pixels.
        def glyph(points):
            self.stroke([(cx+(-x if reverse else x)*size,cy+y*size) for x,y in points],size*.025,1.219)
        glyph([(-.025,.105),(-.055,.045),(-.115,-.025)])
        glyph([(.025,.105),(.055,.045),(.115,-.025)])
        glyph([(-.090,-.085),(.090,-.085)])

    def formation_strip(self,z,y,length):
        # Painted depiction of the photographed strip; it does not emit light.
        self.fill([(z-length/2-.012,y-.028),(z+length/2+.012,y-.028),
                   (z+length/2+.012,y+.028),(z-length/2-.012,y+.028)],(.37,.395,.40))
        self.fill([(z-length/2,y-.016),(z+length/2,y-.016),
                   (z+length/2,y+.016),(z-length/2,y+.016)],(.65,.62,.41))
        if length>.3:self.stroke([(z,y-.017),(z,y+.017)],.012,.67)
    def tail_number(self,reverse=False):
        # Original filled artwork guided by the 2024 commemorative marking.
        for polygon in tail_number_polygons(reverse):self.fill(polygon,(.608,.635,.656))

def linear(c): return c/12.92 if c<=.04045 else ((c+.055)/1.055)**2.4

def petal_albedo(uu, v):
    """Four variations of the same brushed panel, using the authored UV atlas."""
    tile = np.minimum(3, (uu*4).astype(int))
    # Match mapped_uv() in aircraft_aft. Keep the centre and both shoulders
    # of the chevron in register, including the margin at each tile edge.
    u = np.clip((uu*4 - tile - .008)/.984, 0., 1.)
    edge = np.minimum(u, 1.-u)
    cut = 1. - (.11/1.18)*np.abs(2.*u-1.)
    back = cut-v
    phase = tile*2.17

    # Leave high frequency detail low contrast. The existing curved normals
    # supply the moving highlights. The broad values still read at a distance.
    grain = (.004*np.sin(u*31+phase+2*v) + .002*np.cos(u*72-3*v+phase)
             + .002*np.sin(u*109+v*5))
    wear = .008*np.sin(phase+.55) + .007*np.cos(phase+v*5)
    root = np.exp(-((v-.18)/.103)**2)
    shade = (.386 + wear + grain - .069*root + .024*np.sin(math.pi*u)**2
             - .087*np.exp(-(edge/.117)**2) - .021*np.exp(-(edge/.036)**2)
             + .032*np.exp(-((edge-.090)/.040)**2))
    # A thin, dull cut edge and a wider dark band follow the actual V. Keep
    # the wrap sample near v=0 subdued so filtering cannot create a white tip.
    shade -= .105*np.exp(-(back/.165)**2) + .055*np.exp(-(back/.051)**2)
    shade += .053*np.exp(-((back-.014)/.010)**2)
    shade -= .11*np.exp(-(v/.060)**2)
    for x in (.165, .835):
        d = np.hypot((u-x)*.18, v-.255)
        shade += .023*np.exp(-((d-.009)/.003)**2) - .081*np.exp(-(d/.006)**2)
    tint = v + .021*np.sin(phase+2*u) + .012*np.cos(7*u+phase)
    bronze = np.exp(-((tint-.49)/.14)**2)
    steel = np.exp(-((tint-.745)/.135)**2)
    return np.stack((shade-.009 + .041*bronze - .013*steel,
                     shade+.004 + .012*bronze - .006*steel,
                     shade+.018 - .034*bronze + .029*steel), axis=-1)


def liner_albedo(u, v):
    # Inner strips share the old circumferential mapping. Keep the edge
    # sample at (.5, .9) dark, including at glancing angles.
    joint = (.5+.5*np.cos(math.tau*24*u))**2
    shade = .138 + .074*np.exp(-((v-.88)/.17)**2) - .037*joint
    return np.stack((shade*.95, shade, shade*1.085), axis=-1)


def build_materials(out):
    # Albedo colours are sRGB, avoiding the earlier accidental linear-to-sRGB brightening.
    defs={
        'skin':((.48,.515,.55),.18,.49,1,0),'skin_side':((.48,.515,.55),.18,.49,1,0),
        'skin_belly':((.48,.515,.55),.18,.49,1,0),
        'bay_door':((.465,.51,.515),.32,.50,1,0),
        'skin_plain':((.48,.515,.55),.18,.49,1,0),'fin':((.48,.515,.55),.18,.49,1,0),
        'fin_reverse':((.48,.515,.55),.18,.49,1,0),
        'fin_inner':((.48,.515,.55),.18,.49,1,0),
        'radome':((.43,.46,.495),.04,.60,1,0),'edge':((.245,.27,.30),.14,.45,1,0),
        'panel':((.25,.28,.31),.05,.58,1,0),'marking':((.62,.65,.67),.05,.55,1,0),
        'rubber':((.045,.05,.06),0,.86,1,0),'dark':((.05,.065,.078),.04,.65,1,0),
        'tire':((.075,.078,.082),0,.91,1,0),
        'wheel_paint':((.65,.67,.64),.12,.48,1,0),
        'wheel_metal':((.31,.34,.35),.67,.39,1,0),
        'bay_liner':((.34,.37,.35),.08,.70,1,0),
        'seat_fabric':((.14,.17,.18),0,.88,1,0),'webbing':((.28,.30,.25),0,.86,1,0),
        'stitch':((.22,.25,.25),0,.88,1,0),
        'intake_black':((0.,0.,0.),0,1.,1,0),
        'intake_wall':((.37,.40,.43),0,.88,1,0),
        'metal':((.48,.52,.55),.82,.28,1,0),'gear_paint':((.68,.70,.70),.34,.4,1,0),
        'landing_light':((.90,.91,.80),0,.2,1,2),'exhaust':((.29,.30,.32),.78,.40,1,0),
        'landing_light_off':((.15,.18,.20),.2,.25,1,0),
        'red_off':((.22,.035,.025),.12,.22,1,0),'green_off':((.025,.18,.075),.12,.22,1,0),
        'petal':((.33,.35,.37),.82,.32,1,0),'glass':((.25,.34,.39),.15,.10,.18,0),
        'hud_glass':((.17,.29,.24),.1,.12,.10,0),'display':((.015,.026,.033),.05,.6,1,0),
        'cockpit_trim':((.17,.20,.23),.24,.54,1,0),
        'suit':((.16,.20,.17),0,.85,1,0),'helmet':((.58,.60,.56),.08,.48,1,0),
        'visor':((.035,.065,.075),.5,.15,1,0),'hud':((.22,.85,.54),0,.4,1,2),
        'red':((.88,.07,.04),0,.3,1,2),'green':((.04,.8,.37),0,.3,1,2),
        'fire':((.95,.45,.15),0,.5,.7,3),'fire_core':((.65,.75,1),0,.5,.65,3)}
    result={}
    for name,(color,metal,rough,alpha,emission) in defs.items():
        size=4096 if name=='skin' else 2048 if name in ['skin_side','skin_belly'] else 1024 if name.startswith('fin') else 512 if name=='petal' else 256 if name in ['glass','fire','exhaust','metal'] else 64
        width,height=(4096,1024) if name=='skin_side' else (size,size)
        if name=='bay_door':width,height=384,2048
        if name=='intake_wall':width,height=256,64
        a=np.empty((height,width,4),dtype=np.float32); a[:,:,:3]=color; a[:,:,3]=alpha
        if name=='intake_wall':
            from aircraft_inlet_finish import wall_albedo
            wall_albedo(a)
        if name in LENS_MATERIALS:
            a=lens_albedo(name)
        if name in CHARTS:
            draw_livery(Paint(a,CHARTS[name],metric=True),name)
        if name=='bay_door':
            from aircraft_weapons import paint_liner, LINER_CHART
            paint_liner(Paint(a,LINER_CHART,metric=True))
        if name=='metal':
            vv,uu=np.mgrid[0:size,0:size]/(size-1)
            streak=.018*np.sin(uu*148)+.01*np.sin(uu*41)
            a[:,:,:3]+=streak[:,:,None]
        if name in gear_finish.SIZES:
            a=gear_finish.albedo(name)
        if name=='cockpit_trim':
            from aircraft_cockpit_finish import trim_atlas
            a=trim_atlas()
        if name in ['petal','exhaust']:
            vv,uu=np.mgrid[0:size,0:size]/(size-1)
            if name=='petal':
                a[:,:,:3]=petal_albedo(uu,vv)
            else:
                a[:,:,:3]=liner_albedo(uu,vv)
        if name=='glass':
            vv,uu=np.mgrid[0:size,0:size]/(size-1)
            # Neutral, lighter glazing; highlights come from the actual
            # curved normals instead of a painted stripe fixed to the UVs.
            a[:,:,:3]=np.array([.29,.37,.405])
            a[:,:,3]=.28+.08*np.abs(uu*2-1)**4
        if name=='fire':
            vv,uu=np.mgrid[0:size,0:size]/(size-1); across=np.abs(uu*2-1); radius=.78*(1-vv*.72)
            core=np.exp(-((across/(radius+.01))**2)*4); diamonds=.4+.6*np.cos(vv*math.pi*12)**8
            a[:,:,0]=1; a[:,:,1]=.38+.45*core; a[:,:,2]=.12+.50*core
            a[:,:,3]=.70*np.clip(1-across/(radius+.01),0,1)**1.6*(1-vv)**.65*diamonds
        path=out/'textures/entity'/f'{name}.png'; png(path,a)
        image=bpy.data.images.load(str(path)); image.colorspace_settings.name='sRGB'
        m=bpy.data.materials.new(name); m.use_nodes=True; m.diffuse_color=(*(linear(c) for c in color),alpha)
        b=next((n for n in m.node_tree.nodes if n.type=='BSDF_PRINCIPLED'),None)
        if b is None: b=m.node_tree.nodes.new('ShaderNodeBsdfPrincipled')
        output=next((n for n in m.node_tree.nodes if n.type=='OUTPUT_MATERIAL'),None)
        if output is None: output=m.node_tree.nodes.new('ShaderNodeOutputMaterial')
        if not output.inputs['Surface'].is_linked: m.node_tree.links.new(b.outputs['BSDF'],output.inputs['Surface'])
        b.inputs['Metallic'].default_value=metal; b.inputs['Roughness'].default_value=rough
        tex=m.node_tree.nodes.new('ShaderNodeTexImage'); tex.image=image
        m.node_tree.links.new(tex.outputs['Color'],b.inputs['Base Color'])
        m.node_tree.links.new(tex.outputs['Alpha'],b.inputs['Alpha'])
        if alpha<1:
            b.inputs['Transmission Weight'].default_value=.18
            if hasattr(m,'surface_render_method'): m.surface_render_method='DITHERED'
        if emission:
            b.inputs['Emission Strength'].default_value=emission
            m.node_tree.links.new(tex.outputs['Color'],b.inputs['Emission Color'])
        result[name]=m
    png(out/'textures/entity/lamp_spill.png',pavement_mask())
    return result
