package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PostWriteWindowMetadataTest {
    @Test public void onlyExactPostWriteSingleDefaultDisplayChoosesOrdinaryWindowList(){
        assertTrue(FormAssistPolicy.nativeDefaultWindowPrimaryAllowed(true,true,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowPrimaryAllowed(false,true,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowPrimaryAllowed(true,false,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowPrimaryAllowed(true,true,200,200));
    }
    @Test public void topologyChangeEmptyListOrExpiryNeverAuthorizesRoot(){
        assertTrue(FormAssistPolicy.nativeDefaultWindowListAllowed(true,true,true,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowListAllowed(true,false,true,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowListAllowed(false,true,true,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowListAllowed(true,true,false,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowListAllowed(true,true,true,200,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowFallbackAllowed(false,true,true,true,100,200));
    }
    @Test public void exclusiveWindowProofStillRejectsEveryConflictingState(){
        assertTrue(FormAssistPolicy.scopedNativeWindowRootAllowed(1,true,true,true,true,true,0,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(0,true,true,true,true,true,0,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(2,true,true,true,true,true,0,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(1,false,true,true,true,true,0,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(1,true,false,true,true,true,0,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(1,true,true,false,true,true,0,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(1,true,true,true,false,true,0,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(1,true,true,true,true,false,0,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(1,true,true,true,true,true,1,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(1,true,true,true,true,true,0,1,100,200));
    }
    @Test public void clippedFieldCenterIsPreservedNotReplacedByDocumentCenter(){
        assertTrue(FormAssistPolicy.nativeShellAnchorAllowed(80,100,320,130,100,0,300,500));
        assertFalse(FormAssistPolicy.nativeShellAnchorAllowed(0,100,90,130,100,0,300,500));
        assertFalse(FormAssistPolicy.nativeShellAnchorAllowed(100,0,300,500,100,0,300,500));
        assertFalse(FormAssistPolicy.nativeShellAnchorAllowed(100,100,100,120,100,0,300,500));
    }
    @Test public void failedMetadataCannotQueryRootOrReplayTitle(){
        NativeRootRoutes.Result<String> r=NativeRootRoutes.read(false,true,true,()->100,200,
            route->{throw new AssertionError("unproved metadata queried a root");});
        assertEquals(0,r.attempted);assertNull(r.root);
        assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,0,0,0,1));
        assertEquals(FormAssistPolicy.FillAction.WRITE_DESCRIPTION,FormAssistPolicy.fillPlan(7,1,0,0,1));
        assertEquals(FormAssistPolicy.FillAction.WRITE_COPYRIGHT,FormAssistPolicy.fillPlan(7,3,0,0,3));
    }
}
