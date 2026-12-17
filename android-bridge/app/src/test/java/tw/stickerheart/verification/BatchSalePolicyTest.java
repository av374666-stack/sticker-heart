package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;
public class BatchSalePolicyTest {
 @Test public void consentMaskCannotIncludeUnapprovedOrUnresolvedPacks(){
  assertEquals(15,BatchSalePolicy.eligible(15,15,0,0));
  assertEquals(10,BatchSalePolicy.eligible(15,15,1,4));
  assertEquals(1,BatchSalePolicy.eligible(1,15,0,0));
  assertEquals(0,BatchSalePolicy.eligible(15,0,0,0));
 }
 @Test public void reviewNeedsTheCurrentDispatchedPackWithinOriginalDeadline(){
  assertEquals(14,BatchSalePolicy.remainingAfterReview(15,0,1,1,100,200));
  assertEquals(-1,BatchSalePolicy.remainingAfterReview(15,0,0,1,100,200));
  assertEquals(-1,BatchSalePolicy.remainingAfterReview(15,0,1,0,100,200));
  assertEquals(-1,BatchSalePolicy.remainingAfterReview(14,0,1,1,100,200));
  assertEquals(-1,BatchSalePolicy.remainingAfterReview(15,0,1,1,200,200));
  assertEquals(0,BatchSalePolicy.remainingAfterReview(8,3,8,8,100,200));
 }
 @Test public void nextNeverReplaysOrSkipsAnExpiredOrAmbiguousPack(){
  assertEquals(1,BatchSalePolicy.next(14,15,1,1));
  assertEquals(-1,BatchSalePolicy.next(14,13,1,1));
  assertEquals(-1,BatchSalePolicy.next(14,15,3,1));
  assertEquals(-1,BatchSalePolicy.next(14,15,1,3));
  assertEquals(-1,BatchSalePolicy.next(0,15,0,0));
 }
 @Test public void fourPacksAdvanceOnlyAfterEachIndependentReview(){
  int remaining=15, observed=0, uncertain=0;
  for(int pack=0;pack<4;pack++){
   assertEquals(pack,BatchSalePolicy.next(remaining,15,uncertain,observed));
   uncertain|=1<<pack;
   assertEquals(-1,BatchSalePolicy.remainingAfterReview(remaining,pack,uncertain,observed,100,200));
   observed|=1<<pack;
   remaining=BatchSalePolicy.remainingAfterReview(remaining,pack,uncertain,observed,100,200);
  }
  assertEquals(0,remaining);
  assertEquals(-1,BatchSalePolicy.next(remaining,15,uncertain,observed));
 }
}
