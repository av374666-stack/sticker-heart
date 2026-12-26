package tw.stickerheart.verification;

/** Ephemeral one-use proof bound to the original native browser address/window and operation. */
final class NativeTlsProof {
    private final String address;
    private final int window,pack,navigation,stage;
    private long deadline;
    private final long consent;
    private boolean verified,consumed;
    NativeTlsProof(String address,int window,int pack,int navigation,int stage,long now,long consent){
        this.address=address;this.window=window;this.pack=pack;this.navigation=navigation;this.stage=stage;
        this.consent=consent;deadline=Math.min(now+8000,consent);
    }
    boolean expired(long now){return now>=deadline;}
    boolean verified(){return verified;}
    boolean verify(long now){
        if(verified||consumed||expired(now))return false;
        verified=true;deadline=Math.min(now+3500,consent);return true;
    }
    // Preflight is read-only. It is never sufficient to authorize a web action;
    // the independently recaptured document must still consume this proof.
    boolean matches(String address,int window,int pack,int navigation,int stage,boolean sameWebView,long now){
        return !consumed&&verified&&!expired(now)&&sameWebView&&this.address.equals(address)&&this.window==window
            &&this.pack==pack&&this.navigation==navigation&&this.stage==stage;
    }
    boolean consume(String address,int window,int pack,int navigation,int stage,boolean sameWebView,long now){
        boolean allowed=matches(address,window,pack,navigation,stage,sameWebView,now);
        consumed=true;
        return allowed;
    }
}
