package tw.stickerheart.verification;

import android.graphics.Bitmap;
import com.google.mlkit.genai.common.FeatureStatus;
import com.google.mlkit.genai.common.DownloadCallback;
import com.google.mlkit.genai.prompt.Content;
import com.google.mlkit.genai.prompt.Generation;
import com.google.mlkit.genai.prompt.GenerateContentRequest;
import com.google.mlkit.genai.prompt.GenerateContentResponse;
import com.google.mlkit.genai.prompt.ImagePart;
import com.google.mlkit.genai.prompt.TextPart;
import com.google.mlkit.genai.prompt.java.GenerativeModelFutures;
import java.util.concurrent.*;

/** Actual Android AICore / Gemini Nano inference. No remote API, fabricated output or automatic download. */
final class CreativeAiNano {
    enum State { READY, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }
    static final class NotReady extends Exception {
        final State state;
        NotReady(State state){super("model not ready");this.state=state;}
    }
    private CreativeAiNano(){}
    private static GenerativeModelFutures model(){return GenerativeModelFutures.from(Generation.INSTANCE.getClient());}
    static State classify(int status){
        switch(status){
            case FeatureStatus.AVAILABLE:return State.READY;
            case FeatureStatus.DOWNLOADABLE:return State.DOWNLOADABLE;
            case FeatureStatus.DOWNLOADING:return State.DOWNLOADING;
            default:return State.UNAVAILABLE;
        }
    }
    private static <T> T await(Future<T> future,int seconds) throws Exception {
        try{return future.get(seconds,TimeUnit.SECONDS);}
        catch(TimeoutException|InterruptedException e){future.cancel(true);throw e;}
    }
    static String generate(String brief,Bitmap image) throws Exception {
        return CreativeAiCaptionPolicy.verify(raw(CreativeAiCaptionPolicy.prompt(brief,image!=null),image,512));
    }
    static java.util.List<CreativeAiDrawingPlan.Shape> draw(String brief,Bitmap image)throws Exception{
        return CreativeAiDrawingPlan.parse(raw(CreativeAiDrawingPlan.prompt(brief,image!=null),image,1024));
    }
    static java.util.List<CreativeAiDrawingPlan.Shape> drawMulti(String brief,Bitmap board,int count)throws Exception{
        requireMultiBoard(board,count);
        return CreativeAiDrawingPlan.parse(raw(CreativeAiDrawingPlan.multiPrompt(brief,count),board,1024));
    }
    static String generateMulti(String brief,Bitmap board,int count)throws Exception{
        requireMultiBoard(board,count);
        return CreativeAiCaptionPolicy.verify(raw(CreativeAiCaptionPolicy.multiPrompt(brief,count),board,512));
    }
    static java.util.List<java.util.List<CreativeAiDrawingPlan.Shape>> drawSeries(String brief,String captions,Bitmap reference,int boardCount)throws Exception{
        if(boardCount!=0)requireMultiBoard(reference,boardCount);
        else if(reference!=null&&(reference.isRecycled()||reference.getWidth()<1||reference.getHeight()<1||
            reference.getWidth()>768||reference.getHeight()>768))throw new IllegalArgumentException("series reference");
        return CreativeAiSeries.parse(raw(CreativeAiSeries.prompt(brief,captions,reference!=null,boardCount),reference,3072));
    }
    static void requireMultiBoard(Bitmap board,int count){
        if(count<CreativeAiReferenceBoard.MIN||count>CreativeAiReferenceBoard.MAX||board==null||board.isRecycled()||board.getWidth()!=2*CreativeAiReferenceBoard.TILE||
            board.getHeight()!=((count+1)/2)*CreativeAiReferenceBoard.TILE)throw new IllegalArgumentException("reference board");
    }
    static CreativeAiImageEdit edit(String brief,Bitmap image)throws Exception{
        if(image==null||image.isRecycled())throw new IllegalArgumentException("edit image");
        return CreativeAiImageEdit.parse(raw(CreativeAiImageEdit.prompt(brief),image,160));
    }
    static CreativeMotionPlan motion(String brief)throws Exception{return motion(brief,null);}
    static CreativeMotionPlan motion(String brief,Bitmap reference)throws Exception{
        if(reference!=null&&(reference.isRecycled()||reference.getWidth()<1||reference.getHeight()<1||
            reference.getWidth()>370||reference.getHeight()>320))throw new IllegalArgumentException("motion reference");
        return CreativeMotionPlan.parse(raw(CreativeMotionPlan.prompt(brief,reference!=null),reference,160));
    }
    private static String raw(String prompt,Bitmap image,int tokens)throws Exception{
        GenerativeModelFutures nano=model();
        State state=classify(await(nano.checkStatus(),20));
        if(state!=State.READY)throw new NotReady(state);
        GenerateContentRequest.Builder request=image==null
            ?new GenerateContentRequest.Builder(new TextPart(prompt))
            :new GenerateContentRequest.Builder(new Content.Builder().addPart(new ImagePart(image)).addPart(new TextPart(prompt)).build());
        request.setCandidateCount(1);
        request.setMaxOutputTokens(tokens);
        request.setTemperature(0.6f);
        GenerateContentResponse response=await(nano.generateContent(request.build()),90);
        if(response==null||response.getCandidates().size()!=1)throw new IllegalArgumentException("model response");
        return response.getCandidates().get(0).getText();
    }
    static State downloadWithConsent() throws Exception {
        GenerativeModelFutures nano=model();
        State state=classify(await(nano.checkStatus(),20));
        if(state!=State.DOWNLOADABLE)return state;
        await(nano.download(new DownloadCallback(){}),120);
        return classify(await(nano.checkStatus(),20));
    }
}


