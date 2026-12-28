package tw.stickerheart.verification;

import org.junit.Test;
import java.io.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import static org.junit.Assert.*;

public class ApprovedHandoffTest {
    private static String hash(byte[] b)throws Exception{
        StringBuilder s=new StringBuilder();
        for(byte v:MessageDigest.getInstance("SHA-256").digest(b))s.append(String.format(Locale.ROOT,"%02x",v&255));
        return s.toString();
    }
    @Test public void failedReplacementNeverPublishesPartialBatchOrRevokesLegacy()throws Exception{
        File root=Files.createTempDirectory("handoff-legacy").toFile();
        File inputs=Files.createTempDirectory("handoff-input").toFile();
        long now=System.currentTimeMillis();
        File legacy=new File(root,"0123456789abcdef0123456789abcdef-LINE_2-Religion-16.zip");
        Files.write(legacy.toPath(),new byte[]{9});assertTrue(legacy.setLastModified(now));
        List<File> files=new ArrayList<>();List<String> labels=new ArrayList<>(),hashes=new ArrayList<>();
        ApprovedHandoff h=new ApprovedHandoff(root);
        try{
            for(int i=0;i<4;i++){
                byte[] bytes={(byte)i,2,3};File f=new File(inputs,"input"+i);
                Files.write(f.toPath(),bytes);files.add(f);hashes.add(hash(bytes));labels.add("pack"+i);
            }
            List<String> bad=new ArrayList<>(hashes);bad.set(2,hash(new byte[]{9,8}));
            assertFalse(h.publish(files,labels,bad,now+100));
            assertEquals(1,h.activeFiles(now+100).length);
            assertEquals(legacy,h.resolve(legacy.getName(),now+100));
            assertTrue(h.publish(files,labels,hashes,now+200));
            File[] active=h.activeFiles(now+200);assertEquals(4,active.length);
            for(File f:active)assertEquals(now+200,f.lastModified());
            try{h.resolve(legacy.getName(),now+200);fail("retired grant resolved");}catch(FileNotFoundException expected){}
            assertEquals(0,h.activeFiles(now+200+ApprovedHandoff.TTL_MS).length);
            // Tampered third file must not replace the committed four.
            Files.write(files.get(2).toPath(),new byte[]{7,8,9});
            assertFalse(h.publish(files,labels,hashes,now+300));
            Set<String> old=new HashSet<>(),current=new HashSet<>();
            for(File f:active)old.add(f.getName());for(File f:h.activeFiles(now+300))current.add(f.getName());
            assertEquals(old,current);
            h.clear();assertEquals(0,h.activeFiles(now+300).length);
        }finally{h.clear();new File(root,"active").delete();root.delete();for(File f:files)f.delete();inputs.delete();}
    }
    @Test public void incompleteGenerationAndCorruptPointerNeverFallBackToOldFiles()throws Exception{
        File root=Files.createTempDirectory("handoff-interruption").toFile();
        long now=System.currentTimeMillis();
        File old=new File(root,"0123456789abcdef0123456789abcdef-old.zip");
        Files.write(old.toPath(),new byte[]{1});assertTrue(old.setLastModified(now));
        File stage=new File(root,"g-0123456789abcdef0123456789abcdef");
        assertTrue(stage.mkdir());
        File staged=new File(stage,"0123456789abcdef0123456789abcdef-new.zip");
        Files.write(staged.toPath(),new byte[]{2});assertTrue(staged.setLastModified(now));
        ApprovedHandoff h=new ApprovedHandoff(root);
        try{
            assertEquals(1,h.activeFiles(now).length);
            assertEquals(old,h.resolve(old.getName(),now));
            try{h.resolve(staged.getName(),now);fail("staging exposed");}catch(FileNotFoundException expected){}
            Files.write(new File(root,"active").toPath(),"invalid\n".getBytes("UTF-8"));
            assertEquals(0,h.activeFiles(now).length);
            h.purge(now);assertFalse(stage.exists());
            assertEquals(0,h.activeFiles(now).length);
        }finally{h.clear();new File(root,"active").delete();root.delete();}
    }
}
