"""Offline batch validation. No network, upload or submission."""
import argparse
import hashlib
import json
from pathlib import Path
from zip_preflight import validate

EXPECTED = {"traffic":24,"blessing":16,"daily":8,"deity1":40,"deity2":24}

def canonical_product(value):
    if isinstance(value, bool) or not isinstance(value, (str, int)):
        raise ValueError("Invalid product ID")
    value = str(value)
    if not value.isascii() or not value.isdigit() or value.startswith("0"):
        raise ValueError("Product ID must be canonical positive ASCII digits")
    return value

def prepare(manifest, root, excluded):
    root = root.resolve()
    excluded = {canonical_product(value) for value in excluded}
    if not excluded:
        raise ValueError("Verified excluded product ID required")
    if not isinstance(manifest, dict) or set(manifest) != set(EXPECTED):
        raise ValueError("Exactly five pending series required")
    seen_ids, seen_hashes, result = set(), set(), []
    for series, count in EXPECTED.items():
        item = manifest[series]
        if not isinstance(item, dict) or not isinstance(item.get("zip"), str) or not item["zip"].strip() or "product_id" not in item:
            raise ValueError("Invalid series manifest entry")
        # Reject known published series by title as a second guard, independent of ID.
        title = item.get("title", "")
        if not isinstance(title, str):
            raise ValueError("Invalid series title")
        normalized = "".join(c for c in title.casefold() if c.isalnum())
        if "軍人日常篇" in normalized or "militarylife" in normalized:
            raise ValueError("Published Military Life series must not be submitted again")
        product = canonical_product(item["product_id"])
        if not product.isascii() or not product.isdigit() or product in excluded or product in seen_ids:
            raise ValueError("Invalid, excluded or duplicate product ID")
        relative = Path(item["zip"])
        if relative.is_absolute() or ".." in relative.parts:
            raise ValueError("ZIP path must be relative to private input folder")
        path = (root / relative).resolve()
        if not path.is_relative_to(root) or path.suffix.lower() != ".zip":
            raise ValueError("ZIP must be inside private input folder")
        with path.open("rb") as f:
            raw = f.read(60000001)
        if len(raw)>60000000:
            raise ValueError("ZIP too large")
        digest = hashlib.sha256(raw).hexdigest()
        if validate(raw,count)!=digest or digest in seen_hashes:
            raise ValueError("Invalid or duplicate ZIP")
        seen_ids.add(product)
        seen_hashes.add(digest)
        result.append({"series":series,"count":count,"product_id":product,"sha256":digest,"state":"preflight_only"})
    return result

def main():
    p=argparse.ArgumentParser()
    p.add_argument("manifest",type=Path)
    p.add_argument("--private-root",type=Path,required=True)
    p.add_argument("--exclude-product",action="append",required=True)
    a=p.parse_args()
    root=a.private_root.resolve()
    repo=Path(__file__).resolve().parents[1]
    if root.is_relative_to(repo) or a.manifest.resolve().is_relative_to(repo):
        p.error("Keep private ZIPs and manifest outside public repository")
    try:
        result = prepare(json.loads(a.manifest.read_text(encoding="utf-8")), root, set(a.exclude_product))
    except (OSError, UnicodeError, ValueError, TypeError, KeyError):
        p.exit(1, "Private batch preflight failed; check manifest, product IDs and ZIP integrity. No submission performed.\n")
    print(json.dumps(result, indent=2))

if __name__=="__main__":
    main()
