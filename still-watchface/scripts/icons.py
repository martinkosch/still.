"""Original monochrome pictograms; generated PNGs only, no font files."""
import io
from PIL import Image
import cairosvg
IC={
 'heart':'<path d="M12 20 4.7 12.7C-1 6.7 7 1.8 12 7c5-5.2 13-.3 7.3 5.7Z"/>',
 'steps':'<ellipse cx="7" cy="15.5" rx="3" ry="5" transform="rotate(-22 7 15.5)"/><ellipse cx="17" cy="8.5" rx="3" ry="5" transform="rotate(22 17 8.5)"/><path d="m4.9 17.1 4.9-1.6m4.9-5.5 4.8 1.7"/>',
 'battery':'<rect x="2" y="6.5" width="17.5" height="11" rx="2"/><path d="M22 10v4M5.5 12h10"/>',
 'wind':'<path d="M2 8h13a3 3 0 1 0-3-3M2 12h18a2.8 2.8 0 1 1-2.8 2.8M2 16h9a3 3 0 1 1-3 3"/>',
 'rain':'<path d="M12 3C10 6 5 11 5 15a7 7 0 0 0 14 0c0-4-5-9-7-12Z"/>',
 'umbrella':'<path d="M2 12a10 10 0 0 1 20 0H2Zm10 0v7a3 3 0 0 0 6 0M12 1v1"/>',
 'sunrise':'<path d="M2 18h20M6 15a6 6 0 0 1 12 0M12 3v6m-3-3 3-3 3 3M3 9l2 2m16-2-2 2"/>',
 'sunset':'<path d="M2 18h20M6 15a6 6 0 0 1 12 0M12 3v6m-3-3 3 3 3-3M3 9l2 2m16-2-2 2"/>',
 'moon':'<path d="M20.7 15.5A9 9 0 1 1 9 3.3a7.9 7.9 0 0 0 11.7 12.2Z"/>',
 'bed':'<path d="M2 20V6m0 11h20v3M2 14h20v3M5 14V9h5a2 2 0 0 1 2 2v3m0-4h7a3 3 0 0 1 3 3v1"/>',
 'clock':'<circle cx="12" cy="12" r="9"/><path d="M12 6v6l4 2"/>',
 'lungs':'<path d="M12 3v8m0-3-3 3m3-3 3 3M9 5C5 6 3 10 2 16c-.7 5 5 4 7 2V5Zm6 0c4 1 6 5 7 11 .7 5-5 4-7 2V5Z"/>',
 'thermometer':'<path d="M9 14V5a3 3 0 0 1 6 0v9a5 5 0 1 1-6 0Z M12 9v8"/><circle cx="12" cy="18" r="1.5"/>',
 'pulse':'<path d="M2 12h4l3-7 4 14 3-7h6"/>',
}

# Center the actual ink, not the SVG viewport. Transparent padding ensures the
# visual center stays aligned with the numeric or text line next to each icon.
def pictogram(name,size,color='#91B69A',raster_size=96):
    svg=f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="{color}" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round">{IC[name]}</svg>'
    a=Image.open(io.BytesIO(cairosvg.svg2png(bytestring=svg.encode(),output_width=raster_size,output_height=raster_size))).convert('RGBA')
    a=a.crop(a.getbbox()); a.thumbnail(((size-4)*4,(size-4)*4),Image.Resampling.LANCZOS)
    canvas=Image.new('RGBA',(size*4,size*4));canvas.alpha_composite(a,((canvas.width-a.width)//2,(canvas.height-a.height)//2))
    return canvas.resize((size,size),Image.Resampling.LANCZOS)
