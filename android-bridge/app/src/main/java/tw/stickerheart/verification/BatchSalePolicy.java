package tw.stickerheart.verification;

/** In-memory batch authorization only; never persisted or extended. */
final class BatchSalePolicy {
    private BatchSalePolicy(){}
    static int eligible(int requested,int approved,int uncertain,int observed){
        return requested&approved&~(uncertain|observed)&15;
    }
    /** Fresh owner-confirmed resume: every unresolved old pack is read-only,
     * and every explicitly authorized new pack must still be eligible. */
    static boolean resumeAdmissible(int reviews,int newPacks,int approved,int uncertain,int observed){
        return reviews>0&&newPacks>0&&(reviews&~15)==0&&(newPacks&~15)==0
            &&(reviews&newPacks)==0&&reviews==(uncertain&~observed&15)
            &&newPacks==eligible(15,approved,uncertain,observed);
    }
    /** A resumed read-only queue may show upload progress for the exact
     * pending pack verified by THIS scan. Never retarget a verified document
     * after matching another card, or let count evidence advance the queue. */
    static boolean queueUploadReadbackAllowed(int queue,int scanPack,int pending,int lastMatched,
            int uncertain,int observed,long now,long deadline){
        if(queue<=0||(queue&~15)!=0||!FormAssistPolicy.validPack(scanPack)
                ||scanPack!=pending||lastMatched!=-1||now<0||now>=deadline)return false;
        int bit=1<<scanPack;
        return (queue&bit)!=0&&(uncertain&bit)!=0&&(observed&bit)==0;
    }
    /** All originally unresolved packs must now have review evidence; the
     * final matching card must have been observed in THIS scan, not a stale
     * checkpoint alone. Do not extend consent or silently skip expired ZIPs. */
    static int resumeNext(int reviews,int newPacks,int approved,int uncertain,int observed,
            int lastMatched,long now,long deadline){
        if(reviews<=0||(reviews&~15)!=0||(reviews&newPacks)!=0
            ||(reviews&uncertain)!=reviews||(reviews&observed)!=reviews
            ||!FormAssistPolicy.validPack(lastMatched)||(reviews&(1<<lastMatched))==0
            ||now<0||now>=deadline)return -1;
        return next(newPacks,approved,uncertain,observed);
    }
    /** Only the just-dispatched, independently observed current pack may advance. */
    static int remainingAfterReview(int requested,int current,int uncertain,int observed,long now,long deadline){
        if(current<0||current>=4||now<0||now>=deadline)return -1;
        int bit=1<<current;
        if((requested&bit)==0||(uncertain&bit)==0||(observed&bit)==0)return -1;
        return requested&~observed&15;
    }
    /** Newly reviewed previous item is a known materialized list card even
     * when older items have scrolled out. Require a real unique manager title,
     * two visible preview actions, and a fresh same-card review proof. */
    static int reviewedManagerEvidence(int previous,int current,int managerTitles,int previews,boolean priorCard){
        if(!FormAssistPolicy.validPack(previous)||!FormAssistPolicy.validPack(current)||previous==current
                ||managerTitles!=1||previews<2||previews>32||!priorCard)return 0;
        return 256|(previous<<6)|previews;
    }
    /** Do not silently skip an expired or unresolved consented pack. */
    static int next(int remaining,int approved,int uncertain,int observed){
        if(remaining<=0||(remaining&~15)!=0||eligible(remaining,approved,uncertain,observed)!=remaining)return -1;
        return Integer.numberOfTrailingZeros(remaining);
    }
}
