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
        UploadReadbackPolicy.Tracker t=new UploadReadbackPolicy.Tracker();
        for(int i=0;i<4;i++){
            int count=FormAssistPolicy.COUNTS[i];
            assertFalse(t.observe(i,7,"https://creator.line.me/my/item",count,100,10000));
            assertFalse(t.observe(i,7,"https://creator.line.me/my/item",count,1099,10000));
            assertTrue(t.observe(i,7,"https://creator.line.me/my/item",count,1100,10000));
            t.reset();
        }
        assertFalse(t.observe(0,7,"a",16,100,10000));
        assertFalse(t.observe(0,8,"a",16,1500,10000));
        assertFalse(t.observe(0,8,"b",16,3000,10000));
        assertFalse(t.observe(0,8,"b",15,4500,10000));
        assertFalse(t.observe(0,8,"b",16,6000,10000));
        assertFalse(t.observe(0,8,"b",16,10000,10000));
        assertFalse(t.observe(0,8,"b",16,11000,40000));
        assertFalse(t.observe(0,8,"b",16,25000,40000));
        t.reset();
        assertFalse(t.observe(0,8,"b",16,27000,40000));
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
}
