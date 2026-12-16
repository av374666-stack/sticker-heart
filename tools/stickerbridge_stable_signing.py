#!/usr/bin/env python3
"""Build and verify a signed stable APK; no secret contents are printed or archived."""
import base64, binascii, hashlib, json, os, pathlib, re, shutil, subprocess, tempfile
ROOT=pathlib.Path(__file__).resolve().parents[1]
PIN=ROOT/"android-bridge/signing/stable-cert.sha256"
PACKAGE="tw.stickerheart.verification.stable"
SECRET="STICKERBRIDGE_SIGNING_BUNDLE"

def pin_value(path=PIN):
    value=path.read_text(encoding="utf-8").strip().lower()
    if not re.fullmatch(r"[0-9a-f]{64}",value):
        raise ValueError("Stable certificate not provisioned")
    return value

def parse_bundle(value):
    raw=json.loads(value)
    if set(raw)!={"pkcs12_b64","password"} or not isinstance(raw["password"],str):
        raise ValueError("Invalid signing bundle")
    if not re.fullmatch(r"[A-Za-z0-9_-]{32,128}",raw["password"]):
        raise ValueError("Invalid signing password format")
    if not isinstance(raw["pkcs12_b64"],str) or len(raw["pkcs12_b64"])>45000:
        raise ValueError("Invalid keystore length")
    data=base64.b64decode(raw["pkcs12_b64"],validate=True)
    if not 500<=len(data)<=32000:raise ValueError("Invalid keystore size")
    return data,raw["password"]

def verify_apk(apk, sdk_tools, expected_pin, expected_version):
    # Do not trust a filename, build exit status, or a debug signature.
    result=subprocess.run([str(sdk_tools/"apksigner"),"verify","--verbose","--print-certs",str(apk)],
        capture_output=True,text=True,check=True)
    digests=re.findall(r"Signer #\d+ certificate SHA-256 digest:\s*([0-9a-fA-F]+)",result.stdout)
    if len(digests)!=1 or digests[0].lower()!=expected_pin:
        raise ValueError("APK certificate does not match pinned stable key")
    meta=subprocess.run([str(sdk_tools/"aapt"),"dump","badging",str(apk)],
        capture_output=True,text=True,check=True).stdout
    match=re.search(r"^package: name='([^']+)' versionCode='(\d+)'",meta,re.M)
    if not match or match.group(1)!=PACKAGE or int(match.group(2))!=expected_version:
        raise ValueError("APK identity/version mismatch")
    if re.search(r"^application-debuggable",meta,re.M):raise ValueError("Debuggable APK refused")
    return {"package":PACKAGE,"versionCode":expected_version,"certificate_sha256":expected_pin,
            "apk_sha256":hashlib.sha256(apk.read_bytes()).hexdigest()}

def main():
    if os.environ.get("GITHUB_REF")!="refs/heads/main":
        raise SystemExit("Stable signing is restricted to main")
    if (ROOT/"android-bridge/signing/stable-signing-mode").read_text().strip()!="server-owned":
        raise SystemExit("Server-owned signing is not selected; never rotate a device-owned identity")
    expected=pin_value()
    # One monotonically increasing release stream; run retries retain the same code.
    version=1000+int(os.environ["GITHUB_RUN_NUMBER"])
    if not 1001<=version<=2100000000:raise ValueError("Version out of range")
    value=os.environ.pop(SECRET,None)
    if not value:raise SystemExit("Stable signing secret is missing")
    try: key,password=parse_bundle(value)
    except (ValueError,TypeError,KeyError,binascii.Error):
        raise SystemExit("Stable signing secret format rejected")
    del value
    sdk=pathlib.Path(os.environ["ANDROID_HOME"])/"build-tools"/"35.0.0"
    output=ROOT/"android-bridge/stable-output"
    if output.exists():shutil.rmtree(output)
    apk_dir=ROOT/"android-bridge/app/build/outputs/apk/release"
    if apk_dir.exists():shutil.rmtree(apk_dir)
    with tempfile.TemporaryDirectory(prefix="stickerbridge-signing-",dir=os.environ.get("RUNNER_TEMP")) as d:
        p=pathlib.Path(d)/"release.p12"
        fd=os.open(p,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
        with os.fdopen(fd,"wb") as out:out.write(key)
        env=dict(os.environ,STICKERBRIDGE_KEYSTORE=str(p),STICKERBRIDGE_KEYSTORE_PASSWORD=password,
                 STICKERBRIDGE_REQUIRE_SIGNING="1",STICKERBRIDGE_VERSION_CODE=str(version))
        # Suppress Gradle output on this secret-bearing step. Failure is never eligible for publication.
        run=subprocess.run(["gradle","--no-daemon","-p",str(ROOT/"android-bridge"),"assembleRelease"],
            env=env,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        if run.returncode:raise SystemExit("Secure release build failed")
        apks=list(apk_dir.glob("*.apk"))
        if len(apks)!=1:raise SystemExit("Expected exactly one release APK")
        evidence=verify_apk(apks[0],sdk,expected,version)
        output.mkdir(parents=True)
        dest=output/f"StickerBridge_AI_3.0_{version}.apk"
        shutil.copyfile(apks[0],dest)
        evidence.update({"source_sha":os.environ["GITHUB_SHA"],"apk":dest.name,
                         "note":"Signed build only; not evidence of installation or LINE submission."})
        (output/"release-evidence.json").write_text(json.dumps(evidence,indent=2)+"\n")
        print("Verified pinned certificate, package, version, non-debuggable APK and SHA-256.")
if __name__=="__main__":main()

