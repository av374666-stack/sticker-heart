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
    @Test public void directChooserUsesOneFirstGestureAndNeverFallsBackAgain(){
        assertTrue(FormAssistPolicy.navigationTapPhase(2,0,0,true));
        assertTrue(FormAssistPolicy.navigationTapPhase(2,1,0,true));
        assertFalse(FormAssistPolicy.navigationTapPhase(1,0,0,true));
        assertFalse(FormAssistPolicy.navigationTapPhase(2,2,0,true));
        assertFalse(FormAssistPolicy.navigationTapPhase(2,3,0,true));
        assertTrue(FormAssistPolicy.navigationTapPhase(2,1,1,true)); // prior New fallback is not a type tap
        assertFalse(FormAssistPolicy.navigationTapPhase(2,0,1,true));
        assertFalse(FormAssistPolicy.navigationTapPhase(2,1,2,true));
        assertTrue(FormAssistPolicy.navigationTapPhase(2,2,1,false));
        assertFalse(FormAssistPolicy.navigationTapPhase(2,1,1,false));
        assertFalse(FormAssistPolicy.navigationRetryAllowed(2,false,true,false,1,1000,6500,9000,20000));
        assertTrue(FormAssistPolicy.directChooserStable(true,1000,2500,6000));
        assertFalse(FormAssistPolicy.directChooserStable(false,1000,2500,6000));
        assertFalse(FormAssistPolicy.directChooserStable(true,1000,2499,6000));
        assertFalse(FormAssistPolicy.directChooserStable(true,1000,6000,6000));
    }
    @Test public void directChooserIsLimitedToFreshUnwrittenCertainApprovedPack(){
        assertTrue(FormAssistPolicy.directChooserEligible(true,false,true,false,0,0,0,0,false,false,true,2500,6000));
        assertTrue(FormAssistPolicy.directChooserEligible(true,false,true,false,1,0,0,0,false,false,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(false,false,true,false,0,0,0,0,false,false,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,true,true,false,0,0,0,0,false,false,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,false,false,false,0,0,0,0,false,false,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,false,true,true,0,0,0,0,false,false,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,false,true,false,2,0,0,0,false,false,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,false,true,false,1,1,0,0,false,false,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,false,true,false,1,0,1,0,false,false,true,2500,6000));
        assertTrue(FormAssistPolicy.directChooserEligible(true,false,true,false,1,0,0,1,false,false,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,false,true,false,0,0,0,1,false,false,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,false,true,false,1,0,0,2,false,false,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,false,true,false,1,0,0,0,true,false,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,false,true,false,1,0,0,0,false,true,true,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,false,true,false,1,0,0,0,false,false,false,2500,6000));
        assertFalse(FormAssistPolicy.directChooserEligible(true,false,true,false,1,0,0,0,false,false,true,6000,6000));
    }
    @Test public void blocksDuplicateAmbiguousOrEditingScreens(){
        assertEquals(FormAssistPolicy.Navigation.EXISTING,FormAssistPolicy.navigation(true,false,true,false,false,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,true,false,false,false,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,false,false,true,false,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,false,false,false,true,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(false,false,false,false,false,0));
    }
}
