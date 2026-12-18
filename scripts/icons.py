import cairosvg
from PIL import Image
from pathlib import Path

cairosvg.svg2png(url='assets/fin.svg', write_to='assets/fin.png', output_width=1024, output_height=1024)
image = Image.open('assets/fin.png')
image.save('assets/fin.icns')
image.save('assets/fin.ico', sizes=[(n,n) for n in [16,24,32,48,64,128,256]])
folder = Path('android/src/main/res/drawable-nodpi')
folder.mkdir(parents=True,exist_ok=True)
image.resize((192,192)).save(folder / 'fin.png')
