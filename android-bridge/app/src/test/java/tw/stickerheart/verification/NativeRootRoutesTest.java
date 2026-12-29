package tw.stickerheart.verification;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static tw.stickerheart.verification.NativeRootRoutes.Route.*;

public final class NativeRootRoutesTest {
    private static NativeRootRoutes.Read<String> absent(){return new NativeRootRoutes.Read<>(null,false,false,false);}
    private static NativeRootRoutes.Read<String> present(){return new NativeRootRoutes.Read<>("new",true,true,false);}
    @Test public void postWriteOrdinaryProviderBeforeUnavailableWindowRoots(){
        List<NativeRootRoutes.Route> calls=new ArrayList<>();
        NativeRootRoutes.Result<String> result=NativeRootRoutes.read(true,true,true,()->1,100,r->{
            calls.add(r);return r==STANDARD_ACTIVE?present():absent();});
        assertEquals(Arrays.asList(STANDARD_ACTIVE),calls);assertEquals("new",result.root);
        assertEquals(STANDARD_ACTIVE,result.accepted);assertEquals(1,result.refreshed);
    }
    @Test public void unavailableOrUnrefreshedOrdinaryRootFallsBackOnlyOnce(){
        List<NativeRootRoutes.Route> calls=new ArrayList<>();
        NativeRootRoutes.Result<String> result=NativeRootRoutes.read(true,true,true,()->1,100,r->{
            calls.add(r);return r==STANDARD_ACTIVE?new NativeRootRoutes.Read<>(null,true,false,false):r==ACTIVE_NO_PREFETCH?present():absent();});
        assertEquals(Arrays.asList(STANDARD_ACTIVE,WINDOW_NO_PREFETCH,WINDOW_STANDARD,ACTIVE_NO_PREFETCH),calls);
        assertEquals(ACTIVE_NO_PREFETCH,result.accepted);assertEquals(9,result.returned);assertEquals(8,result.refreshed);
    }
    @Test public void contradictionNeverTriesOtherProvider(){
        List<NativeRootRoutes.Route> calls=new ArrayList<>();
        NativeRootRoutes.Result<String> result=NativeRootRoutes.read(true,true,true,()->1,100,r->{
            calls.add(r);return new NativeRootRoutes.Read<>(null,true,false,true);});
        assertEquals(Arrays.asList(STANDARD_ACTIVE),calls);assertTrue(result.contradiction);assertNull(result.root);
    }
    @Test public void foreignActiveAfterDispatchSelectsExactWindowOnLaterScanOnly(){
        NativeRootRoutes.PostWritePreference p=new NativeRootRoutes.PostWritePreference();
        List<NativeRootRoutes.Route> calls=new ArrayList<>();
        NativeRootRoutes.Result<String> foreign=NativeRootRoutes.read(true,p.ordinaryFirst(true,4),true,()->1,100,r->{
            calls.add(r);return new NativeRootRoutes.Read<>(null,true,false,true);
        });
        p.observe(true,true,4,foreign);
        assertEquals(Arrays.asList(STANDARD_ACTIVE),calls);
        assertNull(foreign.root);assertTrue(foreign.contradiction);
        assertTrue(p.ordinaryFirst(true,4)); // same scan still has no authority
        assertFalse(p.ordinaryFirst(true,5));assertFalse(p.ordinaryFirst(false,5));
        calls.clear();
        NativeRootRoutes.Result<String> next=NativeRootRoutes.read(true,p.ordinaryFirst(true,5),true,()->1,100,r->{
            calls.add(r);return r==WINDOW_NO_PREFETCH?present():absent();
        });
        assertEquals(Arrays.asList(WINDOW_NO_PREFETCH),calls);assertEquals("new",next.root);
        p.reset();assertTrue(p.ordinaryFirst(true,6));
    }
    @Test public void foreignOutsideScopeOrUnprovedMetadataCannotChangeRoute(){
        NativeRootRoutes.PostWritePreference p=new NativeRootRoutes.PostWritePreference();
        NativeRootRoutes.Result<String> foreign=NativeRootRoutes.read(true,true,true,()->1,100,r->new NativeRootRoutes.Read<>(null,true,false,true));
        p.observe(false,true,4,foreign);p.observe(true,false,4,foreign);
        assertTrue(p.ordinaryFirst(true,5));
        NativeRootRoutes.Result<String> wrongWindow=NativeRootRoutes.read(true,false,true,()->1,100,r->new NativeRootRoutes.Read<>(null,true,false,true));
        p.observe(true,true,5,wrongWindow);
        assertTrue(p.ordinaryFirst(true,6));assertEquals(WINDOW_NO_PREFETCH,wrongWindow.contradictedAt);
    }
    @Test public void noProofOrExpiredBudgetNeverQueries(){
        for(boolean proven:new boolean[]{false,true}){
            NativeRootRoutes.Result<String> r=NativeRootRoutes.read(proven,true,true,()->100,100,route->{throw new AssertionError();});
            assertEquals(0,r.attempted);assertNull(r.root);
        }
        assertEquals(0,NativeRootRoutes.read(false,true,true,()->1,100,r->{throw new AssertionError();}).attempted);
    }
    @Test public void deadlineCannotBeExtendedByFailedRead(){
        long[] now={1};NativeRootRoutes.Result<String> result=NativeRootRoutes.read(true,true,true,()->now[0],100,r->{now[0]=100;return absent();});
        assertEquals(1,result.attempted);assertNull(result.root);
    }
    @Test public void unchangedNonPostWriteRouteAndLegacyApi(){
        for(boolean api:new boolean[]{false,true}){
            List<NativeRootRoutes.Route> calls=new ArrayList<>();
            NativeRootRoutes.read(true,false,api,()->1,100,r->{calls.add(r);return absent();});
            assertEquals(api?Arrays.asList(WINDOW_NO_PREFETCH,WINDOW_STANDARD,ACTIVE_NO_PREFETCH,STANDARD_ACTIVE):Arrays.asList(WINDOW_STANDARD,STANDARD_ACTIVE),calls);
        }
    }
}
