package tw.stickerheart.verification;

import org.junit.Test;
import static org.junit.Assert.*;

public class ScopedReadbackTest {
    @Test public void sameUrlAndWindowDoNotCombineDifferentNativeDocumentOrCard(){
        ScopedReadback<String> t=new ScopedReadback<>(x->x,x->{});
        assertFalse(t.observe(0,7,"url","document1","card1",true,1000,20000));
        assertFalse(t.observe(0,7,"url","document2","card1",true,2100,20000));
        assertFalse(t.observe(0,7,"url","document2","card2",true,3200,20000));
        assertFalse(t.observe(0,7,"url","document2","card2",true,4199,20000));
        assertTrue(t.observe(0,7,"url","document2","card2",true,4200,20000));
        assertFalse(t.observe(1,7,"url","document2","card2",true,5300,20000));
        assertFalse(t.observe(1,7,"url","document2","card2",false,6400,20000));
        assertFalse(t.observe(1,7,"url","document2","card2",true,7500,20000));
        assertTrue(t.observe(1,7,"url","document2","card2",true,8500,20000));
    }
    @Test public void copiesReleasedOnResetAndReplacementAndNeverOnUnownedInputs(){
        java.util.List<String> released=new java.util.ArrayList<>();
        ScopedReadback<String> t=new ScopedReadback<>(String::new,released::add);
        assertFalse(t.observe(0,1,"url","doc","count",true,10,10000));
        assertTrue(released.isEmpty());
        assertTrue(t.observe(0,1,"url","doc","count",true,1010,10000));
        assertTrue(released.isEmpty());
        assertFalse(t.observe(0,1,"url","doc2","count",true,2000,10000));
        assertEquals(java.util.Arrays.asList("doc","count"),released);
        t.reset();t.reset();
        assertEquals(java.util.Arrays.asList("doc","count","doc2","count"),released);
    }
    @Test public void fourPacksRequireIndependentFullCountAndReviewBeforeAdvance(){
        int remaining=15,uncertain=0,observed=0,images=0;
        ScopedReadback<String> upload=new ScopedReadback<>(x->x,x->{});
        ScopedReadback<String> review=new ScopedReadback<>(x->x,x->{});
        for(int p=0;p<4;p++){
            assertEquals(p,BatchSalePolicy.next(remaining,15,uncertain,observed));
            int count=FormAssistPolicy.COUNTS[p];uncertain|=1<<p;
            assertFalse(upload.observe(p,7,"editor","new"+p,"count",UploadReadbackPolicy.fullCount(p,count),1000,10000));
            assertFalse(upload.observe(p,7,"editor","changed"+p,"count",true,2000,10000));
            assertTrue(upload.observe(p,7,"editor","changed"+p,"count",true,3000,10000));
            images+=count;
            assertEquals(-1,BatchSalePolicy.remainingAfterReview(remaining,p,uncertain,observed,3000,10000));
            assertFalse(review.observe(p,8,"manager","manager"+p,"card"+p,true,4000,10000));
            assertFalse(review.observe(p,8,"manager","manager"+p,"wrong"+p,true,5000,10000));
            assertFalse(review.observe(p,8,"manager","manager"+p,"card"+p,true,6000,10000));
            assertTrue(review.observe(p,8,"manager","manager"+p,"card"+p,true,7000,10000));
            observed|=1<<p;
            remaining=BatchSalePolicy.remainingAfterReview(remaining,p,uncertain,observed,7000,10000);
            upload.reset();review.reset();
        }
        assertEquals(88,images);assertEquals(15,observed);assertEquals(0,remaining);
    }
}
