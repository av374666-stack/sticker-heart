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
    int uncertainMask(){return prefs.getInt("uncertain",0)&15;}
    int observedMask(){return prefs.getInt("observed_review",0)&15;}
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
        return prefs.edit().putInt("uncertain",mark(prefs.getInt("uncertain",0),pack)).commit();
    }
    boolean ownerVerifiedNoUpload(int pack){
        return FormAssistPolicy.validPack(pack)&&!observed(pack)&&prefs.edit().putInt("uncertain",clear(prefs.getInt("uncertain",0),pack)).commit();
    }
}
