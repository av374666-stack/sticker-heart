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
    /** Do not silently skip an expired or unresolved consented pack. */
    static int next(int remaining,int approved,int uncertain,int observed){
        if(remaining<=0||(remaining&~15)!=0||eligible(remaining,approved,uncertain,observed)!=remaining)return -1;
        return Integer.numberOfTrailingZeros(remaining);
    }
}
