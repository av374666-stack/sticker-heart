package tw.stickerheart.verification;

import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class FillPickerBatchRegressionTest {
 @Test public void boundedOriginalRowsExcludeForeignAndAmbiguousScopes(){
    Object root=new Object(),doc=new Object(),row=new Object(),input=new Object(),label=new Object(),
        otherRow=new Object(),otherInput=new Object(),foreign=new Object();
    IdentityHashMap<Object,Object> map=new IdentityHashMap<>();
    map.put(root,null);map.put(doc,root);map.put(row,doc);map.put(input,row);map.put(label,row);
    map.put(otherRow,doc);map.put(otherInput,otherRow);map.put(foreign,root);
    List<Object> field=VerifiedCardScope.selectBounded(map,doc,row,input,8,64,false);
    assertNotNull(field);assertEquals(3,field.size());assertTrue(field.contains(label));assertFalse(field.contains(otherInput));
    assertNull(VerifiedCardScope.selectBounded(map,doc,doc,input,8,64,false));
    assertNull(VerifiedCardScope.selectBounded(map,doc,row,foreign,8,64,false));
    assertNull(VerifiedCardScope.selectBounded(map,doc,row,row,8,64,false));
    assertNotNull(VerifiedCardScope.selectBounded(map,doc,row,row,8,64,true)); // native item can expose exact label
    assertNull(VerifiedCardScope.selectBounded(map,doc,row,input,8,2,false));
 }
 @Test public void readbackReobservationNeverReplaysOrExtendsConsent(){
    int bit=FormAssistPolicy.formReadbackBit(2,3);
    assertTrue(FormAssistPolicy.formReadbackRecoveryAllowed(true,false,2,2,3,false,true,0,true,true,1000,2500,6000));
    assertFalse(FormAssistPolicy.formReadbackRecoveryAllowed(true,false,2,2,3,false,true,bit,true,true,1000,2500,6000));
    assertFalse(FormAssistPolicy.formReadbackRecoveryAllowed(true,true,2,2,3,false,true,0,true,true,1000,2500,6000));
    assertFalse(FormAssistPolicy.formReadbackRecoveryAllowed(true,false,2,1,3,false,true,0,true,true,1000,2500,6000));
    assertFalse(FormAssistPolicy.formReadbackRecoveryAllowed(true,false,2,2,3,true,true,0,true,true,1000,2500,6000));
    assertFalse(FormAssistPolicy.formReadbackRecoveryAllowed(true,false,2,2,3,false,false,0,true,true,1000,2500,6000));
    assertFalse(FormAssistPolicy.formReadbackRecoveryAllowed(true,false,2,2,3,false,true,0,false,true,1000,2500,6000));
    assertFalse(FormAssistPolicy.formReadbackRecoveryAllowed(true,false,2,2,3,false,true,0,true,false,1000,2500,6000));
    assertFalse(FormAssistPolicy.formReadbackRecoveryAllowed(true,false,2,2,3,false,true,0,true,true,1000,2499,6000));
    assertFalse(FormAssistPolicy.formReadbackRecoveryAllowed(true,false,2,2,3,false,true,0,true,true,1000,6000,6000));
    assertTrue(FormAssistPolicy.formReadbackBit(3,7)!=0);
    assertEquals(0,FormAssistPolicy.formReadbackBit(4,0));
    assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,1,0,0,3));
 }
 @Test public void privateFileRequiresEntireProvenNativeRowAndOriginalDeadline(){
    assertTrue(FormAssistPolicy.pickerFileRowAllowed(true,1,1,0,true,true,true,true));
    assertFalse(FormAssistPolicy.pickerFileRowAllowed(false,1,1,0,true,true,true,true));
    assertFalse(FormAssistPolicy.pickerFileRowAllowed(true,2,1,0,true,true,true,true));
    assertFalse(FormAssistPolicy.pickerFileRowAllowed(true,1,2,0,true,true,true,true));
    assertFalse(FormAssistPolicy.pickerFileRowAllowed(true,1,1,1,true,true,true,true));
    assertFalse(FormAssistPolicy.pickerFileRowAllowed(true,1,1,0,false,true,true,true));
    assertFalse(FormAssistPolicy.pickerFileRowAllowed(true,1,1,0,true,false,true,true));
    assertFalse(FormAssistPolicy.pickerFileRowAllowed(true,1,1,0,true,true,false,true));
    assertFalse(FormAssistPolicy.pickerFileRowAllowed(true,1,1,0,true,true,true,false));
    assertTrue(FormAssistPolicy.pickerFileStable(true,1000,2000,6000,8000));
    assertFalse(FormAssistPolicy.pickerFileStable(false,1000,2000,6000,8000));
    assertFalse(FormAssistPolicy.pickerFileStable(true,1000,1999,6000,8000));
    assertFalse(FormAssistPolicy.pickerFileStable(true,1000,6000,6000,8000));
    assertFalse(FormAssistPolicy.pickerFileStable(true,1000,6000,8000,6000));
    assertTrue(FormAssistPolicy.observeAfterFileRequest(true,true,100,200));
    assertFalse(FormAssistPolicy.observeAfterFileRequest(true,false,100,200));
    assertFalse(FormAssistPolicy.observeAfterFileRequest(false,true,100,200));
    assertFalse(FormAssistPolicy.observeAfterFileRequest(true,true,200,200));
 }
 @Test public void exactCountChangeOnlyInVerifiedNewEmptyDraft(){
    int mask=0;for(int n:new int[]{8,16,24,32,40})mask|=FormAssistPolicy.countOptionBit(n);
    assertTrue(FormAssistPolicy.countGroupAllowed(mask,5,1,true));
    assertFalse(FormAssistPolicy.countGroupAllowed(mask,5,2,true));
    assertFalse(FormAssistPolicy.countGroupAllowed(mask,5,1,false));
    assertFalse(FormAssistPolicy.countGroupAllowed(mask&~1,4,1,true));
    assertEquals(0,FormAssistPolicy.countOptionBit(88));
    assertTrue(FormAssistPolicy.explicitEmptyUpload("已上傳 0 張"));
    assertFalse(FormAssistPolicy.explicitEmptyUpload("0/8"));
    assertFalse(FormAssistPolicy.explicitEmptyUpload("已上傳 8 張"));
    assertTrue(FormAssistPolicy.newCountChoiceAllowed(true,true,2,2,false,true,true,false,true,100,200));
    assertFalse(FormAssistPolicy.newCountChoiceAllowed(true,false,2,2,false,true,true,false,true,100,200));
    assertFalse(FormAssistPolicy.newCountChoiceAllowed(true,true,3,2,false,true,true,false,true,100,200));
    assertFalse(FormAssistPolicy.newCountChoiceAllowed(true,true,2,2,true,true,true,false,true,100,200));
    assertFalse(FormAssistPolicy.newCountChoiceAllowed(true,true,2,2,false,false,true,false,true,100,200));
    assertFalse(FormAssistPolicy.newCountChoiceAllowed(true,true,2,2,false,true,false,false,true,100,200));
    assertFalse(FormAssistPolicy.newCountChoiceAllowed(true,true,2,2,false,true,true,true,true,100,200));
    assertFalse(FormAssistPolicy.newCountChoiceAllowed(true,true,2,2,false,true,true,false,false,100,200));
    assertFalse(FormAssistPolicy.newCountChoiceAllowed(true,true,2,2,false,true,true,false,true,200,200));
 }
 @Test public void fourApprovedPacksFillReadbackThenSelectAndObserveNoReplay(){
    int remaining=15, uncertain=0, observed=0, images=0;
    for(int pack=0;pack<4;pack++){
        assertEquals(pack,BatchSalePolicy.next(remaining,15,uncertain,observed));
        assertEquals(FormAssistPolicy.FillAction.WRITE_TITLE,FormAssistPolicy.fillPlan(7,0,0,0,0));
        assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,0,0,0,1));
        assertEquals(FormAssistPolicy.FillAction.WRITE_DESCRIPTION,FormAssistPolicy.fillPlan(7,1,0,0,1));
        assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,1,0,0,3));
        assertEquals(FormAssistPolicy.FillAction.WRITE_COPYRIGHT,FormAssistPolicy.fillPlan(7,3,0,0,3));
        assertEquals(FormAssistPolicy.FillAction.VERIFIED,FormAssistPolicy.fillPlan(7,7,0,0,7));
        assertTrue(FormAssistPolicy.pickerAllowed(pack,FormAssistPolicy.ROOT,FormAssistPolicy.FILES[pack]));
        assertTrue(FormAssistPolicy.uploadAllowed(pack,FormAssistPolicy.TITLES[pack],"編輯中",FormAssistPolicy.COUNTS[pack]+"張"));
        images+=FormAssistPolicy.COUNTS[pack];uncertain|=1<<pack;
        assertEquals(-1,BatchSalePolicy.remainingAfterReview(remaining,pack,uncertain,observed,100,200));
        observed|=1<<pack;remaining=BatchSalePolicy.remainingAfterReview(remaining,pack,uncertain,observed,100,200);
        if(pack<3){
            assertTrue(BatchSalePolicy.reviewedManagerEvidence(pack,pack+1,1,2,true)>0);
            assertEquals(0,BatchSalePolicy.reviewedManagerEvidence(pack,pack+1,1,2,false));
            assertEquals(0,BatchSalePolicy.reviewedManagerEvidence(pack,pack+1,0,2,true));
            assertEquals(0,BatchSalePolicy.reviewedManagerEvidence(pack,pack+1,1,1,true));
        }
    }
    assertEquals(88,images);assertEquals(0,remaining);assertEquals(15,observed);
    assertEquals(-1,BatchSalePolicy.next(15,15,uncertain,observed));
 }
 @Test public void diagnosticsDistinguishWrittenFromVerifiedAndResetForNextPack(){
    AssistFeedback f=new AssistFeedback();f.start(0,1000);
    f.formProbe(7,1,0,0,3,100);f.note(AssistFeedback.Step.FILL_ACTION_READBACK,110);
    assertTrue(f.description(111).contains("實際相符 1/3；已請求 2"));
    f.clearFormProbe(120);f.note(AssistFeedback.Step.BATCH_NEXT,125);
    assertFalse(f.description(130).contains("實際相符"));
 }
}
