"""Resize the generated inventory label to the original label's resolution; do not touch model textures."""
import sys
from pathlib import Path
from PIL import Image

root=Path(__file__).resolve().parents[1]
icons=root/'src/main/resources/assets/vsie/textures/icon'
size=Image.open(icons/'controlseat.png').size
image=Image.open(sys.argv[1]).convert('RGBA')
label=image.resize(size,Image.Resampling.LANCZOS)
label.save(icons/'vehicle_controlseat.png')
# Preserve exactly sixteen logical pixels per axis; output 128px with solid 8x8 color blocks.
gui_dir=root/'src/main/resources/assets/vsie/textures/item/gui_icons'
gui=Image.open(gui_dir/'control_seat.png').convert('RGBA').resize((16,16),Image.Resampling.NEAREST)
# Replace only the central key/connector sign; retain the frame and lower blue seat/stem.
for y in range(5,10):
    background=(31,34,38,255) if y%2 else (43,48,54,255)
    for x in range(3,13): gui.putpixel((x,y),background)
wheel_pattern=['.###.','#...#','#####','#.#.#','.###.']
for y,row in enumerate(wheel_pattern):
    for x,pixel in enumerate(row):
        if pixel=='#': gui.putpixel((5+x,5+y),(255,255,255,255))
gui.putpixel((7,5),(103,225,231,255))
gui.resize((128,128),Image.Resampling.NEAREST).save(gui_dir/'vehicle_control_seat.png')
print('Inventory label:',size,'GUI: 128x128, sixteen logical pixels per axis')
