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
    boolean uncertain(int pack){return uncertain(prefs.getInt("uncertain",0),pack);}
    static boolean uncertain(int mask,int pack){return FormAssistPolicy.validPack(pack)&&(mask&(1<<pack))!=0;}
    static int mark(int mask,int pack){return FormAssistPolicy.validPack(pack)?mask|(1<<pack):mask;}
    static int clear(int mask,int pack){return FormAssistPolicy.validPack(pack)?mask&~(1<<pack):mask;}
    /** Save before dispatch. A killed process must not silently repeat an ambiguous upload. */
    boolean beforeFileRequest(int pack){
        if(!FormAssistPolicy.validPack(pack)||uncertain(pack))return false;
        return prefs.edit().putInt("uncertain",mark(prefs.getInt("uncertain",0),pack)).commit();
    }
    boolean ownerVerifiedNoUpload(int pack){
        return FormAssistPolicy.validPack(pack)&&prefs.edit().putInt("uncertain",clear(prefs.getInt("uncertain",0),pack)).commit();
    }
}
