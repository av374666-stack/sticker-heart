package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;

/** Synthetic OCR geometry based on the reported management screen; not a device capture. */
public class VisualManagerProofTest {
    private static VisualManagerProof.Line line(String s,int l,int t,int r,int b){
        return new VisualManagerProof.Line(s,l,t,r,b);
    }
    private static List<VisualManagerProof.Line> manager(){
        return new ArrayList<>(List.of(
            line("項目管理",27,86,65,96),
            line("項目管理",175,50,226,63),
            line("+ 新增",65,49,96,60),
            line("Sticker Heart - Traffic Life",251,142,374,153),
            line("貼圖傳心 - 軍人日常篇",506,142,640,155),
            line("預覽",210,216,232,225),line("預覽",454,216,476,225),
            line("1",413,247,420,258),line("LINE STORE",280,571,320,579)));
    }
    private static VisualManagerProof.Evidence proof(List<VisualManagerProof.Line> lines){
        return VisualManagerProof.classify(lines,674,1320);
    }
    @Test public void completeTwoCardList(){
        VisualManagerProof.Evidence e=proof(manager());
        assertTrue(e.valid);assertEquals(1,e.adds);assertEquals(2,e.old);
        assertTrue(VisualManagerProof.stable(e,e,1000,2000,2500,10000));
        assertFalse(VisualManagerProof.stable(e,e,1000,1300,1300,10000));
        assertFalse(VisualManagerProof.stable(e,e,1000,2000,8001,10000));
        assertFalse(VisualManagerProof.stable(e,e,1000,2000,2500,2500));
    }
    @Test public void conflictingOrIncompletePageMustNotTap(){
        for(String bad:List.of("新增","Sticker Heart - Religious Traditions","宗教祭祀篇","密碼","選擇商品類型","貼圖詳細內容","2")){
            List<VisualManagerProof.Line> lines=manager();lines.add(line(bad,330,300,420,314));
            assertFalse(bad,proof(lines).valid);
        }
        for(int i=1;i<manager().size();i++){
            List<VisualManagerProof.Line> lines=manager();lines.remove(i);
            assertFalse("required "+i,proof(lines).valid);
        }
        List<VisualManagerProof.Line> lines=manager();lines.set(2,line("新增",75,49,106,60));
        assertFalse(VisualManagerProof.stable(proof(manager()),proof(lines),1000,2000,2300,10000));
    }
    @Test public void exactTraditionalSimplifiedAndSpacedGlyphs(){
        List<VisualManagerProof.Line> lines=manager();
        lines.set(1,line("项 目 管 理",175,50,226,63));
        lines.set(2,line("+ 新 増",65,49,96,60));
        lines.set(4,line("贴图传心 - 军人日常篇",506,142,640,155));
        lines.set(5,line("预 览",210,216,232,225));
        assertTrue(proof(lines).valid);
        assertFalse(VisualManagerProof.newLabel("新增加"));
        assertFalse(VisualManagerProof.newLabel("新增商品"));
        assertFalse(VisualManagerProof.managerHeading("项目管理员"));
        lines.add(line("登录密 码",330,300,420,314));
        assertFalse(proof(lines).valid);
    }
    @Test public void repeatedGlyphNeverAuthorizesTapWithoutRefinement(){
        assertTrue(VisualManagerProof.suspiciousNewDuplicate("新增増"));
        assertFalse(VisualManagerProof.newLabel("新增増"));
        assertFalse(VisualManagerProof.suspiciousNewDuplicate("新增加"));
        assertFalse(VisualManagerProof.suspiciousNewDuplicate("新增商品"));
        assertTrue(VisualManagerProof.refinementGeometry(160,70));
        assertFalse(VisualManagerProof.refinementGeometry(240,70));
        assertTrue(VisualManagerProof.trafficTitle("Sticker Heart- Traffic Life"));
        assertFalse(VisualManagerProof.trafficTitle("Sticker Heart- Traffic Life Extra"));
        List<VisualManagerProof.Line> lines=manager();lines.set(2,line("新增増",65,49,96,60));
        assertFalse(proof(lines).valid);
        lines.add(line("新增",65,49,96,60));assertFalse(proof(lines).valid);
    }
    @Test public void scopeAndConsentAreNarrow(){
        assertTrue(VisualManagerProof.managerAddress("https://creator.line.me/my/abc123/sticker/?status=all"));
        assertTrue(VisualManagerProof.managerAddress("creator.line.me/my/"));
        for(String bad:List.of("https://access.line.me/my/","https://creator.line.me.evil/my/","https://creator.line.me/my/a/stats/dashboard",
            "https://creator.line.me/my/a/sticker/123","https://creator.line.me/my/a/sticker/?status=draft","https://creator.line.me/signup/line_auth",
            "http://creator.line.me/my/","https://creator.line.me/my/#login"))assertFalse(bad,VisualManagerProof.managerAddress(bad));
        assertTrue(VisualManagerProof.eligible(true,false,0,0,0,0,false,true,false,1000,2000));
        assertFalse(VisualManagerProof.eligible(true,false,1,0,0,0,false,true,false,1000,2000));
        assertFalse(VisualManagerProof.eligible(true,true,0,0,0,0,false,true,false,1000,2000));
        assertFalse(VisualManagerProof.eligible(true,false,0,1,0,0,false,true,false,1000,2000));
        assertFalse(VisualManagerProof.eligible(true,false,0,0,0,1,false,true,false,1000,2000));
        assertFalse(VisualManagerProof.eligible(true,false,0,0,0,0,true,true,false,1000,2000));
        assertFalse(VisualManagerProof.eligible(true,false,0,0,0,0,false,false,false,1000,2000));
        assertFalse(VisualManagerProof.eligible(true,false,0,0,0,0,false,true,true,1000,2000));
        assertFalse(VisualManagerProof.eligible(true,false,0,0,0,0,false,true,false,2000,2000));
    }
    @org.junit.Test public void interruptionRetryRequiresOriginalLiveUndispatchedScopeAndOneAttempt(){
        assertTrue(VisualManagerProof.retryInterrupted(true,true,1,100,200));
        assertFalse(VisualManagerProof.retryInterrupted(false,true,1,100,200));
        assertFalse(VisualManagerProof.retryInterrupted(true,false,1,100,200));
        assertFalse(VisualManagerProof.retryInterrupted(true,true,0,100,200));
        assertFalse(VisualManagerProof.retryInterrupted(true,true,2,100,200));
        assertFalse(VisualManagerProof.retryInterrupted(true,true,1,200,200));
        assertFalse(VisualManagerProof.retryInterrupted(true,true,1,-1,200));
    }
    @Test public void onlyExactUnfilteredFirstPageAndTrustedNativeBarDescription(){
        String base="https://creator.line.me/my/abc123/sticker/";
        for(String query:List.of("","?","?status=all","?page=1","?status=all&page=1","?page=1&status=all"))
            assertTrue(query,VisualManagerProof.managerAddress(base+query));
        for(String query:List.of("?page=2","?status=draft","?status=all&status=draft","?status=all&page=2","?page=01",
                "?status=all&search=abc","?redirect=https://example.com","?page=1&page=1","?status=all#x"))
            assertFalse(query,VisualManagerProof.managerAddress(base+query));
        assertEquals(VisualManagerProof.AddressGate.ORIGIN_ONLY,VisualManagerProof.addressGate("creator.line.me"));
        assertEquals(VisualManagerProof.AddressGate.OTHER_PATH,VisualManagerProof.addressGate(base+"123"));
        assertEquals(VisualManagerProof.AddressGate.QUERY,VisualManagerProof.addressGate(base+"?page=2"));
        assertEquals(VisualManagerProof.AddressGate.FRAGMENT,VisualManagerProof.addressGate(base+"#login"));
        assertEquals(VisualManagerProof.AddressGate.UNTRUSTED,VisualManagerProof.addressGate("http://creator.line.me/my/"));
        assertEquals(base,VisualManagerProof.nativeBarAddress("creator.line.me",base));
        assertEquals(base,VisualManagerProof.nativeBarAddress("https://creator.line.me",base));
        assertEquals("ator.line.me",VisualManagerProof.nativeBarAddress("ator.line.me",base));
        assertEquals("http://creator.line.me",VisualManagerProof.nativeBarAddress("http://creator.line.me",base));
        assertEquals("creator.line.me",VisualManagerProof.nativeBarAddress("creator.line.me","https://evil.example/my/"));
        assertEquals("creator.line.me",VisualManagerProof.nativeBarAddress("creator.line.me",base+"?page=2"));
        assertEquals("creator.line.me/my/a/sticker/123",VisualManagerProof.nativeBarAddress("creator.line.me/my/a/sticker/123",base));
        assertFalse(VisualManagerProof.managerAddress(VisualManagerProof.nativeBarAddress("creator.line.me",base+"#login")));
    }
}
