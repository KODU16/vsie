"""Import the supplied 32-frame strips; tile flowing frames without repainting the original art."""
import json
import shutil
import sys
from pathlib import Path
from PIL import Image

root=Path(__file__).resolve().parents[1]
source=Path(sys.argv[1])
target=root/'src/main/resources/assets/vsie/textures/fluid'
target.mkdir(parents=True,exist_ok=True)
textures={'e710':'006B39A3E58CF7E7628D6D19C428B21F.png',
          'ice_cream_base':'0DAFE2BEAB9D1B64865895EBFBE58778.png',
          'ice_cream':'6C4625A3A79CACD03FAF8F942FE8F7DD.png'}
for name,filename in textures.items():
    image=Image.open(source/filename).convert('RGBA')
    side=image.width
    if image.height%side: raise ValueError('Animation is not a vertical square-frame strip.')
    count=image.height//side
    shutil.copyfile(source/filename,target/(name+'_still.png'))
    # Flow rendering samples a half-width UV region; repeat each frame 2x2 for full-size texels.
    flowing=Image.new('RGBA',(side*2,image.height*2))
    for index in range(count):
        frame=image.crop((0,index*side,side,(index+1)*side))
        for y in range(2):
            for x in range(2): flowing.paste(frame,(x*side,(index*2+y)*side))
    flowing.save(target/(name+'_flow.png'))
    for variant,width in [('still',side),('flow',side*2)]:
        metadata={'animation':{'frametime':2,'width':width,'height':width,'interpolate':False}}
        (target/(name+'_'+variant+'.png.mcmeta')).write_text(json.dumps(metadata,indent=2)+'\n',encoding='utf-8')
    print(name+': '+str(count)+' animated frames')
