package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;

public final class MissingPostWriteWindowTest {
    private boolean eligible(boolean same,boolean used,boolean primary,boolean single,int count,int matches,int attempted,
            boolean contradiction,boolean disabled,boolean approved,boolean uncertain,long now,long deadline,long expiry){
        return FormAssistPolicy.postWriteWindowMetadataRetryAllowed(same,used,primary,single,count,matches,attempted,
                contradiction,disabled,approved,uncertain,now,deadline,expiry);
    }
    @Test public void exactRealMissingIdPatternMayOnlyScheduleReadOnlyRecovery(){
        assertTrue(eligible(true,false,true,true,3,0,0,false,false,true,false,100,200,300));
        assertFalse(eligible(true,true,true,true,3,0,0,false,false,true,false,100,200,300));
        assertFalse(eligible(false,false,true,true,3,0,0,false,false,true,false,100,200,300));
    }
    @Test public void differentFailureCannotReplaceNonemptyConflictingProof(){
        assertFalse(eligible(true,false,true,true,3,1,0,false,false,true,false,100,200,300));
        assertFalse(eligible(true,false,true,true,3,2,0,false,false,true,false,100,200,300));
        assertFalse(eligible(true,false,true,true,0,0,0,false,false,true,false,100,200,300));
        assertFalse(eligible(true,false,true,true,3,0,1,false,false,true,false,100,200,300));
        assertFalse(eligible(true,false,true,true,3,0,0,true,false,true,false,100,200,300));
    }
    @Test public void scopeTopologyConsentAndDeadlineAreNeverRelaxed(){
        assertFalse(eligible(true,false,false,true,3,0,0,false,false,true,false,100,200,300));
        assertFalse(eligible(true,false,true,false,3,0,0,false,false,true,false,100,200,300));
        assertFalse(eligible(true,false,true,true,3,0,0,false,true,true,false,100,200,300));
        assertFalse(eligible(true,false,true,true,3,0,0,false,false,false,false,100,200,300));
        assertFalse(eligible(true,false,true,true,3,0,0,false,false,true,true,100,200,300));
        assertFalse(eligible(true,false,true,true,3,0,0,false,false,true,false,200,200,300));
        assertFalse(eligible(true,false,true,true,3,0,0,false,false,true,false,300,400,300));
    }
    @Test public void bothNewIndependentListsMustProveSameOriginalWindow(){
        assertTrue(FormAssistPolicy.postWriteWindowMetadataPairAllowed(true,true,true,true,100,200,300));
        assertFalse(FormAssistPolicy.postWriteWindowMetadataPairAllowed(false,true,true,true,100,200,300));
        assertFalse(FormAssistPolicy.postWriteWindowMetadataPairAllowed(true,false,true,true,100,200,300));
        assertFalse(FormAssistPolicy.postWriteWindowMetadataPairAllowed(true,true,false,true,100,200,300));
        assertFalse(FormAssistPolicy.postWriteWindowMetadataPairAllowed(true,true,true,false,100,200,300));
        assertFalse(FormAssistPolicy.postWriteWindowMetadataPairAllowed(true,true,true,true,200,200,300));
        assertFalse(FormAssistPolicy.postWriteWindowMetadataPairAllowed(true,true,true,true,300,400,300));
    }
    @Test public void missingProofNeverReplaysAcceptedTitleOrPermitsNextWrite(){
        assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,0,0,0,1));
        assertEquals(FormAssistPolicy.FillAction.WRITE_DESCRIPTION,FormAssistPolicy.fillPlan(7,1,0,0,1));
        assertEquals(FormAssistPolicy.FillAction.WRITE_COPYRIGHT,FormAssistPolicy.fillPlan(7,3,0,0,3));
        assertFalse(FormAssistPolicy.smartUploadReadbackAllowed(true,2,1,false));
        assertTrue(FormAssistPolicy.smartUploadReadbackAllowed(true,2,7,true));
    }
}
