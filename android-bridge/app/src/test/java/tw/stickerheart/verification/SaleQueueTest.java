package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;
public class SaleQueueTest {
 @Test public void resumesSafeSelectedAndSkipsAmbiguousOrObserved(){
  assertEquals(2,SaleCheckpoint.next(2,15,0,0));
  assertEquals(0,SaleCheckpoint.next(2,15,4,0));
  assertEquals(3,SaleCheckpoint.next(2,15,5,2));
  assertEquals(-1,SaleCheckpoint.next(0,15,7,8));
  assertEquals(-1,SaleCheckpoint.next(0,1,1,0));
  assertEquals(1,SaleCheckpoint.next(-1,2,0,0));
 }
 @Test public void queueReviewOnlyIncludesRequestedUncertainAndUnobservedPacks(){
  assertEquals(5,SaleCheckpoint.reviewTargets(15,7,2));
  assertEquals(4,SaleCheckpoint.reviewTargets(4,7,2));
  assertEquals(0,SaleCheckpoint.reviewTargets(8,7,0));
  assertEquals(0,SaleCheckpoint.reviewTargets(15,15,15));
  assertEquals(15,SaleCheckpoint.reviewTargets(31,31,0));
  assertEquals(2,SaleCheckpoint.firstTarget(12));
  assertEquals(-1,SaleCheckpoint.firstTarget(16));
  assertEquals(-1,SaleCheckpoint.firstTarget(0));
 }
 @Test public void pickerDispatchCanOnlyContinueReadOnlyWithinOriginalSmartConsent(){
  assertTrue(FormAssistPolicy.followReviewAfterPicker(true,true,100,200));
  assertFalse(FormAssistPolicy.followReviewAfterPicker(false,true,100,200));
  assertFalse(FormAssistPolicy.followReviewAfterPicker(true,false,100,200));
  assertFalse(FormAssistPolicy.followReviewAfterPicker(true,true,200,200));
  assertFalse(FormAssistPolicy.followReviewAfterPicker(true,true,201,200));
  assertFalse(FormAssistPolicy.followReviewAfterPicker(true,true,-1,200));
 }
 @Test public void exactReviewStatusIsNotEditingOrAReceipt(){
  assertTrue(FormAssistPolicy.reviewLabel("審查中"));
  assertFalse(FormAssistPolicy.reviewLabel("編輯中"));
  assertFalse(FormAssistPolicy.reviewLabel("不是審查中"));
  assertFalse(FormAssistPolicy.reviewLabel("已選取 ZIP"));
  assertTrue(FormAssistPolicy.reviewCardAllowed(1,1,0,1,false));
  assertFalse(FormAssistPolicy.reviewCardAllowed(1,1,1,1,false));
  assertFalse(FormAssistPolicy.reviewCardAllowed(2,1,0,1,false));
  assertFalse(FormAssistPolicy.reviewCardAllowed(1,1,0,1,true));
  assertFalse(FormAssistPolicy.reviewCardAllowed(1,1,0,2,false));
  assertFalse(FormAssistPolicy.reviewCardAllowed(1,1,0,0,false));
 }
}
