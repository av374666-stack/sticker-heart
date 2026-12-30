package tw.stickerheart.verification;

import android.content.Context;
import android.content.SharedPreferences;

/** Private local checkpoint; deliberately does NOT store consent, URLs, user IDs or official receipts. */
final class SaleCheckpoint {
    private final SharedPreferences prefs;
    SaleCheckpoint(Context context){prefs=context.getSharedPreferences("sale_checkpoint",Context.MODE_PRIVATE);}
    int selected(){int value=prefs.getInt("selected",-1);return FormAssistPolicy.validPack(value)?value:-1;}
    boolean select(int pack){
        return FormAssistPolicy.validPack(pack)&&prefs.edit().putInt("selected",pack).commit();
    }
    // An owner statement is a durable stop/recheck marker, NOT an official
    // receipt or proof that files are present. It must not set observed flags.
    int ownerExistingMask(){return prefs.getInt("owner_existing_drafts",0)&15;}
    boolean ownerExisting(int pack){return uncertain(ownerExistingMask(),pack);}
    boolean ownerReportedExisting(int requested){
        if(requested<=0||(requested&~15)!=0)return false;
        return prefs.edit().putInt("owner_existing_drafts",ownerExistingMask()|requested).commit();
    }
    // Separate, historical Editing screen evidence. Never means files uploaded or reviewed.
    int observedEditingMask(){return prefs.getInt("observed_editing_card",0)&ownerExistingMask()&~observedMask()&15;}
    boolean observedEditing(int pack){return uncertain(observedEditingMask(),pack);}
    boolean observeEditingCard(int pack){
        if(!ownerExisting(pack)||observed(pack))return false;
        return observedEditing(pack)||prefs.edit().putInt("observed_editing_card",
            mark(prefs.getInt("observed_editing_card",0),pack)).commit();
    }
    int uncertainMask(){return (prefs.getInt("uncertain",0)|ownerExistingMask())&15;}
    int observedMask(){return prefs.getInt("observed_review",0)&15;}
    // Historical full-count screen evidence is not a receipt, and never
    // clears uncertainty or makes a pack eligible for another upload.
    int uploadedScreenMask(){return prefs.getInt("observed_upload_screen",0)&uncertainMask()&~observedMask()&15;}
    boolean uploadedScreen(int pack){return uncertain(uploadedScreenMask(),pack);}
    boolean observeFullUploadScreen(int pack){
        if(!uncertain(pack)||observed(pack))return false;
        return prefs.edit().putInt("observed_upload_screen",mark(prefs.getInt("observed_upload_screen",0),pack)).commit();
    }
    boolean uncertain(int pack){return uncertain(uncertainMask(),pack);}
    boolean observed(int pack){return uncertain(observedMask(),pack);}
    int reviewTargets(){return reviewTargets(15,uncertainMask(),observedMask());}
    // Restrict a fresh read-only queue to explicitly requested, still unresolved packs.
    static int reviewTargets(int requested,int uncertain,int observed){return requested&uncertain&~observed&15;}
    static int firstTarget(int mask){for(int i=0;i<4;i++)if((mask&(1<<i))!=0)return i;return -1;}
    int next(int approvedMask){return next(selected(),approvedMask,uncertainMask(),observedMask());}
    static int next(int selected,int approved,int uncertain,int observed){
        int eligible=approved&~(uncertain|observed)&15;
        if(FormAssistPolicy.validPack(selected)&&(eligible&(1<<selected))!=0)return selected;
        for(int i=0;i<4;i++)if((eligible&(1<<i))!=0)return i;
        return -1;
    }
    boolean observeReview(int pack){
        if(!FormAssistPolicy.validPack(pack))return false;
        return prefs.edit().putInt("observed_review",mark(observedMask(),pack)).commit();
    }
    static boolean uncertain(int mask,int pack){return FormAssistPolicy.validPack(pack)&&(mask&(1<<pack))!=0;}
    static int mark(int mask,int pack){return FormAssistPolicy.validPack(pack)?mask|(1<<pack):mask;}
    static int clear(int mask,int pack){return FormAssistPolicy.validPack(pack)?mask&~(1<<pack):mask;}
    /** Save before dispatch. A killed process must not silently repeat an ambiguous upload. */
    boolean beforeFileRequest(int pack){
        if(!FormAssistPolicy.validPack(pack)||uncertain(pack)||observed(pack))return false;
        return prefs.edit().putInt("uncertain",mark(prefs.getInt("uncertain",0),pack))
            .putInt("observed_upload_screen",clear(prefs.getInt("observed_upload_screen",0),pack)).commit();
    }
    boolean ownerVerifiedNoUpload(int pack){
        return FormAssistPolicy.validPack(pack)&&!observed(pack)&&!ownerExisting(pack)&&prefs.edit().putInt("uncertain",clear(prefs.getInt("uncertain",0),pack))
            .putInt("observed_upload_screen",clear(prefs.getInt("observed_upload_screen",0),pack)).commit();
    }
}
