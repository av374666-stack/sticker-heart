package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChromeDocumentScopeTest {
    @Test public void structuralRootNeedsLiveChromeContent(){
        assertTrue(FormAssistPolicy.liveWebContainer(true,true,true));
        assertFalse(FormAssistPolicy.liveWebContainer(true,true,false));
        assertFalse(FormAssistPolicy.liveWebContainer(false,true,true));
        assertFalse(FormAssistPolicy.liveWebContainer(true,false,true));
    }
    @Test public void neverChooseAmongIndependentLiveRoots(){
        assertFalse(FormAssistPolicy.uniqueDocumentScope(0));
        assertTrue(FormAssistPolicy.uniqueDocumentScope(1));
        assertFalse(FormAssistPolicy.uniqueDocumentScope(2));
        assertFalse(FormAssistPolicy.uniqueDocumentScope(3));
    }
    @Test public void structuralScopeCannotReplaceSecureOrigin(){
        assertTrue(FormAssistPolicy.uniqueDocumentScope(1));
        assertFalse(FormAssistPolicy.official("creator.line.me/my",false));
        assertFalse(FormAssistPolicy.official("http://creator.line.me/my",true));
        assertFalse(FormAssistPolicy.official("creator.line.me.evil.example/my",true));
    }
}
