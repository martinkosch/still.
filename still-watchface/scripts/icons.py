"""Raster compatibility exports from the canonical SVG pictograms."""
import io
from pathlib import Path
import xml.etree.ElementTree as ET

SVG_ROOT=Path(__file__).resolve().parents[1]/'shared/icons'
ET.register_namespace('', 'http://www.w3.org/2000/svg')

def svg_source(name,color=None):
    root=ET.fromstring((SVG_ROOT/(name+'.svg')).read_text())
    if color is not None: root.set('stroke',color)
    return ET.tostring(root,encoding='unicode')

def rasterize(name,width,height=None,color=None):
    """Produce a device compatibility image from an editable vector master."""
    from PIL import Image
    import cairosvg
    data=cairosvg.svg2png(bytestring=svg_source(name,color).encode(),
                         output_width=width,output_height=height or width)
    return Image.open(io.BytesIO(data)).convert('RGBA')

# Preserve the library's shared grid and stroke proportions. The SVG master
# contains any translation needed for optical centering, without scaling paths.
def pictogram(name,size,color='#91B69A',raster_size=96):
    from PIL import Image
    a=rasterize(name,max(raster_size,size*4),color=color)
    return a.resize((size,size),Image.Resampling.LANCZOS)
