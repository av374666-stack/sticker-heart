package tw.stickerheart.verification;
import java.util.*;

/** Eight numbered, data-only geometric drawing plans; no preset substitutions. */
final class CreativeAiSeries {
    static final int COUNT=8,MAX_SHAPES=6,MAX_RESULT=12000;
    private CreativeAiSeries(){}
    static String prompt(String brief,String captions,boolean visual,int boardCount){
        String text=CreativeAiCaptionPolicy.verify(captions);
        if(boardCount!=0&&(!visual||boardCount<2||boardCount>4))throw new IllegalArgumentException("series board count");
        String base=boardCount==0?CreativeAiDrawingPlan.prompt(brief,visual):CreativeAiDrawingPlan.multiPrompt(brief,boardCount);
        return base.replace("只輸出4至20行圖形資料，不要任何標題、說明、JSON或程式。","按下方分組格式輸出圖形資料，不要說明、JSON或程式。")+"\n本次不是單圖，而是8張不同的系列插畫；主題和配色連貫，但每張要有不同姿態、表情或構圖。"
            +"按文案次序輸出恰好8組；每組先單獨一行 @1 至 @8，再輸出4至6行以上格式的圖形資料。"
            +"所有圖形均須原創、透明背景，不畫文字、編號或分隔框。不得重複圖像。每組不同的文案如下：\n"+text;
    }
    static List<List<CreativeAiDrawingPlan.Shape>> parse(String raw){
        if(raw==null||raw.length()>MAX_RESULT)throw new IllegalArgumentException("series result");
        List<List<CreativeAiDrawingPlan.Shape>> result=new ArrayList<>();
        String[] lines=raw.replace("\r\n","\n").replace('\r','\n').trim().split("\n",-1);
        int cursor=0;
        for(int i=1;i<=COUNT;i++){
            if(cursor>=lines.length||!lines[cursor++].trim().equals("@"+i))throw new IllegalArgumentException("series index");
            StringBuilder group=new StringBuilder();int n=0;
            while(cursor<lines.length&&!lines[cursor].trim().startsWith("@")){
                if(++n>MAX_SHAPES)throw new IllegalArgumentException("series shape count");
                if(n>1)group.append('\n');group.append(lines[cursor++]);
            }
            result.add(CreativeAiDrawingPlan.parse(group.toString()));
        }
        if(cursor!=lines.length)throw new IllegalArgumentException("series trailing");
        return Collections.unmodifiableList(result);
    }
}
