package tw.stickerheart.verification;

/** In-memory batch authorization only; never persisted or extended. */
final class BatchSalePolicy {
    private BatchSalePolicy(){}
    static int eligible(int requested,int approved,int uncertain,int observed){
        return requested&approved&~(uncertain|observed)&15;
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
