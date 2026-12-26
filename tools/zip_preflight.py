import zipfile, io, hashlib, struct
from PIL import Image
def validate(raw, expected):
    if expected not in (8,16,24,32,40) or len(raw)>=60000000:
        raise ValueError("size/count")
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        names=z.namelist()
        required={"main.png","tab.png"}|{f"{i:02}.png" for i in range(1,expected+1)}
        if len(names)!=len(required) or set(names)!=required:
            raise ValueError("names")
        for info in z.infolist():
            if info.file_size>1000000 or info.flag_bits&1:
                raise ValueError("entry size/encryption")
            data=z.read(info)
            if len(data)<33 or data[:8]!=b'\x89PNG\r\n\x1a\n' or data[12:16]!=b'IHDR':
                raise ValueError("PNG header")
            w,h=struct.unpack(">II",data[16:24])
            if info.filename=="main.png": ok=(w,h)==(240,240)
            elif info.filename=="tab.png": ok=(w,h)==(96,74)
            else: ok=0<w<=370 and 0<h<=320 and w%2==0 and h%2==0
            if not ok: raise ValueError("dimensions")
            with Image.open(io.BytesIO(data)) as im:
                if im.format != "PNG": raise ValueError("format")
                im.verify()
            with Image.open(io.BytesIO(data)) as im:
                im.load()
                if im.size != (w,h) or getattr(im, 'n_frames', 1) != 1:
                    raise ValueError("static PNG required")
    return hashlib.sha256(raw).hexdigest()
if __name__=="__main__":
    import argparse
    p=argparse.ArgumentParser(description="Local ZIP CRC and PNG header preflight; full PNG decoding; not submission")
    p.add_argument("zip")
    p.add_argument("count",type=int)
    a=p.parse_args()
    with open(a.zip,"rb") as f: print(validate(f.read(60000000),a.count))
