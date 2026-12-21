package tw.stickerheart.verification;
import java.io.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class LocalSourceVaultTest {
    private static final List<String> NAMES=Arrays.asList("LINE_2.zip","LINE_3.zip","LINE_4.zip","LINE_5.zip");
    private static String hash(byte[] bytes)throws Exception{
        StringBuilder b=new StringBuilder();for(byte v:MessageDigest.getInstance("SHA-256").digest(bytes))b.append(String.format(Locale.ROOT,"%02x",v&255));return b.toString();
    }
    private static final class Fixture implements AutoCloseable {
        final File base,dir;final List<File> files=new ArrayList<>();final List<String> hashes=new ArrayList<>();
        Fixture()throws Exception{
            base=Files.createTempDirectory("source-vault-test").toFile();dir=new File(base,"vault");
            for(int i=0;i<4;i++){File f=new File(base,NAMES.get(i));byte[] data=("fixture-"+i).getBytes("UTF-8");Files.write(f.toPath(),data);files.add(f);hashes.add(hash(data));}
        }
        public void close(){remove(base);}
        private static void remove(File f){File[] list=f.listFiles();if(list!=null)for(File child:list)remove(child);f.delete();}
    }
    @Test public void privateSnapshotPersistsAcrossNewInstanceWithoutSourceFiles()throws Exception{
        try(Fixture f=new Fixture()){
            LocalSourceVault v=new LocalSourceVault(f.dir);
            assertFalse(v.hasRecord());assertTrue(v.ready().isEmpty());
            assertTrue(v.save(f.files,NAMES,f.hashes));
            for(File file:f.files)assertTrue(file.delete());
            LocalSourceVault updated=new LocalSourceVault(f.dir);
            assertTrue(updated.hasRecord());assertEquals(4,updated.ready().size());
            for(int i=0;i<4;i++){LocalSourceVault.Entry e=updated.ready().get(i);assertEquals(NAMES.get(i),e.name);assertEquals(f.hashes.get(i),e.sha256);assertEquals(e.sha256,hash(Files.readAllBytes(e.file.toPath())));}
            updated.clear();assertFalse(updated.hasRecord());assertTrue(updated.ready().isEmpty());
        }
    }
    @Test public void failedReplacementKeepsOldBytesAndDigest()throws Exception{
        try(Fixture f=new Fixture()){
            LocalSourceVault v=new LocalSourceVault(f.dir);assertTrue(v.save(f.files,NAMES,f.hashes));
            File old=v.ready().get(0).file;Files.write(f.files.get(0).toPath(),"different".getBytes("UTF-8"));
            assertFalse(v.save(f.files,NAMES,f.hashes));assertEquals(old,v.ready().get(0).file);
            assertEquals(f.hashes.get(0),hash(Files.readAllBytes(old.toPath())));
            assertFalse(v.save(f.files,Arrays.asList("LINE_1.zip","LINE_3.zip","LINE_4.zip","LINE_5.zip"),f.hashes));
            assertFalse(v.save(f.files,Arrays.asList("LINE_2.zip","LINE_2.zip","LINE_4.zip","LINE_5.zip"),f.hashes));
            assertFalse(v.save(f.files,NAMES,Arrays.asList(f.hashes.get(0),f.hashes.get(0),f.hashes.get(2),f.hashes.get(3))));
            assertTrue(v.hasRecord());assertEquals(4,v.ready().size());
        }
    }
    @Test public void successfulReplacementChangesWholeGeneration()throws Exception{
        try(Fixture f=new Fixture()){
            LocalSourceVault v=new LocalSourceVault(f.dir);assertTrue(v.save(f.files,NAMES,f.hashes));
            File old=v.ready().get(0).file;
            byte[] changed="newly approved".getBytes("UTF-8");
            Files.write(f.files.get(0).toPath(),changed);f.hashes.set(0,hash(changed));
            assertTrue(v.save(f.files,NAMES,f.hashes));assertEquals(4,v.ready().size());
            assertFalse(old.exists());assertEquals(f.hashes.get(0),v.ready().get(0).sha256);
        }
    }
    @Test public void interruptionPrunesOnlyUncommittedGeneration()throws Exception{
        try(Fixture f=new Fixture()){
            LocalSourceVault v=new LocalSourceVault(f.dir);assertTrue(v.save(f.files,NAMES,f.hashes));
            File current=v.ready().get(0).file;
            File orphan=new File(f.dir,"g-11111111111111111111111111111111");
            assertTrue(orphan.mkdir());Files.write(new File(orphan,"LINE_2.zip").toPath(),new byte[]{1});
            v.pruneInterruptedCopies();
            assertFalse(orphan.exists());assertTrue(current.exists());assertEquals(4,v.ready().size());
        }
    }
    @Test public void missingMemberAndMalformedPointerFailClosed()throws Exception{
        try(Fixture f=new Fixture()){
            LocalSourceVault v=new LocalSourceVault(f.dir);assertTrue(v.save(f.files,NAMES,f.hashes));
            assertTrue(v.ready().get(0).file.delete());assertTrue(v.hasRecord());assertTrue(v.ready().isEmpty());
            Files.write(new File(f.dir,"active").toPath(),"../outside\n".getBytes("UTF-8"));assertTrue(v.hasRecord());assertTrue(v.ready().isEmpty());
            v.clear();assertFalse(v.hasRecord());assertTrue(v.ready().isEmpty());
        }
    }
}
