package tw.stickerheart.verification;
import java.io.*;
import java.util.zip.*;
public final class ZipPolicy {
    private ZipPolicy() {}
    public static void validate(InputStream source) throws IOException {
        long total=0; int count=0;
        byte[] buffer=new byte[8192];
        try (ZipInputStream zip=new ZipInputStream(source)) {
            ZipEntry e;
            while ((e=zip.getNextEntry())!=null) {
                String name=e.getName().replace('\\','/');
                if (++count>500 || name.startsWith("/") || name.contains(":") || java.util.Arrays.asList(name.split("/")).contains("..")) throw new IOException("Unsafe ZIP entry");
                int n;
                while ((n=zip.read(buffer))!=-1) {
                    total+=n;
                    if(total>100L*1024*1024) throw new IOException("ZIP exceeds limit");
                }
                zip.closeEntry();
            }
        }
        if(count==0) throw new IOException("Empty or invalid ZIP");
    }
}
