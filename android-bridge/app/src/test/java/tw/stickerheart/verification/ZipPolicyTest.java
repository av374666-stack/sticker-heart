package tw.stickerheart.verification;
import org.junit.Test;
import java.io.*;
import java.util.zip.*;
public class ZipPolicyTest {
    private InputStream archive(String name) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(out)){z.putNextEntry(new ZipEntry(name));z.write(new byte[]{1,2,3});z.closeEntry();}
        return new ByteArrayInputStream(out.toByteArray());
    }
    @Test public void acceptsValidZip() throws IOException {ZipPolicy.validate(archive("01.png"));}
    @Test(expected=IOException.class) public void rejectsTraversal() throws IOException {ZipPolicy.validate(archive("../secret"));}
    @Test(expected=IOException.class) public void rejectsEmpty() throws IOException {ZipPolicy.validate(new ByteArrayInputStream(new byte[0]));}
}
