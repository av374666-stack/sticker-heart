package tw.stickerheart.verification;

/** Local remembered ZIP recovery is read-only and limited to the original
 * device authentication deadline. Validation or digest failures never retry
 * automatically and never authorize replacement bytes. */
final class SourceRecoveryPolicy {
    private SourceRecoveryPolicy(){}
    static boolean authorizationActive(long now,long deadline){return now>=0&&deadline>0&&now<deadline;}
    static boolean retryAllowed(boolean reused,boolean transientRead,int attempts,long now,long deadline){
        return reused&&transientRead&&attempts==0&&authorizationActive(now,deadline);
    }
    static boolean sameDigest(String actual,String expected){
        return actual!=null&&expected!=null&&expected.matches("[a-f0-9]{64}")&&actual.equals(expected);
    }
}
