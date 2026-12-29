package tw.stickerheart.verification;

import java.util.List;
import java.util.Map;

/** A single independent form snapshot. A missing child is distinct from
 * conflicting scope, mutation, exhaustion or expiry. No partial tree is proof. */
final class NativeRowCapture {
    private NativeRowCapture(){}
    enum Result { COMPLETE, MISSING_CHILD, REJECTED }
    interface Access<N> {
        boolean current();
        boolean inScope(N node);
        int childCount(N node);
        N child(N node,int index);
    }
    static boolean retryAllowed(boolean missingChild,boolean normalCacheRestored,
            boolean noContradiction,boolean sameDocument,boolean authorized,long now,long deadline){
        return missingChild&&normalCacheRestored&&noContradiction&&sameDocument&&authorized
            &&now>=0&&now<deadline;
    }
    static <N> Result capture(N root,List<N> out,Map<N,N> parents,int maxNodes,int maxDepth,Access<N> access){
        if(root==null||!out.isEmpty()||!parents.isEmpty())return Result.REJECTED;
        return walk(root,null,out,parents,0,maxNodes,maxDepth,access);
    }
    private static <N> Result walk(N node,N parent,List<N> out,Map<N,N> parents,
            int depth,int maxNodes,int maxDepth,Access<N> access){
        // Retain even a rejected handle so the caller can recycle it.
        out.add(node);
        if(out.size()>=maxNodes||depth>maxDepth||!access.current()||!access.inScope(node))
            return Result.REJECTED;
        parents.put(node,parent);
        int count=access.childCount(node);
        if(count<0)return Result.REJECTED;
        for(int i=0;i<count;i++){
            if(!access.current()||out.size()>=maxNodes)return Result.REJECTED;
            N child=access.child(node,i);
            if(child==null)
                return access.current()&&access.childCount(node)==count?Result.MISSING_CHILD:Result.REJECTED;
            Result result=walk(child,node,out,parents,depth+1,maxNodes,maxDepth,access);
            if(result!=Result.COMPLETE)
                return access.current()&&access.childCount(node)==count?result:Result.REJECTED;
        }
        return access.current()&&access.childCount(node)==count?Result.COMPLETE:Result.REJECTED;
    }
}
