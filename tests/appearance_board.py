from pathlib import Path
from PIL import Image,ImageDraw,ImageFont
import hashlib
root=Path(__file__).resolve().parents[1]
src=root/'app/build/appearance'
out=root/'artifacts';out.mkdir(exist_ok=True)
for tone in ('light','dark'):
    b=Image.new('RGB',(1596,930),'#e8ebf1' if tone=='light' else '#272931');d=ImageDraw.Draw(b)
    font=ImageFont.truetype(__import__('os').environ.get('COLORKIT_FONT','msyhbd.ttc'),24); hashes=set()
    for i,(k,title) in enumerate(zip(('COUI','OS4','MIUIX','MD3E'),('COUI','澎湃 OS 4','Miuix','MD3E'))):
        im=Image.open(src/(tone+'-home-'+k+'.png')).convert('RGB'); assert im.size==(375,812), im.size
        assert len(im.getcolors(1000000))>100
        hashes.add(hashlib.sha256(im.tobytes()).hexdigest())
        x=24+i*391
        d.text((x+187,39),title,font=font,anchor='mm',fill='#19202d' if tone=='light' else '#ffffff');b.paste(im,(x,74))
    assert len(hashes)==4
    b.save(out/('ColorKit-alpha08-'+tone+'.png')); print(tone,'4 crops verified')
for tone in ('light','dark'):
    for mode in ('COUI','OS4','MIUIX','MD3E'):
        png=Image.open(src/f'{tone}-appearance-{mode}.png').convert('RGB')
        assert png.size==(375,812) and len(png.getcolors(1000000))>100
for page in ('appearance','system','sync'):
    board=Image.new('RGB',(1596,930),'#e8ebf1'); d=ImageDraw.Draw(board)
    for i,(mode,label) in enumerate(zip(('COUI','OS4','MIUIX','MD3E'),('COUI','澎湃 OS 4','Miuix','MD3E'))):
        x=24+i*391
        im=Image.open(src/f'light-{page}-{mode}.png').convert('RGB')
        assert im.size==(375,812) and len(im.getcolors(1000000))>100
        d.text((x+187,39),label,font=font,anchor='mm',fill='#19202d');board.paste(im,(x,74))
    board.save(out/f'ColorKit-alpha08-{page}.png')
