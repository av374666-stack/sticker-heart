package tw.stickerheart.verification;

import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import java.io.File;
import java.io.FileNotFoundException;

/** Read-only SAF handoff. Only explicitly approved copies enter this separate directory. */
public final class ApprovedZipProvider extends DocumentsProvider {
    static final String ROOT = "approved";
    static final long TTL_MS = ApprovedHandoff.TTL_MS;
    static File directory(Context context) { return new File(context.getCacheDir(), "approved-line-zips"); }
    static boolean active(File file,long now){return ApprovedHandoff.active(file,now);}
    private static ApprovedHandoff handoff(Context context){return new ApprovedHandoff(directory(context));}
    static File[] activeFiles(Context context,long now){return handoff(context).activeFiles(now);}
    private static void revoke(Context context,File[] files){
        for(File file:files)try{
            context.revokeUriPermission(android.provider.DocumentsContract.buildDocumentUri(
                context.getPackageName()+".approved",file.getName()),
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }catch(SecurityException ignored){}
    }
    static void purgeExpired(Context context){handoff(context).purge(System.currentTimeMillis());}
    /** Only the owner-confirmed, fully validated batch can replace the prior
     * generation. No partial files are exported, and failed copy retains it. */
    static boolean publish(Context context,java.util.List<File> files,java.util.List<String> labels,
            java.util.List<String> hashes){
        ApprovedHandoff h=handoff(context);
        long now=System.currentTimeMillis();File[] retired=h.activeFiles(now);
        if(!h.publish(files,labels,hashes,now))return false;
        revoke(context,retired);
        return true;
    }
    static void clear(Context context){
        synchronized(ApprovedHandoff.LOCK){
            ApprovedHandoff h=handoff(context);
            File[] retired=h.activeFiles(System.currentTimeMillis());
            h.clear();revoke(context,retired);
        }
    }
    static void refresh(Context context) {
        context.getContentResolver().notifyChange(android.provider.DocumentsContract.buildChildDocumentsUri(
                context.getPackageName()+".approved",ROOT),null);
        context.getContentResolver().notifyChange(android.provider.DocumentsContract.buildRootsUri(
                context.getPackageName()+".approved"),null);
    }
    private static final String[] DOC = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};
    private static final String[] ROOTS = {Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE,
            Root.COLUMN_FLAGS, Root.COLUMN_MIME_TYPES};
    @Override public boolean onCreate() { return true; }
    @Override public Cursor queryRoots(String[] projection) {
        purgeExpired(getContext());
        MatrixCursor c = new MatrixCursor(projection == null ? ROOTS : projection);
        c.newRow().add(Root.COLUMN_ROOT_ID,ROOT).add(Root.COLUMN_DOCUMENT_ID,ROOT)
                .add(Root.COLUMN_TITLE,FormAssistPolicy.root(getContext().getPackageName())).add(Root.COLUMN_FLAGS,Root.FLAG_LOCAL_ONLY)
                .add(Root.COLUMN_MIME_TYPES,"application/zip");
        return c;
    }
    private File resolve(String id)throws FileNotFoundException{
        return handoff(getContext()).resolve(id,System.currentTimeMillis());
    }
    private void row(MatrixCursor c, String id, File f) {
        c.newRow().add(Document.COLUMN_DOCUMENT_ID,id)
                .add(Document.COLUMN_DISPLAY_NAME,f == null ? "已核准私密 ZIP" : id.substring(33))
                .add(Document.COLUMN_MIME_TYPE,f == null ? Document.MIME_TYPE_DIR : "application/zip")
                .add(Document.COLUMN_FLAGS,0).add(Document.COLUMN_SIZE,f == null ? null : f.length())
                .add(Document.COLUMN_LAST_MODIFIED,f == null ? null : f.lastModified());
    }
    @Override public Cursor queryDocument(String id,String[] projection) throws FileNotFoundException {
        synchronized(ApprovedHandoff.LOCK){
            MatrixCursor c = new MatrixCursor(projection == null ? DOC : projection);
            row(c,id,ROOT.equals(id) ? null : resolve(id)); return c;
        }
    }
    @Override public Cursor queryChildDocuments(String parent,String[] projection,String sort) throws FileNotFoundException {
        if (!ROOT.equals(parent)) throw new FileNotFoundException();
        MatrixCursor c = new MatrixCursor(projection == null ? DOC : projection);
        synchronized(ApprovedHandoff.LOCK){
            for(File file:activeFiles(getContext(),System.currentTimeMillis()))row(c,file.getName(),file);
        }
        c.setNotificationUri(getContext().getContentResolver(),
                android.provider.DocumentsContract.buildChildDocumentsUri(getContext().getPackageName()+".approved",ROOT));
        return c;
    }
    @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read only");
        synchronized(ApprovedHandoff.LOCK){
            return ParcelFileDescriptor.open(resolve(id),ParcelFileDescriptor.MODE_READ_ONLY);
        }
    }
}
