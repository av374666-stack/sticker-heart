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
 @Test public void lineLoginIsStopOnlyAndNeverAnAuthorizedCreatorOrigin(){
  for(String url:new String[]{"https://access.line.me/oauth2/v2.1/login?redirect_uri=https%3A%2F%2Fcreator.line.me","access.line.me","access.line.me/oauth2/v2.1/login"}){
   assertTrue(url,FormAssistPolicy.lineLoginRedirect(url));
   assertFalse(url,FormAssistPolicy.official(url,true));
  }
  for(String url:new String[]{"https://creator.line.me/","https://access.line.me.evil.example","https://access.line.me@evil.example","https://evil.example@access.line.me","https://access.line.me:444","http://access.line.me","cess.line.me"})assertFalse(url,FormAssistPolicy.lineLoginRedirect(url));
 }
 @Test public void nativeUrlBarNeverRepairsAClippedOrConflictingHost(){
  assertEquals("https://creator.line.me/my",FormAssistPolicy.originAddress("creator.line.me/my","https://creator.line.me/my"));
  assertEquals("https://creator.line.me/my",FormAssistPolicy.originAddress("","https://creator.line.me/my"));
  assertFalse(FormAssistPolicy.official(FormAssistPolicy.originAddress("ator.line.me","https://creator.line.me"),true));
  assertFalse(FormAssistPolicy.official(FormAssistPolicy.originAddress("http://creator.line.me","https://creator.line.me"),true));
  assertNull(FormAssistPolicy.originAddress("","Search or type URL"));
 }
 @Test public void isolatedChromeControlRequiresExactSingleLabelAndNoCompetingAction(){
  assertTrue(FormAssistPolicy.isolatedAction(true,true,false,3,1,0,0));
  assertFalse(FormAssistPolicy.isolatedAction(false,true,false,3,1,0,0));
  assertFalse(FormAssistPolicy.isolatedAction(true,true,false,9,1,0,0));
  assertFalse(FormAssistPolicy.isolatedAction(true,true,false,3,2,0,0));
  assertFalse(FormAssistPolicy.isolatedAction(true,true,false,3,1,1,0));
  assertFalse(FormAssistPolicy.isolatedAction(true,true,false,3,1,0,1));
  assertFalse(FormAssistPolicy.isolatedAction(true,true,true,3,1,0,0));
 }
 @Test public void emptyInputsCanUseOnlyAnUnambiguousScopedFieldRow(){
  assertTrue(FormAssistPolicy.fieldMetadataAllowsRow(0,"","English"));
  assertTrue(FormAssistPolicy.fieldMetadataAllowsRow(1,"貼圖說明 English"));
  assertFalse(FormAssistPolicy.fieldLabelsAllowed(0,"English"));
  assertFalse(FormAssistPolicy.fieldMetadataAllowsRow(2,"English"));
  assertFalse(FormAssistPolicy.fieldMetadataAllowsRow(0,"密碼"));
  assertFalse(FormAssistPolicy.fieldMetadataAllowsRow(0,"貼圖說明"));
  assertTrue(FormAssistPolicy.fieldRowAllowed(true,1,1,0));
  assertFalse(FormAssistPolicy.fieldRowAllowed(false,1,1,0));
  assertFalse(FormAssistPolicy.fieldRowAllowed(true,2,1,0));
  assertFalse(FormAssistPolicy.fieldRowAllowed(true,1,0,0));
  assertFalse(FormAssistPolicy.fieldRowAllowed(true,1,2,0));
  assertFalse(FormAssistPolicy.fieldRowAllowed(true,1,1,1));
 }
 @Test public void linkedFieldAndCountLabelsRequireExactIdentity(){
  assertTrue(FormAssistPolicy.fieldLabelsAllowed(0,"","標題",""));
  assertFalse(FormAssistPolicy.fieldLabelsAllowed(0,"標題","版權"));
  assertFalse(FormAssistPolicy.fieldLabelsAllowed(0,"","密碼"));
  assertTrue(FormAssistPolicy.countLabel(0,"16 張"));
  assertTrue(FormAssistPolicy.countLabel(0,"16 stickers"));
  assertFalse(FormAssistPolicy.countLabel(0,"116 張"));
  assertFalse(FormAssistPolicy.countLabel(0,"8 張"));
 }
 @Test public void assistedLaunchPreservesChromeSessionButNeverGrantsOrigin(){
  assertEquals(FormAssistPolicy.BrowserRoute.CHROME_EXISTING,FormAssistPolicy.browserRoute(true,true,false));
  assertEquals(FormAssistPolicy.BrowserRoute.CHROME_EXISTING,FormAssistPolicy.browserRoute(true,true,true));
  assertFalse(FormAssistPolicy.official("shop.com.tw",true));
  assertFalse(FormAssistPolicy.official("access.line.me",true));
  assertFalse(FormAssistPolicy.official("creator.line.me",false));
  assertEquals(FormAssistPolicy.BrowserRoute.BLOCK,FormAssistPolicy.browserRoute(false,true,false));
  assertEquals(FormAssistPolicy.BrowserRoute.BLOCK,FormAssistPolicy.browserRoute(false,true,true));
  assertEquals(FormAssistPolicy.BrowserRoute.MANUAL_OFFICIAL,FormAssistPolicy.browserRoute(false,false,false));
  assertEquals(FormAssistPolicy.BrowserRoute.CHROME_OFFICIAL,FormAssistPolicy.browserRoute(true,false,false));
  assertEquals(FormAssistPolicy.BrowserRoute.BLOCK,FormAssistPolicy.browserRoute(true,false,true));
  assertEquals("https://creator.line.me/signup/line_auth",FormAssistPolicy.OFFICIAL_ENTRY);
  assertTrue(FormAssistPolicy.official(FormAssistPolicy.OFFICIAL_ENTRY,false));
 }
 @Test public void explicitManagerLaunchUsesFixedOfficialRootAndOnePreActionBudget(){
  assertEquals("https://creator.line.me/my/",FormAssistPolicy.MANAGER_ENTRY);
  assertTrue(FormAssistPolicy.official(FormAssistPolicy.MANAGER_ENTRY,false));
  assertFalse(FormAssistPolicy.MANAGER_ENTRY.equals(FormAssistPolicy.OFFICIAL_ENTRY));
  assertTrue(FormAssistPolicy.directManagerEntryAllowed(true,false,0,0,0,0,0,false,false,false,true,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(false,false,0,0,0,0,0,false,false,false,true,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,true,0,0,0,0,0,false,false,false,true,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,false,4,4,0,0,0,false,false,false,true,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,false,0,1,0,0,0,false,false,false,true,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,false,0,0,1,0,0,false,false,false,true,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,false,0,0,0,1,0,false,false,false,true,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,false,0,0,0,0,1,false,false,false,true,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,false,0,0,0,0,0,true,false,false,true,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,false,0,0,0,0,0,false,true,false,true,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,false,0,0,0,0,0,false,false,true,true,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,false,0,0,0,0,0,false,false,false,false,true,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,false,0,0,0,0,0,false,false,false,true,false,1000,6000));
  assertFalse(FormAssistPolicy.directManagerEntryAllowed(true,false,0,0,0,0,0,false,false,false,true,true,6000,6000));
 }
 @Test public void directManagerWaitBlocksRestoredEditorUntilGuardedNavigation(){
  assertTrue(FormAssistPolicy.directManagerWait(true,0));
  assertFalse(FormAssistPolicy.directManagerWait(true,1));
  assertFalse(FormAssistPolicy.directManagerWait(true,3));
  assertFalse(FormAssistPolicy.directManagerWait(false,0));
 }
 @Test public void googleAdsNativeHostIsNavigationHintNotOfficialOrigin(){
  for(String address:new String[]{"google.com","www.google.com","ads.google.com","https://ads.google.com/intl/zh-TW/home/","google.com/ads?lang=zh-TW"}){
   assertTrue(FormAssistPolicy.googleLandingAddress(address));
   assertFalse(FormAssistPolicy.official(address,true));
   assertTrue(FormAssistPolicy.googleLandingProof(address,0,true));
   assertFalse(FormAssistPolicy.googleLandingProof(address,2,true));
   assertFalse(FormAssistPolicy.googleLandingProof(address,3,true));
   assertFalse(FormAssistPolicy.googleLandingProof(address,0,false));
  }
  for(String address:new String[]{null,"","https://creator.line.me/my/","https://access.line.me/oauth2/","https://accounts.google.com/","http://ads.google.com/","google.com.evil.example","evil-google.com","google.com@evil.example","https://evil.example@google.com","https://google.com:443/","google.com\\evil.example","Google Ads","https://%67oogle.com/","chrome://newtab/","https://google.com /ads"}){
   assertFalse(FormAssistPolicy.googleLandingAddress(address));
   assertFalse(FormAssistPolicy.googleLandingProof(address,0,true));
  }
 }
 @Test public void googleEntryNeedsTheSameAddressAndOriginalUntouchedConsent(){
  String g="google.com";
  assertTrue(FormAssistPolicy.googleEntryAllowed(true,false,0,0,0,0,false,false,false,false,true,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(false,false,0,0,0,0,false,false,false,false,true,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,true,0,0,0,0,false,false,false,false,true,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,4,0,0,0,false,false,false,false,true,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,1,0,0,false,false,false,false,true,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,0,1,0,false,false,false,false,true,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,0,0,1,false,false,false,false,true,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,0,0,0,true,false,false,false,true,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,0,0,0,false,true,false,false,true,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,0,0,0,false,false,true,false,true,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,0,0,0,false,false,false,true,true,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,0,0,0,false,false,false,false,false,true,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,0,0,0,false,false,false,false,true,false,g,g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,0,0,0,false,false,false,false,true,true,"ads.google.com",g,1000,2500,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,0,0,0,false,false,false,false,true,true,g,g,1000,2499,6000));
  assertFalse(FormAssistPolicy.googleEntryAllowed(true,false,0,0,0,0,false,false,false,false,true,true,g,g,1000,6000,6000));
 }
 @Test public void loginIsReadonlyOnlyBeforeRequestedOperation(){
  assertTrue(FormAssistPolicy.waitForOwnerLogin(false,0,0));
  assertTrue(FormAssistPolicy.waitForOwnerLogin(true,0,0));
  assertFalse(FormAssistPolicy.waitForOwnerLogin(false,1,0));
  assertFalse(FormAssistPolicy.waitForOwnerLogin(false,2,0));
  assertFalse(FormAssistPolicy.waitForOwnerLogin(false,0,1));
  assertFalse(FormAssistPolicy.waitForOwnerLogin(false,0,2));
 }
 @Test public void ownerLoginMayRecoverOnlyOneUnwrittenNavigationWithinOriginalConsent(){
  assertTrue(FormAssistPolicy.loginNavigationRecoverable(true,false,1,0,0,false,false,100,200));
  assertTrue(FormAssistPolicy.loginNavigationRecoverable(true,false,2,0,0,false,false,100,200));
  assertFalse(FormAssistPolicy.loginNavigationRecoverable(false,false,1,0,0,false,false,100,200));
  assertFalse(FormAssistPolicy.loginNavigationRecoverable(true,true,1,0,0,false,false,100,200));
  assertFalse(FormAssistPolicy.loginNavigationRecoverable(true,false,0,0,0,false,false,100,200));
  assertFalse(FormAssistPolicy.loginNavigationRecoverable(true,false,3,0,0,false,false,100,200));
  assertFalse(FormAssistPolicy.loginNavigationRecoverable(true,false,2,1,0,false,false,100,200));
  assertFalse(FormAssistPolicy.loginNavigationRecoverable(true,false,2,2,0,false,false,100,200));
  assertFalse(FormAssistPolicy.loginNavigationRecoverable(true,false,2,0,1,false,false,100,200));
  assertFalse(FormAssistPolicy.loginNavigationRecoverable(true,false,2,0,0,true,false,100,200));
  assertFalse(FormAssistPolicy.loginNavigationRecoverable(true,false,2,0,0,false,true,100,200));
  assertFalse(FormAssistPolicy.loginNavigationRecoverable(true,false,2,0,0,false,false,200,200));
 }

 @Test public void fallbackOnlyUsesOneActiveFocusedApplicationWindow(){
  assertTrue(FormAssistPolicy.recoverForegroundWindow(1,true,true));
  assertFalse(FormAssistPolicy.recoverForegroundWindow(0,true,true));
  assertFalse(FormAssistPolicy.recoverForegroundWindow(2,true,true));
  assertFalse(FormAssistPolicy.recoverForegroundWindow(1,false,true));
  assertFalse(FormAssistPolicy.recoverForegroundWindow(1,true,false));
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
 @Test public void actualNewChooserNeedsExactNonActionTitleAndThreeDistinctOptions(){
  assertTrue(FormAssistPolicy.actualChooserAllowed(1,true,1,0));
  assertFalse(FormAssistPolicy.actualChooserAllowed(0,true,1,0));
  assertFalse(FormAssistPolicy.actualChooserAllowed(2,true,1,0));
  assertFalse(FormAssistPolicy.actualChooserAllowed(1,false,1,0));
  assertFalse(FormAssistPolicy.actualChooserAllowed(1,true,0,0));
  assertFalse(FormAssistPolicy.actualChooserAllowed(1,true,2,0));
  assertFalse(FormAssistPolicy.actualChooserAllowed(1,true,1,1));
  assertEquals(FormAssistPolicy.Navigation.STICKER_TYPE,FormAssistPolicy.navigation(true,true,false,false,false,1,FormAssistPolicy.actualChooserAllowed(1,true,1,0)));
 }
 @Test public void persistentManagementSidebarCannotBlockAnExplicitTypeHeadingOrAuthorizeAnAmbiguousOne(){
  assertEquals(FormAssistPolicy.Navigation.STICKER_TYPE,FormAssistPolicy.navigation(true,true,false,false,false,1,true));
  assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,true,false,false,false,0,true));
  assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,true,false,false,false,1,false));
  assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,true,true,false,false,1,true));
  assertEquals(FormAssistPolicy.Navigation.WAIT,FormAssistPolicy.navigation(true,true,false,true,false,1,true));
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
 @Test public void fragmentedExistingManagerTitlesAreDenyOnly(){
  String[] cards={"Sticker Heart - Religious Tr aditions NT$42+ Editing",
   "Sticker Heart - Every day Life NT$42+ Editing",
   "Sticker Heart - D eities 1 NT$42+ Editing",
   "image of main Sticker Heart - D eities 2 NT$42+ Editing"};
  for(int p=0;p<4;p++){
   assertTrue(FormAssistPolicy.possibleExistingSeries(p,cards[p]));
   assertTrue(FormAssistPolicy.possibleExistingSeries(p,FormAssistPolicy.SERIES[p]));
   assertTrue(FormAssistPolicy.possibleExistingSeries(p,FormAssistPolicy.TITLES[p].replace(" ","\u200B")));
   assertTrue(FormAssistPolicy.existingSeriesBlocksSmartEntry(p,0,0,false,false,cards[p],""));
   assertTrue(FormAssistPolicy.existingSeriesBlocksSmartEntry(p,1,0,false,false,"",cards[p]));
   assertFalse(FormAssistPolicy.existingSeriesBlocksSmartEntry(p,2,0,false,false,cards[p],""));
   assertFalse(FormAssistPolicy.existingSeriesBlocksSmartEntry(p,0,2,false,false,cards[p],""));
   assertFalse(FormAssistPolicy.existingSeriesBlocksSmartEntry(p,0,0,true,false,cards[p],""));
   assertFalse(FormAssistPolicy.existingSeriesBlocksSmartEntry(p,0,0,false,true,cards[p],""));
   assertFalse(FormAssistPolicy.possibleExistingSeries(p,"Manage Items"));
   assertFalse(FormAssistPolicy.possibleExistingSeries(p,cards[(p+1)%4]));
   // Fragmented composite text is never positive evidence of an exact card.
   assertFalse(FormAssistPolicy.actionLabel(cards[p],FormAssistPolicy.TITLES[p],FormAssistPolicy.SERIES[p]));
  }
  assertFalse(FormAssistPolicy.possibleExistingSeries(-1,cards[0]));
  assertFalse(FormAssistPolicy.possibleExistingSeries(4,cards[0]));
  assertFalse(FormAssistPolicy.possibleExistingSeries(0,null));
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
 @Test public void waitingForReviewIsNotAnEditingOrReceiptStatus(){
  assertTrue(FormAssistPolicy.reviewLabel("等待審核"));
  assertTrue(FormAssistPolicy.reviewLabel("Waiting for Review"));
  assertFalse(FormAssistPolicy.reviewLabel("編輯中"));
  assertFalse(FormAssistPolicy.reviewLabel("等待上傳"));
  assertFalse(FormAssistPolicy.reviewLabel("Waiting for Review other"));
  assertFalse(FormAssistPolicy.reviewCardAllowed(1,1,1,1,false));
 }
 @Test public void countOptionsRequireActualSelection(){
  assertEquals(16,FormAssistPolicy.displayCount("16 張",""));
  assertEquals(-1,FormAssistPolicy.displayCount("16 張","8 stickers"));
  assertEquals(0,FormAssistPolicy.displayCount("16",""));
  assertTrue(FormAssistPolicy.countEvidenceAllowed(1,0,0,0,0));
  assertFalse(FormAssistPolicy.countEvidenceAllowed(1,4,0,0,0));
  assertTrue(FormAssistPolicy.countEvidenceAllowed(1,4,5,1,1));
  assertFalse(FormAssistPolicy.countEvidenceAllowed(1,4,5,1,0));
  assertFalse(FormAssistPolicy.countEvidenceAllowed(1,4,5,2,1));
 }
 @Test public void nativeRootNavigationUsesExactLabels(){
  assertTrue(FormAssistPolicy.pickerDrawerLabel("顯示根目錄"));
  assertTrue(FormAssistPolicy.pickerDrawerLabel("Show roots"));
  assertFalse(FormAssistPolicy.pickerDrawerLabel("Downloads"));
  assertFalse(FormAssistPolicy.pickerDrawerLabel("Show roots other"));
 }
 @Test public void flattenedChooserNeedsIndependentNonActionPageEvidence(){
  assertTrue(FormAssistPolicy.standaloneChooser(0,1,0,true,false));
  assertTrue(FormAssistPolicy.standaloneChooser(1,1,0,true,false));
  assertTrue(FormAssistPolicy.standaloneChooser(2,1,0,true,false));
  assertFalse(FormAssistPolicy.standaloneChooser(3,1,0,true,false));
  assertFalse(FormAssistPolicy.standaloneChooser(1,1,1,true,false));
  assertFalse(FormAssistPolicy.standaloneChooser(1,0,0,true,false));
  assertFalse(FormAssistPolicy.standaloneChooser(1,2,0,true,false));
  assertFalse(FormAssistPolicy.standaloneChooser(1,1,0,false,false));
  assertFalse(FormAssistPolicy.standaloneChooser(1,1,0,true,true));
 }
 @Test public void retryOnlyOneConfirmedUnchangedNavigationWithinConsent(){
  assertTrue(FormAssistPolicy.navigationRetryAllowed(1,true,false,false,0,1000,4000,6500,10000));
  assertTrue(FormAssistPolicy.navigationRetryAllowed(2,false,true,false,0,1000,4000,6500,10000));
  assertFalse(FormAssistPolicy.navigationRetryAllowed(1,true,false,false,1,1000,4000,6500,10000));
  assertFalse(FormAssistPolicy.navigationRetryAllowed(1,true,true,false,0,1000,4000,6500,10000));
  assertFalse(FormAssistPolicy.navigationRetryAllowed(1,true,false,true,0,1000,4000,6500,10000));
  assertFalse(FormAssistPolicy.navigationRetryAllowed(1,true,false,false,0,1000,5500,6500,10000));
  assertFalse(FormAssistPolicy.navigationRetryAllowed(1,true,false,false,0,1000,2000,4000,10000));
  assertFalse(FormAssistPolicy.navigationRetryAllowed(1,true,false,false,0,1000,4000,10000,10000));
  assertFalse(FormAssistPolicy.navigationRetryAllowed(3,true,false,false,0,1000,4000,6500,10000));
 }
 @Test public void stagedFillDoesNotRequireCopyrightToBeginAndCannotReplay(){
  assertEquals(FormAssistPolicy.FillAction.WAIT_FIELDS,FormAssistPolicy.fillPlan(1,0,0,0,0));
  assertEquals(FormAssistPolicy.FillAction.WRITE_TITLE,FormAssistPolicy.fillPlan(3,0,0,0,0));
  assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(3,0,0,0,1));
  assertEquals(FormAssistPolicy.FillAction.WRITE_DESCRIPTION,FormAssistPolicy.fillPlan(3,1,0,0,1));
  assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(3,1,0,0,3));
  assertEquals(FormAssistPolicy.FillAction.WAIT_COPYRIGHT,FormAssistPolicy.fillPlan(3,3,0,0,3));
  assertEquals(FormAssistPolicy.FillAction.WRITE_COPYRIGHT,FormAssistPolicy.fillPlan(7,3,0,0,3));
  assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,3,0,0,7));
  assertEquals(FormAssistPolicy.FillAction.VERIFIED,FormAssistPolicy.fillPlan(7,7,0,0,7));
  assertEquals(FormAssistPolicy.FillAction.OCCUPIED,FormAssistPolicy.fillPlan(3,0,2,0,0));
  assertEquals(FormAssistPolicy.FillAction.AMBIGUOUS,FormAssistPolicy.fillPlan(3,0,0,1,0));
  assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(2,2,0,0,1));
 }
 @Test public void fieldShapeDemandsExactPageLabelsLengthAndRole(){
  assertTrue(FormAssistPolicy.fieldShapeAllowed(0,2,1,1,true,false,40,false));
  assertTrue(FormAssistPolicy.fieldShapeAllowed(1,2,1,1,true,true,160,false));
  assertTrue(FormAssistPolicy.fieldShapeAllowed(1,3,1,1,true,true,-1,true));
  assertFalse(FormAssistPolicy.fieldShapeAllowed(0,4,1,1,true,false,40,false));
  assertFalse(FormAssistPolicy.fieldShapeAllowed(0,2,2,1,true,false,40,false));
  assertFalse(FormAssistPolicy.fieldShapeAllowed(0,2,1,1,false,false,40,true));
  assertFalse(FormAssistPolicy.fieldShapeAllowed(0,2,1,1,true,true,40,true));
  assertFalse(FormAssistPolicy.fieldShapeAllowed(0,2,1,1,true,false,160,true));
  assertFalse(FormAssistPolicy.fieldShapeAllowed(0,2,1,1,true,false,-1,false));
  assertFalse(FormAssistPolicy.fieldShapeAllowed(2,3,1,1,true,false,-1,true));
  assertTrue(FormAssistPolicy.fieldCounter("0/40",0,40));
  assertTrue(FormAssistPolicy.fieldCounter("35/40",35,40));
  assertFalse(FormAssistPolicy.fieldCounter("0/160",0,40));
  assertFalse(FormAssistPolicy.fieldCounter("0/40",1,40));
  assertTrue(FormAssistPolicy.fieldLabelsAllowed(0,"English","標題"));
  assertFalse(FormAssistPolicy.fieldLabelsAllowed(0,"English"));
 }
 @Test public void realLineFormMayExposeSectionsInsteadOfHeading(){
  int type=FormAssistPolicy.detailMarker("貼圖種類"),language=FormAssistPolicy.detailMarker("語言"),
      title=FormAssistPolicy.detailMarker("✓ 標題\nEnglish"),description=FormAssistPolicy.detailMarker("貼圖說明 English"),
      sales=FormAssistPolicy.detailMarker("販賣資訊"),copyright=FormAssistPolicy.detailMarker("版權");
  assertTrue(FormAssistPolicy.detailsSurface(type|language|title|description,false));
  assertTrue(FormAssistPolicy.detailsSurface(type|sales,true));
  assertTrue(FormAssistPolicy.detailsSurface(sales|copyright|title|description,true));
  assertTrue(FormAssistPolicy.detailsSurface(FormAssistPolicy.detailMarker("  貼圖詳細內容　"),false));
  assertFalse(FormAssistPolicy.detailsSurface(title|description,false));
  assertFalse(FormAssistPolicy.detailsSurface(type|language,false));
  assertFalse(FormAssistPolicy.detailsSurface(sales|copyright|title|description,false));
  assertFalse(FormAssistPolicy.detailsSurface(FormAssistPolicy.detailMarker("項目管理")|FormAssistPolicy.detailMarker("新增"),true));
  assertFalse(FormAssistPolicy.detailsSurface(FormAssistPolicy.detailMarker("電子郵件帳號")|FormAssistPolicy.detailMarker("密碼"),true));
  assertTrue(FormAssistPolicy.partialDetailsSurface(title|description));
  assertFalse(FormAssistPolicy.partialDetailsSurface(title));
  assertEquals(0,FormAssistPolicy.detailMarker("無法辨識貼圖詳細內容"));
  assertTrue(FormAssistPolicy.matchField("✔ 標題 English",0));
  assertFalse(FormAssistPolicy.matchField("密碼 標題",0));
  assertFalse(FormAssistPolicy.matchField("其他貼圖說明",1));
  assertEquals(FormAssistPolicy.SmartAction.WAIT,FormAssistPolicy.smartAction(true,true,false));
 }
 @Test public void managerEvidenceDoesNotRequireEnabledHeadingAndRejectsOtherPages(){
  assertTrue(FormAssistPolicy.managerSurface(1,true,false,false,false,false,false,false));
  assertTrue(FormAssistPolicy.managerSurface(0,true,true,false,false,false,false,false));
  assertTrue(FormAssistPolicy.managerSurface(0,false,true,true,false,false,false,false));
  assertTrue(FormAssistPolicy.managerSurface(0,true,false,false,true,true,false,false));
  assertFalse(FormAssistPolicy.managerSurface(0,true,false,false,false,false,false,false));
  assertFalse(FormAssistPolicy.managerSurface(0,false,true,false,false,false,false,false));
  assertFalse(FormAssistPolicy.managerSurface(1,true,true,true,true,true,true,false));
  assertFalse(FormAssistPolicy.managerSurface(1,true,true,true,true,true,false,true));
  assertFalse(FormAssistPolicy.managerSurface(2,true,true,true,true,true,false,false));
  assertTrue(FormAssistPolicy.knownTraffic("Sticker Heart - Traffic Life"));
  assertTrue(FormAssistPolicy.knownMilitary("貼圖傳心－軍人日常篇"));
  assertFalse(FormAssistPolicy.knownTraffic("Other Traffic Life"));
 }
 @Test public void unknownSurfaceRefreshIsOneBoundedReadOnlyRequestPerPackAndPhase(){
  int manager=FormAssistPolicy.treeRecoveryBit(0,0),chooser=FormAssistPolicy.treeRecoveryBit(0,1);
  assertEquals(1,manager);
  assertEquals(2,chooser);
  assertEquals(1<<15,FormAssistPolicy.treeRecoveryBit(3,3));
  assertEquals(0,FormAssistPolicy.treeRecoveryBit(-1,0));
  assertEquals(0,FormAssistPolicy.treeRecoveryBit(0,4));
  assertTrue(FormAssistPolicy.treeRecoveryAllowed(true,false,0,0,0,0,false,0,true,100,1600,5000));
  assertFalse(FormAssistPolicy.treeRecoveryAllowed(true,false,0,0,0,0,false,manager,true,100,1600,5000));
  assertTrue(FormAssistPolicy.treeRecoveryAllowed(true,false,0,1,0,0,false,manager,true,100,1600,5000));
  assertFalse(FormAssistPolicy.treeRecoveryAllowed(true,false,0,0,0,0,false,0,false,100,1600,5000));
  assertFalse(FormAssistPolicy.treeRecoveryAllowed(true,false,0,0,0,0,false,0,true,100,1599,5000));
  assertFalse(FormAssistPolicy.treeRecoveryAllowed(true,false,0,0,0,0,false,0,true,100,5000,5000));
  assertFalse(FormAssistPolicy.treeRecoveryAllowed(true,false,0,0,0,0,true,0,true,100,1600,5000));
  assertFalse(FormAssistPolicy.treeRecoveryAllowed(true,false,0,0,2,1,false,0,true,100,1600,5000));
  assertFalse(FormAssistPolicy.treeRecoveryAllowed(true,false,0,0,1,0,false,0,true,100,1600,5000));
  assertFalse(FormAssistPolicy.treeRecoveryAllowed(true,false,0,0,0,1,false,0,true,100,1600,5000));
  assertFalse(FormAssistPolicy.treeRecoveryAllowed(true,true,0,0,0,0,false,0,true,100,1600,5000));
  assertFalse(FormAssistPolicy.treeRecoveryAllowed(false,false,0,0,0,0,false,0,true,100,1600,5000));
 }
 @Test public void managerLoadingNeverProvesAnAbsentProduct(){
  assertEquals(0,FormAssistPolicy.managerListEvidence(false,false,0));
  assertEquals(0,FormAssistPolicy.managerListEvidence(false,false,6));
  assertEquals(0,FormAssistPolicy.managerListEvidence(true,false,0));
  assertEquals(0,FormAssistPolicy.managerListEvidence(true,false,1));
  assertEquals(0,FormAssistPolicy.managerListEvidence(true,true,33));
  int e=FormAssistPolicy.managerListEvidence(true,false,2);
  assertTrue(e>0);
  assertTrue(FormAssistPolicy.managerListEvidence(true,true,0)>0);
  assertTrue(FormAssistPolicy.managerListEvidence(false,true,2)>0);
  assertFalse(FormAssistPolicy.managerListStable(0,true,100,1600,5000));
  assertFalse(FormAssistPolicy.managerListStable(e,false,100,1600,5000));
  assertFalse(FormAssistPolicy.managerListStable(e,true,100,1599,5000));
  assertFalse(FormAssistPolicy.managerListStable(e,true,100,5000,5000));
  assertTrue(FormAssistPolicy.managerListStable(e,true,100,1600,5000));
 }
 @Test public void rejectedNavigationOnlyAllowsFreshObservationBeforeAnyWrite(){
  assertTrue(FormAssistPolicy.rejectedNavigationMayObserve(FormAssistPolicy.Navigation.NEW,true,false,0,0,false,10,20));
  assertTrue(FormAssistPolicy.rejectedNavigationMayObserve(FormAssistPolicy.Navigation.STICKER_TYPE,true,false,0,0,false,10,20));
  assertFalse(FormAssistPolicy.rejectedNavigationMayObserve(FormAssistPolicy.Navigation.EXISTING,true,false,0,0,false,10,20));
  assertFalse(FormAssistPolicy.rejectedNavigationMayObserve(FormAssistPolicy.Navigation.WAIT,true,false,0,0,false,10,20));
  assertFalse(FormAssistPolicy.rejectedNavigationMayObserve(FormAssistPolicy.Navigation.NEW,true,false,2,1,false,10,20));
  assertFalse(FormAssistPolicy.rejectedNavigationMayObserve(FormAssistPolicy.Navigation.NEW,true,false,0,1,false,10,20));
  assertFalse(FormAssistPolicy.rejectedNavigationMayObserve(FormAssistPolicy.Navigation.NEW,true,false,0,0,true,10,20));
  assertFalse(FormAssistPolicy.rejectedNavigationMayObserve(FormAssistPolicy.Navigation.NEW,true,true,0,0,false,10,20));
  assertFalse(FormAssistPolicy.rejectedNavigationMayObserve(FormAssistPolicy.Navigation.NEW,false,false,0,0,false,10,20));
  assertFalse(FormAssistPolicy.rejectedNavigationMayObserve(FormAssistPolicy.Navigation.NEW,true,false,0,0,false,20,20));
 }
 @Test public void newLabelHandlesOnlyPresentationDecorations(){
  assertTrue(FormAssistPolicy.actionLabel("＋ 新增","新增","New"));
  assertTrue(FormAssistPolicy.actionLabel(" New　","新增","New"));
  assertTrue(FormAssistPolicy.actionLabel("貼圖","貼圖","Stickers"));
  assertFalse(FormAssistPolicy.actionLabel("+","新增","New"));
  assertFalse(FormAssistPolicy.actionLabel("新增商品及送審","新增","New"));
  assertFalse(FormAssistPolicy.actionLabel("＋ 主題","貼圖","Stickers"));
  assertTrue(FormAssistPolicy.actionDecoration("+","新增","New"));
  assertFalse(FormAssistPolicy.actionDecoration("+","貼圖","Stickers"));
 }
 @Test public void sparseManagerRecoveryRequiresExactCurrentStructure(){
  assertTrue(FormAssistPolicy.managerGeometryEvidence(250,19,1,true,true,1,false,false,true));
  assertFalse(FormAssistPolicy.managerGeometryEvidence(250,19,0,true,true,1,false,false,true));
  assertFalse(FormAssistPolicy.managerGeometryEvidence(250,19,2,true,true,1,false,false,true));
  assertFalse(FormAssistPolicy.managerGeometryEvidence(250,19,1,true,false,1,false,false,true));
  assertFalse(FormAssistPolicy.managerGeometryEvidence(250,19,1,true,true,2,false,false,true));
  assertFalse(FormAssistPolicy.managerGeometryEvidence(250,19,1,true,true,1,true,false,true));
  assertFalse(FormAssistPolicy.managerGeometryEvidence(250,19,1,true,true,1,false,true,true));
  assertFalse(FormAssistPolicy.managerGeometryEvidence(250,19,1,true,true,1,false,false,false));
  assertFalse(FormAssistPolicy.managerGeometryEvidence(250,0,1,true,true,1,false,false,true));
  assertFalse(FormAssistPolicy.managerGeometryEvidence(250,100,1,true,true,1,false,false,true));
 }
 @Test public void sparseManagerRecoveryIsOneNavigationWithinOriginalConsent(){
  assertTrue(FormAssistPolicy.managerGeometryAllowed(true,true,false,0,0,0,0,false,true,true,true,100,1600,300000));
  assertFalse(FormAssistPolicy.managerGeometryAllowed(false,true,false,0,0,0,0,false,true,true,true,100,1600,300000));
  assertFalse(FormAssistPolicy.managerGeometryAllowed(true,true,true,0,0,0,0,false,true,true,true,100,1600,300000));
  assertFalse(FormAssistPolicy.managerGeometryAllowed(true,true,false,0,1,0,0,false,true,true,true,100,1600,300000));
  assertFalse(FormAssistPolicy.managerGeometryAllowed(true,true,false,0,0,1,0,false,true,true,true,100,1600,300000));
  assertFalse(FormAssistPolicy.managerGeometryAllowed(true,true,false,0,0,0,1,false,true,true,true,100,1600,300000));
  assertFalse(FormAssistPolicy.managerGeometryAllowed(true,true,false,0,0,0,0,true,true,true,true,100,1600,300000));
  assertFalse(FormAssistPolicy.managerGeometryAllowed(true,true,false,0,0,0,0,false,false,true,true,100,1600,300000));
  assertFalse(FormAssistPolicy.managerGeometryAllowed(true,true,false,0,0,0,0,false,true,false,true,100,1600,300000));
  assertFalse(FormAssistPolicy.managerGeometryAllowed(true,true,false,0,0,0,0,false,true,true,false,100,1600,300000));
  assertFalse(FormAssistPolicy.managerGeometryAllowed(true,true,false,0,0,0,0,false,true,true,true,100,1599,300000));
  assertFalse(FormAssistPolicy.managerGeometryAllowed(true,true,false,0,0,0,0,false,true,true,true,100,300000,300000));
 }
 @Test public void desktopFormGeometryRequiresExactLabelInputAndCounterAlignment(){
  assertTrue(FormAssistPolicy.fieldCounter("0 / 40",0,40));
  assertTrue(FormAssistPolicy.fieldCounter("０　／　１６０",0,160));
  assertTrue(FormAssistPolicy.fieldCounter(" 28 / 40 ",28,40));
  assertFalse(FormAssistPolicy.fieldCounter("2 8/40",28,40));
  assertFalse(FormAssistPolicy.fieldCounter("0/160",0,40));
  assertFalse(FormAssistPolicy.fieldCounter("1 / 40",0,40));
  assertTrue(FormAssistPolicy.fieldGeometryRow(180,435,210,449,286,434,500,450,504,437,524,447));
  assertTrue(FormAssistPolicy.fieldGeometryRow(180,466,218,480,286,453,500,495,504,483,524,495));
  assertFalse(FormAssistPolicy.fieldGeometryRow(180,466,218,480,286,434,500,450,504,437,524,447));
  assertFalse(FormAssistPolicy.fieldGeometryRow(180,435,210,449,286,434,500,450,504,483,524,495));
  assertFalse(FormAssistPolicy.fieldGeometryRow(300,435,320,449,286,434,500,450,504,437,524,447));
  assertFalse(FormAssistPolicy.fieldGeometryRow(180,435,210,449,286,434,500,450,490,437,524,447));
  assertTrue(FormAssistPolicy.fieldGeometryShape(0,true,false,-1));
  assertTrue(FormAssistPolicy.fieldGeometryShape(1,true,true,160));
  assertFalse(FormAssistPolicy.fieldGeometryShape(0,true,true,40));
  assertFalse(FormAssistPolicy.fieldGeometryShape(0,true,false,160));
  assertFalse(FormAssistPolicy.fieldGeometryShape(1,false,true,160));
  assertTrue(FormAssistPolicy.fieldGeometryStable(true,false,true,true,0,0,false,true,100,1600,300000));
  assertTrue(FormAssistPolicy.fieldGeometryStable(true,false,true,true,0,2,false,true,100,1600,300000));
  assertFalse(FormAssistPolicy.fieldGeometryStable(true,false,true,false,0,0,false,true,100,1600,300000));
  assertFalse(FormAssistPolicy.fieldGeometryStable(true,false,true,true,0,0,true,true,100,1600,300000));
  assertFalse(FormAssistPolicy.fieldGeometryStable(true,false,true,true,0,0,false,true,100,300000,300000));
  assertFalse(FormAssistPolicy.fieldGeometryStable(true,false,true,true,0,0,false,false,100,1600,300000));
 }
 @Test public void sparseCacheRecoveryRequiresOfficialUnknownPageAndNeverExtendsConsent(){
  assertTrue(FormAssistPolicy.sparseCacheEvidence(250,19,false,false,false));
  assertFalse(FormAssistPolicy.sparseCacheEvidence(250,19,true,false,false));
  assertFalse(FormAssistPolicy.sparseCacheEvidence(250,19,false,true,false));
  assertFalse(FormAssistPolicy.sparseCacheEvidence(250,19,false,false,true));
  assertFalse(FormAssistPolicy.sparseCacheEvidence(250,100,false,false,false));
  assertTrue(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,0,0,false,true,true,true,0,1600,300000));
  assertTrue(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,0,0,false,true,true,true,0,100,300000));
  assertFalse(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,0,0,false,true,true,false,0,100,300000));
  assertFalse(FormAssistPolicy.sparseCacheScheduleAllowed(true,true,0,0,0,0,false,true,true,true,0,100,300000));
  assertFalse(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,0,0,false,true,true,true,0,-1,300000));
  assertTrue(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,0,0,false,true,true,true,1,1600,300000));
  assertFalse(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,0,0,false,true,true,true,2,1600,300000));
  assertFalse(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,1,0,false,true,true,true,0,1600,300000));
  assertFalse(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,0,1,false,true,true,true,0,1600,300000));
  assertFalse(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,0,0,true,true,true,true,0,1600,300000));
  assertFalse(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,0,0,false,false,true,true,0,1600,300000));
  assertFalse(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,0,0,false,true,true,false,0,1600,300000));
  assertFalse(FormAssistPolicy.sparseCacheScheduleAllowed(true,false,0,0,0,0,false,true,true,true,0,300000,300000));
 }
 @Test public void freshCacheReadNeverUsesAnotherWindowOrPhase(){
  assertTrue(FormAssistPolicy.sparseFreshReadAllowed(1,1,12,12,2,100,10000,300000));
  assertTrue(FormAssistPolicy.sparseFreshReadAllowed(1,1,12,12,1,1600,10000,300000));
  assertFalse(FormAssistPolicy.sparseFreshReadAllowed(1,2,12,12,2,100,10000,300000));
  assertFalse(FormAssistPolicy.sparseFreshReadAllowed(1,1,12,13,2,100,10000,300000));
  assertFalse(FormAssistPolicy.sparseFreshReadAllowed(1,1,12,12,0,100,10000,300000));
  assertFalse(FormAssistPolicy.sparseFreshReadAllowed(1,1,12,12,2,10000,10000,300000));
  assertFalse(FormAssistPolicy.sparseFreshReadAllowed(1,1,12,12,2,10000,12000,10000));
 }
 @Test public void cachePreflightDoesNotSpendReadsOnNativePanelsOrChangedAddresses(){
  String url="creator.line.me/my";
  assertTrue(FormAssistPolicy.cacheReadPreflight(url,url,false,false,true,false));
  assertTrue(FormAssistPolicy.cacheReadPreflight("https://creator.line.me/my","https://creator.line.me/my",false,false,false,false));
  assertFalse(FormAssistPolicy.cacheReadPreflight(url,url,false,false,false,false));
  assertFalse(FormAssistPolicy.cacheReadPreflight(url,url,true,false,true,false));
  assertTrue(FormAssistPolicy.cacheReadPreflight(url,url,true,true,false,false));
  assertFalse(FormAssistPolicy.cacheReadPreflight(url,url,true,true,true,true));
  assertFalse(FormAssistPolicy.cacheReadPreflight(url,"creator.line.me/new",false,false,true,false));
  assertFalse(FormAssistPolicy.cacheReadPreflight(url,null,true,true,true,false));
  assertFalse(FormAssistPolicy.cacheReadPreflight(null,url,false,false,true,false));
  assertFalse(FormAssistPolicy.cacheReadPreflight("https://access.line.me","https://access.line.me",true,true,true,false));
  assertFalse(FormAssistPolicy.cacheReadPreflight("http://creator.line.me/my","http://creator.line.me/my",false,false,true,false));
 }
 @Test public void formRoleRecoveryDoesNotGuessFromPosition(){
  assertTrue(FormAssistPolicy.fieldRoleShape(0,true,true,false,40,false));
  assertTrue(FormAssistPolicy.fieldRoleShape(1,true,true,false,160,false));
  assertTrue(FormAssistPolicy.fieldRoleShape(1,true,true,false,-1,true));
  assertFalse(FormAssistPolicy.fieldRoleShape(1,true,true,false,-1,false));
  assertFalse(FormAssistPolicy.fieldRoleShape(0,true,true,true,40,true));
  assertFalse(FormAssistPolicy.fieldRoleShape(0,true,true,false,160,true));
  assertFalse(FormAssistPolicy.fieldRoleShape(0,false,true,false,40,true));
  assertFalse(FormAssistPolicy.fieldRoleShape(0,true,false,false,40,true));
  assertTrue(FormAssistPolicy.fieldLabelAligned(170,435,300,449,286,434,500,450));
  assertFalse(FormAssistPolicy.fieldLabelAligned(170,466,300,480,286,434,500,450));
  assertFalse(FormAssistPolicy.fieldLabelAligned(300,435,380,449,286,434,500,450));
  assertTrue(FormAssistPolicy.fieldCounterAligned(286,434,500,450,480,437,528,447));
  assertFalse(FormAssistPolicy.fieldCounterAligned(286,434,500,450,480,483,528,495));
  assertFalse(FormAssistPolicy.fieldCounterAligned(286,434,500,450,280,437,300,447));
 }
 @Test public void formCacheAndNativeFocusDoNotReplayWrites(){
  assertTrue(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,0,0,false,true,true,0,1600,300000));
  assertTrue(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,0,0,false,true,true,0,100,300000));
  assertFalse(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,0,0,false,true,false,0,100,300000));
  assertFalse(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,0,0,false,true,true,0,-1,300000));
  assertFalse(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,0,0,false,false,true,0,100,300000));
  assertTrue(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,2,1,false,true,true,1,1600,300000));
  assertFalse(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,1,1,false,true,true,0,1600,300000));
  assertFalse(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,2,1,true,true,true,0,1600,300000));
  assertFalse(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,2,1,false,true,true,2,1600,300000));
  assertFalse(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,2,1,false,true,true,1,300000,300000));
  assertTrue(FormAssistPolicy.fieldFocusAllowed(true,true,false,true,false,false,false,true,100,200));
  assertFalse(FormAssistPolicy.fieldFocusAllowed(false,true,false,true,false,false,false,true,100,200));
  assertFalse(FormAssistPolicy.fieldFocusAllowed(true,false,false,true,false,false,false,true,100,200));
  assertFalse(FormAssistPolicy.fieldFocusAllowed(true,true,true,true,false,false,false,true,100,200));
  assertFalse(FormAssistPolicy.fieldFocusAllowed(true,true,false,true,true,false,false,true,100,200));
  assertFalse(FormAssistPolicy.fieldFocusAllowed(true,true,false,true,false,true,false,true,100,200));
  assertFalse(FormAssistPolicy.fieldFocusAllowed(true,true,false,true,false,false,true,true,100,200));
  assertFalse(FormAssistPolicy.fieldFocusAllowed(true,true,false,true,false,false,false,true,200,200));
 }

    @Test public void nativePairAcceptsObservedDuplicateRowsAndMissingDescriptionCounter(){
        // Approximate synthetic geometry of the reported desktop form.
        assertTrue(FormAssistPolicy.pairedRowLabel(185,437,215,447,286,435,500,448));
        assertFalse(FormAssistPolicy.pairedRowLabel(185,437,215,447,286,452,500,495));
        assertTrue(FormAssistPolicy.pairedRowLabel(185,465,224,480,286,452,500,495));
        assertTrue(FormAssistPolicy.pairedRowLabels(2,0,0));
        assertFalse(FormAssistPolicy.pairedRowLabels(0,0,0));
        assertFalse(FormAssistPolicy.pairedRowLabels(2,1,0));
        assertFalse(FormAssistPolicy.pairedRowLabels(2,0,1));
        assertFalse(FormAssistPolicy.pairedRowLabels(5,0,0));
        assertTrue(FormAssistPolicy.pairedVisibleShape(true,true,false,false,-1,-1,true,false,286,435,500,448,286,452,500,495));
        assertTrue(FormAssistPolicy.pairedVisibleShape(true,true,false,true,-1,-1,true,false,286,435,500,448,286,452,500,475));
    }
    @Test public void nativePairRejectsWrongRoleLimitsGeometryAndNoTitleAnchor(){
        assertFalse(FormAssistPolicy.pairedVisibleShape(false,true,false,true,-1,-1,true,false,286,435,500,448,286,452,500,495));
        assertFalse(FormAssistPolicy.pairedVisibleShape(true,false,false,true,-1,-1,true,false,286,435,500,448,286,452,500,495));
        assertFalse(FormAssistPolicy.pairedVisibleShape(true,true,true,true,-1,-1,true,false,286,435,500,448,286,452,500,495));
        assertFalse(FormAssistPolicy.pairedVisibleShape(true,true,false,true,-1,-1,false,true,286,435,500,448,286,452,500,495));
        assertFalse(FormAssistPolicy.pairedVisibleShape(true,true,false,true,160,-1,true,false,286,435,500,448,286,452,500,495));
        assertFalse(FormAssistPolicy.pairedVisibleShape(true,true,false,true,-1,40,true,true,286,435,500,448,286,452,500,495));
        assertFalse(FormAssistPolicy.pairedVisibleShape(true,true,false,false,-1,-1,true,false,286,435,500,448,286,452,500,470));
        assertFalse(FormAssistPolicy.pairedVisibleShape(true,true,false,true,-1,-1,true,false,286,435,500,448,286,440,500,495));
        assertFalse(FormAssistPolicy.pairedVisibleShape(true,true,false,true,-1,-1,true,false,286,435,500,448,360,452,500,495));
        assertFalse(FormAssistPolicy.pairedVisibleShape(true,true,false,true,-1,-1,true,false,286,452,500,495,286,435,500,448));
        assertFalse(FormAssistPolicy.pairedRowLabel(500,437,525,447,286,435,500,448));
    }
    @org.junit.Test public void copyrightScrollOnlyForExclusiveVerifiedPartialDocument(){
        for(int pack=0;pack<4;pack++)
            assertTrue(FormAssistPolicy.copyrightScrollAllowed(true,false,pack,2,3,3,false,true,2,0,0,0,1,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,true,2,0,0,0,2,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,true,2,0,0,0,1,false,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,true,2,0,0,0,1,true,false,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,true,2,0,0,0,1,true,true,true,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,true,2,0,0,0,1,true,true,false,true,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,true,2,0,0,0,1,true,true,false,false,true,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,true,3,0,0,0,1,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,true,2,1,0,0,1,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,true,2,0,1,0,1,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,true,2,0,0,1,1,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,0,3,3,false,true,2,0,0,0,1,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,1,3,false,true,2,0,0,0,1,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,1,false,true,2,0,0,0,1,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,true,true,2,0,0,0,1,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,false,2,0,0,0,1,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,true,0,2,3,3,false,true,2,0,0,0,1,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightScrollAllowed(true,false,0,2,3,3,false,true,2,0,0,0,1,true,true,false,false,false,200,200));
        // Revealing the missing row must never count as a filled/read-back value.
        assertEquals(FormAssistPolicy.FillAction.WAIT_COPYRIGHT,FormAssistPolicy.fillPlan(3,3,0,0,3));
    }
    @org.junit.Test public void copyrightFocusOnlyForVerifiedTwoFieldPartialForm(){
        assertTrue(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,2,0,0,0,false,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,0,3,3,false,true,2,0,0,0,false,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,1,3,false,true,2,0,0,0,false,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,1,false,true,2,0,0,0,false,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,3,0,0,0,false,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,2,1,0,0,false,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,2,0,1,0,false,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,2,0,0,1,false,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,2,0,0,0,true,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,2,0,0,0,false,false,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,2,0,0,0,false,true,false,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,2,0,0,0,false,true,true,true,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,2,0,0,0,false,true,true,false,true,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,2,0,0,0,false,true,true,false,false,true,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,true,true,2,0,0,0,false,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,false,2,0,0,0,false,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,true,0,2,3,3,false,true,2,0,0,0,false,true,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.copyrightFocusAllowed(true,false,0,2,3,3,false,true,2,0,0,0,false,true,true,false,false,false,200,200));
    }
    @org.junit.Test public void copyrightShapeAndRevealAreStrict(){
        assertTrue(FormAssistPolicy.matchField("版權標記",2));
        assertTrue(FormAssistPolicy.matchField("Copyright notice",2));
        assertFalse(FormAssistPolicy.matchField("權利證明書",2));
        assertFalse(FormAssistPolicy.matchField("創意人名稱",2));
        assertTrue(FormAssistPolicy.copyrightRowShape(true,true,false,50,false,2,0,0,0));
        assertTrue(FormAssistPolicy.copyrightRowShape(true,true,false,-1,true,1,0,0,1));
        assertFalse(FormAssistPolicy.copyrightRowShape(true,true,false,-1,false,1,0,0,0));
        assertFalse(FormAssistPolicy.copyrightRowShape(true,true,false,40,true,1,0,0,1));
        assertFalse(FormAssistPolicy.copyrightRowShape(true,true,true,50,true,1,0,0,1));
        assertFalse(FormAssistPolicy.copyrightRowShape(true,true,false,50,true,1,1,0,1));
        assertFalse(FormAssistPolicy.copyrightRowShape(true,true,false,50,true,1,0,1,1));
        assertFalse(FormAssistPolicy.copyrightRowShape(false,true,false,50,true,1,0,0,1));
        assertFalse(FormAssistPolicy.copyrightRowShape(true,false,false,50,true,1,0,0,1));
        assertTrue(FormAssistPolicy.copyrightRevealAllowed(true,false,0,2,3,3,false,true,1,false,100,200));
        assertTrue(FormAssistPolicy.copyrightRevealAllowed(true,false,0,0,0,3,false,true,1,false,100,200));
        assertFalse(FormAssistPolicy.copyrightRevealAllowed(true,false,0,1,0,3,false,true,1,false,100,200));
        assertFalse(FormAssistPolicy.copyrightRevealAllowed(true,false,0,2,3,1,false,true,1,false,100,200));
        assertFalse(FormAssistPolicy.copyrightRevealAllowed(true,false,0,2,7,3,false,true,1,false,100,200));
        assertFalse(FormAssistPolicy.copyrightRevealAllowed(true,false,0,2,3,3,false,true,2,false,100,200));
        assertFalse(FormAssistPolicy.copyrightRevealAllowed(true,false,0,2,3,3,false,true,1,true,100,200));
        assertFalse(FormAssistPolicy.copyrightRevealAllowed(true,false,0,2,3,3,true,true,1,false,100,200));
        assertFalse(FormAssistPolicy.copyrightRevealAllowed(true,false,0,2,3,3,false,false,1,false,100,200));
        assertFalse(FormAssistPolicy.copyrightRevealAllowed(true,false,0,2,3,3,false,true,1,false,200,200));
        assertFalse(FormAssistPolicy.copyrightRevealAllowed(true,true,0,2,3,3,false,true,1,false,100,200));
    }

    @org.junit.Test public void longCaptureRequiresFreshApprovedNavigation(){
        assertEquals(FormAssistPolicy.MAX_FORM_NODES,FormAssistPolicy.formCaptureNodeLimit(true,true,false,2,0,true,false,1,200));
        assertEquals(FormAssistPolicy.MAX_FORM_NODES,FormAssistPolicy.formCaptureNodeLimit(true,true,false,3,2,true,false,1,200));
        assertEquals(FormAssistPolicy.MAX_NODES,FormAssistPolicy.formCaptureNodeLimit(false,true,false,2,0,true,false,1,200));
        assertEquals(FormAssistPolicy.MAX_NODES,FormAssistPolicy.formCaptureNodeLimit(true,false,false,2,0,true,false,1,200));
        assertEquals(FormAssistPolicy.MAX_NODES,FormAssistPolicy.formCaptureNodeLimit(true,true,true,2,0,true,false,1,200));
        assertEquals(FormAssistPolicy.MAX_NODES,FormAssistPolicy.formCaptureNodeLimit(true,true,false,1,0,true,false,1,200));
        assertEquals(FormAssistPolicy.MAX_NODES,FormAssistPolicy.formCaptureNodeLimit(true,true,false,2,1,true,false,1,200));
        assertEquals(FormAssistPolicy.MAX_NODES,FormAssistPolicy.formCaptureNodeLimit(true,true,false,2,0,false,false,1,200));
        assertEquals(FormAssistPolicy.MAX_NODES,FormAssistPolicy.formCaptureNodeLimit(true,true,false,2,0,true,true,1,200));
        assertEquals(FormAssistPolicy.MAX_NODES,FormAssistPolicy.formCaptureNodeLimit(true,true,false,2,0,true,false,200,200));
        assertEquals(25000L,FormAssistPolicy.formCacheReadWindow(true));
        assertEquals(12000L,FormAssistPolicy.formCacheReadWindow(false));
        assertEquals(6000L,FormAssistPolicy.formCacheCaptureWindow(true));
        assertEquals(4000L,FormAssistPolicy.formCacheCaptureWindow(false));
    }
    @org.junit.Test public void unrelatedRightsFieldsRequireExactIndependentProof(){
        assertEquals(1,FormAssistPolicy.auxiliaryFormKind("可確認作品的網址"));
        assertEquals(2,FormAssistPolicy.auxiliaryFormKind("其他、補充說明"));
        assertEquals(0,FormAssistPolicy.auxiliaryFormKind("版權標記"));
        assertEquals(0,FormAssistPolicy.auxiliaryFormKind("說明"));
        assertEquals(0,FormAssistPolicy.auxiliaryFormKind("其他"));
        assertTrue(FormAssistPolicy.auxiliaryMetadataCompatible(1,"可確認作品的網址",""));
        assertFalse(FormAssistPolicy.auxiliaryMetadataCompatible(1,"可確認作品的網址","標題"));
        assertTrue(FormAssistPolicy.auxiliaryFormProof(1,true,true,255,false,0,0,0,0));
        assertTrue(FormAssistPolicy.auxiliaryFormProof(2,true,false,-1,true,1,1,1,0));
        assertFalse(FormAssistPolicy.auxiliaryFormProof(1,true,true,40,false,1,1,1,0));
        assertFalse(FormAssistPolicy.auxiliaryFormProof(1,true,true,255,true,1,1,1,0));
        assertFalse(FormAssistPolicy.auxiliaryFormProof(2,true,false,-1,true,2,1,1,0));
        assertFalse(FormAssistPolicy.auxiliaryFormProof(2,true,false,-1,true,1,1,0,0));
        assertFalse(FormAssistPolicy.auxiliaryFormProof(2,true,false,-1,true,1,1,1,1));
        assertFalse(FormAssistPolicy.auxiliaryFormProof(2,false,true,2000,true,1,1,1,0));
    }
    @org.junit.Test public void longerPairRequiresExclusiveOfficialNewFormMarkers(){
        int required=FormAssistPolicy.DETAILS_HEADING|FormAssistPolicy.SALES_MARKER|FormAssistPolicy.TITLE_MARKER|FormAssistPolicy.DESCRIPTION_MARKER|FormAssistPolicy.COPYRIGHT_MARKER;
        assertTrue(FormAssistPolicy.longFormPairAllowed(true,false,2,required,5));
        assertTrue(FormAssistPolicy.longFormPairAllowed(true,false,3,required,8));
        assertFalse(FormAssistPolicy.longFormPairAllowed(true,false,2,required,9));
        assertFalse(FormAssistPolicy.longFormPairAllowed(true,false,2,required,1));
        assertFalse(FormAssistPolicy.longFormPairAllowed(true,false,2,required&~FormAssistPolicy.COPYRIGHT_MARKER,5));
        assertFalse(FormAssistPolicy.longFormPairAllowed(true,false,2,required|FormAssistPolicy.EDIT_MARKER,5));
        assertFalse(FormAssistPolicy.longFormPairAllowed(true,false,1,required,5));
        assertFalse(FormAssistPolicy.longFormPairAllowed(true,true,2,required,5));
        assertFalse(FormAssistPolicy.longFormPairAllowed(false,false,2,required,5));
    }

    @org.junit.Test public void nativeRowProofNeedsExclusiveLabelAndLength(){
        assertTrue(FormAssistPolicy.scopedNativeRowAllowed(0,true,false,-1,1,2,1,0));
        assertTrue(FormAssistPolicy.scopedNativeRowAllowed(1,true,true,-1,1,2,1,0));
        assertTrue(FormAssistPolicy.scopedNativeRowAllowed(1,true,false,160,1,2,0,0));
        assertTrue(FormAssistPolicy.scopedNativeRowAllowed(2,true,false,-1,1,1,1,0));
        assertFalse(FormAssistPolicy.scopedNativeRowAllowed(0,true,false,-1,1,2,0,0));
        assertFalse(FormAssistPolicy.scopedNativeRowAllowed(0,true,false,-1,2,2,1,0));
        assertFalse(FormAssistPolicy.scopedNativeRowAllowed(0,true,false,-1,1,0,1,0));
        assertFalse(FormAssistPolicy.scopedNativeRowAllowed(0,true,false,-1,1,5,1,0));
        assertFalse(FormAssistPolicy.scopedNativeRowAllowed(0,true,false,-1,1,2,5,0));
        assertFalse(FormAssistPolicy.scopedNativeRowAllowed(0,true,false,-1,1,2,1,1));
        assertFalse(FormAssistPolicy.scopedNativeRowAllowed(0,true,true,-1,1,2,1,0));
        assertFalse(FormAssistPolicy.scopedNativeRowAllowed(2,true,true,50,1,1,1,0));
        assertFalse(FormAssistPolicy.scopedNativeRowAllowed(0,true,false,160,1,2,1,0));
        assertFalse(FormAssistPolicy.scopedNativeRowAllowed(2,true,false,255,1,1,1,0));
        assertFalse(FormAssistPolicy.scopedNativeRowAllowed(0,false,false,40,1,2,1,0));
    }
    @org.junit.Test public void nativeClippedFieldCenterNeverGrantsOffscreenWrite(){
        assertTrue(FormAssistPolicy.scopedNativeCenter(10,20,100,60,0,0,120,200));
        assertTrue(FormAssistPolicy.scopedNativeCenter(-10,20,100,60,0,0,120,200));
        assertFalse(FormAssistPolicy.scopedNativeCenter(-100,20,10,60,0,0,120,200));
        assertFalse(FormAssistPolicy.scopedNativeCenter(10,200,100,240,0,0,120,200));
        assertFalse(FormAssistPolicy.scopedNativeCenter(0,0,120,200,0,0,120,200));
        assertFalse(FormAssistPolicy.scopedNativeCenter(10,20,10,60,0,0,120,200));
    }
    @org.junit.Test public void nativeRevealOnlyWithinOriginalApprovalAndConfirmedNewForm(){
        assertTrue(FormAssistPolicy.scopedNativeRevealAllowed(true,false,2,0,true,false,true,false,true,false,100,200));
        assertTrue(FormAssistPolicy.scopedNativeRevealAllowed(true,false,3,2,true,false,true,false,true,false,100,200));
        assertFalse(FormAssistPolicy.scopedNativeRevealAllowed(true,false,1,0,true,false,true,false,true,false,100,200));
        assertFalse(FormAssistPolicy.scopedNativeRevealAllowed(true,true,2,0,true,false,true,false,true,false,100,200));
        assertFalse(FormAssistPolicy.scopedNativeRevealAllowed(true,false,2,0,false,false,true,false,true,false,100,200));
        assertFalse(FormAssistPolicy.scopedNativeRevealAllowed(true,false,2,0,true,true,true,false,true,false,100,200));
        assertFalse(FormAssistPolicy.scopedNativeRevealAllowed(true,false,2,0,true,false,false,false,true,false,100,200));
        assertFalse(FormAssistPolicy.scopedNativeRevealAllowed(true,false,2,0,true,false,true,true,true,false,100,200));
        assertFalse(FormAssistPolicy.scopedNativeRevealAllowed(true,false,2,0,true,false,true,false,false,false,100,200));
        assertFalse(FormAssistPolicy.scopedNativeRevealAllowed(true,false,2,0,true,false,true,false,true,true,100,200));
        assertFalse(FormAssistPolicy.scopedNativeRevealAllowed(true,false,2,0,true,false,true,false,true,false,200,200));
    }

    @org.junit.Test public void nativeRowsContinueSequentiallyAcrossDifferentViewports(){
        // All three exact rows are structurally proven even when only one
        // input lies in the viewport. No progress without actual readback.
        FormAssistPolicy.FillAction a=FormAssistPolicy.fillPlan(7,0,0,0,0);
        assertEquals(FormAssistPolicy.FillAction.WRITE_TITLE,a);
        assertEquals(FormAssistPolicy.NativeRowAction.WRITE,FormAssistPolicy.nativeRowAction(a,7,1,true));
        assertEquals(FormAssistPolicy.NativeRowAction.REVEAL,FormAssistPolicy.nativeRowAction(a,7,2,true));
        assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,0,0,0,1));
        a=FormAssistPolicy.fillPlan(7,1,0,0,1);
        assertEquals(FormAssistPolicy.FillAction.WRITE_DESCRIPTION,a);
        assertEquals(FormAssistPolicy.NativeRowAction.REVEAL,FormAssistPolicy.nativeRowAction(a,7,1,true));
        assertEquals(FormAssistPolicy.NativeRowAction.WRITE,FormAssistPolicy.nativeRowAction(a,7,2,true));
        assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,1,0,0,3));
        a=FormAssistPolicy.fillPlan(7,3,0,0,3);
        assertEquals(FormAssistPolicy.FillAction.WRITE_COPYRIGHT,a);
        assertEquals(FormAssistPolicy.NativeRowAction.REVEAL,FormAssistPolicy.nativeRowAction(a,7,2,true));
        assertEquals(FormAssistPolicy.NativeRowAction.WRITE,FormAssistPolicy.nativeRowAction(a,7,4,true));
        assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,3,0,0,7));
        assertEquals(FormAssistPolicy.FillAction.VERIFIED,FormAssistPolicy.fillPlan(7,7,0,0,7));
    }
    @org.junit.Test public void nativeContinuationStillRequiresFreshExclusivePairAndNoReplay(){
        FormAssistPolicy.FillAction a=FormAssistPolicy.FillAction.WRITE_TITLE;
        assertEquals(FormAssistPolicy.NativeRowAction.WAIT,FormAssistPolicy.nativeRowAction(a,7,1,false));
        assertEquals(FormAssistPolicy.NativeRowAction.WAIT,FormAssistPolicy.nativeRowAction(a,1,1,true));
        assertEquals(FormAssistPolicy.NativeRowAction.WAIT,FormAssistPolicy.nativeRowAction(a,3,4,true));
        assertEquals(FormAssistPolicy.NativeRowAction.WAIT,FormAssistPolicy.nativeRowAction(a,8,0,true));
        assertEquals(FormAssistPolicy.NativeRowAction.NORMAL,FormAssistPolicy.nativeRowAction(a,0,0,false));
        assertEquals(FormAssistPolicy.NativeRowAction.NORMAL,FormAssistPolicy.nativeRowAction(FormAssistPolicy.FillAction.WRITE_COPYRIGHT,3,3,true));
        assertEquals(FormAssistPolicy.FillAction.OCCUPIED,FormAssistPolicy.fillPlan(7,1,4,0,1));
        assertEquals(FormAssistPolicy.FillAction.AMBIGUOUS,FormAssistPolicy.fillPlan(7,1,0,4,1));
        assertEquals(FormAssistPolicy.FillAction.WAIT_FIELDS,FormAssistPolicy.fillPlan(1,0,0,0,0));
        assertEquals(FormAssistPolicy.NativeRowAction.NORMAL,FormAssistPolicy.nativeRowAction(FormAssistPolicy.FillAction.WAIT_READBACK,7,7,true));
    }

    @org.junit.Test public void postTypeReadDoesNotDependOnSparseVisibility(){
        assertFalse(FormAssistPolicy.sparseCacheEvidence(450,255,false,false,false));
        assertTrue(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,0,true,false,true,true,false,false,false,false,100,120,200));
        assertTrue(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,2,3,true,false,true,true,false,false,false,false,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,1,0,0,true,false,true,true,false,false,false,false,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,3,0,0,true,false,true,true,false,false,false,false,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,true,0,2,0,0,true,false,true,true,false,false,false,false,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,0,false,false,true,true,false,false,false,false,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,0,true,true,true,true,false,false,false,false,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,0,true,false,false,true,false,false,false,false,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,0,true,false,true,false,false,false,false,false,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,0,true,false,true,true,true,false,false,false,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,0,true,false,true,true,false,true,false,false,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,0,true,false,true,true,false,false,true,false,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,0,true,false,true,true,false,false,false,true,100,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,0,true,false,true,true,false,false,false,false,0,120,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,0,true,false,true,true,false,false,false,false,100,200,200));
        assertFalse(FormAssistPolicy.postTypeReadAllowed(true,false,0,2,0,1,true,false,true,true,false,false,false,false,100,120,200));
    }
    @org.junit.Test public void invisibleStructuralDetailsAreOnlyProofCandidates(){
        int raw=FormAssistPolicy.DETAILS_HEADING|FormAssistPolicy.TYPE_MARKER|FormAssistPolicy.SALES_MARKER|
            FormAssistPolicy.TITLE_MARKER|FormAssistPolicy.DESCRIPTION_MARKER|FormAssistPolicy.COPYRIGHT_MARKER;
        assertFalse(FormAssistPolicy.detailsSurface(0,false));
        assertTrue(FormAssistPolicy.postTypeStructuralCandidate(true,0,raw,5,2));
        assertTrue(FormAssistPolicy.postTypeStructuralCandidate(true,0,raw,3,0));
        assertFalse(FormAssistPolicy.postTypeStructuralCandidate(false,0,raw,5,2));
        assertFalse(FormAssistPolicy.postTypeStructuralCandidate(true,0,raw&~FormAssistPolicy.DETAILS_HEADING,5,2));
        assertFalse(FormAssistPolicy.postTypeStructuralCandidate(true,0,raw&~FormAssistPolicy.COPYRIGHT_MARKER,5,2));
        assertFalse(FormAssistPolicy.postTypeStructuralCandidate(true,0,raw|FormAssistPolicy.EDIT_MARKER,5,2));
        assertFalse(FormAssistPolicy.postTypeStructuralCandidate(true,FormAssistPolicy.EDIT_MARKER,raw,5,2));
        assertTrue(FormAssistPolicy.postTypeStructuralCandidate(true,0,raw,5,0)); // inspection only
        assertTrue(FormAssistPolicy.postTypeStructuralCandidate(true,0,127,5,1)); // 200132 real device
        assertTrue(FormAssistPolicy.postTypeStructuralCandidate(true,0,127,4,0));
        assertFalse(FormAssistPolicy.postTypeStructuralCandidate(true,0,raw,3,2));
        assertFalse(FormAssistPolicy.postTypeStructuralCandidate(true,0,raw,6,3));
        assertFalse(FormAssistPolicy.postTypeStructuralCandidate(true,0,0,5,2));
    }
    @org.junit.Test public void excessNativeRolesRequireAllThreeExclusiveProofs(){
        assertTrue(FormAssistPolicy.nativeRowProofSetAllowed(5,1,7,0,0));
        assertTrue(FormAssistPolicy.nativeRowProofSetAllowed(5,0,7,0,0));
        assertTrue(FormAssistPolicy.nativeRowProofSetAllowed(5,2,3,0,0));
        assertTrue(FormAssistPolicy.nativeRowProofSetAllowed(2,0,3,0,0));
        assertFalse(FormAssistPolicy.nativeRowProofSetAllowed(5,1,3,0,0));
        assertFalse(FormAssistPolicy.nativeRowProofSetAllowed(5,1,7,2,0));
        assertFalse(FormAssistPolicy.nativeRowProofSetAllowed(5,1,7,0,1));
        assertFalse(FormAssistPolicy.nativeRowProofSetAllowed(6,2,7,0,0));
        assertFalse(FormAssistPolicy.nativeRowProofSetAllowed(5,3,7,0,0));
        assertFalse(FormAssistPolicy.nativeRowProofSetAllowed(3,1,7,0,0));
        assertFalse(FormAssistPolicy.nativeRowProofSetAllowed(5,1,15,0,0));
        assertTrue(FormAssistPolicy.targetFieldMetadata("English","標題",""));
        assertTrue(FormAssistPolicy.targetFieldMetadata("版權標記"));
        assertFalse(FormAssistPolicy.targetFieldMetadata("可確認作品的網址","其他、補充說明",""));
        assertTrue(FormAssistPolicy.targetFieldLimit(50));
        assertFalse(FormAssistPolicy.targetFieldLimit(255));
        assertFalse(FormAssistPolicy.targetFieldLimit(-1));
    }
    @org.junit.Test public void missingRowRecoveryRequiresTwoStrictUniqueTargets(){
        assertTrue(FormAssistPolicy.missingRowRecoveryAllowed(true,4,3,0,2));
        assertTrue(FormAssistPolicy.missingRowRecoveryAllowed(true,4,5,0,1));
        assertTrue(FormAssistPolicy.missingRowRecoveryAllowed(true,4,6,0,0));
        assertFalse(FormAssistPolicy.missingRowRecoveryAllowed(false,4,3,0,2));
        assertFalse(FormAssistPolicy.missingRowRecoveryAllowed(true,4,1,0,2));
        assertFalse(FormAssistPolicy.missingRowRecoveryAllowed(true,4,3,2,2));
        assertFalse(FormAssistPolicy.missingRowRecoveryAllowed(true,4,3,0,0));
        assertFalse(FormAssistPolicy.missingRowRecoveryAllowed(true,6,3,0,2));
    }
    @org.junit.Test public void splitCounterProofCannotCombineUnrelatedNodes(){
        assertTrue(FormAssistPolicy.splitCounterPart("0",0,false));
        assertTrue(FormAssistPolicy.splitCounterPart("／ ５０",50,true));
        assertFalse(FormAssistPolicy.splitCounterPart("0/50",50,true));
        assertFalse(FormAssistPolicy.splitCounterPart("150",50,true));
        assertFalse(FormAssistPolicy.splitCounterPart("1",0,false));
        assertTrue(FormAssistPolicy.splitCounterAllowed(1,1,true,true));
        assertFalse(FormAssistPolicy.splitCounterAllowed(1,1,false,true));
        assertFalse(FormAssistPolicy.splitCounterAllowed(2,1,true,true));
        assertFalse(FormAssistPolicy.splitCounterAllowed(1,1,true,false));
    }
    @org.junit.Test public void missingRowAssociationCannotUseGeometryAloneOrConflictingRole(){
        assertTrue(FormAssistPolicy.missingRowAssociationAllowed(2,true,false,-1,1,1,0,0,true,0,0,0));
        assertTrue(FormAssistPolicy.missingRowAssociationAllowed(1,true,true,-1,1,2,0,0,false,1,0,0));
        assertFalse(FormAssistPolicy.missingRowAssociationAllowed(2,true,false,-1,1,0,0,0,false,1,0,0));
        assertFalse(FormAssistPolicy.missingRowAssociationAllowed(2,true,false,-1,2,1,0,0,true,1,0,0));
        assertFalse(FormAssistPolicy.missingRowAssociationAllowed(2,true,false,-1,1,1,0,1,true,1,0,0));
        assertFalse(FormAssistPolicy.missingRowAssociationAllowed(2,true,false,-1,1,1,0,0,true,1,1,0));
        assertFalse(FormAssistPolicy.missingRowAssociationAllowed(2,true,false,-1,1,1,0,0,true,1,0,1));
        assertFalse(FormAssistPolicy.missingRowAssociationAllowed(1,true,false,-1,1,1,0,0,false,1,0,0));
        assertFalse(FormAssistPolicy.missingRowAssociationAllowed(2,true,false,255,1,1,0,0,true,1,0,0));
    }
    @org.junit.Test public void nativeLiveRecoveryIsReadOnlyAndBoundedToRequestedPhase(){
        for(FormAssistPolicy.NativeLiveGate gate:FormAssistPolicy.NativeLiveGate.values())
            assertEquals(gate!=FormAssistPolicy.NativeLiveGate.PASS&&gate!=FormAssistPolicy.NativeLiveGate.AUTHORIZATION,
                FormAssistPolicy.nativeLiveRetryAllowed(gate));
        assertTrue(FormAssistPolicy.nativeSplitRefreshCandidate(true,true));
        assertFalse(FormAssistPolicy.nativeSplitRefreshCandidate(false,true));
        assertFalse(FormAssistPolicy.nativeSplitRefreshCandidate(true,false));
        assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,1,0,0,3));
        assertEquals(FormAssistPolicy.FillAction.WRITE_COPYRIGHT,FormAssistPolicy.fillPlan(7,3,0,0,1));
        assertEquals(FormAssistPolicy.FillAction.VERIFIED,FormAssistPolicy.fillPlan(7,7,0,0,7));
        assertTrue(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,2,1,false,true,true,1,100,1000));
        assertFalse(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,2,1,false,true,true,2,100,1000));
        assertFalse(FormAssistPolicy.formCacheScheduleAllowed(true,false,0,2,1,false,true,true,0,1000,1000));
    }
    @org.junit.Test public void nativeSecondReadRetainsOnlyExactAuthorizedScheduledWait(){
        assertTrue(FormAssistPolicy.nativeRowScheduledHold(true,true,true,true,100,500,1600,26000,300000));
        assertFalse(FormAssistPolicy.nativeRowScheduledHold(false,true,true,true,100,500,1600,26000,300000));
        assertFalse(FormAssistPolicy.nativeRowScheduledHold(true,false,true,true,100,500,1600,26000,300000));
        assertFalse(FormAssistPolicy.nativeRowScheduledHold(true,true,false,true,100,500,1600,26000,300000));
        assertFalse(FormAssistPolicy.nativeRowScheduledHold(true,true,true,false,100,500,1600,26000,300000));
        assertFalse(FormAssistPolicy.nativeRowScheduledHold(true,true,true,true,100,1600,1600,26000,300000));
        assertFalse(FormAssistPolicy.nativeRowScheduledHold(true,true,true,true,100,12000,14000,26000,300000));
        assertFalse(FormAssistPolicy.nativeRowScheduledHold(true,true,true,true,100,500,1600,26000,500));
        assertTrue(FormAssistPolicy.nativeRowFreshPair(true,100,1600));
        assertFalse(FormAssistPolicy.nativeRowFreshPair(false,100,1600));
        assertFalse(FormAssistPolicy.nativeRowFreshPair(true,100,10200));
        assertFalse(FormAssistPolicy.nativeRowAdvanceAllowed(true,false));
        assertTrue(FormAssistPolicy.nativeRowAdvanceAllowed(true,true));
        assertTrue(FormAssistPolicy.nativeRowAdvanceAllowed(false,false));
        // 200138: description requested, title matched; no replay.
        assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,1,0,0,2));
        assertEquals(FormAssistPolicy.FillAction.WRITE_COPYRIGHT,FormAssistPolicy.fillPlan(7,3,0,0,2));
    }
    @Test public void line400RecoveryRequiresExactNativeHostAndTerminalErrorBeforeAnyWrite(){
        assertTrue(FormAssistPolicy.lineBadRequestMarker("400 錯誤請求"));
        assertTrue(FormAssistPolicy.lineBadRequestMarker("400 Bad Request"));
        assertFalse(FormAssistPolicy.lineBadRequestMarker("500 Bad Request"));
        assertFalse(FormAssistPolicy.lineBadRequestMarker("400"));
        assertTrue(FormAssistPolicy.lineBadRequestShape(1,0,0,false,0));
        assertTrue(FormAssistPolicy.lineBadRequestShape(0,1,1,true,0));
        assertFalse(FormAssistPolicy.lineBadRequestShape(0,1,1,false,0));
        assertFalse(FormAssistPolicy.lineBadRequestShape(1,0,0,false,1));
        assertFalse(FormAssistPolicy.lineBadRequestShape(3,0,0,false,0));
        assertTrue(FormAssistPolicy.line400RetryAllowed(true,false,true,0,0,0,0,0,false,false,false,true,true,true,true,false,true,100,1600,300000));
        assertFalse(FormAssistPolicy.line400RetryAllowed(true,false,true,0,0,0,0,0,false,true,false,true,true,true,true,false,true,100,1600,300000));
        assertFalse(FormAssistPolicy.line400RetryAllowed(true,false,true,0,0,0,0,1,false,false,false,true,true,true,true,false,true,100,1600,300000));
        assertFalse(FormAssistPolicy.line400RetryAllowed(true,false,true,0,0,0,0,0,false,false,false,true,false,true,true,false,true,100,1600,300000));
        assertFalse(FormAssistPolicy.line400RetryAllowed(true,false,true,0,0,0,0,0,false,false,false,true,true,true,true,true,true,100,1600,300000));
        assertFalse(FormAssistPolicy.line400RetryAllowed(true,false,true,0,0,0,0,0,false,false,false,true,true,true,true,false,true,100,1600,1600));
        assertFalse(FormAssistPolicy.lineLoginRedirect("cess.line.me"));
        assertTrue(FormAssistPolicy.line400RetrySettling(true,100,200,300000));
        assertFalse(FormAssistPolicy.line400RetrySettling(true,100,5100,300000));
        assertFalse(FormAssistPolicy.line400RetrySettling(false,100,200,300000));
    }
    @Test public void missingChildRecoveryIsBoundedAndScoped(){
        int max=FormAssistPolicy.MAX_FORM_NODES;
        assertTrue(FormAssistPolicy.missingFormTreeRetryAllowed(4,147,max,true,true,0,100,250,300));
        assertTrue(FormAssistPolicy.missingFormTreeRetryAllowed(4,147,max,true,true,1,100,250,300));
        assertFalse(FormAssistPolicy.missingFormTreeRetryAllowed(4,147,max,true,true,2,100,250,300));
        for(int reason:new int[]{0,1,2,5,6,8,12})
            assertFalse(FormAssistPolicy.missingFormTreeRetryAllowed(reason,147,max,true,true,0,100,250,300));
        assertFalse(FormAssistPolicy.missingFormTreeRetryAllowed(4,147,max,false,true,0,100,250,300));
        assertFalse(FormAssistPolicy.missingFormTreeRetryAllowed(4,147,max,true,false,0,100,250,300));
        assertFalse(FormAssistPolicy.missingFormTreeRetryAllowed(4,147,max,true,true,0,250,250,300));
        assertFalse(FormAssistPolicy.missingFormTreeRetryAllowed(4,147,max,true,true,0,250,300,250));
        assertFalse(FormAssistPolicy.missingFormTreeRetryAllowed(4,max,max,true,true,0,100,250,300));
        assertFalse(FormAssistPolicy.missingFormTreeRetryAllowed(4,147,FormAssistPolicy.MAX_NODES,true,true,0,100,250,300));
    }
    @Test public void dispatchedReadbackResumesOnlyOnceAfterSameDocumentForegroundReturn(){
        assertEquals(1500L,FormAssistPolicy.postWriteReadDelay(true));
        assertEquals(0L,FormAssistPolicy.postWriteReadDelay(false));
        for(int flags=0;flags<32;flags++)
            assertEquals(flags==11,FormAssistPolicy.postWriteResumeAllowed((flags&1)!=0,(flags&2)!=0,
                (flags&4)!=0,(flags&8)!=0,(flags&16)!=0,1,100,3000));
        assertFalse(FormAssistPolicy.postWriteResumeAllowed(true,true,false,true,false,0,100,3000));
        assertFalse(FormAssistPolicy.postWriteResumeAllowed(true,true,false,true,false,8,100,3000));
        assertFalse(FormAssistPolicy.postWriteResumeAllowed(true,true,false,true,false,1,1500,3000));
        assertTrue(FormAssistPolicy.postWriteResumeAllowed(true,true,false,true,false,3,1499,3000));
    }
    @Test public void completedIndependentCaptureRestoresNormalRootInEitherDispatchPhase(){
        for(int flags=0;flags<8;flags++)
            assertEquals(flags==7,FormAssistPolicy.nativeCaptureRestoreNeeded((flags&1)!=0,(flags&2)!=0,(flags&4)!=0));
    }
    @Test public void preWriteRootRetryIsScopedReadOnlyAndSingleUse(){
        for(int flags=0;flags<64;flags++)
            assertEquals(flags==41,FormAssistPolicy.preWriteRootRetryAllowed((flags&1)!=0,(flags&2)!=0,0,0,0,
                (flags&8)!=0,(flags&4)!=0,(flags&16)!=0,(flags&32)!=0,100,3000));
        assertTrue(FormAssistPolicy.preWriteRootRetryAllowed(true,false,2,2,0,true,false,false,true,100,3000));
        assertFalse(FormAssistPolicy.preWriteRootRetryAllowed(true,false,0,2,1,true,false,false,true,100,3000));
        assertFalse(FormAssistPolicy.preWriteRootRetryAllowed(true,false,0,1,0,true,false,false,true,100,3000));
        assertFalse(FormAssistPolicy.preWriteRootRetryAllowed(true,false,-1,0,0,true,false,false,true,100,3000));
        assertFalse(FormAssistPolicy.preWriteRootRetryAllowed(true,false,0,0,0,true,false,false,true,1500,3000));
    }
    @Test public void scopedWindowRootRequiresFreshExclusiveForegroundMetadata(){
        for(int flags=0;flags<32;flags++)
            assertEquals(flags==31,FormAssistPolicy.scopedNativeWindowRootAllowed(1,(flags&1)!=0,(flags&2)!=0,
                (flags&4)!=0,(flags&8)!=0,(flags&16)!=0,0,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(2,true,true,true,true,true,0,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(1,true,true,true,true,true,1,0,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(1,true,true,true,true,true,0,1,100,200));
        assertFalse(FormAssistPolicy.scopedNativeWindowRootAllowed(1,true,true,true,true,true,0,0,200,200));
    }
    @Test public void changedNativeRootRequiresFreshExactShellAndExclusiveForeground(){
        for(int flags=0;flags<16;flags++)
            assertEquals(flags==15,FormAssistPolicy.nativeRootReplacementAllowed((flags&1)!=0,(flags&2)!=0,
                (flags&4)!=0,(flags&8)!=0,100,200));
        assertFalse(FormAssistPolicy.nativeRootReplacementAllowed(true,true,true,true,200,200));
        assertFalse(FormAssistPolicy.nativeRootReplacementAllowed(true,true,true,true,-1,200));
    }
    @Test public void liveNativeDocumentMustBeFreshAndKeepExactViewport(){
        for(int flags=0;flags<8;flags++)
            assertEquals(flags==7,FormAssistPolicy.liveNativeDocumentMatch((flags&1)!=0,(flags&2)!=0,(flags&4)!=0));
    }
    @Test public void liveBrowserShellOnlyTrustsSameFreshOriginAndDocument(){
        String https="https://creator.line.me/my/sticker/create",bare="creator.line.me/my/sticker/create";
        assertTrue(FormAssistPolicy.liveNativeShellAllowed(true,1,1,https,https,0,false,false,100,200));
        assertTrue(FormAssistPolicy.liveNativeShellAllowed(true,1,1,bare,bare,1,false,false,100,200));
        assertTrue(FormAssistPolicy.liveNativeShellAllowed(true,1,1,bare,bare,0,true,false,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(true,1,1,bare,bare,0,false,false,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(true,1,1,https,https,2,true,false,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(true,1,1,bare,bare,3,true,false,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(true,1,1,https,bare,1,true,false,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(true,1,1,https,https+"/other",1,true,false,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(true,1,1,"https://evil.example/","https://evil.example/",1,true,false,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(true,1,1,"http://creator.line.me/","http://creator.line.me/",1,true,false,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(false,1,1,https,https,1,true,false,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(true,2,1,https,https,1,true,false,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(true,1,0,https,https,1,true,false,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(true,1,1,https,https,1,true,true,100,200));
        assertFalse(FormAssistPolicy.liveNativeShellAllowed(true,1,1,https,https,1,true,false,200,200));
    }
    @Test public void unavailableRootMayUseAlternateButForeignRootNeverMay(){
        assertTrue(FormAssistPolicy.nativeWindowFirst(false,true));
        assertTrue(FormAssistPolicy.nativeWindowFirst(true,false));
        assertFalse(FormAssistPolicy.nativeWindowFirst(false,false));
        for(int flags=0;flags<8;flags++)assertEquals(flags==1,FormAssistPolicy.nativeRootAlternateAllowed(
            (flags&1)!=0,(flags&2)!=0,(flags&4)!=0,100,200));
        assertFalse(FormAssistPolicy.nativeRootAlternateAllowed(true,false,false,200,200));
        assertFalse(FormAssistPolicy.nativeRootAlternateAllowed(true,false,false,-1,200));
    }
    @Test public void acceptedWriteCanPrimeExactlyOneReadOnlyPairBeforeLiveRootPass(){
        for(int mask:new int[]{1,3,7}){
            assertTrue(FormAssistPolicy.postWriteRootRecoveryAllowed(true,false,true,true,false,true,false,mask,100,3000));
            assertFalse(FormAssistPolicy.postWriteRootRecoveryAllowed(false,false,true,true,false,true,false,mask,100,3000));
            assertFalse(FormAssistPolicy.postWriteRootRecoveryAllowed(true,true,true,true,false,true,false,mask,100,3000));
            assertFalse(FormAssistPolicy.postWriteRootRecoveryAllowed(true,false,false,true,false,true,false,mask,100,3000));
            assertFalse(FormAssistPolicy.postWriteRootRecoveryAllowed(true,false,true,true,true,true,false,mask,100,3000));
            assertFalse(FormAssistPolicy.postWriteRootRecoveryAllowed(true,false,true,true,false,false,false,mask,100,3000));
            assertFalse(FormAssistPolicy.postWriteRootRecoveryAllowed(true,false,true,true,false,true,true,mask,100,3000));
            assertFalse(FormAssistPolicy.postWriteRootRecoveryAllowed(true,false,true,true,false,true,false,mask,1500,3000));
        }
        for(int reads:new int[]{1,2})assertTrue(FormAssistPolicy.preservePostWritePair(true,true,reads,100,200,300));
        assertFalse(FormAssistPolicy.preservePostWritePair(true,true,0,100,200,300));
        assertFalse(FormAssistPolicy.preservePostWritePair(true,false,1,100,200,300));
        assertFalse(FormAssistPolicy.preservePostWritePair(true,true,1,200,200,300));
        assertFalse(FormAssistPolicy.preservePostWritePair(true,true,1,200,300,200));
    }
    @Test public void fourPackContinuationNeverReplaysWriteOrAdvancesWithoutReview(){
        int remaining=15,uncertain=0,observed=0,total=0;
        FormAssistPolicy.FillAction[] writes={FormAssistPolicy.FillAction.WRITE_TITLE,
            FormAssistPolicy.FillAction.WRITE_DESCRIPTION,FormAssistPolicy.FillAction.WRITE_COPYRIGHT};
        for(int pack=0;pack<4;pack++){
            assertEquals(pack,BatchSalePolicy.next(remaining,15,uncertain,observed));
            int requested=0,matching=0;
            for(int i=0;i<3;i++){
                assertEquals(writes[i],FormAssistPolicy.fillPlan(7,matching,0,0,requested));
                requested|=1<<i;
                assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,matching,0,0,requested));
                assertTrue(FormAssistPolicy.postWriteRootRecoveryAllowed(true,false,true,true,false,true,false,requested,100,3000));
                assertTrue(FormAssistPolicy.preservePostWritePair(true,true,1,100,200,3000));
                assertFalse(FormAssistPolicy.postWriteRootRecoveryAllowed(true,false,true,true,true,true,false,requested,100,3000));
                assertFalse(FormAssistPolicy.nativeRowAdvanceAllowed(true,false));
                matching|=1<<i;
                assertTrue(FormAssistPolicy.nativeRowAdvanceAllowed(true,true));
            }
            assertEquals(FormAssistPolicy.FillAction.VERIFIED,FormAssistPolicy.fillPlan(7,matching,0,0,requested));
            total+=FormAssistPolicy.COUNTS[pack];uncertain|=1<<pack;
            assertEquals(-1,BatchSalePolicy.remainingAfterReview(remaining,pack,uncertain,observed,100,200));
            observed|=1<<pack;
            remaining=BatchSalePolicy.remainingAfterReview(remaining,pack,uncertain,observed,100,200);
        }
        assertEquals(88,total);assertEquals(0,remaining);assertEquals(15,observed);
    }
    @org.junit.Test public void defaultWindowFallbackRequiresIndependentSingleDisplayProof(){
        assertTrue(FormAssistPolicy.nativeDefaultWindowFallbackAllowed(true,true,true,true,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowFallbackAllowed(false,true,true,true,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowFallbackAllowed(true,false,true,true,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowFallbackAllowed(true,true,false,true,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowFallbackAllowed(true,true,true,false,100,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowFallbackAllowed(true,true,true,true,200,200));
        assertFalse(FormAssistPolicy.nativeDefaultWindowFallbackAllowed(true,true,true,true,-1,200));
        // A foreign or expired root never permits the ordinary active API fallback.
        assertFalse(FormAssistPolicy.nativeRootAlternateAllowed(true,true,false,100,200));
        assertFalse(FormAssistPolicy.nativeRootAlternateAllowed(false,false,false,100,200));
        assertFalse(FormAssistPolicy.nativeRootAlternateAllowed(true,false,true,100,200));
        assertTrue(FormAssistPolicy.nativeRootAlternateAllowed(true,false,false,100,200));
    }
    @Test public void freshNativeRowReproofRequiresCurrentTargetAndDeadline(){
        assertTrue(FormAssistPolicy.nativeRowReproofAllowed(true,true,true,true,100,200));
        assertFalse(FormAssistPolicy.nativeRowReproofAllowed(false,true,true,true,100,200));
        assertFalse(FormAssistPolicy.nativeRowReproofAllowed(true,false,true,true,100,200));
        assertFalse(FormAssistPolicy.nativeRowReproofAllowed(true,true,false,true,100,200));
        assertFalse(FormAssistPolicy.nativeRowReproofAllowed(true,true,true,false,100,200));
        assertFalse(FormAssistPolicy.nativeRowReproofAllowed(true,true,true,true,200,200));
        assertFalse(FormAssistPolicy.nativeRowReproofAllowed(true,true,true,true,-1,200));
    }
}
