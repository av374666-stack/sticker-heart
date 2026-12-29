package tw.stickerheart.verification;

/** Bounded, read-only retry clock for one exact form phase (before the first write or after one dispatched field mask).
 * A missing id is not positive evidence. The first cache clear and retry
 * must be separated by a new scan; no repeated root query on that stack. */
final class PostWriteWindowRetry {
    static final long DELAY=1500L;
    static final long WINDOW=25000L;
    private boolean used,armed;
    private long next,until,lastScan;
    private int attempts;
    boolean used(){return used;}
    boolean pending(){return next>0;}
    int attempts(){return attempts;}
    void reset(){used=false;armed=false;next=0;until=0;lastScan=0;attempts=0;}
    void consume(){used=true;}
    boolean arm(long now,long expires,long scan){
        if(!used||armed||attempts!=0||next!=0||now<0||scan<=0||expires-now<=DELAY)return false;
        armed=true;lastScan=scan;until=Math.min(expires,now+WINDOW);next=now+DELAY;return true;
    }
    boolean begin(long now,long deadline,long expires,long scan){
        if(next==0)return false;
        if(now>=until||now>=expires){finish();return false;}
        if(now<next||now>=deadline||scan<=lastScan||attempts>=2)return false;
        attempts++;lastScan=scan;next=0;return true;
    }
    void defer(long now,long expires){
        if(attempts<2&&now>=0&&now+DELAY<until&&now+DELAY<expires)next=now+DELAY;
        else finish();
    }
    void finish(){next=0;until=0;}
}
