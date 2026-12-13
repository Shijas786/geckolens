"""Run with gecko.py and the same output path to render the unlockable colorways."""
import gecko
from PIL import Image
for name,colors in [('tide', ['6bffca','27deb2','0988a2','cdfff3','9245ff','5129ae','ffd749']),
                    ('dawn', ['ffc65f','ff7e48','cc2b6c','fff5c6','254fe8','30239a','fff069']),
                    ('nova', ['d4acff','9365ff','4534bd','fff3ff','ffc82f','ec6c14','ffdd52'])]:
    gecko.lime,gecko.green,gecko.leaf,gecko.belly,gecko.coral,gecko.red,gecko.gold=colors
    for closed in [False,True]:
        gecko.gecko(closed,turn=6)
        suffix='_blink' if closed else ''
        image=Image.open(gecko.out/('pip'+suffix+'.png'))
        image.save(gecko.out/(name+suffix+'.webp'),quality=93)
gecko.lime,gecko.green,gecko.leaf,gecko.belly,gecko.coral,gecko.red,gecko.gold='acfa35','70dc35','25bb64','ffef9b','ff502b','d52d32','ffac20'
gecko.gecko()
gecko.gecko(True)
