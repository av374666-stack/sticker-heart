package tw.stickerheart.verification;

import org.junit.Test;
import static org.junit.Assert.*;

public class AssistFeedbackTest {
    @Test public void showsOnlyLocalRuleOutcomeAndNeverClaimsReceipt(){
        AssistFeedback f=new AssistFeedback();
        assertEquals(AssistFeedback.Step.IDLE,f.snapshot(0));
        f.start(100,300000);
        assertEquals(AssistFeedback.Step.WAITING,f.snapshot(101));
        f.note(AssistFeedback.Step.ORIGIN,200);
        assertEquals(AssistFeedback.Step.ORIGIN,f.snapshot(201));
        f.note(AssistFeedback.Step.FIELDS,300);
        assertEquals(AssistFeedback.Step.FIELDS,f.snapshot(301));
        f.finish(AssistFeedback.Step.FILL_REQUESTED,400);
        assertTrue(f.snapshot(401).message.contains("尚未儲存或送審"));
        f.note(AssistFeedback.Step.PICKER,500);
        assertEquals(AssistFeedback.Step.FILL_REQUESTED,f.snapshot(501));
    }
    @Test public void timeoutCannotBecomeSuccessAndNewConsentResets(){
        AssistFeedback f=new AssistFeedback();
        f.start(1000,300000);
        f.note(AssistFeedback.Step.PICKER_ROOT,1200);
        assertEquals(AssistFeedback.Step.PICKER_ROOT,f.snapshot(1200));
        f.finish(AssistFeedback.Step.FILE_REQUESTED,301000);
        assertEquals(AssistFeedback.Step.EXPIRED,f.snapshot(301000));
        f.start(302000,300000);
        assertEquals(AssistFeedback.Step.WAITING,f.snapshot(302000));
        f.finish(AssistFeedback.Step.FILE_REQUESTED,302100);
        assertTrue(f.snapshot(302101).message.contains("尚未核驗上傳或送審"));
    }
    @Test public void terminalRejectionCannotBeOverwritten(){
        AssistFeedback f=new AssistFeedback();
        for(AssistFeedback.Step blocked:new AssistFeedback.Step[]{
            AssistFeedback.Step.CANCELLED,AssistFeedback.Step.ZIP_EXPIRED,
            AssistFeedback.Step.OCCUPIED,AssistFeedback.Step.UNSAFE,
            AssistFeedback.Step.ACTION_FAILED,AssistFeedback.Step.PARTIAL}){
            f.start(1,100);
            f.finish(blocked,2);
            f.finish(AssistFeedback.Step.FILE_REQUESTED,3);
            f.note(AssistFeedback.Step.WAITING,4);
            assertEquals(blocked,f.snapshot(5));
        }
    }
    @Test public void invalidDurationFailsClosed(){
        AssistFeedback f=new AssistFeedback();
        try {f.start(0,0);fail("zero duration");}catch(IllegalArgumentException expected){}
        try {f.start(Long.MAX_VALUE,10);fail("overflow");}catch(IllegalArgumentException expected){}
        assertEquals(AssistFeedback.Step.IDLE,f.snapshot(1));
    }
}
