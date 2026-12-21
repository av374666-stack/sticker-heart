package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;
public class NativeTlsProofTest {
    @Test public void onlyExactOriginCanRequestNativeProof(){
        assertTrue(FormAssistPolicy.needsNativeTlsProof("creator.line.me/my"));
        assertFalse(FormAssistPolicy.needsNativeTlsProof("http://creator.line.me/my"));
        assertFalse(FormAssistPolicy.needsNativeTlsProof("creator.line.me.evil.example/my"));
        assertFalse(FormAssistPolicy.needsNativeTlsProof("https://creator.line.me/my"));
    }
    @Test public void requiresPositiveNativeEvidence(){
        assertTrue(FormAssistPolicy.nativePanelAllowed(1,1,1,0));
        assertFalse(FormAssistPolicy.nativePanelAllowed(1,1,1,1));
        assertFalse(FormAssistPolicy.nativePanelAllowed(0,1,1,0));
        assertFalse(FormAssistPolicy.nativePanelAllowed(1,2,1,0));
        assertTrue(FormAssistPolicy.secureLabel("Connection is secure"));
        assertFalse(FormAssistPolicy.secureLabel("Connection is not secure"));
        assertTrue(FormAssistPolicy.insecureLabel("Connection is not secure"));
    }
    private NativeTlsProof proof(){return new NativeTlsProof("creator.line.me/my",7,0,1,0,100,10000);}
    @Test public void onlyOnceAndOnlyAfterVerification(){
        NativeTlsProof p=proof();assertFalse(p.consume("creator.line.me/my",7,0,1,0,true,200));
        p=proof();assertTrue(p.verify(200));assertTrue(p.consume("creator.line.me/my",7,0,1,0,true,300));
        assertFalse(p.consume("creator.line.me/my",7,0,1,0,true,301));
    }
    @Test public void rejectChangedAddressWindowPackStageOrWebView(){
        for(int i=0;i<6;i++){
            NativeTlsProof p=proof();assertTrue(p.verify(200));
            assertFalse(p.consume(i==0?"creator.line.me/other":"creator.line.me/my",i==1?8:7,i==2?1:0,i==3?2:1,i==4?2:0,i!=5,300));
        }
    }
    @Test public void matchingPreflightDoesNotConsumeOrExtendProof(){
        NativeTlsProof p=proof();
        assertFalse(p.matches("creator.line.me/my",7,0,1,0,true,150));
        assertTrue(p.verify(200));
        assertFalse(p.matches("creator.line.me/other",7,0,1,0,true,300));
        assertFalse(p.matches("creator.line.me/my",8,0,1,0,true,300));
        assertFalse(p.matches("creator.line.me/my",7,0,1,0,false,300));
        assertFalse(p.matches("creator.line.me/my",7,0,2,0,true,300));
        assertTrue(p.matches("creator.line.me/my",7,0,1,0,true,300));
        assertTrue(p.matches("creator.line.me/my",7,0,1,0,true,301));
        assertTrue(p.consume("creator.line.me/my",7,0,1,0,true,302));
        assertFalse(p.matches("creator.line.me/my",7,0,1,0,true,303));
        assertFalse(p.consume("creator.line.me/my",7,0,1,0,true,304));
        p=proof();assertTrue(p.verify(200));assertFalse(p.matches("creator.line.me/my",7,0,1,0,true,3700));
    }
    @Test public void proofExpiresAndNeverExtendsConsent(){
        NativeTlsProof p=proof();assertFalse(p.verify(8100));
        p=proof();assertTrue(p.verify(200));assertFalse(p.consume("creator.line.me/my",7,0,1,0,true,3700));
        p=new NativeTlsProof("creator.line.me/my",7,0,1,0,100,250);
        assertTrue(p.verify(200));assertFalse(p.consume("creator.line.me/my",7,0,1,0,true,250));
    }
}
