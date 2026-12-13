"""GeckoLens toy atelier. python gecko.py <drawable-nodpi directory>
Requires numpy, scipy and Pillow. Coordinates in toy units; Y up, Z toward camera.
Orthographic ellipsoid renderer with screen-space occlusion and studio lights.
"""
from pathlib import Path
import sys
import numpy as np
from scipy.ndimage import gaussian_filter
from scipy.interpolate import CubicSpline
from PIL import Image, ImageColor

out = Path(sys.argv[1])
def rot(x=0,y=0,z=0):
    a,b,c=np.cos(np.deg2rad([x,y,z]))
    u,v,w=np.sin(np.deg2rad([x,y,z]))
    return np.array([[c,-w,0],[w,c,0],[0,0,1]])@np.array([[b,0,v],[0,1,0],[-v,0,b]])@np.array([[1,0,0],[0,a,-u],[0,u,a]])

def unit(a):
    return a / np.maximum(np.linalg.norm(a,axis=-1,keepdims=True),1e-8)

class Stage:
    def __init__(self,side,units=6):
        self.n=side
        self.k=side/units
        self.z=np.full((side,side),-20.,dtype='f')
        self.ns=np.zeros((side,side,3),dtype='f')
        self.rgb=self.ns.copy()
        self.gloss=self.z.copy()
        self.pose()

    def pose(self,p=(0,0,0),r=rot()):
        self.p,self.r=np.array(p),r

    def egg(self,p,d,c,g=.16,r=rot()):
        x,y,z=self.r@p+self.p
        m=self.r@r*(1/np.array(d))
        a=m@m.T
        i=self.n/2+x*self.k
        j=self.n/2-y*self.k
        b=np.max(d)*self.k+1
        s=np.s_[max(0,int(j-b)):min(self.n,int(j+b)),max(0,int(i-b)):min(self.n,int(i+b))]
        Y,X=np.ogrid[s]
        X=(X-i)/self.k
        Y=(j-Y)/self.k
        q=(a[2,0]*X+a[2,1]*Y)/a[2,2]
        h=q*q+(1-a[0,0]*X*X-a[1,1]*Y*Y-2*a[0,1]*X*Y)/a[2,2]
        Z=np.sqrt(np.maximum(h,0))-q
        hit=(h>=0)&(z+Z>self.z[s])
        if not hit.any(): return
        N=np.stack(np.broadcast_arrays(X,Y,Z),axis=-1)[hit]@a
        self.z[s][hit]=z+Z[hit]
        self.ns[s][hit]=unit(N)
        self.rgb[s][hit]=np.array(ImageColor.getrgb('#'+c))/255
        self.gloss[s][hit]=g

    def tube(self,points,c,g=.16):
        curve=CubicSpline(range(len(points)),points)
        n=int(np.linalg.norm(np.diff(points,axis=0),axis=1).sum()*self.k*.75)+2
        for x,y,z,r in curve(np.linspace(0,len(points)-1,n)):
            self.egg([x,y,z],max(r,.001),c,g)

    def render(self,file,width,palettes=None):
        k=self.k
        z=self.z
        n=self.ns
        mask=z>-20
        # Reconstruct normals on swept surfaces without blurring outlines.
        dy,dx=np.gradient(z)
        nn=unit(np.stack([-dx*k,dy*k,np.ones_like(z)],-1))
        sm=unit(gaussian_filter(nn*(abs(dy*k)<4)[:,:,None]*(abs(dx*k)<4)[:,:,None],(k*.017,k*.017,0)))
        n=unit(np.where(((n*sm).sum(-1)>.75)[:,:,None],sm,n))
        occ=0.
        for radius in [.06,.16,.31,.55]:
            for theta in np.arange(0.,6.28,np.pi/8):
                x,y=np.cos(theta),np.sin(theta)
                dz=np.roll(z,(round(k*radius*y),-round(k*radius*x)),axis=(0,1))-z
                cosine=(radius*(n[:,:,0]*x+n[:,:,1]*y)+n[:,:,2]*dz)/np.hypot(radius,dz)
                occ+=np.clip(cosine-.04,0,1)*np.exp(-abs(dz)*1.55)
        ao=np.exp(-gaussian_filter(occ/64,k*.02)*3.6)
        def dot(v):
            return np.clip((n*unit(np.array(v))).sum(-1),0,1)[:,:,None]
        diffuse=(.61+.53*dot([-.65,.91,.5]))*[1.,1.,.97]+dot([.8,-.2,.45])*[.11,.12,.22]
        g=self.gloss[:,:,None]
        shine=g*(dot([-.35,.45,.87])**(6+180*g**2)*.7+dot([.3,.6,.8])**48*.45)
        shine=shine+dot([-.86,.35,-.14])**2*[.35,.75,.95]+dot([.84,.55,-.2])**2*[1.25,.82,.4]
        shine+=dot([.64,-.74,-.14])**2*[.4,.22,.72]
        def image(rgb):
            color=rgb*diffuse*ao[:,:,None]+shine
            rgba=np.concatenate([np.clip(color,0,1),mask[:,:,None]],-1)
            return Image.fromarray((rgba*255).astype('uint8')).resize((width,width),Image.Resampling.LANCZOS)
        if not palettes:
            image(self.rgb).save(out/(file+'.png'),optimize=True)
            return
        def rgb(hex_color):
            return np.array(ImageColor.getrgb('#'+hex_color),dtype='f')/255
        regions=[np.all(self.rgb==rgb(c),axis=2) for c in (lime,green,leaf,belly,coral,red,gold)]
        frames=[image(self.rgb)]
        for colors in palettes:
            for region,c in zip(regions,colors):
                self.rgb[region]=rgb(c)
            frames.append(image(self.rgb))
        return frames

lime='acfa35'
green='70dc35'
leaf='25bb64'
belly='ffef9b'
ink='1d1635'
coral='ff502b'
red='d52d32'
gold='ffac20'
white='fffdef'
def gecko(blink=False,turn=0,*,pitch=0,tilt=0,look=0,lift=0,breath=0,tail=0,wind=0,
          wave=0,wrist=0,surprise=0,wink=False,thumb=0,stretch=0,step=0,palettes=None):
    s=Stage(540 if palettes else 960,6)
    E,T=s.egg,s.tube
    # Curled tail
    curl=rot(z=tail)
    root=np.array((1.53,-1.98,-.6))
    def swing(p): return root+curl@(p-root)
    T([(.32,-1.83,-.65,.57),(1.28,-2.02,-.6,.48)]+[
       (*swing((x,y,z)),r) for x,y,z,r in [(2.14,-1.9,-.42,.39),
       (2.49,-1.23,-.28,.32),(2.28,-.78,-.12,.24),(1.85,-.83,-.05,.19),
       (1.78,-1.13,.04,.13),(2.02,-1.24,.12,.06)]],green)
    for x,y,z,r in [(2.49,-1.44,.022,.13),(2.38,-1.65,.04,.08),(2.23,-1.42,.04,.06)]:
        E(swing((x,y,z)),r,leaf)
    E((.1,-1.31,0),(1.13+.06*breath,1.23,1.1),green)
    E((-.24,-1.35,.4),(.92+.05*breath,1.06+.06*breath,.83+.06*breath),belly)
    for sign in [-1,1]:
        s.pose((sign*.13*abs(step),.44*max(0,sign*step),.16*abs(step)))
        E((sign*.87,-1.95,.03),(.53,.56,.76),green)
        E((sign*.86-.16,-2.37,.59),(.55,.31,.71),lime)
        for i in range(3):
            E((sign*.87-.5+i*.27,-2.43,1.11-.085*abs(i-1)),(.17,.2,.25),lime)
    s.pose((0,0,0))
    # Scarf and two trailing ribbons
    T([(.65,-.56,-.15,.29),(1.27,-.29,-.44,.24),(1.72,.06+.13*wind,-.53,.2),(2.33,.16+.22*wind,-.59,.13),(2.56,.47+.42*wind,-.74,.02)],coral)
    T([(.93,-.53,-.3,.23),(1.5,-.33,-.59,.19),(2.23,-.38+.09*wind,-.68,.1),(2.42,-.22+.15*wind,-.74,.01)],red)
    for sign in [-1,1]:
        w=wave if sign<0 else 0
        reach=stretch+.78*max(0,step*sign)
        elbow=np.array((sign*1.05-.08+sign*.045*breath-.55*w+sign*.88*reach,-1.38+.08*breath+.34*w+.76*reach,.76+.49*w+.42*reach))
        forearm=rot(z=-124*w+wrist*w+sign*104*reach)
        hand=elbow+forearm@np.array((-.23*sign-.17,-.24,.36))
        T([(sign*.84,-.93,.26,.34),(*elbow,.31),(*hand,.27)],green)
        for i in [-1,0,1]:
            finger=hand+forearm@np.array((-.03+.16*i,-.11+.05*abs(i)-.12*w,.14-.04*abs(i)))
            E(finger,(.105,.17,.13),lime,r=forearm)
        if thumb and sign<0:
            T([(*hand,.23),(*(hand+[-.16,.2*thumb,.16]),.16),
               (*(hand+[-.17,.55*thumb,.18]),.125)],lime)
    s.pose((0,.06*breath,0))
    E((.05,-.67,.1),(1.25,.45,1.21),red,r=rot(z=7))
    E((0,-.52,.12),(1.33,.46,1.26),coral,r=rot(z=3))
    E((.99,-.65,.84),(.32,.3,.34),coral)
    E((.73,-.61,1.18),(.23,.23,.09),gold,.52)
    E((.73,-.61,1.27),(.145,.145,.04),ink)
    E((.73,-.61,1.31),(.08,.08,.025),lime)
    # Head in a local frame, eyes track left.
    s.pose((-.24,.89+.08*breath,.18),rot(-4+pitch,-23+turn,5+tilt))
    E((0,.14,0),(1.98,1.48,1.5),lime)
    E((0,-.51,.7),(1.76,.86,1.18),belly)
    E((0,-.27,.71),(1.87,.87,1.23),lime)
    for side in [-1,1]:
        x=side*1.07
        E((x,.58,.38),(.92,.99,.98),lime)
        E((x,.48,1.1),(.77,.84,.5),green)
        if not blink and not (wink and side<0):
            E((x,.46,1.17),(.702,.755,.52),white)
            pupil=x+look
            E((pupil-.08,.47+lift,1.47),(.524,.62,.32),'205456',.45)
            E((pupil-.11,.51+lift,1.55),(.475,.555,.295),'120f25',.5)
            E((pupil-.26,.76+lift,1.819),(.14,.14,.035),'ffffff')
            E((pupil+.08,.38+lift,1.84),(.06,.06,.03),'e1ffff')
        else:
            E((x,.48,1.17),(.695,.755,.53),lime)
            T([(x-.45,.37,1.57,.047),(x,.54,1.71,.067),(x+.45,.37,1.57,.047)],ink)
        E((side*.21,-.32,1.94),(.052,.074,.039),'508e25')
        E((side*1.19,-.44,1.65),(.247,.117,.07),'ff9465')
        if side < 0: continue
        for a,b,c,d in [(1.62,-.18,1.34,.101),(1.76,-.3,1.17,.078),(1.63,-.45,1.27,.06)]:
            E((side*a,b,c),d,leaf)
    T([(x*(1-.89*surprise),y-.22*surprise*abs(x),z+.09*surprise*abs(x),r+.1*surprise)
       for x,y,z,r in [(-.88,-.58,1.728,.048),(-.55,-.7,1.81,.051),(0,-.775,1.83,.053),
       (.51,-.69,1.81,.051),(.9,-.54,1.726,.056)]],'472536')
    # Brass monocle
    E((1.81,.49,.65),(.26,.22,.56),ink)
    T([(1.07+.82*np.cos(t),.48+.86*np.sin(t),1.51-.14*np.sin(t),.098) for t in np.linspace(0,2*np.pi,34)],'ac5421',.58)
    T([(1.07+.82*np.cos(t),.48+.86*np.sin(t),1.6-.14*np.sin(t),.09) for t in np.linspace(0,2*np.pi,34)],gold,.56)
    E((1.9,.48,1.56),(.17,.19,.15),gold,.4)
    E((1.9,.48,1.7),(.082,.085,.04),ink)
    E((1.9,.48,1.74),(.049,.049,.024),'73ffef')
    return s.render('pip_blink' if blink else 'pip',320 if palettes else 480,palettes)

if __name__=='__main__':
    gecko()
    gecko(True)

def icons():
    def block(p,d,b,c,g=.24):
        x,y,z=p
        w,h,l=d
        for side in [-1,1]:
            for direction in [-1,1]:
                T([(x+side*(w-b),y+direction*(h-b),z+i*(l-b),b) for i in [-1,1]],c,g)
            for i in np.linspace(-1,1,int((h-b)*s.k*1.5)+1):
                T([(x+j*(w-b),y+i*(h-b),z+side*(l-b),b) for j in [-1,1]],c,g)
    def ring(p,a,b,c,g=.38):
        x,y,z=p
        T([(x+a*np.cos(t),y+a*np.sin(t),z,b) for t in np.linspace(0,np.pi*2,48)],c,g)
    def coin(x,y,z,rad):
        E((x,y,z),(rad,rad,.2),'ffb418',.42)
        ring((x,y,z),rad-.18,.2,'fa9514')
        ring((x,y,z+.14),rad-.18,.13,'ffd84e')
        E((x,y,z+.18),(rad-.2,rad-.2,.044),'ffb418',.52)
        for i in range(4):
            a=np.pi/2*i
            T([(x+.46*np.cos(a),y+.46*np.sin(a),z+.22,.025),
               (x+.18*np.cos(a),y+.18*np.sin(a),z+.22,.151),(x,y,z+.22,.18)],'fff18d')
    s=Stage(500)
    E,T=s.egg,s.tube
    s.pose((-.46,.9,-.4),rot(-5,18,-6))
    coin(0,0,0,1.49)
    s.pose((0,-.27,0),rot(18,-28,8))
    block((0,.12,-.51),(2.12,1.46,.3),.28,'4b329c')
    block((0,0,0),(2.04,1.36,.2),.19,'eae3ff')
    block((0,-.18,.33),(2.18,1.38,.35),.33,'8555fc')
    block((1.41,-.19,.85),(1,.53,.23),.22,'be8fff')
    E((.94,-.18,1.14),.236,gold,.43)
    s.render('satchel',320)
    s=Stage(500)
    E,T=s.egg,s.tube
    s.pose((-.35,-1,0),rot(61,0,-10))
    for i in range(4):
        coin(0,0,-.7+i*.47,1.84)
    s.pose((.71,1.04,.2),rot(-14,31,-15))
    coin(0,0,0,1.48)
    s.render('treasure',320)
    s=Stage(500)
    E,T=s.egg,s.tube
    s.pose((0,0,0),rot(6,-24,10))
    E((0,0,0),(2.65,2.65,1.55),'1a1241')
    ring((0,0,.38),2.26,.377,lime)
    ring((0,0,.58),1.94,.183,leaf)
    E((0,0,.65),(1.93,1.93,1.26),'14255c',.86)
    E((0,0,1.46),(1.38,1.38,.63),'121233',.46)
    E((-.59,.78,2.04),(.52,.52,.13),'ffffff')
    E((.56,-.34,2.08),.196,'7afbf3')
    s.render('scope',256)

def radar():
    s = Stage(420)
    s.pose((0, 0, 0), rot(9, -14, -6))
    s.egg((0, 0, -.24), (2.76, 2.76, .59), '2649ae', .44)
    s.egg((0, 0, .05), (2.53, 2.53, .47), '053566', .36)
    for r, z, w, color in [(2.46,.18,.25,'3ae0ff'), (1.61,.43,.088,'23b6c8'), (.85,.52,.072,'6fffe0')]:
        s.tube([(r*np.cos(a), r*np.sin(a), z, w) for a in np.linspace(0, np.pi*2, 60)], color, .36)
    s.tube([(0, 0, .69, .19), (1.38, 1.48, .68, .13)], 'cbff56')
    s.egg((0, 0, .8), .36, 'daff67')
    s.egg((1.4, 1.49, .75), .43, 'ffe445')
    s.egg((-1.34, -.54, .68), .31, '96ff59')
    s.render('radar', 192)

if __name__=='__main__':
    icons()
    radar()
