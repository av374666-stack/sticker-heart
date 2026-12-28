package tw.stickerheart.verification;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Narrow, read-only evidence of the official editor's displayed upload count.
 * A number of stickers shown is never evidence of content identity or review. */
final class UploadReadbackPolicy {
    static final int UNKNOWN=-1, CONFLICT=-2;
    private static final Pattern COUNT=Pattern.compile(
        "^(?:已上傳 ?(0|[1-9][0-9]{0,2}) ?張|(0|[1-9][0-9]{0,2}) stickers uploaded|uploaded (0|[1-9][0-9]{0,2}) stickers)$");
    private UploadReadbackPolicy(){}
    static int explicitCount(String raw){
        Matcher m=COUNT.matcher(FormAssistPolicy.markerText(raw));
        if(!m.matches())return UNKNOWN;
        for(int i=1;i<=3;i++)if(m.group(i)!=null)return Integer.parseInt(m.group(i));
        return UNKNOWN;
    }
    static int nodeCount(String text,String description){
        int a=explicitCount(text),b=explicitCount(description);
        return a>=0&&b>=0&&a!=b?CONFLICT:a>=0?a:b;
    }
    static boolean editorEvidence(int pack,boolean editor,boolean details,int titles,int editing,
            boolean other,int countNodes,int count,boolean conflict){
        return FormAssistPolicy.validPack(pack)&&editor&&!details&&titles==1&&editing==1
            &&!other&&countNodes==1&&!conflict&&count>=0&&count<=FormAssistPolicy.COUNTS[pack];
    }
    /** Positive editor identity before either a count choice or picker launch.
     * Unknown upload progress preserves the existing first-upload route;
     * any explicit nonzero/conflicting progress always forbids dispatch. */
    static boolean dispatchEditorEvidence(int pack,boolean editor,boolean details,int titles,int editing,
            boolean other,boolean existingUploads){
        return FormAssistPolicy.validPack(pack)&&editor&&!details&&titles==1&&editing==1&&!other&&!existingUploads;
    }
    /** Independent fresh editor readback must still authorize the SAME action.
     * A count change needs a positively empty editor and the isolated five-option group. */
    static boolean dispatchControlRecheck(boolean sameDocument,boolean sameTarget,boolean sameBounds,
            boolean sameSelection,boolean sameEmptyEvidence,boolean selected,boolean chooseCount,
            boolean emptyUploads,boolean group,boolean currentWindow,boolean authorized,long now,long deadline){
        return sameDocument&&sameTarget&&sameBounds&&sameSelection&&sameEmptyEvidence
            &&(chooseCount?!selected&&emptyUploads&&group:selected)
            &&currentWindow&&authorized&&now>=0&&now<deadline;
    }
    /** Unknown progress remains compatible with first upload; duplicate,
     * conflicting or nonzero labels never authorize a new upload. */
    static boolean dispatchUploadCountAllowed(int explicitNodes,boolean conflict,int shown){
        return !conflict&&(explicitNodes==0&&shown==UNKNOWN||explicitNodes==1&&shown==0);
    }
    static boolean fullCount(int pack,int count){return FormAssistPolicy.validPack(pack)&&count==FormAssistPolicy.COUNTS[pack];}
}
