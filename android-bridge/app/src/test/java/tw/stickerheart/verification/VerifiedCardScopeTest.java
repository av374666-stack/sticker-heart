package tw.stickerheart.verification;

import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class VerifiedCardScopeTest {
    @Test public void originalSnapshotFindsCardWithoutLiveParents(){
        Object root=new Object(), doc=new Object(), card=new Object(), title=new Object(), label=new Object(),
            edit=new Object(), otherCard=new Object(), unrelated=new Object();
        IdentityHashMap<Object,Object> map=new IdentityHashMap<>();
        map.put(root,null);map.put(doc,root);map.put(card,doc);map.put(title,card);
        map.put(label,card);map.put(edit,card);map.put(otherCard,doc);map.put(unrelated,otherCard);
        List<Object> result=VerifiedCardScope.select(map,doc,card,title);
        assertNotNull(result);assertEquals(4,result.size());
        assertTrue(result.contains(title));assertTrue(result.contains(edit));
        assertFalse(result.contains(otherCard));assertFalse(result.contains(unrelated));
        assertNull(VerifiedCardScope.select(map,doc,doc,title));
        assertNull(VerifiedCardScope.select(map,doc,root,title));
        assertNull(VerifiedCardScope.select(map,doc,otherCard,title));
    }
    @Test public void rejectsEqualButUnverifiedCopyAndDifferentDocument(){
        String root=new String("root"),doc=new String("doc"),card=new String("card"),title=new String("title");
        IdentityHashMap<String,String> map=new IdentityHashMap<>();
        map.put(root,null);map.put(doc,root);map.put(card,doc);map.put(title,card);
        assertNotNull(VerifiedCardScope.select(map,doc,card,title));
        assertNull(VerifiedCardScope.select(map,doc,new String("card"),title));
        assertNull(VerifiedCardScope.select(map,doc,card,new String("title")));
        assertNull(VerifiedCardScope.select(map,new String("doc"),card,title));
    }
    @Test public void incompleteOrOverlargeCardCannotBeUsed(){
        Object doc=new Object(),card=new Object(),title=new Object();
        IdentityHashMap<Object,Object> map=new IdentityHashMap<>();
        map.put(doc,null);map.put(card,doc);map.put(title,card);
        Object cursor=card;
        for(int i=0;i<7;i++){Object next=new Object();map.put(next,cursor);cursor=next;}
        assertNull(VerifiedCardScope.select(map,doc,card,title));
        map.clear();map.put(doc,null);map.put(card,doc);map.put(title,card);
        for(int i=0;i<47;i++)map.put(new Object(),card);
        assertNull(VerifiedCardScope.select(map,doc,card,title));
        map.remove(title);
        assertNull(VerifiedCardScope.select(map,doc,card,title));
    }
}
