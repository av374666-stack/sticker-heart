package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;
public class FormAssistPolicyTest {
 @Test public void officialOriginOnly(){
  assertTrue(FormAssistPolicy.official("https://creator.line.me/my",false));
  assertTrue(FormAssistPolicy.official("creator.line.me/my",true));
  for(String url:new String[]{"http://creator.line.me","creator.line.me","https://access.line.me","https://creator.line.me.evil.example","https://creator.line.me@evil.example","https://evil.example@creator.line.me","https://creator.line.me:444","https://creator.line.me/%2e%2e"})
   assertFalse(url,FormAssistPolicy.official(url,false));
 }
 @Test public void windowTransitionsNeverAuthorizeAnUnrelatedRoot(){
  String chrome=FormAssistPolicy.CHROME;
  assertTrue(FormAssistPolicy.matchingWindow(chrome,chrome,false));
  assertFalse(FormAssistPolicy.matchingWindow(chrome,"tw.stickerheart.verification.stable",false));
  assertFalse(FormAssistPolicy.matchingWindow(chrome,null,false));
  assertFalse(FormAssistPolicy.matchingWindow(null,chrome,false));
  assertFalse(FormAssistPolicy.matchingWindow("com.android.settings","com.android.settings",true));
  for(String picker:new String[]{"com.android.documentsui","com.google.android.documentsui"}){
   assertFalse(FormAssistPolicy.matchingWindow(picker,picker,false));
   assertTrue(FormAssistPolicy.matchingWindow(picker,picker,true));
   assertFalse(FormAssistPolicy.matchingWindow(chrome,picker,true));
  }
 }
 @Test public void explicitFieldsOnly(){
  assertTrue(FormAssistPolicy.matchField("標題",0));
  assertTrue(FormAssistPolicy.matchField("貼圖說明",1));
  assertTrue(FormAssistPolicy.matchField("版權",2));
  assertFalse(FormAssistPolicy.matchField("密碼",0));
  assertFalse(FormAssistPolicy.mayFill("other existing title","new title"));
  assertTrue(FormAssistPolicy.mayFill("","new title"));
 }
 @Test public void separateStablePickerRoot(){
  assertEquals(FormAssistPolicy.STABLE_ROOT,FormAssistPolicy.root(FormAssistPolicy.STABLE_PACKAGE));
  for(int i=0;i<4;i++){
   assertTrue(FormAssistPolicy.pickerAllowed(i,FormAssistPolicy.STABLE_PACKAGE,FormAssistPolicy.STABLE_ROOT,FormAssistPolicy.FILES[i]));
   assertFalse(FormAssistPolicy.pickerAllowed(i,FormAssistPolicy.STABLE_PACKAGE,FormAssistPolicy.ROOT,FormAssistPolicy.FILES[i]));
   assertFalse(FormAssistPolicy.pickerAllowed(i,"tw.stickerheart.verification",FormAssistPolicy.STABLE_ROOT,FormAssistPolicy.FILES[i]));
  }
 }
 @Test public void smartActionsAreUnambiguousAndDoNotRepeatFill(){
  assertEquals(FormAssistPolicy.SmartAction.WAIT,FormAssistPolicy.smartAction(false,false,false));
  assertEquals(FormAssistPolicy.SmartAction.WAIT,FormAssistPolicy.smartAction(true,true,false));
  assertEquals(FormAssistPolicy.SmartAction.FILL,FormAssistPolicy.smartAction(true,false,false));
  assertEquals(FormAssistPolicy.SmartAction.WAIT,FormAssistPolicy.smartAction(true,false,true));
  assertEquals(FormAssistPolicy.SmartAction.UPLOAD,FormAssistPolicy.smartAction(false,true,true));
  assertEquals(FormAssistPolicy.SmartAction.UPLOAD,FormAssistPolicy.smartAction(false,true,false));
  assertEquals(FormAssistPolicy.SmartAction.WAIT,FormAssistPolicy.smartAction(true,true,true));
 }
 @Test public void exactPendingPackAndDraft(){
  for(int i=0;i<4;i++){
   assertTrue(FormAssistPolicy.uploadAllowed(i,FormAssistPolicy.TITLES[i],"編輯中",FormAssistPolicy.COUNTS[i]+"張"));
   assertFalse(FormAssistPolicy.uploadAllowed(i,FormAssistPolicy.TITLES[i],"審核中",FormAssistPolicy.COUNTS[i]+"張"));
   assertTrue(FormAssistPolicy.pickerAllowed(i,FormAssistPolicy.ROOT,FormAssistPolicy.FILES[i]));
   assertFalse(FormAssistPolicy.pickerAllowed(i,FormAssistPolicy.ROOT,"LINE_1.zip"));
   assertFalse(FormAssistPolicy.pickerAllowed(i,"Downloads",FormAssistPolicy.FILES[i]));
  }
  assertFalse(FormAssistPolicy.uploadAllowed(3,"Sticker Heart - Traffic Life","編輯中","24張"));
 }
}
