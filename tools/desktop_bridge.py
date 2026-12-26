"""Run on a private desktop with Playwright and Pillow installed."""
import argparse, os, sqlite3, hashlib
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
    p.add_argument("--draft-url", help="Exact official draft URL obtained from product management")
    a=p.parse_args()
    profile=a.profile.expanduser().resolve()
    if profile.is_relative_to(Path(__file__).resolve().parents[1]):
        p.error("Keep browser profile outside public repository")
    profile.mkdir(mode=0o700, parents=True, exist_ok=True)
    ledger=sqlite3.connect(profile / 'handoff.sqlite3')
    ledger.execute('CREATE TABLE IF NOT EXISTS handoff (product TEXT PRIMARY KEY, digest TEXT UNIQUE NOT NULL, state TEXT NOT NULL)')
    ledger.commit()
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
            target=a.draft_url or 'https://creator.line.me/'
            u=urlsplit(target)
            if u.scheme!='https' or u.netloc!='creator.line.me':
                raise ValueError('Only official HTTPS creator.line.me URLs allowed')
            page.goto(target)
            if urlsplit(page.url).hostname=='access.line.me':
                print('Official login required; no upload attempted before authorization.')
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
            # Reserve before any external side effect; uncertain attempts require reconciliation.
            with ledger:
                ledger.execute("INSERT INTO handoff VALUES (?, ?, 'pending_verification')",(a.product_id,digest))
            field.set_input_files({"name":a.zip.name,"mimeType":"application/zip","buffer":raw})
            actual=field.evaluate("""async el => {const f=el.files[0]; if(!f)return null; const b=await crypto.subtle.digest('SHA-256',await f.arrayBuffer());return Array.from(new Uint8Array(b),x=>x.toString(16).padStart(2,'0')).join('')}""")
            if actual!=digest:
                raise RuntimeError("File selection not independently confirmed; reconcile official draft before retry")
            with ledger:
                ledger.execute("UPDATE handoff SET state='browser_hash_verified' WHERE product=?",(a.product_id,))
            print("ZIP selected, SHA256:",digest,"; official acceptance not verified")
            input("Verify official upload result manually; no automatic submission. Press Enter to close.")
        finally:
            ctx.close()
            ledger.close()
if __name__=="__main__":
    main()
