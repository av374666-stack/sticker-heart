package tw.stickerheart.verification;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;

/** Test the newly added focus and form-to-picker transition guards, not a LINE account. */
public final class NativeNextAndUploadTest {
    private boolean focus(int target,int matching,int requested,boolean visible,boolean writable,
            boolean focused,boolean used,boolean uncertain,boolean approved,long now){
        return FormAssistPolicy.nativeNextFocusAllowed(true,false,2,2,target,7,matching,0,0,requested,
            visible,true,writable,true,focused,used,uncertain,approved,now,1000);
    }
    @Test public void onlyNextDescriptionAndCopyrightCanFocusAfterExactReadback(){
        for(int pack=0;pack<4;pack++){
            assertTrue(FormAssistPolicy.validPack(pack));
            assertFalse(focus(1,0,1,true,false,false,false,false,true,100));
            assertTrue(focus(1,1,1,true,false,false,false,false,true,100));
            assertFalse(focus(2,1,3,true,false,false,false,false,true,100));
            assertTrue(focus(2,3,3,true,false,false,false,false,true,100));
            assertFalse(focus(2,7,7,true,false,false,false,false,true,100));
        }
    }
    @Test public void hiddenWritableRepeatedFocusedUnauthorizedOrExpiredNeverFocus(){
        assertFalse(focus(1,1,1,false,false,false,false,false,true,100));
        assertFalse(focus(1,1,1,true,true,false,false,false,true,100));
        assertFalse(focus(1,1,1,true,false,true,false,false,true,100));
        assertFalse(focus(1,1,1,true,false,false,true,false,true,100));
        assertFalse(focus(1,1,1,true,false,false,false,true,true,100));
        assertFalse(focus(1,1,1,true,false,false,false,false,false,100));
        assertFalse(focus(1,1,1,true,false,false,false,false,true,1000));
        assertFalse(FormAssistPolicy.nativeNextFocusAllowed(true,false,2,2,1,7,1,2,0,1,
            true,true,false,true,false,false,false,true,100,1000));
        assertFalse(FormAssistPolicy.nativeNextFocusAllowed(true,false,2,2,1,7,1,0,2,1,
            true,true,false,true,false,false,false,true,100,1000));
    }
    @Test public void createdDraftCannotSelectFileBeforeAllThreeFieldsVerified(){
        for(int mask=0;mask<8;mask++)assertFalse(FormAssistPolicy.smartUploadReadbackAllowed(true,2,mask,false));
        assertFalse(FormAssistPolicy.smartUploadReadbackAllowed(true,3,1,false));
        assertTrue(FormAssistPolicy.smartUploadReadbackAllowed(true,2,7,true));
        assertTrue(FormAssistPolicy.smartUploadReadbackAllowed(true,3,0,false));
        assertTrue(FormAssistPolicy.smartUploadReadbackAllowed(false,0,0,false));
    }
    private static final class Node {
        final String value; final Node[] children;
        Node(String value,Node...children){this.value=value;this.children=children;}
    }
    private static NativeRowCapture.Result capture(Node root,List<Node> nodes,
            IdentityHashMap<Node,Node> parents,boolean missing){
        return NativeRowCapture.capture(root,nodes,parents,32,8,new NativeRowCapture.Access<Node>(){
            public boolean current(){return true;}
            public boolean inScope(Node n){return !"foreign".equals(n.value);}
            public int childCount(Node n){return n.children.length;}
            public Node child(Node n,int i){return missing&&n==root&&i==1?null:n.children[i];}
        });
    }
    @Test public void fourUploadEditorsRequireWholeFreshNormalTreeAfterMissingChild(){
        int total=0;
        for(int pack=0;pack<4;pack++){
            Node oldTitle=new Node(FormAssistPolicy.TITLES[pack]);
            Node old=new Node("editor",oldTitle,new Node("Upload ZIP File"));
            List<Node> nodes=new ArrayList<>();IdentityHashMap<Node,Node> parents=new IdentityHashMap<>();
            assertEquals(NativeRowCapture.Result.MISSING_CHILD,capture(old,nodes,parents,true));
            assertTrue(NativeRowCapture.retryAllowed(true,true,true,true,true,100,200));
            nodes.clear();parents.clear();
            Node title=new Node(FormAssistPolicy.TITLES[pack]),count=new Node(FormAssistPolicy.COUNTS[pack]+" stickers"),button=new Node("Upload ZIP File");
            Node fresh=new Node("editor",title,count,button);
            assertEquals(NativeRowCapture.Result.COMPLETE,capture(fresh,nodes,parents,false));
            assertEquals(Arrays.asList(fresh,title,count,button),nodes);assertFalse(nodes.contains(oldTitle));
            assertTrue(UploadReadbackPolicy.dispatchControlRecheck(true,true,true,true,true,true,false,true,true,true,true,100,200));
            assertFalse(UploadReadbackPolicy.dispatchControlRecheck(true,false,true,true,true,true,false,true,true,true,true,100,200));
            total+=FormAssistPolicy.COUNTS[pack];
        }
        assertEquals(88,total);
    }
    @Test public void conflictExpiryOrChangedScopeCannotAuthorizeAnotherCapture(){
        assertFalse(NativeRowCapture.retryAllowed(false,true,true,true,true,100,200));
        assertFalse(NativeRowCapture.retryAllowed(true,false,true,true,true,100,200));
        assertFalse(NativeRowCapture.retryAllowed(true,true,false,true,true,100,200));
        assertFalse(NativeRowCapture.retryAllowed(true,true,true,false,true,100,200));
        assertFalse(NativeRowCapture.retryAllowed(true,true,true,true,false,100,200));
        assertFalse(NativeRowCapture.retryAllowed(true,true,true,true,true,200,200));
    }
}
