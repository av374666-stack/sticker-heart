package tw.stickerheart.verification;

import org.junit.Test;
import static org.junit.Assert.*;

public class SourceRecoveryPolicyTest {
    @Test public void routePrivateSnapshotBeforeExternalGrantAndFailClosed(){
        assertEquals(SourceRecoveryPolicy.SourcePlan.PRIVATE_COPY,SourceRecoveryPolicy.sourcePlan(4,true,0,false));
        assertEquals(SourceRecoveryPolicy.SourcePlan.PRIVATE_COPY,SourceRecoveryPolicy.sourcePlan(4,true,4,true));
        assertEquals(SourceRecoveryPolicy.SourcePlan.EXTERNAL_GRANTS,SourceRecoveryPolicy.sourcePlan(0,false,4,true));
        assertEquals(SourceRecoveryPolicy.SourcePlan.RECOVERY_REQUIRED,SourceRecoveryPolicy.sourcePlan(0,true,4,true));
        assertEquals(SourceRecoveryPolicy.SourcePlan.RECOVERY_REQUIRED,SourceRecoveryPolicy.sourcePlan(0,false,0,true));
        assertEquals(SourceRecoveryPolicy.SourcePlan.RECOVERY_REQUIRED,SourceRecoveryPolicy.sourcePlan(2,true,4,true));
        assertEquals(SourceRecoveryPolicy.SourcePlan.FIRST_SELECTION,SourceRecoveryPolicy.sourcePlan(0,false,0,false));
    }
    @Test public void oneRetryOnlyWithinOriginalAuthentication(){
        assertTrue(SourceRecoveryPolicy.retryAllowed(true,true,0,100,200));
        assertFalse(SourceRecoveryPolicy.retryAllowed(true,true,1,100,200));
        assertFalse(SourceRecoveryPolicy.retryAllowed(true,true,0,200,200));
        assertFalse(SourceRecoveryPolicy.retryAllowed(true,true,0,201,200));
        assertFalse(SourceRecoveryPolicy.retryAllowed(true,true,0,-1,200));
        assertFalse(SourceRecoveryPolicy.retryAllowed(true,true,0,0,0));
    }
    @Test public void replacementMayReuseOnlyTheUnexpiredAuthorization(){
        assertTrue(SourceRecoveryPolicy.authorizationActive(100,200));
        assertFalse(SourceRecoveryPolicy.authorizationActive(200,200));
        assertFalse(SourceRecoveryPolicy.authorizationActive(0,0));
    }
    @Test public void freshSelectionAndInvalidContentNeverRetry(){
        assertFalse(SourceRecoveryPolicy.retryAllowed(false,true,0,100,200));
        assertFalse(SourceRecoveryPolicy.retryAllowed(true,false,0,100,200));
        assertFalse(SourceRecoveryPolicy.retryAllowed(true,false,1,100,200));
    }
    @Test public void originalDigestMustStillMatchExactly(){
        String expected="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        String changed="baaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        assertTrue(SourceRecoveryPolicy.sameDigest(expected,expected));
        assertFalse(SourceRecoveryPolicy.sameDigest(changed,expected));
        assertFalse(SourceRecoveryPolicy.sameDigest(expected,null));
        assertFalse(SourceRecoveryPolicy.sameDigest(null,expected));
        assertFalse(SourceRecoveryPolicy.sameDigest("abc","abc"));
    }
}
