package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;
public class SaleCheckpointTest {
    @Test public void ambiguityIsPerPackAndCannotBeConfusedWithReceipt(){
        int mask=SaleCheckpoint.mark(0,0);
        assertTrue(SaleCheckpoint.uncertain(mask,0));
        assertFalse(SaleCheckpoint.uncertain(mask,1));
        mask=SaleCheckpoint.mark(mask,2);
        assertTrue(SaleCheckpoint.uncertain(mask,0));
        assertTrue(SaleCheckpoint.uncertain(mask,2));
        assertEquals(mask,SaleCheckpoint.mark(mask,-1));
        mask=SaleCheckpoint.clear(mask,0);
        assertFalse(SaleCheckpoint.uncertain(mask,0));
        assertTrue(SaleCheckpoint.uncertain(mask,2));
    }
    @Test public void draftCardMustBeUniqueAndEditing(){
        assertTrue(FormAssistPolicy.draftCardAllowed(1,1,1,false));
        assertTrue(FormAssistPolicy.ownerEditingCardAllowed(1,1,1,0,false));
        assertFalse(FormAssistPolicy.ownerEditingCardAllowed(1,1,1,1,false));
        assertFalse(FormAssistPolicy.ownerEditingCardAllowed(2,1,1,0,false));
        assertFalse(FormAssistPolicy.ownerEditingCardAllowed(1,2,1,0,false));
        assertFalse(FormAssistPolicy.ownerEditingCardAllowed(1,1,0,0,false));
        assertFalse(FormAssistPolicy.ownerEditingCardAllowed(1,1,1,0,true));
        assertFalse(FormAssistPolicy.draftCardAllowed(1,0,1,false));
        assertFalse(FormAssistPolicy.draftCardAllowed(2,1,1,false));
        assertFalse(FormAssistPolicy.draftCardAllowed(1,1,2,false));
        assertFalse(FormAssistPolicy.draftCardAllowed(1,2,1,false));
        assertFalse(FormAssistPolicy.draftCardAllowed(1,1,1,true));
    }
}
