"""Run on a private desktop with Playwright and Pillow installed."""
import argparse, os
from pathlib import Path
from urllib.parse import urlsplit
from playwright.sync_api import sync_playwright
from zip_preflight import validate

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--profile", required=True, type=Path)
    p.add_argument("--zip", type=Path)
    p.add_argument("--count", type=int)
    p.add_argument("--product-id")
    a=p.parse_args()
    profile=a.profile.expanduser().resolve()
    if profile.is_relative_to(Path(__file__).resolve().parents[1]):
        p.error("Keep browser profile outside public repository")
    profile.mkdir(mode=0o700, parents=True, exist_ok=True)
    if a.zip:
        if not a.product_id or not a.product_id.isdigit() or a.count not in (8,16,24,40):
            p.error("Existing pending product ID and count required")
        with a.zip.open("rb") as f:
            raw=f.read(60000000)
        digest=validate(raw,a.count)
    with sync_playwright() as pw:
        ctx=pw.chromium.launch_persistent_context(str(profile),headless=False)
        try:
            page=ctx.pages[0] if ctx.pages else ctx.new_page()
            page.goto("https://creator.line.me/")
            input("Complete official login if needed; open the intended existing draft upload page, then press Enter: ")
            if not a.zip:
                print("Browser profile saved on normal close; authentication not independently verified.")
                return
            pages=[x for x in ctx.pages if urlsplit(x.url).hostname=="creator.line.me" and a.product_id in urlsplit(x.url).path.split("/")]
            if len(pages)!=1:
                raise RuntimeError("Cannot uniquely identify requested official product page")
            page=pages[0]
            field=page.locator('input[type=file][accept*="zip" i]')
            if field.count()!=1:
                raise RuntimeError("Cannot uniquely identify ZIP input")
            if input("Confirm this is the correct unsubmitted draft (type product ID): ")!=a.product_id:
                raise RuntimeError("Cancelled")
            field.set_input_files({"name":a.zip.name,"mimeType":"application/zip","buffer":raw})
            print("ZIP selected, SHA256:",digest,"; official acceptance not verified")
            input("Verify official upload result manually; no automatic submission. Press Enter to close.")
        finally:
            ctx.close()
if __name__=="__main__":
    main()
