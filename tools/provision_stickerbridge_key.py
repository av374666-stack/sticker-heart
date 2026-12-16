#!/usr/bin/env python3
"""One-time local setup, only with an authenticated GitHub owner/collaborator.
Never paste the bundle into chat, source code, arguments, or logs. Encrypted backup requires a private recovery passphrase.
The generated certificate fingerprint (public) is the only value printed.
"""
import argparse, base64, getpass, hashlib, json, os, pathlib, secrets, subprocess, tempfile
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

REPO="av374666-stack/sticker-heart"
SECRET="STICKERBRIDGE_SIGNING_BUNDLE"
ROOT=pathlib.Path(__file__).resolve().parents[1]

def b64(b):return base64.b64encode(b).decode("ascii")
def un64(s):return base64.b64decode(s,validate=True)
def derive(passphrase,salt):
    return hashlib.scrypt(passphrase.encode("utf-8"),salt=salt,n=2**15,r=8,p=1,maxmem=128*1024**2,dklen=32)

def backup_create(path, bundle, passphrase):
    salt=secrets.token_bytes(16)
    nonce=secrets.token_bytes(12)
    cipher=AESGCM(derive(passphrase,salt)).encrypt(nonce,bundle,b"StickerBridge stable signing backup v1")
    data=json.dumps({"format":1,"salt":b64(salt),"nonce":b64(nonce),"ciphertext":b64(cipher)}).encode()
    fd=os.open(path,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
    with os.fdopen(fd,"wb") as f:f.write(data);f.flush();os.fsync(f.fileno())

def backup_read(path, passphrase):
    obj=json.loads(path.read_text())
    if obj["format"]!=1:raise ValueError("Backup format")
    return AESGCM(derive(passphrase,un64(obj["salt"]))).decrypt(un64(obj["nonce"]),un64(obj["ciphertext"]),b"StickerBridge stable signing backup v1")

def gh_ready():
    mode=ROOT/"android-bridge/signing/stable-signing-mode"
    if not mode.is_file() or mode.read_text().strip()!="server-owned":
        raise SystemExit("Server-owned signing is not selected; never create a competing signing identity")
    result=subprocess.run(["gh","secret","list","--repo",REPO,"--json","name"],
        stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,text=True)
    if result.returncode:raise SystemExit("Authenticated GitHub Actions secret-write access is required; no key generated.")
    if any(x["name"]==SECRET for x in json.loads(result.stdout)):
        raise SystemExit("Signing secret already exists. Refusing to overwrite or rotate the installed-app key.")

def fingerprint(bundle):
    obj=json.loads(bundle)
    with tempfile.TemporaryDirectory(prefix="stickerbridge-cert-") as d:
        p=pathlib.Path(d)/"key.p12";p.write_bytes(un64(obj["pkcs12_b64"]));p.chmod(0o600)
        env=dict(os.environ,SB_KEY_PASSWORD=obj["password"])
        cert=subprocess.run(["keytool","-exportcert","-alias","stickerbridge","-keystore",str(p),
            "-storepass:env","SB_KEY_PASSWORD"],env=env,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,check=True).stdout
        return hashlib.sha256(cert).hexdigest()

def generate():
    password=secrets.token_urlsafe(48)
    with tempfile.TemporaryDirectory(prefix="stickerbridge-private-signing-") as d:
        p=pathlib.Path(d)/"key.p12"
        env=dict(os.environ,SB_KEY_PASSWORD=password)
        subprocess.run(["keytool","-genkeypair","-alias","stickerbridge","-keyalg","RSA","-keysize","3072",
            "-validity","10000","-dname","CN=StickerBridge AI, O=Sticker Heart","-storetype","PKCS12",
            "-keystore",str(p),"-storepass:env","SB_KEY_PASSWORD","-keypass:env","SB_KEY_PASSWORD"],
            env=env,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,check=True)
        return json.dumps({"pkcs12_b64":b64(p.read_bytes()),"password":password},separators=(",",":")).encode()

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--backup",required=True,type=pathlib.Path,help="Private encrypted recovery backup, outside the repository")
    args=parser.parse_args()
    path=args.backup.resolve()
    if path.is_relative_to(ROOT):raise SystemExit("Do not store a signing backup under the repository")
    gh_ready()
    old_umask=os.umask(0o077)
    try:
        passphrase=getpass.getpass("Private recovery passphrase (at least 16 characters; do not share): ")
        if len(passphrase)<16:raise SystemExit("Recovery passphrase too short")
        if path.exists():bundle=backup_read(path,passphrase)
        else:
            if passphrase!=getpass.getpass("Confirm recovery passphrase: "):raise SystemExit("Passphrases differ")
            bundle=generate()
            backup_create(path,bundle,passphrase)
        pin=fingerprint(bundle)
        # The remote encrypted repository secret is set through stdin, not arguments/logs.
        entered=subprocess.run(["gh","secret","set",SECRET,"--repo",REPO],input=bundle,
            stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        if entered.returncode:raise SystemExit("Secret setup failed; keep encrypted recovery backup and retry with authorization.")
        print("Secret configured. Commit only this PUBLIC certificate SHA-256 pin:",pin)
        print("Keep the encrypted backup and recovery passphrase in separate private storage.")
    finally:os.umask(old_umask)
if __name__=="__main__":main()

