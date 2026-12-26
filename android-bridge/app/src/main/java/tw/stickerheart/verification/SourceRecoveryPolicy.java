package tw.stickerheart.verification;

/** Local remembered ZIP recovery is read-only and limited to the original
 * device authentication deadline. Validation or digest failures never retry
 * automatically and never authorize replacement bytes. */
final class SourceRecoveryPolicy {
    private SourceRecoveryPolicy(){}
    enum SourcePlan { PRIVATE_COPY, EXTERNAL_GRANTS, RECOVERY_REQUIRED, FIRST_SELECTION }
    static SourcePlan sourcePlan(int localReady,boolean localRecord,int externalReady,boolean externalRecord){
        if(localReady==4&&localRecord)return SourcePlan.PRIVATE_COPY;
        // A damaged/missing private snapshot must not silently fall back to
        // potentially different older URI bytes.
        if(localRecord||localReady!=0)return SourcePlan.RECOVERY_REQUIRED;
        if(externalReady==4&&externalRecord)return SourcePlan.EXTERNAL_GRANTS;
        if(externalRecord||externalReady!=0)return SourcePlan.RECOVERY_REQUIRED;
        return SourcePlan.FIRST_SELECTION;
    }
    static boolean authorizationActive(long now,long deadline){return now>=0&&deadline>0&&now<deadline;}
    static boolean retryAllowed(boolean reused,boolean transientRead,int attempts,long now,long deadline){
        return reused&&transientRead&&attempts==0&&authorizationActive(now,deadline);
    }
    static boolean sameDigest(String actual,String expected){
        return actual!=null&&expected!=null&&expected.matches("[a-f0-9]{64}")&&actual.equals(expected);
    }
}
