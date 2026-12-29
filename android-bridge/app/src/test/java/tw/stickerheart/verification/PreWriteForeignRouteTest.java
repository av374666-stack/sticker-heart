package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PreWriteForeignRouteTest {
    @Test public void exactPreWriteForeignResponseOnlyRemembersScope(){
        assertTrue(FormAssistPolicy.preWriteForeignRouteAllowed(true,false,0,2,0,0,true,true,false,100,300));
        assertTrue(FormAssistPolicy.preWriteForeignRouteAllowed(true,false,3,3,2,0,true,true,false,100,300));
        assertFalse(FormAssistPolicy.preWriteForeignRouteAllowed(true,false,0,2,2,1,true,true,false,100,300));
        assertFalse(FormAssistPolicy.preWriteForeignRouteAllowed(true,true,0,2,0,0,true,true,false,100,300));
        assertFalse(FormAssistPolicy.preWriteForeignRouteAllowed(true,false,0,0,0,0,true,true,false,100,300));
        assertFalse(FormAssistPolicy.preWriteForeignRouteAllowed(true,false,0,2,0,0,false,true,false,100,300));
        assertFalse(FormAssistPolicy.preWriteForeignRouteAllowed(true,false,0,2,0,0,true,false,false,100,300));
        assertFalse(FormAssistPolicy.preWriteForeignRouteAllowed(true,false,0,2,0,0,true,true,true,100,300));
        assertFalse(FormAssistPolicy.preWriteForeignRouteAllowed(true,false,0,2,0,0,true,true,false,300,300));
    }
    @Test public void newCaptureMustProveSameWindowOnBothSides(){
        assertTrue(FormAssistPolicy.preWriteScopedWindowCaptureAllowed(true,false,true,true,true,true,100,200,300));
        assertFalse(FormAssistPolicy.preWriteScopedWindowCaptureAllowed(false,false,true,true,true,true,100,200,300));
        assertFalse(FormAssistPolicy.preWriteScopedWindowCaptureAllowed(true,true,true,true,true,true,100,200,300));
        assertFalse(FormAssistPolicy.preWriteScopedWindowCaptureAllowed(true,false,false,true,true,true,100,200,300));
        assertFalse(FormAssistPolicy.preWriteScopedWindowCaptureAllowed(true,false,true,false,true,true,100,200,300));
        assertFalse(FormAssistPolicy.preWriteScopedWindowCaptureAllowed(true,false,true,true,false,true,100,200,300));
        assertFalse(FormAssistPolicy.preWriteScopedWindowCaptureAllowed(true,false,true,true,true,false,100,200,300));
        assertFalse(FormAssistPolicy.preWriteScopedWindowCaptureAllowed(true,false,true,true,true,true,200,200,300));
    }
    @Test public void windowFirstOnlyOnFreshSameDocumentAndForeignRootNeverFallsBack(){
        assertTrue(FormAssistPolicy.nativeWindowFirst(true,false));
        assertFalse(FormAssistPolicy.nativeWindowFirst(false,false));
        NativeRootRoutes.Result<String> rejected=NativeRootRoutes.read(true,false,true,()->100,200,
            route->new NativeRootRoutes.Read<>(null,true,false,true));
        assertTrue(rejected.contradiction);assertNull(rejected.root);assertEquals(1,rejected.attempted==0?0:Integer.bitCount(rejected.attempted));
        NativeRootRoutes.Result<String> resumed=NativeRootRoutes.read(true,false,true,()->100,200,
            route->new NativeRootRoutes.Read<>("same original",true,true,false));
        assertEquals(NativeRootRoutes.Route.WINDOW_NO_PREFETCH,resumed.accepted);
    }
    @Test public void allFourPacksRequireEveryReadbackBeforeUpload(){
        int images=0;
        for(int p=0;p<4;p++){
            assertFalse(FormAssistPolicy.smartUploadReadbackAllowed(true,2,0,false));
            assertEquals(FormAssistPolicy.FillAction.WRITE_TITLE,FormAssistPolicy.fillPlan(7,0,0,0,0));
            assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,0,0,0,1));
            assertEquals(FormAssistPolicy.FillAction.WRITE_DESCRIPTION,FormAssistPolicy.fillPlan(7,1,0,0,1));
            assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,1,0,0,3));
            assertEquals(FormAssistPolicy.FillAction.WRITE_COPYRIGHT,FormAssistPolicy.fillPlan(7,3,0,0,3));
            assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,3,0,0,7));
            assertFalse(FormAssistPolicy.smartUploadReadbackAllowed(true,2,7,false));
            assertEquals(FormAssistPolicy.FillAction.VERIFIED,FormAssistPolicy.fillPlan(7,7,0,0,7));
            assertTrue(FormAssistPolicy.smartUploadReadbackAllowed(true,2,7,true));
            images+=FormAssistPolicy.COUNTS[p];
        }
        assertEquals(88,images);
    }
}
