package tw.stickerheart.verification;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import java.io.*;
import java.util.*;
import java.util.regex.*;

/** Separate, read-only, short-lived SAF handoff for a user-created animated APNG pack.
 * Never publishes into the four original approved LINE ZIPs or their source vault. */
public final class CreativeAnimatedDraftZipProvider extends DocumentsProvider {
    static final String ROOT="creative-animated-draft",ROOT_TITLE="貼圖傳心－動態貼圖 ZIP";
    private static final Pattern ID=Pattern.compile("[0-9a-f]{32}-(8|16|24)-([0-9a-f]{64})\\.zip");
    private static final String[] DOC={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_FLAGS,Document.COLUMN_SIZE,Document.COLUMN_LAST_MODIFIED};
    private static final String[] ROOTS={Root.COLUMN_ROOT_ID,Root.COLUMN_DOCUMENT_ID,Root.COLUMN_TITLE,Root.COLUMN_FLAGS,Root.COLUMN_MIME_TYPES};
    static String authority(Context c){return c.getPackageName()+".animatedapproved";}
    static File directory(Context c){return new File(c.getCacheDir(),"creative-animated-line-approved-v1");}
    private static ApprovedHandoff handoff(Context c){return new ApprovedHandoff(directory(c));}
    static File[] activeFiles(Context c,long now){
        ArrayList<File> files=new ArrayList<>();for(File f:handoff(c).activeFiles(now))if(ID.matcher(f.getName()).matches())files.add(f);
        return files.toArray(new File[0]);
    }
    private static void revoke(Context c,File[] files){
        for(File f:files)try{c.revokeUriPermission(DocumentsContract.buildDocumentUri(authority(c),f.getName()),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ignored){}
    }
    private static void refresh(Context c){
        c.getContentResolver().notifyChange(DocumentsContract.buildChildDocumentsUri(authority(c),ROOT),null);
        c.getContentResolver().notifyChange(DocumentsContract.buildRootsUri(authority(c)),null);
    }
    static boolean publish(Context c,File pack,int count){
        try{
            // The original verified preview must keep its digest-derived name AND pass
            // strict APNG/ZIP verification. The copy transaction checks this exact digest.
            CreativeAnimatedPack.verify(pack,count);String digest=CreativeStaticPack.digest(pack);
            if(!pack.getName().equals("animated-"+digest+".zip"))return false;
            ApprovedHandoff h=handoff(c);long now=System.currentTimeMillis();File[] retired=activeFiles(c,now);
            if(!h.publish(Collections.singletonList(pack),Collections.singletonList(count+"-"+digest),Collections.singletonList(digest),now))return false;
            revoke(c,retired);try{refresh(c);}catch(RuntimeException ignored){}return true;
        }catch(IOException|RuntimeException e){return false;}
    }
    static void clear(Context c){
        synchronized(ApprovedHandoff.LOCK){File[] retired=activeFiles(c,System.currentTimeMillis());handoff(c).clear();revoke(c,retired);}
        try{refresh(c);}catch(RuntimeException ignored){}
    }
    @Override public boolean onCreate(){return true;}
    @Override public Cursor queryRoots(String[] projection){
        Context c=getContext();handoff(c).purge(System.currentTimeMillis());MatrixCursor rows=new MatrixCursor(projection==null?ROOTS:projection);
        if(activeFiles(c,System.currentTimeMillis()).length!=0)rows.newRow().add(Root.COLUMN_ROOT_ID,ROOT).add(Root.COLUMN_DOCUMENT_ID,ROOT)
            .add(Root.COLUMN_TITLE,ROOT_TITLE).add(Root.COLUMN_FLAGS,Root.FLAG_LOCAL_ONLY).add(Root.COLUMN_MIME_TYPES,"application/zip");
        return rows;
    }
    private File resolve(String id)throws FileNotFoundException{
        if(id==null||!ID.matcher(id).matches())throw new FileNotFoundException("unapproved draft");
        return handoff(getContext()).resolve(id,System.currentTimeMillis());
    }
    private void row(MatrixCursor c,String id,File file){
        String name="動態貼圖 ZIP";
        if(file!=null){Matcher m=ID.matcher(id);if(!m.matches())throw new IllegalArgumentException("invalid id");name="StickerHeart-animated-"+m.group(1)+"-draft.zip";}
        c.newRow().add(Document.COLUMN_DOCUMENT_ID,id).add(Document.COLUMN_DISPLAY_NAME,name).add(Document.COLUMN_MIME_TYPE,file==null?Document.MIME_TYPE_DIR:"application/zip")
            .add(Document.COLUMN_FLAGS,0).add(Document.COLUMN_SIZE,file==null?null:file.length()).add(Document.COLUMN_LAST_MODIFIED,file==null?null:file.lastModified());
    }
    @Override public Cursor queryDocument(String id,String[] projection)throws FileNotFoundException{
        synchronized(ApprovedHandoff.LOCK){MatrixCursor c=new MatrixCursor(projection==null?DOC:projection);row(c,id,ROOT.equals(id)?null:resolve(id));return c;}
    }
    @Override public Cursor queryChildDocuments(String parent,String[] projection,String sort)throws FileNotFoundException{
        if(!ROOT.equals(parent))throw new FileNotFoundException("invalid root");
        MatrixCursor c=new MatrixCursor(projection==null?DOC:projection);
        synchronized(ApprovedHandoff.LOCK){for(File f:activeFiles(getContext(),System.currentTimeMillis()))row(c,f.getName(),f);}
        c.setNotificationUri(getContext().getContentResolver(),DocumentsContract.buildChildDocumentsUri(authority(getContext()),ROOT));return c;
    }
    @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal cancel)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException("read only");
        synchronized(ApprovedHandoff.LOCK){
            File file=resolve(id);Matcher m=ID.matcher(id);
            if(!m.matches())throw new FileNotFoundException("invalid id");
            try{
                if(cancel!=null)cancel.throwIfCanceled();
                if(file.length()<=0||file.length()>=60000000L||!m.group(2).equals(CreativeStaticPack.digest(file)))throw new IOException("digest mismatch");
                // Reject a handoff that expired during validation.
                if(!file.equals(resolve(id)))throw new IOException("handoff changed");
                return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
            }catch(IOException e){FileNotFoundException fail=new FileNotFoundException("draft unavailable or modified");fail.initCause(e);throw fail;}
        }
    }
}
