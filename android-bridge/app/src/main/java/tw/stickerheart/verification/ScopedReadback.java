package tw.stickerheart.verification;

import java.util.Objects;

/** Bounded independent observations scoped to actual node identity, not just URL/window.
 * Copies are identity evidence only; their content never authorizes any action. */
final class ScopedReadback<T> {
    // Own single-method interfaces keep Android API 23 support without library desugaring.
    interface Copy<T>{T apply(T value);}
    interface Release<T>{void accept(T value);}
    private final Copy<T> copy;
    private final Release<T> release;
    private int pack=-1,window=-1;
    private String address;
    private T document,evidence;
    private long since;
    ScopedReadback(Copy<T> copy,Release<T> release){this.copy=copy;this.release=release;}
    void reset(){
        if(document!=null)release.accept(document);
        if(evidence!=null)release.accept(evidence);
        document=null;evidence=null;pack=-1;window=-1;address=null;since=0;
    }
    boolean observe(int p,int w,String url,T doc,T item,boolean valid,long now,long expires){
        if(!valid||!FormAssistPolicy.validPack(p)||w<0||url==null||url.isEmpty()
                ||doc==null||item==null||now<0||now>=expires){reset();return false;}
        if(pack!=p||window!=w||!url.equals(address)||!Objects.equals(document,doc)
                ||!Objects.equals(evidence,item)||now<since||now-since>12000){
            reset();
            document=copy.apply(doc);evidence=copy.apply(item);
            pack=p;window=w;address=url;since=now;return false;
        }
        return now-since>=1000;
    }
}
