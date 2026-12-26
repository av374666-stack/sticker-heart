package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChromeHomeRecoveryTest {
    @Test public void exactNativeMarkerFamiliesAndNoOrdinaryUrl(){
        assertEquals(1,FormAssistPolicy.chromeHomeMarker("com.android.chrome:id/search_box"));
        assertEquals(1,FormAssistPolicy.chromeHomeMarker("com.android.chrome:id/composeplate_view"));
        assertEquals(2,FormAssistPolicy.chromeHomeMarker("com.android.chrome:id/ntp_content"));
        assertEquals(2,FormAssistPolicy.chromeHomeMarker("com.android.chrome:id/search_provider_logo"));
        assertEquals(0,FormAssistPolicy.chromeHomeMarker("evil:id/search_box"));
        assertEquals(0,FormAssistPolicy.chromeHomeMarker("com.android.chrome:id/url_bar"));
        assertTrue(FormAssistPolicy.chromeHomeSurface(null,3,false,false,true));
        assertTrue(FormAssistPolicy.chromeHomeSurface("chrome://newtab/",3,false,false,true));
        assertTrue(FormAssistPolicy.chromeHomeSurface("搜尋 Google 或輸入網址",3,false,false,true));
        assertFalse(FormAssistPolicy.chromeHomeSurface("https://creator.line.me/signup/line_auth",3,false,false,true));
        assertFalse(FormAssistPolicy.chromeHomeSurface("https://creator.line.me/my/",3,false,false,true));
        assertFalse(FormAssistPolicy.chromeHomeSurface("https://google.com",3,false,false,true));
        assertFalse(FormAssistPolicy.chromeHomeSurface("chrome://newtab/evil",3,false,false,true));
        assertFalse(FormAssistPolicy.chromeHomeSurface(null,1,false,false,true));
        assertFalse(FormAssistPolicy.chromeHomeSurface(null,2,false,false,true));
        assertFalse(FormAssistPolicy.chromeHomeSurface(null,3,true,false,true));
        assertFalse(FormAssistPolicy.chromeHomeSurface(null,3,false,true,true));
        assertFalse(FormAssistPolicy.chromeHomeSurface(null,3,false,false,false));
    }
    private boolean allowed(boolean smart,boolean verify,int pack,int nav,int stage,int fill,boolean batch,
            boolean closed,boolean uncertain,boolean approved,boolean same,long first,long now,long expiry){
        return FormAssistPolicy.chromeHomeEntryAllowed(smart,verify,pack,nav,stage,fill,batch,closed,uncertain,approved,same,first,now,expiry);
    }
    @Test public void originalConsentAndSafePreWriteOnly(){
        assertTrue(allowed(true,false,0,0,0,0,false,false,false,true,true,1000,2500,6000));
        assertFalse(allowed(false,false,0,0,0,0,false,false,false,true,true,1000,2500,6000));
        assertFalse(allowed(true,true,0,0,0,0,false,false,false,true,true,1000,2500,6000));
        assertFalse(allowed(true,false,4,0,0,0,false,false,false,true,true,1000,2500,6000));
        assertFalse(allowed(true,false,0,1,0,0,false,false,false,true,true,1000,2500,6000));
        assertFalse(allowed(true,false,0,0,1,0,false,false,false,true,true,1000,2500,6000));
        assertFalse(allowed(true,false,0,0,0,1,false,false,false,true,true,1000,2500,6000));
        assertFalse(allowed(true,false,0,0,0,0,true,false,false,true,true,1000,2500,6000));
        assertFalse(allowed(true,false,0,0,0,0,false,true,false,true,true,1000,2500,6000));
        assertFalse(allowed(true,false,0,0,0,0,false,false,true,true,true,1000,2500,6000));
        assertFalse(allowed(true,false,0,0,0,0,false,false,false,false,true,1000,2500,6000));
        assertFalse(allowed(true,false,0,0,0,0,false,false,false,true,false,1000,2500,6000));
        assertFalse(allowed(true,false,0,0,0,0,false,false,false,true,true,1000,2499,6000));
        assertFalse(allowed(true,false,0,0,0,0,false,false,false,true,true,1000,6000,6000));
    }
}
