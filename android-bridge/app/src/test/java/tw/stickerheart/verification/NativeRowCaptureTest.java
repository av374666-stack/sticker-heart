package tw.stickerheart.verification;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public final class NativeRowCaptureTest {
    static final class Node {
        final String name;
        final List<Node> children;
        boolean foreign;
        Node(String name,Node... children){this.name=name;this.children=new ArrayList<>(Arrays.asList(children));}
    }
    static final class Reader implements NativeRowCapture.Access<Node> {
        boolean valid=true,mutate,expire;
        public boolean current(){return valid;}
        public boolean inScope(Node n){return !n.foreign;}
        public int childCount(Node n){return n.children.size();}
        public Node child(Node n,int index){
            Node result=n.children.get(index);
            if(mutate)n.children.add(new Node("changed"));
            if(expire)valid=false;
            return result;
        }
    }
    static final class Captured {
        final List<Node> nodes=new ArrayList<>();
        final Map<Node,Node> parents=new IdentityHashMap<>();
        NativeRowCapture.Result read(Node root,Reader reader,int limit,int depth){
            return NativeRowCapture.capture(root,nodes,parents,limit,depth,reader);
        }
    }
    private static void require(boolean result){if(!result)throw new AssertionError();}
    @Test public void missingChildMayRetryOnlyWithIndependentFullCapture(){
        Captured failed=new Captured();
        Node first=new Node("root",new Node("title"),null);
        require(failed.read(first,new Reader(),32,5)==NativeRowCapture.Result.MISSING_CHILD);
        require(failed.nodes.size()==2);
        Node complete=new Node("root",new Node("title"),new Node("description"),new Node("copyright"));
        require(failed.read(complete,new Reader(),32,5)==NativeRowCapture.Result.REJECTED);
        Captured fresh=new Captured();
        require(fresh.read(complete,new Reader(),32,5)==NativeRowCapture.Result.COMPLETE);
        require(fresh.nodes.size()==4&&fresh.parents.size()==4&&!fresh.nodes.contains(first));
    }
    @Test public void foreignChildOrChangingTreeCannotAuthorizeFallback(){
        Node foreign=new Node("foreign");foreign.foreign=true;
        require(new Captured().read(new Node("root",foreign),new Reader(),32,5)==NativeRowCapture.Result.REJECTED);
        Reader changing=new Reader();changing.mutate=true;
        require(new Captured().read(new Node("root",(Node)null),changing,32,5)==NativeRowCapture.Result.REJECTED);
    }
    @Test public void depthNodeLimitsAndExpirationAreNotMissingChildren(){
        require(new Captured().read(new Node("root",new Node("child",new Node("grandchild"))),new Reader(),32,1)==NativeRowCapture.Result.REJECTED);
        require(new Captured().read(new Node("root",new Node("child")),new Reader(),2,5)==NativeRowCapture.Result.REJECTED);
        Reader expired=new Reader();expired.expire=true;
        require(new Captured().read(new Node("root",(Node)null),expired,32,5)==NativeRowCapture.Result.REJECTED);
    }
    @Test public void onlyScopedAuthorizedMissingChildCanRetryInsideOriginalDeadline(){
        require(NativeRowCapture.retryAllowed(true,true,true,true,true,100,200));
        require(!NativeRowCapture.retryAllowed(false,true,true,true,true,100,200));
        require(!NativeRowCapture.retryAllowed(true,false,true,true,true,100,200));
        require(!NativeRowCapture.retryAllowed(true,true,false,true,true,100,200));
        require(!NativeRowCapture.retryAllowed(true,true,true,false,true,100,200));
        require(!NativeRowCapture.retryAllowed(true,true,true,true,false,100,200));
        require(!NativeRowCapture.retryAllowed(true,true,true,true,true,200,200));
    }
}
