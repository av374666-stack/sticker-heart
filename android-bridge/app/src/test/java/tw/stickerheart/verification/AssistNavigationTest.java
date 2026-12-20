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
        assertTrue(FormAssistPolicy.navigationTapAllowed(1,1,true,true,0,0,2,0));
        assertTrue(FormAssistPolicy.navigationTapAllowed(2,1,true,true,0,0,1,0));
        assertFalse(FormAssistPolicy.navigationTapAllowed(0,1,true,true,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationTapAllowed(3,1,true,true,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationTapAllowed(1,2,true,true,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationTapAllowed(1,1,false,true,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationTapAllowed(1,1,true,false,0,0,2,0));
        assertFalse(FormAssistPolicy.navigationTapAllowed(1,1,true,true,1,0,2,0));
        assertFalse(FormAssistPolicy.navigationTapAllowed(1,1,true,true,0,1,2,0));
        assertFalse(FormAssistPolicy.navigationTapAllowed(1,1,true,true,0,0,9,0));
        assertFalse(FormAssistPolicy.navigationTapAllowed(1,1,true,true,0,0,2,1));
    }
    @Test public void blocksDuplicateAmbiguousOrEditingScreens(){
        assertEquals(FormAssistPolicy.Navigation.EXISTING,FormAssistPolicy.navigation(true,false,true,false,false,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,true,false,false,false,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,false,false,true,false,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,false,false,false,true,0));
        assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(false,false,false,false,false,0));
    }
}
