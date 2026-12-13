from PIL import Image,ImageDraw,ImageFilter,ImageColor
import random as r
import numpy as np
r.seed(33)
w,h=1200,768
y,x=np.mgrid[0:h,0:w]
def col(c):
 return np.array(ImageColor.getrgb('#'+c))
def fade(a,b,m):
 return a+(b-a)*np.clip(m,0,1)[...,None]
def blend(stops,pos):
 a=col(stops[0][1])
 for i in range(len(stops)-1):
    j,_=stops[i]
    k,c=stops[i+1]
    a=fade(a,col(c),(pos-j)/(k-j))
 return a
night='10101D'
sky=blend([(0,night),(.19,'292267'),(.41,'734ec9'),(.56,'dd73be'),(.7,'ffa876'),(1,'6348c7')],y/h+(x/w-.5)*.12)
R=np.hypot(x-894,y-444)
sky=fade(sky,col('ffb281'),.65*np.exp(-(R/290)**2))
sky=fade(sky,blend([(200,'fff7d2'),(560,'ffb783')],y),R<200)
im=Image.fromarray(sky.astype('uint8'))
def cloud(x,y,W):
 layer=Image.new('RGBA',im.size)
 d=ImageDraw.Draw(layer)
 for i in np.arange(-1,1,.015):
    width=W*(1-i*i)
    k=x+i*W
    l=y+(x-k)*.08
    t=(r.random()*.07+.08)*width*(.95+.5*np.cos(i*13)+np.sin(i*21)*.07)
    d.ellipse((k-t*1.5,l-t,k+t*1.5,l+t*.23),'#ffbeab77')
 im.paste(layer,(0,0),layer.filter(ImageFilter.GaussianBlur(4)))
for k in [(590,430,191),(1146,305,126),(1178,322,112),(1084,409,125),(604,360,89),(526,373,70),(661,452,71)]:
 cloud(*k)
d=ImageDraw.Draw(im,'RGBA')
for i in range(240):
 xx,yy=r.randrange(w),r.randrange(0,420)
 if (xx-894)**2+(yy-444)**2>40000:
    radius=r.choice([1,1,2,2,3])
    d.ellipse((xx-radius,yy-radius,xx+radius,yy+radius),(255,245,238,r.randrange(60,213)))
for X,Y,L in [(630,213,85),(1052,198,64),(452,311,35),(643,111,29)]:
 for i in range(L):
    d.line((X+i,Y-.38*i,X+i+1,Y-.38*(i+1)),(255,213,250,int(210*(1-i/L))),3)
def pine(x,y,h,c):
 d.line((x,y,x,y-h),c,int(h/46)+1)
 for i in range(22):
    l=i/26
    a=h*(.014+l*.22)*r.uniform(.75,1.2)
    b=y-h*(1-l)
    d.polygon([(x,b-h*.072),(x-a,b+a*.46),(x-a*.47,b+a*.4),(x-.64*a,b+a*.68),(x,b+a*.51),(x+a*.75,b+a*.58),(x+a*.51,b+a*.41),(x+a,b+a*.5)],c)
def ridge(pts,c1,c2,trees=0):
 global im,d
 yy=np.interp(x[0],np.arange(0,w+1,w/(len(pts)-1)),pts)
 for i in [50,21,12,5]:
    yy+=np.interp(x[0],np.arange(0,w,i),[r.uniform(-i*.32,i*.32) for _ in range(0,w,i)])
 m=blend([(min(pts),c1),(max(pts)+70,c2)],y)
 im=Image.fromarray(np.where((y>=yy)[:,:,None],m,np.asarray(im)).astype('uint8'))
 d=ImageDraw.Draw(im,'RGBA')
 if trees:
    for i in range(0,w,int(trees*.17)):
        pine(i,yy[i]+2,trees*r.uniform(.33,1.26),'#'+c1)
ridge([472,483,438,468,404,482,529,463,407,475,502,443,405],'915194','f3909a')
ridge([426,414,522,491,468,566,549,562,591,533,464],'643f91','d06ad6',22)
ridge([516,463,486,548,571,598,629,596,556,531,498],'3a2c76','995ae4',46)
ridge([487,555,604,610,623,644,672,603,586,600,561],'211b50','683cb8',75)
ridge([551,576,613,650,673,680,693,659,663,642,601],'141536','2a1952',88)
for a,b,c in [(1177,648,291),(1117,635,148),(491,681,172),(355,618,180)]: pine(a,b,c,'#15132e')
for i in range(320):
 xx,yy=r.randrange(360,1200),r.randrange(560,755)
 radius=r.choice([1,1,2,2,3])
 d.ellipse((xx-radius,yy-radius,xx+radius,yy+radius),(255,225,136,r.randrange(40,219)))
scene=fade(np.asarray(im,dtype=float),col(night),.76/(1+np.exp((x-521)/69)))
scene=fade(scene,col(night),np.maximum((y-616)/137,(135-y)/135))
scene+=np.random.default_rng(2).normal(0,1.4,(h,w,1))
Image.fromarray(np.clip(scene,0,255).astype('uint8')).save('valley.webp',quality=94)
im=Image.open('valley.webp')
pip=Image.open('pip.png')
im.paste(pip,(644,194),pip)
im.resize((640,410)).save('/tmp/check.png')
