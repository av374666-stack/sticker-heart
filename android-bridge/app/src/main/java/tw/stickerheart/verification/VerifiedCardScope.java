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
        if(parents.size()>FormAssistPolicy.MAX_NODES||scope==document
            ||distance(parents,scope,document)<=0||distance(parents,title,scope)<=0)return null;
        ArrayList<N> result=new ArrayList<>();
        for(N node:parents.keySet()){
            int depth=distance(parents,node,scope);
            if(depth<0)continue;
            if(depth>MAX_CARD_DEPTH||result.size()>=MAX_CARD_NODES)return null;
            result.add(node);
        }
        return result;
    }
}
