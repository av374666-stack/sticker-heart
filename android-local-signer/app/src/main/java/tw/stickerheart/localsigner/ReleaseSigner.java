package tw.stickerheart.localsigner;

import android.content.Context;
import android.content.pm.*;
import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

final class ReleaseSigner {
    static final String PACKAGE="tw.stickerheart.verification.stable";
    static final long MAX=64L*1024*1024;
    static String sha(File f)throws Exception{MessageDigest md=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(f)){byte[] b=new byte[65536];int n;long total=0;while((n=in.read(b))!=-1){total+=n;if(total>MAX)throw new IOException("APK too large");md.update(b,0,n);}}return KeyVault.hex(md.digest());}
    static void verifyIdentity(Context ctx,File apk,long version)throws Exception{PackageInfo p=ctx.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(),0);if(p==null||!PACKAGE.equals(p.packageName)||p.getLongVersionCode()!=version||p.applicationInfo==null||(p.applicationInfo.flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0)throw new SecurityException("Package/version/debug policy rejected");}
    static long installedVersion(Context ctx,KeyVault.Identity id)throws Exception {return installedVersion(ctx,id.pin());}
    static long installedVersion(Context ctx,String expectedPin)throws Exception {if(expectedPin==null||!expectedPin.matches("[0-9a-f]{64}"))throw new SecurityException("Invalid certificate pin");try{PackageInfo p=ctx.getPackageManager().getPackageInfo(PACKAGE,PackageManager.GET_SIGNING_CERTIFICATES);if(p.signingInfo==null)throw new SecurityException("Installed signature missing");Signature[] sig=p.signingInfo.getApkContentsSigners();if(sig.length!=1||!expectedPin.equals(KeyVault.hex(MessageDigest.getInstance("SHA-256").digest(sig[0].toByteArray()))))throw new SecurityException("Installed key differs; refusing update");return p.getLongVersionCode();}catch(PackageManager.NameNotFoundException e){return 0;}}
    static void sign(Context ctx,File input,File output,String expected,long version,KeyVault.Identity id)throws Exception {
        if(!expected.matches("[0-9a-f]{64}")||!expected.equals(sha(input))||version<=0||version>2100000000L)throw new SecurityException("Input digest/version invalid");
        if(version<=installedVersion(ctx,id))throw new SecurityException("Already installed or downgrade refused");
        verifyIdentity(ctx,input,version);
        ApkVerifier.Result unsigned=new ApkVerifier.Builder(input).setMinCheckedPlatformVersion(28).build().verify();if(unsigned.isVerified()||!unsigned.getSignerCertificates().isEmpty())throw new SecurityException("Only unsigned release input accepted");
        if(output.exists()&&!output.delete())throw new IOException("Cannot replace temporary output");
        try{ApkSigner.SignerConfig sc=new ApkSigner.SignerConfig.Builder("StickerBridge",id.key,Collections.singletonList(id.cert)).build();new ApkSigner.Builder(Collections.singletonList(sc)).setInputApk(input).setOutputApk(output).setMinSdkVersion(23).setV1SigningEnabled(true).setV2SigningEnabled(true).setV3SigningEnabled(true).setV4SigningEnabled(false).build().sign();
            ApkVerifier.Result checked=new ApkVerifier.Builder(output).setMinCheckedPlatformVersion(23).build().verify();if(!checked.isVerified()||!checked.isVerifiedUsingV2Scheme()||checked.getSignerCertificates().size()!=1||!id.pin().equals(KeyVault.hex(MessageDigest.getInstance("SHA-256").digest(checked.getSignerCertificates().get(0).getEncoded()))))throw new SecurityException("Signed package verification failed"); verifyIdentity(ctx,output,version);
        }catch(Exception e){output.delete();throw e;}
    }
}
