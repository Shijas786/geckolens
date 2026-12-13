"""Bake animated WebP loops from Pip's model. Run: python motion.py ../app/src/main/res/raw"""
from math import pi, sin, cos
from multiprocessing import Pool
import gecko
from PIL import ImageDraw, Image
import sys

colors = [
    ['6bffca','27deb2','0988a2','cdfff3','9245ff','5129ae','ffd749'],
    ['ffc65f','ff7e48','cc2b6c','fff5c6','254fe8','30239a','fff069'],
    ['d4acff','9365ff','4534bd','fff3ff','ffc82f','ec6c14','ffdd52'],
]

def ramp(t, start, end):
    return .5-.5*cos(pi*min(1,max(0,(t-start)/(end-start))))

def pose(job):
    action,i,n=job
    t=i/n
    a=2*pi*t
    breath=sin(a*(2 if action=='idle' else 1))
    tail=7+12*sin(a-.6)
    wind=.68*sin(a*2)+.22*sin(a*3)
    wave=wrist=surprise=0
    wink=False
    stretch=step=thumb=0
    if action=='idle':
        gaze=ramp(t,.16,.21)-ramp(t,.58,.64)
        head=ramp(t,.19,.34)-ramp(t,.62,.8)
        turn,tilt,pitch=22*head,-9*head,4*sin(a)
        look,lift=.23*gaze,-.07*gaze
        blink=.48<t<.51 or .87<t<.90
    elif action=='scan':
        turn,tilt,pitch=10-17*cos(a),-5+6*cos(a),5*sin(a)
        look,lift=.09-.15*cos(a+.65),-.1*sin(a+.65)
        blink=.69<t<.75
    elif action=='wave':
        wave=ramp(t,0,.25)-ramp(t,.72,1)
        wrist=-19+27*sin(a*3)
        turn,tilt,pitch=19*wave,-8*wave,-3*wave
        look,lift=.13*wave,.05*wave
        blink=.35<t<.46
    elif action=='wink':
        thumb=wave=ramp(t,.12,.36)-ramp(t,.73,.99)
        wrist=58
        turn,tilt,pitch=21*wave,8*wave,7*sin(a*2)*wave
        look,lift=.14*wave,.04*wave
        wink=.4<t<.65
        blink=False
    elif action=='bubble':
        stretch=ramp(t,0,.3)-ramp(t,.45,.7)
        surprise=ramp(t,.09,.28)-ramp(t,.6,.8)
        turn,tilt,pitch=8*stretch,-9*stretch,-9*stretch
        look,lift=-.16*surprise,.17*surprise
        blink=.13<t<.47
    elif action=='dance':
        step=sin(a*2)
        turn,tilt,pitch=15*abs(step),12*step,6*sin(a*4)
        look,lift=.11*step,.06*abs(step)
        wind,tail=step,15*step
        blink=step<-.55
    else:
        surprise=ramp(t,.04,.18)-ramp(t,.63,.94)
        turn,tilt,pitch=12*surprise,-11*surprise,6*surprise
        look,lift=-.06*surprise,-.14*surprise
        blink=.7<t<.79
    frames=gecko.gecko(blink,turn,pitch=pitch,tilt=tilt,look=look,lift=lift,
                       breath=breath,tail=tail,wind=wind,wave=wave,wrist=wrist,
                       surprise=surprise,wink=wink,thumb=thumb,stretch=stretch,step=step,palettes=colors)
    if action=='bubble' and t>.42:
        p=(t-.42)/.58
        layer=Image.new('RGBA',frames[0].size)
        d=ImageDraw.Draw(layer)
        x,y=118-82*sin(p*pi/2),151-130*p*p
        r=30*min(1,p*3)
        if p<.86:
            d.ellipse((x-r,y-r,x+r,y+r),fill='#99defc88',outline='#73edff',width=3)
            d.arc((x-r*.72,y-r*.72,x+r*.72,y+r*.72),190,262,fill='white',width=4)
        else:
            for j in range(7):
                k=j*2*pi/7
                d.line((x+21*cos(k),y+21*sin(k),x+34*cos(k),y+34*sin(k)),fill='#9bfbff',width=3)
        for frame in frames: frame.alpha_composite(layer)
    return frames

if __name__=='__main__':
    with Pool(3) as pool:
        for action,count in [('wink',30),('bubble',42),('dance',36),('wave',30),('alert',28),('scan',44),('idle',88)]:
            if len(sys.argv)>2 and action not in sys.argv[2:]: continue
            frames=pool.map(pose,[(action,i,count) for i in range(count)])
            for rank,clip in zip(('pip','tide','dawn','nova'),zip(*frames)):
                path=gecko.out/f'{rank}_{action}.webp'
                clip[0].save(path,save_all=True,append_images=clip[1:],duration=50,
                             loop=0,quality=82,method=3)
                print(path,flush=True)
