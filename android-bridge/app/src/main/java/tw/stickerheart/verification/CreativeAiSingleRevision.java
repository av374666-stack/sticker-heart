package tw.stickerheart.verification;

import java.io.*;
import java.util.*;

/** A reviewed single-card AI illustration changes one source in a NEW private draft. */
final class CreativeAiSingleRevision {
    static final int MAX_NOTE=1000;
    private CreativeAiSingleRevision(){}
    static boolean same(CreativeStaticDraftCodec.Snapshot a,CreativeStaticDraftCodec.Snapshot b){
        return a!=null&&b!=null&&a.id.equals(b.id)&&a.text.equals(b.text)&&a.source.equals(b.source)&&a.overrides.equals(b.overrides)&&a.updated==b.updated;
    }
    static String prompt(String caption,String note){
        if(caption==null||caption.trim().isEmpty()||caption.codePointCount(0,caption.length())>24||
            note==null||note.length()>MAX_NOTE)throw new IllegalArgumentException("revision brief");
        return "為這一句貼圖文案創作全新透明原創插畫，保留文案不畫文字、避免複製既有角色和商標。\n文案："+caption+"\n本張修改構想：\n"+note;
    }
    static CreativeStaticDraftCodec.Snapshot adopt(CreativeAssetStore assets,CreativeStaticDraftStore drafts,
        CreativeAiProvenance origin,CreativeStaticDraftCodec.Snapshot base,String id,int index,byte[] png,long now)throws IOException{
        if(base==null||id==null||id.equals(base.id)||!same(base,drafts.read(base.id)))throw new IOException("revision base changed");
        drafts.requireNew(id);
        List<String> labels=CreativeStaticPack.captions(base.text);
        if(index<0||index>=labels.size())throw new IOException("revision slot");
        List<String> before=CreativeStaticPackPlan.resolve(labels,base.source,base.overrides);
        CreativeAiCombinedDraft.validatePng(png);
        String name="image-"+CreativeStaticPack.digest(new ByteArrayInputStream(png))+".asset";
        if(before.contains(name))throw new IOException("revision reused existing illustration");
        Map<String,String> next=new HashMap<>(base.overrides);next.put(labels.get(index),name);
        List<String> after=CreativeStaticPackPlan.resolve(labels,base.source,next);
        for(int i=0;i<before.size();i++)if(i!=index&&!before.get(i).equals(after.get(i)))throw new IOException("unrelated source changed");
        long total=0;int count=0;boolean present=false;
        for(CreativeAssetStore.Asset asset:assets.list()){
            count++;total+=asset.size;
            if(name.equals(asset.name())){try(FileInputStream verified=assets.openVerified(asset)){}present=true;}
        }
        if(!present&&(count>=CreativeAssetStore.COUNT_LIMIT||total+png.length>CreativeAssetStore.TOTAL_LIMIT))throw new IOException("revision storage capacity");
        origin.markDraft(id);origin.markAsset(name);
        CreativeAssetStore.Asset image=assets.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(png),CreativeMedia::validateImage);
        if(!name.equals(image.name())||!same(base,drafts.read(base.id)))throw new IOException("revision identity changed");
        CreativeStaticDraftCodec.Snapshot revision=new CreativeStaticDraftCodec.Snapshot(id,base.text,base.source,next,now);
        drafts.saveNew(revision);return drafts.read(id);
    }
}
