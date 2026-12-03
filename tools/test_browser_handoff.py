"""Local browser file-input test; never uploads to LINE or another server."""
import argparse, base64, hashlib, zipfile
from playwright.sync_api import sync_playwright

def main():
    p=argparse.ArgumentParser()
    p.add_argument("package")
    p.add_argument("--chromium", default=None)
    a=p.parse_args()
    with sync_playwright() as pw:
        browser=pw.chromium.launch(executable_path=a.chromium,headless=True)
        try:
            page=browser.new_page()
            page.set_content('<input type=file accept=".zip">')
            with zipfile.ZipFile(a.package) as z:
                names=[n for n in z.namelist() if n.endswith(".zip")]
                if len(names)!=5: raise ValueError("Expected five pending ZIPs")
                for name in names:
                    raw=z.read(name)
                    page.locator("input").set_input_files({"name":name,"mimeType":"application/zip","buffer":raw})
                    actual=page.locator("input").evaluate('async el => await new Promise((resolve,reject)=>{const r=new FileReader();r.onload=()=>resolve(r.result.split(",")[1]);r.onerror=reject;r.readAsDataURL(el.files[0])})')
                    if hashlib.sha256(base64.b64decode(actual)).digest()!=hashlib.sha256(raw).digest():
                        raise ValueError("Browser file hash mismatch")
                    print(name,len(raw),"SHA256 MATCH")
        finally:
            browser.close()
if __name__=="__main__":
    main()
