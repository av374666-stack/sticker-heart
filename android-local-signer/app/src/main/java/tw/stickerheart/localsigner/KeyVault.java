package tw.stickerheart.localsigner;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.X509Certificate;
import java.security.spec.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

/** No export of an unencrypted private key. Backup recovery password is never persisted. */
final class KeyVault {
    static final String ALIAS = "stickerbridge.device.signer.wrap.v1";
    static final byte[] DOMAIN = "StickerBridge recovery v1".getBytes(StandardCharsets.US_ASCII);
    static final byte[] DRAFT_DOMAIN = "StickerBridge pending backup v1".getBytes(StandardCharsets.US_ASCII);
    static final byte[] DEVICE_DOMAIN = "StickerBridge device vault v1".getBytes(StandardCharsets.US_ASCII);
    static final int ITERATIONS = 600_000, LIMIT = 64 * 1024;
    private static final SecureRandom RNG = new SecureRandom();
    static final class Identity {
        final PrivateKey key; final X509Certificate cert;
        Identity(PrivateKey k, X509Certificate c) { key=k; cert=c; }
        String pin() throws GeneralSecurityException { return hex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded())); }
    }
    private final AtomicFile store, draft;
    KeyVault(Context ctx) {
        store = new AtomicFile(new File(ctx.getNoBackupFilesDir(), "stable-signing.vault"));
        draft = new AtomicFile(new File(ctx.getNoBackupFilesDir(), "pending-signing.vault"));
    }
    boolean hasDraft() { return draft.getBaseFile().exists() || new File(draft.getBaseFile()+".bak").exists(); }
    static final class Draft {
        final Identity identity; final byte[] backup;
        Draft(Identity identity,byte[] backup){this.identity=identity;this.backup=backup;}
    }
    /** Persist before opening external DocumentsUI: no cleartext key or recovery password on disk. */
    synchronized void stage(Identity id,byte[] backup)throws Exception {
        if(exists()||hasDraft())throw new IllegalStateException("Existing or pending identity");
        if(backup==null||backup.length<32||backup.length>LIMIT/2)throw new IOException("Invalid pending backup");
        byte[] identity=plaintext(id), plain=null;
        try {
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(DataOutputStream d=new DataOutputStream(out)){d.writeInt(identity.length);d.write(identity);d.writeInt(backup.length);d.write(backup);}
            plain=out.toByteArray(); Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE,deviceKey(true));c.updateAAD(DRAFT_DOMAIN);
            byte[] encrypted=c.doFinal(plain);FileOutputStream f=null;
            try{f=draft.startWrite();f.write(c.getIV());f.write(encrypted);draft.finishWrite(f);f=null;}
            finally{if(f!=null)draft.failWrite(f);}
        }finally{Arrays.fill(identity,(byte)0);if(plain!=null)Arrays.fill(plain,(byte)0);}
    }
    synchronized Draft readDraft()throws Exception{
        if(exists()||!hasDraft())throw new IllegalStateException("No eligible pending identity");
        byte[] bytes;try(InputStream in=draft.openRead()){bytes=readLimited(in,LIMIT);}
        if(bytes.length<29)throw new GeneralSecurityException("Invalid pending vault");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,deviceKey(false),new GCMParameterSpec(128,Arrays.copyOf(bytes,12)));c.updateAAD(DRAFT_DOMAIN);
        byte[] plain=c.doFinal(bytes,12,bytes.length-12), identity=null;
        try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(plain))){
            identity=readField(d,LIMIT/2);byte[] backup=readField(d,LIMIT/2);if(d.read()!=-1)throw new GeneralSecurityException("Trailing pending data");return new Draft(parse(identity),backup);
        }finally{Arrays.fill(plain,(byte)0);if(identity!=null)Arrays.fill(identity,(byte)0);}
    }
    synchronized void activateDraft(byte[] readback)throws Exception{
        Draft p=readDraft(); if(!MessageDigest.isEqual(p.backup,readback))throw new SecurityException("Backup readback mismatch");
        saveNew(p.identity); if(!p.identity.pin().equals(load().pin()))throw new GeneralSecurityException("Vault verification failed");
        draft.delete();
    }
    boolean exists() { return store.getBaseFile().exists() || new File(store.getBaseFile()+".bak").exists(); }
    static Identity generate() throws Exception {
        KeyPairGenerator g=KeyPairGenerator.getInstance("RSA"); g.initialize(3072,RNG); KeyPair p=g.generateKeyPair();
        X500Name name=new X500Name("CN=StickerBridge AI Device Release,O=Sticker Heart");
        Date start=new Date(System.currentTimeMillis()-86400000L), end=new Date(System.currentTimeMillis()+30L*365*86400000L);
        X509Certificate cert=new JcaX509CertificateConverter().getCertificate(new JcaX509v3CertificateBuilder(name,new BigInteger(160,RNG).setBit(159),start,end,name,p.getPublic()).build(new JcaContentSignerBuilder("SHA256withRSA").build(p.getPrivate())));
        cert.verify(p.getPublic()); return new Identity(p.getPrivate(),cert);
    }
    private static byte[] plaintext(Identity id) throws Exception {
        byte[] key=id.key.getEncoded(), cert=id.cert.getEncoded();
        if(key==null)throw new GeneralSecurityException("Key unavailable");
        try(ByteArrayOutputStream out=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(out)) {d.writeInt(key.length);d.write(key);d.writeInt(cert.length);d.write(cert);d.flush();return out.toByteArray();} finally {Arrays.fill(key,(byte)0);}
    }
    private static Identity parse(byte[] plain) throws Exception {
        try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(plain))) {
            byte[] key=readField(d,16384), cert=readField(d,16384); if(d.read()!=-1)throw new GeneralSecurityException("Trailing data");
            try { PrivateKey k=KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(key)); X509Certificate c=(X509Certificate)java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(cert));
                c.verify(c.getPublicKey()); c.checkValidity();
                Signature s=Signature.getInstance("SHA256withRSA"); s.initSign(k); s.update(DOMAIN); byte[] sig=s.sign();s.initVerify(c);s.update(DOMAIN);if(!s.verify(sig))throw new GeneralSecurityException("Key/cert mismatch");return new Identity(k,c);
            }finally{Arrays.fill(key,(byte)0);}
        }
    }
    static byte[] readField(DataInputStream d,int max) throws IOException { int n=d.readInt();if(n<=0||n>max)throw new IOException("Bad field length");byte[] b=new byte[n];d.readFully(b);return b; }
    static byte[] readLimited(InputStream in,int limit)throws IOException {try(ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>limit)throw new IOException("File too large");out.write(b,0,n);}return out.toByteArray();}}
    static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
    private static SecretKey passwordKey(char[] pass,byte[] salt)throws Exception {if(pass.length<16||pass.length>256)throw new GeneralSecurityException("Password length");PBEKeySpec spec=new PBEKeySpec(pass,salt,ITERATIONS,256);byte[] raw=null;try{raw=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();return new SecretKeySpec(raw,"AES");}finally{spec.clearPassword();if(raw!=null)Arrays.fill(raw,(byte)0);}}
    static byte[] backup(Identity id,char[] pass)throws Exception {byte[] salt=new byte[16];RNG.nextBytes(salt);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,passwordKey(pass,salt));c.updateAAD(DOMAIN);byte[] plain=plaintext(id);try{byte[] encrypted=c.doFinal(plain);try(ByteArrayOutputStream o=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(o)){d.writeInt(0x53425231);d.write(salt);d.write(c.getIV());d.writeInt(encrypted.length);d.write(encrypted);return o.toByteArray();}}finally{Arrays.fill(plain,(byte)0);}}
    static Identity recover(byte[] bytes,char[] pass)throws Exception {if(bytes.length>LIMIT)throw new IOException("Backup size");try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(bytes))){if(d.readInt()!=0x53425231)throw new IOException("Backup format");byte[] salt=new byte[16],iv=new byte[12];d.readFully(salt);d.readFully(iv);byte[] ciphertext=readField(d,LIMIT);if(d.read()!=-1)throw new IOException("Trailing data");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,passwordKey(pass,salt),new GCMParameterSpec(128,iv));c.updateAAD(DOMAIN);byte[] plain=c.doFinal(ciphertext);try{return parse(plain);}finally{Arrays.fill(plain,(byte)0);}}}
    private SecretKey deviceKey(boolean create)throws Exception {KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(!ks.containsAlias(ALIAS)){if(!create)throw new GeneralSecurityException("Device wrapping key missing; restore backup");KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());g.generateKey();}return (SecretKey)ks.getKey(ALIAS,null);}
    synchronized void saveNew(Identity id)throws Exception {if(exists())throw new IllegalStateException("Existing key must never be replaced");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,deviceKey(true));c.updateAAD(DEVICE_DOMAIN);byte[] p=plaintext(id);FileOutputStream f=null;try{byte[] encrypted=c.doFinal(p);f=store.startWrite();f.write(c.getIV());f.write(encrypted);store.finishWrite(f);f=null;}finally{if(f!=null)store.failWrite(f);Arrays.fill(p,(byte)0);}}
    synchronized Identity load()throws Exception {if(!exists())throw new FileNotFoundException("No existing identity");byte[] b;try(InputStream in=store.openRead()){b=readLimited(in,LIMIT);}if(b.length<29)throw new GeneralSecurityException("Invalid device vault");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,deviceKey(false),new GCMParameterSpec(128,Arrays.copyOf(b,12)));c.updateAAD(DEVICE_DOMAIN);byte[] plain=c.doFinal(b,12,b.length-12);try{return parse(plain);}finally{Arrays.fill(plain,(byte)0);}}
}
