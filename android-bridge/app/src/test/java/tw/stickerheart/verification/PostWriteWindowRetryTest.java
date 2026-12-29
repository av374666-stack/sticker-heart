package tw.stickerheart.verification;

import org.junit.Test;
import static org.junit.Assert.*;

public class PostWriteWindowRetryTest {
    @Test public void cacheClearAndReadMustBeSeparated(){
        PostWriteWindowRetry r=new PostWriteWindowRetry();
        assertFalse(r.arm(100,10000,1));r.consume();
        assertTrue(r.arm(100,10000,1));assertTrue(r.pending());
        assertFalse(r.begin(1599,10000,10000,2));assertEquals(0,r.attempts());
        assertFalse(r.begin(1600,10000,10000,1));
        assertTrue(r.begin(1600,10000,10000,2));assertEquals(1,r.attempts());
        assertFalse(r.pending());assertFalse(r.begin(1600,10000,10000,2));
    }
    @Test public void atMostTwoIndependentProbesPerDispatch(){
        PostWriteWindowRetry r=new PostWriteWindowRetry();r.consume();assertTrue(r.arm(100,10000,1));
        assertTrue(r.begin(1600,10000,10000,2));r.defer(1600,10000);
        assertFalse(r.begin(3099,10000,10000,2));assertFalse(r.begin(3100,10000,10000,2));assertTrue(r.begin(3100,10000,10000,3));
        r.defer(3100,10000);assertFalse(r.pending());assertEquals(2,r.attempts());
        assertFalse(r.arm(3200,10000,1));
        r.reset();assertFalse(r.used());r.consume();assertTrue(r.arm(3200,10000,1));
    }
    @Test public void deadlinesAndOriginalConsentStayAuthoritative(){
        PostWriteWindowRetry r=new PostWriteWindowRetry();r.consume();assertFalse(r.arm(100,1600,1));
        r.reset();r.consume();assertTrue(r.arm(100,3000,1));
        assertFalse(r.begin(1600,1600,3000,2));assertTrue(r.pending());
        assertFalse(r.begin(3000,4000,3000,2));assertFalse(r.pending());
        assertFalse(r.arm(3001,10000,1));
        r.reset();r.consume();assertTrue(r.arm(100,100000,1));
        assertFalse(r.begin(25100,100000,100000,2));assertFalse(r.pending());
    }
    @Test public void terminalContradictionCannotRearmAndCannotAuthorizeWrite(){
        PostWriteWindowRetry r=new PostWriteWindowRetry();r.consume();assertTrue(r.arm(100,10000,1));
        assertTrue(r.begin(1600,10000,10000,2));r.finish();
        assertFalse(r.pending());assertFalse(r.arm(1700,10000,1));
        assertFalse(r.begin(3200,10000,10000,2));
        assertFalse(FormAssistPolicy.nativeRowAdvanceAllowed(true,false));
        assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,0,0,0,1));
        assertFalse(FormAssistPolicy.smartUploadReadbackAllowed(true,2,1,false));
    }
}
