"""Provider-neutral release contract. No provider or official submission is simulated."""
from dataclasses import dataclass
from datetime import datetime, timezone
from urllib.parse import urlparse

CAPABILITIES = (
    "multilingual_transcription", "generative_imagination", "trend_grounding",
    "3d_motion_audio", "phoneme_alignment", "line_submission", "production_deployment",
)

@dataclass(frozen=True)
class Evidence:
    capability: str
    provider: str
    artifact_id: str
    verified_at: str
    source_url: str
    production: bool = False

def verified(e: Evidence) -> bool:
    if not isinstance(e, Evidence) or e.production is not True:
        return False
    if not all(isinstance(v, str) for v in (e.capability, e.provider, e.artifact_id, e.verified_at, e.source_url)):
        return False
    if e.capability not in CAPABILITIES:
        return False
    if not e.provider.strip() or not e.artifact_id.strip():
        return False
    if any(x in e.provider.lower() for x in ("mock", "fixture", "simulation")):
        return False
    try:
        t = datetime.fromisoformat(e.verified_at.replace("Z", "+00:00"))
        u = urlparse(e.source_url)
        return t.tzinfo is not None and t <= datetime.now(timezone.utc) and u.scheme == "https" and bool(u.hostname) and not u.username and not u.password
    except (ValueError, TypeError):
        return False

def release_status(evidence):
    # Metadata is a prerequisite, not independent proof of provider execution.
    return {c: any(verified(e) and e.capability == c for e in evidence) for c in CAPABILITIES}
