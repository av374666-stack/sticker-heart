"""StickerBridge AI 3.0 development release gate; never submits stickers."""
import json
import argparse
from pathlib import Path

TARGET_VERSION = "3.0"
REQUIRED = (
    "private_zip_integrity",
    "batch_integration_tests",
    "official_login_restart",
    "official_product_id_verification",
    "duplicate_submission_guard",
    "official_zip_acceptance",
    "official_submission_receipts",
    "android_end_to_end",
    "deployment_verification",
    "official_review_status_reconciliation",
    "authorized_sales_reporting",
    "safe_failure_recovery",
    "private_data_access_controls",
    "official_media_spec_verification",
    "animated_media_validation",
    "sound_media_validation",
    "original_audio_rights_and_preview",
    "media_packaging_static_regression",
    "ai_generation_provenance",
)
def assess(evidence):
    # Malformed manifests must fail closed rather than crash the release check.
    if not isinstance(evidence, dict):
        evidence = {}
    missing = [key for key in REQUIRED if not (
        isinstance(evidence.get(key), dict)
        and evidence[key].get("passed") is True
        and isinstance(evidence[key].get("reference"), str)
        and evidence[key]["reference"].strip()
    )]
    return {"target_version":TARGET_VERSION,"status":"development" if missing else "eligible_for_manual_release_review","missing":missing,
            "note":"Evidence references require independent verification; this gate does not verify external receipts."}
def main():
    p=argparse.ArgumentParser()
    p.add_argument("evidence",type=Path)
    a=p.parse_args()
    try:
        evidence=json.loads(a.evidence.read_text(encoding="utf-8"))
    except (OSError, UnicodeError, ValueError):
        evidence=None
    result=assess(evidence)
    print(json.dumps(result,indent=2))
    raise SystemExit(1 if result["missing"] else 0)
if __name__=="__main__":
    main()
