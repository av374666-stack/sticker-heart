"""Private desktop batch handoff. Does not submit or claim server acceptance."""
import argparse, json, sqlite3, hashlib
from pathlib import Path
from urllib.parse import urlsplit
from batch_preflight import prepare
from playwright.sync_api import sync_playwright

def official(url, product):
    # Reject ambiguous paths before browser URL normalization.
    if not isinstance(url, str) or not isinstance(product, str) or any(ord(c) <= 32 or ord(c) == 127 for c in url):
        return False
    try:
        u = urlsplit(url)
    except ValueError:
        return False
    parts = u.path.split("/")
    return (u.scheme == "https" and u.netloc == "creator.line.me"
            and product.isascii() and product.isdigit() and not product.startswith("0")
            and product in parts and not any(p in (".", "..") for p in parts)
            and "%" not in u.path and "\\" not in u.path)

def main():
    p=argparse.ArgumentParser()
    p.add_argument("manifest",type=Path)
    p.add_argument("--private-root",type=Path,required=True)
    p.add_argument("--profile",type=Path,required=True)
    p.add_argument("--exclude-product",action="append",required=True)
    a=p.parse_args()
    root, profile=a.private_root.resolve(),a.profile.resolve()
    repo=Path(__file__).resolve().parents[1]
    if any(x.is_relative_to(repo) for x in (root,profile,a.manifest.resolve())):
        p.error("Private files must stay outside public repository")
    manifest=json.loads(a.manifest.read_text(encoding="utf-8"))
    jobs=prepare(manifest,root,set(a.exclude_product))
    for job in jobs:
        if not official(manifest[job["series"]]["draft_url"],job["product_id"]):
            raise ValueError("Invalid official draft URL")
    profile.mkdir(mode=0o700,parents=True,exist_ok=True)
    db=sqlite3.connect(profile/"handoff.sqlite3")
    try:
        db.execute("CREATE TABLE IF NOT EXISTS handoff (product TEXT PRIMARY KEY, digest TEXT UNIQUE NOT NULL, state TEXT NOT NULL)")
        db.commit()
        with sync_playwright() as pw:
            ctx=pw.chromium.launch_persistent_context(str(profile),headless=False)
            try:
                page=ctx.pages[0] if ctx.pages else ctx.new_page()
                for job in jobs:
                    product,digest=job["product_id"],job["sha256"]
                    if db.execute("SELECT 1 FROM handoff WHERE product=? OR digest=?",(product,digest)).fetchone():
                        print(product,"SKIPPED: reconcile prior attempt")
                        continue
                    item=manifest[job["series"]]
                    page.goto(item["draft_url"])
                    if not official(page.url,product):
                        input("Official login or navigation required. Complete it in browser and press Enter: ")
                    if not official(page.url,product):
                        raise RuntimeError("Draft not reached; stopping batch")
                    field=page.locator('input[type=file][accept*="zip" i]')
                    if field.count()!=1:
                        raise RuntimeError("ZIP field not uniquely identified")
                    if input("Confirm unsubmitted draft "+product+" by typing its ID: ")!=product:
                        raise RuntimeError("Cancelled")
                    # Recheck containment after the interactive login/confirmation wait.
                    source = (root / item["zip"]).resolve()
                    if not source.is_relative_to(root) or source.suffix.lower() != ".zip":
                        raise RuntimeError("Private ZIP location changed; stopping batch")
                    with source.open("rb") as f:
                        raw=f.read(60000001)
                    if len(raw) > 60000000:
                        raise RuntimeError("Private ZIP exceeds size limit")
                    if hashlib.sha256(raw).hexdigest()!=digest:
                        raise RuntimeError("ZIP changed after preflight")
                    if not official(page.url, product) or field.count() != 1:
                        raise RuntimeError("Official draft changed during confirmation; stopping batch")
                    with db:
                        db.execute("INSERT INTO handoff VALUES (?, ?, 'pending_verification')",(product,digest))
                    field.set_input_files({"name":Path(item["zip"]).name,"mimeType":"application/zip","buffer":raw})
                    actual=field.evaluate("""async el => {const f=el.files[0];if(!f)return null;return Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',await f.arrayBuffer())),x=>x.toString(16).padStart(2,'0')).join('')}""")
                    if actual!=digest:
                        raise RuntimeError("Uncertain handoff; reconcile before retry")
                    with db:
                        db.execute("UPDATE handoff SET state='browser_hash_verified' WHERE product=?",(product,))
                    if input("Inspect official upload result. Type NEXT to continue (not a submission): ")!="NEXT":
                        break
            finally:
                ctx.close()
    finally:
        db.close()

if __name__=="__main__":
    main()
