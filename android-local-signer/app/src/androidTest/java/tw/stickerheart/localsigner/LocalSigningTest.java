package tw.stickerheart.localsigner;
import android.content.Context;import androidx.test.platform.app.InstrumentationRegistry;import org.junit.Test;import static org.junit.Assert.*;import org.json.*;import java.io.*;import java.net.URL;import java.util.Arrays;
public class LocalSigningTest {
    @Test public void stageBeforeExternalPickerProcessDeath()throws Exception{
        Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();KeyVault vault=new KeyVault(ctx);assertFalse(vault.exists());assertFalse(vault.hasDraft());
        char[] pass="fixture-recovery-only-not-production".toCharArray();KeyVault.Identity id=KeyVault.generate();byte[] b=KeyVault.backup(id,pass);
        assertEquals(id.pin(),KeyVault.recover(b,pass).pin());
        try{KeyVault.recover(b,"incorrect-fixture-password".toCharArray());fail();}catch(Exception expected){}
        byte[] corrupt=b.clone();corrupt[corrupt.length-1]^=1;try{KeyVault.recover(corrupt,pass);fail();}catch(Exception expected){}
        Arrays.fill(pass,'\0');vault.stage(id,b);assertTrue(vault.hasDraft());assertFalse(vault.exists());
        assertEquals(id.pin(),new KeyVault(ctx).readDraft().identity.pin());
        try{vault.stage(id,b);fail();}catch(IllegalStateException expected){}
        try(FileOutputStream f=ctx.openFileOutput("expected-fixture-pin.txt",Context.MODE_PRIVATE)){f.write(id.pin().getBytes(java.nio.charset.StandardCharsets.US_ASCII));}
    }
    @Test public void signSameRecoverableIdentityTwice()throws Exception{Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();KeyVault vault=new KeyVault(ctx);assertFalse(vault.exists());assertTrue(vault.hasDraft());
        String expectedPin;try(InputStream in=ctx.openFileInput("expected-fixture-pin.txt")){expectedPin=new String(KeyVault.readLimited(in,128),java.nio.charset.StandardCharsets.US_ASCII);}
        KeyVault.Draft pending=vault.readDraft();assertEquals(expectedPin,pending.identity.pin());
        byte[] corrupted=pending.backup.clone();corrupted[corrupted.length-1]^=1;try{vault.activateDraft(corrupted);fail();}catch(SecurityException expectedRejection){}
        assertFalse(vault.exists());assertTrue(vault.hasDraft());
        vault.activateDraft(pending.backup);assertTrue(vault.exists());assertFalse(vault.hasDraft());assertEquals(expectedPin,vault.load().pin());
        try{vault.saveNew(pending.identity);fail();}catch(IllegalStateException expectedRejection){}
        long v=Long.parseLong(InstrumentationRegistry.getArguments().getString("fixtureVersion"));for(int i=0;i<2;i++){File in=new File(ctx.getFilesDir(),"fixture"+i+".apk"),out=new File(ctx.getCacheDir(),"signed"+i+".apk");assertTrue(in.isFile());try{ReleaseSigner.sign(ctx,in,out,"0".repeat(64),v+i,vault.load());fail();}catch(SecurityException expected){}ReleaseSigner.sign(ctx,in,out,ReleaseSigner.sha(in),v+i,vault.load());assertTrue(out.isFile());assertTrue(out.length()>0);}
        // Test-only: sign the external bridge instrumentation under the same
        // disposable device-generated key. The production signer never signs arbitrary APKs.
        File testInput=new File(ctx.getFilesDir(),"bridge-fixture-test.apk"),testOutput=new File(ctx.getCacheDir(),"bridge-fixture-signed-test.apk");
        assertTrue(testInput.isFile());KeyVault.Identity fixture=vault.load();
        com.android.apksig.ApkSigner.SignerConfig signer=new com.android.apksig.ApkSigner.SignerConfig.Builder("FixtureOnly",fixture.key,java.util.Collections.singletonList(fixture.cert)).build();
        new com.android.apksig.ApkSigner.Builder(java.util.Collections.singletonList(signer)).setInputApk(testInput).setOutputApk(testOutput).setMinSdkVersion(23).setV1SigningEnabled(true).setV2SigningEnabled(true).setV3SigningEnabled(true).setV4SigningEnabled(false).build().sign();
        com.android.apksig.ApkVerifier.Result proof=new com.android.apksig.ApkVerifier.Builder(testOutput).setMinCheckedPlatformVersion(23).build().verify();
        assertTrue(proof.isVerified());assertEquals(1,proof.getSignerCertificates().size());assertEquals(fixture.pin(),KeyVault.hex(java.security.MessageDigest.getInstance("SHA-256").digest(proof.getSignerCertificates().get(0).getEncoded())));
    }
    @Test public void releaseFeedRejectsUntrustedOrMissingDigest()throws Exception{JSONObject r=new JSONObject().put("tag_name","stickerbridge-device-200001").put("draft",false).put("prerelease",false);JSONObject asset=new JSONObject().put("name",GithubRelease.ASSET).put("state","uploaded").put("size",5000).put("browser_download_url","https://github.com/"+GithubRelease.REPO+"/releases/download/stickerbridge-device-200001/"+GithubRelease.ASSET).put("digest","sha256:"+"a".repeat(64));r.put("assets",new JSONArray().put(asset));assertEquals(200001,GithubRelease.parse(new JSONArray().put(r)).version);asset.put("browser_download_url","https://example.com/evil.apk");try{GithubRelease.parse(new JSONArray().put(r));fail();}catch(IOException expected){}assertFalse(GithubRelease.safe(new URL("https://github.com.evil.example/a"),false));assertFalse(GithubRelease.safe(new URL("http://github.com/a"),false));assertFalse(GithubRelease.safe(new URL("https://example.com/a"),true));}
}
