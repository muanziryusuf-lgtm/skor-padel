from PIL import Image, ImageDraw
import os
sizes={'mdpi':48,'hdpi':72,'xhdpi':96,'xxhdpi':144,'xxxhdpi':192}
for k,s in sizes.items():
    S=s*4
    im=Image.new('RGBA',(S,S),(0,0,0,0)); d=ImageDraw.Draw(im)
    d.rounded_rectangle([S*0.04,S*0.04,S*0.96,S*0.96],radius=S*0.22,fill=(14,124,102,255))
    # racket
    d.ellipse([S*0.18,S*0.14,S*0.62,S*0.62],fill=(240,240,240,255))
    for x in range(3):
        for y in range(3):
            cx=S*(0.29+x*0.11); cy=S*(0.27+y*0.11); r=S*0.03
            d.ellipse([cx-r,cy-r,cx+r,cy+r],fill=(14,124,102,255))
    d.line([S*0.52,S*0.53,S*0.72,S*0.80],fill=(240,240,240,255),width=int(S*0.09))
    # ball
    d.ellipse([S*0.60,S*0.56,S*0.84,S*0.80],fill=(230,245,59,255))
    im=im.resize((s,s),Image.LANCZOS)
    p=f'res/mipmap-{k}'; os.makedirs(p,exist_ok=True); im.save(f'{p}/ic_launcher.png')
