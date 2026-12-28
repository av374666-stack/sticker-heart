package tw.stickerheart.verification;

import org.junit.Test;
import static org.junit.Assert.*;

public class UploadReadbackPolicyTest {
    @Test public void onlyExplicitUploadLabelsCount(){
        assertEquals(16,UploadReadbackPolicy.explicitCount("已上傳 16 張"));
        assertEquals(8,UploadReadbackPolicy.explicitCount("已上傳８張"));
        assertEquals(24,UploadReadbackPolicy.explicitCount("24 stickers uploaded"));
        assertEquals(40,UploadReadbackPolicy.explicitCount("Uploaded 40 stickers"));
        assertEquals(0,UploadReadbackPolicy.explicitCount("已上傳 0 張"));
        for(String s:new String[]{"16張","16/16","16 stickers","未上傳 16 張","預計上傳 16 張","已上傳 16 張，送審中","0/16","已上傳 016 張"})
            assertEquals(UploadReadbackPolicy.UNKNOWN,UploadReadbackPolicy.explicitCount(s));
        assertEquals(UploadReadbackPolicy.CONFLICT,UploadReadbackPolicy.nodeCount("已上傳 16 張","已上傳 0 張"));
        assertEquals(16,UploadReadbackPolicy.nodeCount("已上傳 16 張","16 stickers uploaded"));
    }
    @Test public void rejectAmbiguousOrWrongEditorEvidence(){
        assertTrue(UploadReadbackPolicy.editorEvidence(0,true,false,1,1,false,1,16,false));
        assertFalse(UploadReadbackPolicy.editorEvidence(0,false,false,1,1,false,1,16,false));
        assertFalse(UploadReadbackPolicy.editorEvidence(0,true,true,1,1,false,1,16,false));
        assertFalse(UploadReadbackPolicy.editorEvidence(0,true,false,2,1,false,1,16,false));
        assertFalse(UploadReadbackPolicy.editorEvidence(0,true,false,1,0,false,1,16,false));
        assertFalse(UploadReadbackPolicy.editorEvidence(0,true,false,1,1,true,1,16,false));
        assertFalse(UploadReadbackPolicy.editorEvidence(0,true,false,1,1,false,2,16,false));
        assertFalse(UploadReadbackPolicy.editorEvidence(0,true,false,1,1,false,1,24,false));
        assertFalse(UploadReadbackPolicy.editorEvidence(0,true,false,1,1,false,1,16,true));
    }
    @Test public void stableFullCountNeedsTwoSnapshotsSameScopeAndDeadline(){
        ScopedReadback<String> t=new ScopedReadback<>(x->x,x->{});
        for(int i=0;i<4;i++){
            int count=FormAssistPolicy.COUNTS[i];boolean full=UploadReadbackPolicy.fullCount(i,count);
            assertFalse(t.observe(i,7,"https://creator.line.me/my/item","doc","count",full,100,10000));
            assertFalse(t.observe(i,7,"https://creator.line.me/my/item","doc","count",full,1099,10000));
            assertTrue(t.observe(i,7,"https://creator.line.me/my/item","doc","count",full,1100,10000));
            t.reset();
        }
        assertFalse(t.observe(0,7,"a","one","a",true,100,10000));
        assertFalse(t.observe(0,8,"a","one","a",true,1500,10000));
        assertFalse(t.observe(0,8,"b","one","a",true,3000,10000));
        assertFalse(t.observe(0,8,"b","one","a",UploadReadbackPolicy.fullCount(0,15),4500,10000));
        assertFalse(t.observe(0,8,"b","one","a",true,6000,10000));
        assertFalse(t.observe(0,8,"b","one","a",true,10000,10000));
        assertFalse(t.observe(0,8,"b","one","a",true,11000,40000));
        assertFalse(t.observe(0,8,"b","one","a",true,25000,40000));
        t.reset();
        assertFalse(t.observe(0,8,"b","one","a",true,27000,40000));
    }
    @Test public void dispatchRejectsDuplicateEmptyOrConflictingUploadLabels(){
        assertTrue(UploadReadbackPolicy.dispatchUploadCountAllowed(0,false,UploadReadbackPolicy.UNKNOWN));
        assertTrue(UploadReadbackPolicy.dispatchUploadCountAllowed(1,false,0));
        assertFalse(UploadReadbackPolicy.dispatchUploadCountAllowed(2,false,0));
        assertFalse(UploadReadbackPolicy.dispatchUploadCountAllowed(1,true,0));
        assertFalse(UploadReadbackPolicy.dispatchUploadCountAllowed(0,true,UploadReadbackPolicy.UNKNOWN));
        assertFalse(UploadReadbackPolicy.dispatchUploadCountAllowed(1,false,8));
        assertFalse(UploadReadbackPolicy.fullCount(-1,0));
    }
    @Test public void pickerEntryNeverExtendsConsent(){
        assertEquals(46000,FormAssistPolicy.pickerEntryDeadline(1000,100000));
        assertEquals(3000,FormAssistPolicy.pickerEntryDeadline(1000,3000));
        assertEquals(-1,FormAssistPolicy.pickerEntryDeadline(3000,3000));
        assertEquals(-1,FormAssistPolicy.pickerEntryDeadline(-1,3000));
    }
    @Test public void completeUploadCountNeverAdvancesWithoutReview(){
        assertEquals(-1,BatchSalePolicy.remainingAfterReview(15,0,1,0,100,200));
        assertEquals(-1,BatchSalePolicy.next(15,15,1,0));
        assertEquals(14,BatchSalePolicy.remainingAfterReview(15,0,1,1,100,200));
    }
    @Test public void dispatchEditorRejectsChangedOrAmbiguousProductAndPriorUploads(){
        for(int p=0;p<4;p++){
            assertTrue(UploadReadbackPolicy.dispatchEditorEvidence(p,true,false,1,1,false,false));
            assertFalse(UploadReadbackPolicy.dispatchEditorEvidence(p,false,false,1,1,false,false));
            assertFalse(UploadReadbackPolicy.dispatchEditorEvidence(p,true,true,1,1,false,false));
            assertFalse(UploadReadbackPolicy.dispatchEditorEvidence(p,true,false,0,1,false,false));
            assertFalse(UploadReadbackPolicy.dispatchEditorEvidence(p,true,false,2,1,false,false));
            assertFalse(UploadReadbackPolicy.dispatchEditorEvidence(p,true,false,1,0,false,false));
            assertFalse(UploadReadbackPolicy.dispatchEditorEvidence(p,true,false,1,2,false,false));
            assertFalse(UploadReadbackPolicy.dispatchEditorEvidence(p,true,false,1,1,true,false));
            assertFalse(UploadReadbackPolicy.dispatchEditorEvidence(p,true,false,1,1,false,true));
        }
        assertFalse(UploadReadbackPolicy.dispatchEditorEvidence(4,true,false,1,1,false,false));
    }
    @Test public void freshPickerProofRejectsDocumentControlCountOrAuthorizationChanges(){
        assertTrue(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,true,false,true,true,true,true,100,200));
        // Preserve the legacy first-upload route with no explicit count label;
        // this is not positive empty evidence and cannot resize a draft.
        assertTrue(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,true,false,false,false,true,true,100,200));
        for(int i=0;i<5;i++){
            boolean[] v={true,true,true,true,true};
            v[i]=false;
            assertFalse(UploadReadbackPolicy.dispatchControlRecheck(v[0],v[1],v[2],v[3],v[4],true,false,true,true,true,true,100,200));
        }
        assertFalse(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,false,false,true,true,true,true,100,200));
        assertFalse(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,true,false,true,true,false,true,100,200));
        assertFalse(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,true,false,true,true,true,false,100,200));
        assertFalse(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,true,false,true,true,true,true,200,200));
        assertFalse(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,true,false,true,true,true,true,-1,200));
    }
    @Test public void freshCountChoiceNeedsUnselectedIsolatedGroupAndPositiveEmptyEvidence(){
        assertTrue(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,false,true,true,true,true,true,100,200));
        assertFalse(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,true,true,true,true,true,true,100,200));
        assertFalse(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,false,true,false,true,true,true,100,200));
        assertFalse(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,false,true,true,false,true,true,100,200));
        assertFalse(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,false,true,false,true,true,true,true,true,100,200));
        assertFalse(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,false,false,true,true,true,true,true,100,200));
    }
}
