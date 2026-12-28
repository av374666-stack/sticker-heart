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
    /** Counts only, bounded original consent; no eligibility/receipt mutation. */
    static final class Tracker {
        private int pack=-1,window=-1;
        private String address;
        private long since;
        void reset(){pack=-1;window=-1;address=null;since=0;}
        boolean observe(int p,int w,String url,int count,long now,long expires){
            if(!FormAssistPolicy.validPack(p)||w<0||url==null||url.isEmpty()
                    ||count!=FormAssistPolicy.COUNTS[p]||now<0||now>=expires){reset();return false;}
            if(pack!=p||window!=w||!url.equals(address)||now<since||now-since>12000){
                pack=p;window=w;address=url;since=now;return false;
            }
            return now-since>=1000;
        }
    }
}
