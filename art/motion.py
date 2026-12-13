"""Bake animated WebP loops from Pip's model. Run: python motion.py ../app/src/main/res/raw"""
from math import pi, sin, cos
from multiprocessing import Pool
import gecko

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
    else:
        surprise=ramp(t,.04,.18)-ramp(t,.63,.94)
        turn,tilt,pitch=12*surprise,-11*surprise,6*surprise
        look,lift=-.06*surprise,-.14*surprise
        blink=.7<t<.79
    return gecko.gecko(blink,turn,pitch=pitch,tilt=tilt,look=look,lift=lift,
                       breath=breath,tail=tail,wind=wind,wave=wave,wrist=wrist,
                       surprise=surprise,palettes=colors)

if __name__=='__main__':
    with Pool(3) as pool:
        for action,count in [('wave',30),('alert',28),('scan',44),('idle',88)]:
            frames=pool.map(pose,[(action,i,count) for i in range(count)])
            for rank,clip in zip(('pip','tide','dawn','nova'),zip(*frames)):
                path=gecko.out/f'{rank}_{action}.webp'
                clip[0].save(path,save_all=True,append_images=clip[1:],duration=50,
                             loop=0,quality=82,method=3)
                print(path,flush=True)
