package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;
public class AssistNavigationTest {
    @Test public void opensOnlyConfirmedScreensOnce(){
        assertEquals(FormAssistPolicy.Navigation.NEW,FormAssistPolicy.navigation(true,false,false,false,false,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,false,false,false,false,1));
        assertEquals(FormAssistPolicy.Navigation.STICKER_TYPE,FormAssistPolicy.navigation(false,true,false,false,false,1));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(false,true,false,false,false,2));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(false,true,false,false,false,0));
    }
    @Test public void fallbackTapRequiresUniqueForegroundAndUnobscuredTarget(){
        assertTrue(FormAssistPolicy.navigationWindowAllowed(1,1,true,true,true,true,true,true,0,0,0,2,0));
        // Android may report only active OR focused; a matching current Chrome root is still mandatory.
        assertTrue(FormAssistPolicy.navigationWindowAllowed(1,1,true,true,true,false,true,true,0,0,0,2,0));
        assertTrue(FormAssistPolicy.navigationWindowAllowed(2,1,true,true,false,true,true,true,0,0,0,1,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(0,1,true,true,true,true,true,true,0,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(3,1,true,true,true,true,true,true,0,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(1,2,true,true,true,true,true,true,0,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(1,1,false,true,true,true,true,true,0,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(1,1,true,false,true,true,true,true,0,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(1,1,true,true,false,false,true,true,0,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(1,1,true,true,true,false,false,true,0,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(1,1,true,true,true,true,true,false,0,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(1,1,true,true,true,true,true,true,1,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(1,1,true,true,true,true,true,true,0,1,0,2,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(1,1,true,true,true,true,true,true,0,0,1,2,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(1,1,true,true,true,true,true,true,0,0,0,9,0));
        assertFalse(FormAssistPolicy.navigationWindowAllowed(1,1,true,true,true,true,true,true,0,0,0,2,1));
    }
    @Test public void proofCanBeReobservedOnlyBeforeDispatchAndWithinOriginalConsent(){
        assertTrue(FormAssistPolicy.navigationProofRetryAllowed(true,false,1000,12000,20000));
        assertFalse(FormAssistPolicy.navigationProofRetryAllowed(false,false,1000,12000,20000));
        assertFalse(FormAssistPolicy.navigationProofRetryAllowed(true,true,1000,12000,20000));
        assertFalse(FormAssistPolicy.navigationProofRetryAllowed(true,false,12000,12000,20000));
        assertFalse(FormAssistPolicy.navigationProofRetryAllowed(true,false,12000,15000,12000));
    }
    @Test public void blocksDuplicateAmbiguousOrEditingScreens(){
        assertEquals(FormAssistPolicy.Navigation.EXISTING,FormAssistPolicy.navigation(true,false,true,false,false,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,true,false,false,false,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,false,false,true,false,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,false,false,false,true,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(false,false,false,false,false,0));
    }
}
