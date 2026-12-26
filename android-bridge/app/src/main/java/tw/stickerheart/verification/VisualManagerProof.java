package tw.stickerheart.verification;

import java.net.URI;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/** Pure, fail-closed evidence for opening ONLY the initial unsaved New page.
 * OCR text is transient; only fixed counts and the unique label bounds leave this classifier. */
final class VisualManagerProof {
    private VisualManagerProof(){}
    enum AddressGate { ALLOWED, ORIGIN_ONLY, OTHER_PATH, QUERY, FRAGMENT, UNTRUSTED }
    static AddressGate addressGate(String address){
        if(!FormAssistPolicy.official(address,true))return AddressGate.UNTRUSTED;
        try {
            URI uri=URI.create(address.contains("://")?address:"https://"+address);
            String p=uri.getRawPath(),q=uri.getRawQuery();
            if(uri.getRawFragment()!=null)return AddressGate.FRAGMENT;
            if(p==null||p.isEmpty()||p.equals("/"))return AddressGate.ORIGIN_ONLY;
            if(!(p.equals("/my")||p.equals("/my/")||p.matches("/my/[A-Za-z0-9_-]+/sticker/?")))
                return AddressGate.OTHER_PATH;
            // Only the unfiltered first page. The independent two-frame
            // proof must still find the exact two known cards and page 1.
            if(q!=null&&!q.isEmpty()&&!q.equals("status=all")&&!q.equals("page=1")
                &&!q.equals("status=all&page=1")&&!q.equals("page=1&status=all"))return AddressGate.QUERY;
            return AddressGate.ALLOWED;
        }catch(RuntimeException e){return AddressGate.UNTRUSTED;}
    }
    static boolean managerAddress(String address){return addressGate(address)==AddressGate.ALLOWED;}
    /** Only called for the verified, unique unfocused native Chrome URL bar.
     * Chrome may display just its exact origin and expose the full committed
     * HTTPS value in the native accessibility description. Neither a focused
     * omnibox nor a truncated/foreign/nonmatching host may authorize this read.
     * Keep the address local and exact, without recording any account path. */
    static String nativeBarAddress(String text,String description){
        String original=FormAssistPolicy.originAddress(text,description);
        if(("creator.line.me".equals(text)||"https://creator.line.me".equals(text))
            &&description!=null&&description.startsWith("https://creator.line.me/")
            &&managerAddress(description))return description;
        return original;
    }
    static boolean eligible(boolean smart,boolean verifyOnly,int pack,int navigation,int stage,int written,
            boolean checkpoint,boolean approved,boolean batchNeedsManager,long now,long expiry){
        return smart&&!verifyOnly&&pack==0&&navigation==0&&stage==0&&written==0&&!checkpoint
            &&approved&&!batchNeedsManager&&now>=0&&now<expiry;
    }
    // A fresh pair is allowed once only when the original, undispatched
    // visual proof lost foreground identity. A failed recognition cannot retry.
    static boolean retryInterrupted(boolean stillEligible,boolean sameScope,int attempts,long now,long expiry){
        return stillEligible&&sameScope&&attempts==1&&now>=0&&now<expiry;
    }
    static final class Line {
        final String text;
        final int l,t,r,b;
        Line(String text,int l,int t,int r,int b){this.text=text;this.l=l;this.t=t;this.r=r;this.b=b;}
        boolean inside(int w,int h){return l>=0&&t>=0&&r>l&&b>t&&r<=w&&b<=h;}
        int x(){return (l+r)/2;} int y(){return (t+b)/2;}
    }
    static final class Evidence {
        final int headings,old,adds,previews,pages,footers,conflicts;
        final int l,t,r,b;
        final boolean valid;
        Evidence(int headings,int old,int adds,int previews,int pages,int footers,int conflicts,Line add,boolean valid){
            this.headings=headings;this.old=old;this.adds=adds;this.previews=previews;this.pages=pages;
            this.footers=footers;this.conflicts=conflicts;this.valid=valid;
            l=add==null?0:add.l;t=add==null?0:add.t;r=add==null?0:add.r;b=add==null?0:add.b;
        }
    }
    private static String normalized(String text){
        return Normalizer.normalize(text==null?"":text,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replaceAll("\\s+"," ").trim()
            // Explicit traditional/simplified/standard glyph equivalents only.
            // Never accept a substring or edit-distance guess for an action.
            .replace('项','項').replace('増','增').replace('预','預').replace('览','覽')
            .replace('军','軍').replace('贴','貼').replace('图','圖').replace('传','傳')
            .replace('码','碼').replace('选','選').replace('择','擇').replace('类','類')
            .replace('详','詳').replace('细','細').replace('页','頁').replace('录','錄')
            .replace('编','編').replace('辑','輯').replace('语','語').replace('权','權');
    }
    private static String compact(String text){return normalized(text).replace(" ","");}
    private static boolean label(String s,String a,String b){
        String n=normalized(s);
        if(FormAssistPolicy.actionLabel(n,a,b))return true;
        // OCR can space individual Han glyphs. Only a complete canonical
        // Chinese label (or its single allowed New plus prefix) matches.
        String compact=n.replace(" ","");
        return compact.equals(a)||(a.equals("新增")&&compact.equals("+新增"));
    }
    static boolean suspiciousNewDuplicate(String s){
        // Only a specifically observed duplicated final glyph can request a
        // separate tightly cropped model pass; it is NEVER an action label.
        String compact=normalized(s).replace(" ","");
        return compact.equals("新增增")||compact.equals("+新增增");
    }
    static boolean refinementGeometry(int width,int height){
        return height>=10&&height<=240&&width>=height&&width*10<=height*29;
    }
    static boolean trafficTitle(String s){
        return FormAssistPolicy.knownTraffic(normalized(s).replaceAll("\\s*-\\s*"," - "));
    }
    static boolean managerHeading(String s){return label(s,"項目管理","Manage Items");}
    static boolean newLabel(String s){return label(s,"新增","New");}
    static boolean actionToken(String s){
        return label(s,"新增","New")||label(s,"預覽","Preview")||label(s,"項目管理","Manage Items")||"1".equals(normalized(s));
    }
    static Evidence classify(List<Line> lines,int w,int h){
        int headings=0,traffic=0,military=0,adds=0,previews=0,pages=0,footers=0,conflicts=0;
        Line add=null,heading=null,oldA=null,oldB=null,previewA=null,previewB=null,page=null,footer=null;
        if(lines==null||lines.size()>800||w<320||h<300)return new Evidence(0,0,0,0,0,0,1,null,false);
        for(Line line:lines){
            if(line==null||!line.inside(w,h)){conflicts++;continue;}
            String s=normalized(line.text),c=compact(s);
            if(s.isEmpty())continue;
            if(suspiciousNewDuplicate(s))conflicts++;
            for(int i=0;i<FormAssistPolicy.TITLES.length;i++)
                if(c.contains(compact(FormAssistPolicy.TITLES[i]))||c.contains(compact(FormAssistPolicy.SERIES[i])))conflicts++;
            if((FormAssistPolicy.detailMarker(s)!=0||FormAssistPolicy.detailMarker(c)!=0)||label(s,"選擇商品類型","Select item type")
                ||c.contains("密碼")||c.contains("password")||c.contains("登入")||c.contains("登錄")||c.contains("signin")||c.contains("login"))conflicts++;
            if(label(s,"新增","New")){adds++;add=line;}
            // A sidebar item is NOT the main heading. Actual positions are derived
            // from the recognized labels, never a hardcoded coordinate for a tap.
            if(label(s,"項目管理","Manage Items")&&line.x()>w/4){headings++;heading=line;}
            String title=s.replaceFirst("\\s+nt\\s*\\$\\s*\\d+\\s*[~～]?\\s*$","");
            if(trafficTitle(title)){traffic++;oldA=line;}
            if(FormAssistPolicy.knownMilitary(title)){military++;oldB=line;}
            if(label(s,"預覽","Preview")){previews++;if(previewA==null)previewA=line;else previewB=line;}
            if(s.equals("1")&&line.x()>w/4){pages++;page=line;}
            if(s.equals("line store")){footers++;footer=line;}
            // Other numbered pagination buttons are incompatible with a complete two-card list.
            if(s.matches("[2-9][0-9]*")&&line.x()>w/3&&line.x()<w*9/10)conflicts++;
        }
        boolean valid=conflicts==0&&adds==1&&headings==1&&traffic==1&&military==1&&previews==2&&pages==1&&footers==1
            &&add.x()<heading.l&&add.y()<h/3&&heading.y()<h/3&&add.r<=w/3
            &&oldA.x()>heading.l&&oldB.x()>heading.l&&oldA.y()>heading.b&&oldB.y()>heading.b
            &&previewA.y()>Math.min(oldA.b,oldB.b)&&previewB.y()>Math.min(oldA.b,oldB.b)
            &&page.y()>Math.max(previewA.b,previewB.b)&&footer.y()>page.b
            &&Math.abs(oldA.y()-oldB.y())<h/10
            &&Math.abs(previewA.x()-previewB.x())>w/5
            &&Math.abs(oldA.x()-oldB.x())>w/5;
        return new Evidence(headings,traffic+military,adds,previews,pages,footers,conflicts,add,valid);
    }
    static boolean stable(Evidence first,Evidence second,long firstAt,long secondAt,long now,long expiry){
        return first!=null&&second!=null&&first.valid&&second.valid&&firstAt>=0&&secondAt-firstAt>=500
            &&secondAt-firstAt<=16000&&now>=secondAt&&now-secondAt<=6000&&now<expiry
            &&Math.abs(first.l-second.l)<=4&&Math.abs(first.t-second.t)<=4
            &&Math.abs(first.r-second.r)<=4&&Math.abs(first.b-second.b)<=4;
    }
}