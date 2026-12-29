package tw.stickerheart.verification;

import org.junit.Test;
import static org.junit.Assert.*;

public class FormWindowMetadataRetryTest {
    private static boolean eligible(boolean scope,boolean used,boolean ordinary,boolean all,boolean single,
            int count,int matches,int routes,boolean conflict,boolean disabled,boolean approved,boolean uncertain,
            long now,long deadline,long expires){
        return FormAssistPolicy.formWindowMetadataRetryAllowed(scope,used,ordinary,all,single,count,matches,routes,
            conflict,disabled,approved,uncertain,now,deadline,expires);
    }
    @Test public void eitherRealProviderMayScheduleOnlyMissingId(){
        assertTrue(eligible(true,false,false,true,true,3,0,0,false,false,true,false,100,10000,10000));
        assertTrue(eligible(true,false,true,false,true,3,0,0,false,false,true,false,100,10000,10000));
        assertFalse(eligible(true,false,false,false,true,3,0,0,false,false,true,false,100,10000,10000));
        assertFalse(eligible(true,false,false,true,true,3,1,0,false,false,true,false,100,10000,10000));
        assertFalse(eligible(true,false,false,true,true,3,2,0,false,false,true,false,100,10000,10000));
        assertFalse(eligible(true,false,false,true,true,0,0,0,false,false,true,false,100,10000,10000));
    }
    @Test public void contradictoryOrUnscopedMetadataCannotArm(){
        assertFalse(eligible(false,false,false,true,true,3,0,0,false,false,true,false,100,10000,10000));
        assertFalse(eligible(true,true,false,true,true,3,0,0,false,false,true,false,100,10000,10000));
        assertFalse(eligible(true,false,false,true,false,3,0,0,false,false,true,false,100,10000,10000));
        assertFalse(eligible(true,false,false,true,true,3,0,1,false,false,true,false,100,10000,10000));
        assertFalse(eligible(true,false,false,true,true,3,0,0,true,false,true,false,100,10000,10000));
        assertFalse(eligible(true,false,false,true,true,3,0,0,false,true,true,false,100,10000,10000));
        assertFalse(eligible(true,false,false,true,true,3,0,0,false,false,false,false,100,10000,10000));
        assertFalse(eligible(true,false,false,true,true,3,0,0,false,false,true,true,100,10000,10000));
        assertFalse(eligible(true,false,false,true,true,3,0,0,false,false,true,false,10000,10000,11000));
        assertFalse(eligible(true,false,false,true,true,3,0,0,false,false,true,false,10000,11000,10000));
    }
    @Test public void twoIndependentClocksDoNotRearmOrReplay(){
        PostWriteWindowRetry pre=new PostWriteWindowRetry(),post=new PostWriteWindowRetry();
        pre.consume();assertTrue(pre.arm(100,10000,1));
        assertFalse(pre.begin(1600,10000,10000,1));
        assertTrue(pre.begin(1600,10000,10000,2));pre.defer(1600,10000);
        assertFalse(pre.begin(3100,10000,10000,2));
        assertTrue(pre.begin(3100,10000,10000,3));pre.finish();
        assertFalse(pre.arm(3200,10000,4));assertFalse(post.used());
        post.consume();assertTrue(post.arm(3300,10000,4));
        assertFalse(post.begin(4800,10000,10000,4));
        assertTrue(post.begin(4800,10000,10000,5));post.finish();
        assertFalse(post.arm(4900,10000,6));
    }
    @Test public void bothListsAndCurrentScopeStillRequired(){
        assertFalse(FormAssistPolicy.postWriteWindowMetadataPairAllowed(false,true,true,true,100,10000,10000));
        assertFalse(FormAssistPolicy.postWriteWindowMetadataPairAllowed(true,false,true,true,100,10000,10000));
        assertFalse(FormAssistPolicy.postWriteWindowMetadataPairAllowed(true,true,false,true,100,10000,10000));
        assertFalse(FormAssistPolicy.postWriteWindowMetadataPairAllowed(true,true,true,false,100,10000,10000));
        assertTrue(FormAssistPolicy.postWriteWindowMetadataPairAllowed(true,true,true,true,100,10000,10000));
        assertFalse(FormAssistPolicy.nativeRowAdvanceAllowed(true,false));
        assertFalse(FormAssistPolicy.smartUploadReadbackAllowed(true,2,0,false));
        assertFalse(FormAssistPolicy.smartUploadReadbackAllowed(true,2,1,false));
        assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,0,0,0,1));
        assertEquals(FormAssistPolicy.FillAction.WRITE_DESCRIPTION,FormAssistPolicy.fillPlan(7,1,0,0,1));
    }
}
