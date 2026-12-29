package tw.stickerheart.verification;

/** Root retrieval order only, never write permission. Both surrounding
 * exclusive-window proofs, current shell, exact document and live rows remain mandatory. */
final class NativeRootRoutes {
    enum Route { STANDARD_ACTIVE, WINDOW_NO_PREFETCH, WINDOW_STANDARD, ACTIVE_NO_PREFETCH }
    static final class Read<T> {
        final T root;
        final boolean returned,refreshed,contradiction;
        Read(T root,boolean returned,boolean refreshed,boolean contradiction){
            this.root=root;this.returned=returned;this.refreshed=refreshed;this.contradiction=contradiction;
        }
    }
    interface Provider<T> { Read<T> read(Route route); }
    interface Clock { long now(); }
    static final class Result<T> {
        T root;
        Route accepted, contradictedAt;
        boolean contradiction;
        int attempted,returned,refreshed;
        boolean attempted(Route r){return (attempted&(1<<r.ordinal()))!=0;}
    }
    /** A foreign active-provider result is authoritative for its scan.
     * A later independently verified scan of the SAME dispatched document
     * may choose the exact window provider first. Not proof or permission.
     * The owner resets this preference on each new dispatch/scope. */
    static final class PostWritePreference {
        private long failedScan=-1;
        void reset(){failedScan=-1;}
        void observe(boolean samePostWriteScope,boolean exclusiveMetadata,long scan,Result<?> result){
            if(samePostWriteScope&&exclusiveMetadata&&scan>=0&&result!=null&&result.contradiction
                    &&(result.contradictedAt==Route.STANDARD_ACTIVE||result.contradictedAt==Route.ACTIVE_NO_PREFETCH)
                    &&failedScan<0)failedScan=scan;
        }
        boolean ordinaryFirst(boolean samePostWriteScope,long scan){
            return samePostWriteScope&&(failedScan<0||scan<=failedScan);
        }
    }
    private NativeRootRoutes(){}
    static <T> Result<T> read(boolean windowProven,boolean samePostWriteScope,boolean api33,
            Clock clock,long deadline,Provider<T> provider){
        Result<T> out=new Result<>();
        if(!windowProven)return out;
        // An independent ordinary scan has already observed this exact post-write
        // document. Prefer its working provider before spending time on window
        // roots. The first and second exclusive-window proofs still bracket it.
        Route[] order=samePostWriteScope?
            new Route[]{Route.STANDARD_ACTIVE,Route.WINDOW_NO_PREFETCH,Route.WINDOW_STANDARD,Route.ACTIVE_NO_PREFETCH}:
            new Route[]{Route.WINDOW_NO_PREFETCH,Route.WINDOW_STANDARD,Route.ACTIVE_NO_PREFETCH,Route.STANDARD_ACTIVE};
        for(Route r:order){
            long now=clock.now();
            if(now<0||now>=deadline)break;
            if(!api33&&(r==Route.WINDOW_NO_PREFETCH||r==Route.ACTIVE_NO_PREFETCH))continue;
            int bit=1<<r.ordinal();out.attempted|=bit;
            Read<T> read=provider.read(r);
            if(read==null)break; // invalid provider response is not evidence
            if(read.returned)out.returned|=bit;
            if(read.refreshed)out.refreshed|=bit;
            if(read.contradiction){out.contradiction=true;out.contradictedAt=r;break;}
            if(read.root!=null){out.root=read.root;out.accepted=r;break;}
        }
        return out;
    }
}
