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
 @Test public void resumeConsentRequiresAllUnresolvedAndOnlyStillEligibleNewPacks(){
  assertTrue(BatchSalePolicy.resumeAdmissible(3,12,15,3,0));
  assertTrue(BatchSalePolicy.resumeAdmissible(1,8,9,1,0));
  assertFalse(BatchSalePolicy.resumeAdmissible(1,12,15,3,0)); // skipped pending
  assertFalse(BatchSalePolicy.resumeAdmissible(3,8,15,3,0)); // changed admitted new mask
  assertFalse(BatchSalePolicy.resumeAdmissible(3,12,11,3,0)); // missing approval
  assertFalse(BatchSalePolicy.resumeAdmissible(3,12,15,3,1)); // old state changed
  assertFalse(BatchSalePolicy.resumeAdmissible(3,13,15,3,0)); // replay old pack
  assertFalse(BatchSalePolicy.resumeAdmissible(0,15,15,0,0));
  assertFalse(BatchSalePolicy.resumeAdmissible(3,0,3,3,0));
  assertFalse(BatchSalePolicy.resumeAdmissible(19,12,15,3,0));
 }
 @Test public void resumedQueueWaitsForEveryOldReviewAndFreshLastCard(){
  assertEquals(-1,BatchSalePolicy.resumeNext(3,12,15,3,0,0,100,200));
  assertEquals(-1,BatchSalePolicy.resumeNext(3,12,15,3,1,0,100,200));
  assertEquals(-1,BatchSalePolicy.resumeNext(3,12,15,3,3,-1,100,200)); // no current card
  assertEquals(-1,BatchSalePolicy.resumeNext(3,12,15,3,3,2,100,200)); // wrong card
  assertEquals(-1,BatchSalePolicy.resumeNext(3,12,15,1,3,1,100,200)); // old ambiguity reset
  assertEquals(-1,BatchSalePolicy.resumeNext(3,12,11,3,3,1,100,200)); // ZIP expired
  assertEquals(-1,BatchSalePolicy.resumeNext(3,12,15,7,3,1,100,200)); // new pack uncertain
  assertEquals(-1,BatchSalePolicy.resumeNext(3,12,15,3,7,1,100,200)); // new pack observed
  assertEquals(-1,BatchSalePolicy.resumeNext(3,12,15,3,3,1,200,200)); // original new deadline
  assertEquals(2,BatchSalePolicy.resumeNext(3,12,15,3,3,1,100,200));
  assertEquals(-1,BatchSalePolicy.remainingAfterReview(12,2,7,3,120,200));
  assertEquals(8,BatchSalePolicy.remainingAfterReview(12,2,7,7,120,200));
  assertEquals(3,BatchSalePolicy.next(8,15,7,7));
  assertEquals(0,BatchSalePolicy.remainingAfterReview(8,3,15,15,140,200));
 }
 @Test public void resumedQueueCanObserveCurrentUploadButCannotAdvanceOrRetarget(){
  int queue=1, uncertain=1, observed=0, newPacks=14;
  long now=100, deadline=10000;
  assertTrue(BatchSalePolicy.resumeAdmissible(queue,newPacks,15,uncertain,observed));
  assertTrue(BatchSalePolicy.queueUploadReadbackAllowed(queue,0,0,-1,uncertain,observed,now,deadline));
  assertFalse(BatchSalePolicy.queueUploadReadbackAllowed(queue,1,0,-1,uncertain,observed,now,deadline));
  assertFalse(BatchSalePolicy.queueUploadReadbackAllowed(queue,0,1,-1,uncertain,observed,now,deadline));
  assertFalse(BatchSalePolicy.queueUploadReadbackAllowed(queue,0,0,1,uncertain,observed,now,deadline));
  assertFalse(BatchSalePolicy.queueUploadReadbackAllowed(queue,0,0,-1,0,observed,now,deadline));
  assertFalse(BatchSalePolicy.queueUploadReadbackAllowed(queue,0,0,-1,uncertain,1,now,deadline));
  assertFalse(BatchSalePolicy.queueUploadReadbackAllowed(queue,0,0,-1,uncertain,observed,deadline,deadline));
  assertFalse(BatchSalePolicy.queueUploadReadbackAllowed(2,0,0,-1,uncertain,observed,now,deadline));
  assertFalse(BatchSalePolicy.queueUploadReadbackAllowed(17,0,0,-1,uncertain,observed,now,deadline));
  ScopedReadback<String> tracker=new ScopedReadback<>(x->x,x->{});
  String address="https://creator.line.me/my/sticker/editor";
  assertFalse(tracker.observe(0,22,address,"doc0","count",UploadReadbackPolicy.fullCount(0,16),now,deadline));
  assertTrue(tracker.observe(0,22,address,"doc0","count",UploadReadbackPolicy.fullCount(0,16),now+1500,deadline));
  // Full upload does not mutate review evidence or begin newly authorized work.
  assertEquals(-1,BatchSalePolicy.resumeNext(queue,newPacks,15,uncertain,observed,0,now+1500,deadline));
  assertEquals(-1,BatchSalePolicy.next(15,15,uncertain,observed));
  observed=1;
  assertEquals(1,BatchSalePolicy.resumeNext(queue,newPacks,15,uncertain,observed,0,now+2000,deadline));
  assertFalse(BatchSalePolicy.queueUploadReadbackAllowed(queue,0,0,-1,uncertain,observed,now+2000,deadline));
 }
 @Test public void completeFourPackEightyEightStickerSafetySequence(){
  int remaining=15,observed=0,uncertain=0,total=0;
  long expires=FormAssistPolicy.assistDuration(true);
  assertEquals(900000L,expires);assertEquals(300000L,FormAssistPolicy.assistDuration(false));
  FormAssistPolicy.FillAction[] writes={FormAssistPolicy.FillAction.WRITE_TITLE,
    FormAssistPolicy.FillAction.WRITE_DESCRIPTION,FormAssistPolicy.FillAction.WRITE_COPYRIGHT};
  for(int pack=0;pack<4;pack++){
   long now=10000L+pack*120000L;
   assertEquals(pack,BatchSalePolicy.next(remaining,15,uncertain,observed));
   int requested=0,matching=0;
   for(int field=0;field<3;field++){
    assertEquals(writes[field],FormAssistPolicy.fillPlan(7,matching,0,0,requested));
    requested|=1<<field;
    assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,matching,0,0,requested));
    assertFalse(FormAssistPolicy.preWriteRootRetryAllowed(true,false,pack,2,requested,true,false,false,true,now,expires));
    matching|=1<<field;
   }
   assertEquals(FormAssistPolicy.FillAction.VERIFIED,FormAssistPolicy.fillPlan(7,7,0,0,requested));
   assertFalse(FormAssistPolicy.newCountChoiceAllowed(true,false,2,2,false,true,true,false,true,now,expires));
   assertTrue(FormAssistPolicy.newCountChoiceAllowed(true,true,2,2,false,true,true,false,true,now,expires));
   assertFalse(FormAssistPolicy.newCountChoiceAllowed(true,true,2,2,true,true,true,false,true,now,expires));
   int count=FormAssistPolicy.COUNTS[pack];total+=count;uncertain|=1<<pack;
   assertTrue(UploadReadbackPolicy.editorEvidence(pack,true,false,1,1,false,1,count,false));
   assertFalse(UploadReadbackPolicy.editorEvidence(pack,true,false,1,1,true,1,count,false));
   ScopedReadback<String> tracker=new ScopedReadback<>(x->x,x->{});
   String url="https://creator.line.me/my/sticker/editor";
   assertFalse(tracker.observe(pack,12,url,"doc"+pack,"count",UploadReadbackPolicy.fullCount(pack,count),now,expires));
   assertTrue(tracker.observe(pack,12,url,"doc"+pack,"count",UploadReadbackPolicy.fullCount(pack,count),now+1500,expires));
   // Neither a complete count nor a prior dispatch authorizes the next pack.
   assertEquals(-1,BatchSalePolicy.remainingAfterReview(remaining,pack,uncertain,observed,now+1500,expires));
   observed|=1<<pack;
   remaining=BatchSalePolicy.remainingAfterReview(remaining,pack,uncertain,observed,now+2000,expires);
  }
  assertEquals(88,total);assertEquals(0,remaining);assertEquals(15,observed);
  assertEquals(-1,BatchSalePolicy.next(remaining,15,uncertain,observed));
  assertEquals(-1,BatchSalePolicy.remainingAfterReview(8,3,15,15,expires,expires));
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
