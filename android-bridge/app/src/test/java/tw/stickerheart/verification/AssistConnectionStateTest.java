package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;
public class AssistConnectionStateTest {
    private static final String PKG="tw.stickerheart.verification.stable";
    private static final String CLS="tw.stickerheart.verification.LocalFormAssistService";
    private static final String EXACT=PKG+"/"+CLS;
    @Test public void exactStableComponentAndBindingRequired(){
        assertEquals(AssistConnectionState.READY,AssistConnectionState.resolve(PKG,CLS,EXACT,false,true));
        assertEquals(AssistConnectionState.CONNECTING,AssistConnectionState.resolve(PKG,CLS,EXACT,true,false));
        assertEquals(AssistConnectionState.DISABLED,AssistConnectionState.resolve(PKG,CLS,"",false,true));
        assertEquals(AssistConnectionState.UNKNOWN,AssistConnectionState.resolve(PKG,CLS,"",true,true));
    }
    @Test public void managerFallbackCannotUseOtherPackageOrStaleConnection(){
        assertEquals(AssistConnectionState.READY,AssistConnectionState.resolve(PKG,CLS,null,true,true));
        assertEquals(AssistConnectionState.CONNECTING,AssistConnectionState.resolve(PKG,CLS,null,true,false));
        assertEquals(AssistConnectionState.UNKNOWN,AssistConnectionState.resolve(PKG,CLS,null,false,true));
        assertFalse(AssistConnectionState.contains("tw.stickerheart.verification/"+CLS,PKG,CLS));
        assertFalse(AssistConnectionState.contains(EXACT+"Extra",PKG,CLS));
        assertTrue(AssistConnectionState.contains("other/.Service:"+EXACT,PKG,CLS));
    }
    @Test public void shortComponentUsesItsOwnPackage(){
        assertTrue(AssistConnectionState.contains("test/.Service","test","test.Service"));
        assertFalse(AssistConnectionState.contains(PKG+"/.LocalFormAssistService",PKG,CLS));
    }
}
