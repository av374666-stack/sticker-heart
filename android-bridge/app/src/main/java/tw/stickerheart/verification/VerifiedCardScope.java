package tw.stickerheart.verification;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/** Select a bounded card from the same complete, trusted accessibility snapshot.
 * No live parent lookup, equality-based substitution, or traversal outside the
 * verified document. The caller must still check exact title, status and action. */
final class VerifiedCardScope {
    private VerifiedCardScope(){}
    static final int MAX_CARD_DEPTH=6, MAX_CARD_NODES=48;

    static <N> int distance(IdentityHashMap<N,N> parents,N node,N ancestor){
        if(node==null||ancestor==null||!parents.containsKey(node)||!parents.containsKey(ancestor))return -1;
        for(int depth=0;node!=null&&depth<=FormAssistPolicy.MAX_DEPTH;depth++){
            if(!parents.containsKey(node))return -1;
            if(node==ancestor)return depth;
            node=parents.get(node);
        }
        return -1;
    }

    static <N> List<N> select(IdentityHashMap<N,N> parents,N document,N scope,N title){
        return selectBounded(parents,document,scope,title,MAX_CARD_DEPTH,MAX_CARD_NODES,false);
    }

    // Same snapshot identity rule for form rows and the native picker item row.
    static <N> List<N> selectBounded(IdentityHashMap<N,N> parents,N document,N scope,N anchor,
            int maxDepth,int maxNodes,boolean allowAnchorScope){
        if(maxDepth<1||maxDepth>8||maxNodes<1||maxNodes>64||parents.size()>FormAssistPolicy.MAX_NODES||scope==document
            ||distance(parents,scope,document)<=0||distance(parents,anchor,scope)<(allowAnchorScope?0:1))return null;
        ArrayList<N> result=new ArrayList<>();
        for(N node:parents.keySet()){
            int depth=distance(parents,node,scope);
            if(depth<0)continue;
            if(depth>maxDepth||result.size()>=maxNodes)return null;
            result.add(node);
        }
        return result;
    }
}
