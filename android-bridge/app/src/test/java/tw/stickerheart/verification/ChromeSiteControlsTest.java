package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChromeSiteControlsTest {
    @Test public void exactNativeMenuLabelsOnly(){
        assertTrue(FormAssistPolicy.siteControlsLabel("網站控制項"));
        assertTrue(FormAssistPolicy.siteControlsLabel("Site controls"));
        assertTrue(FormAssistPolicy.siteControlsLabel("查看網站資訊"));
        assertFalse(FormAssistPolicy.siteControlsLabel("Site controls for another website"));
        assertFalse(FormAssistPolicy.siteControlsLabel("設定"));
        assertFalse(FormAssistPolicy.siteControlsLabel("登出"));
    }
    @Test public void nestedDuplicatesOnly(){
        assertTrue(FormAssistPolicy.nativeControlRelation(true,false,false));
        assertTrue(FormAssistPolicy.nativeControlRelation(false,true,false));
        assertTrue(FormAssistPolicy.nativeControlRelation(false,false,true));
        assertFalse(FormAssistPolicy.nativeControlRelation(false,false,false));
        assertFalse(FormAssistPolicy.nativeControlRelation(false,true,true));
    }
    @Test public void menuLabelNeverAllowsHttpsWithoutProof(){
        assertTrue(FormAssistPolicy.siteControlsLabel("Site controls"));
        assertFalse(FormAssistPolicy.official("creator.line.me/my",false));
        assertFalse(FormAssistPolicy.nativePanelAllowed(1,1,0,0));
        assertFalse(FormAssistPolicy.nativePanelAllowed(1,1,1,1));
    }
}
