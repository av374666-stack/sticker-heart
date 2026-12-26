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
    static final long TTL_MS = 15 * 60 * 1000L;
    static File directory(Context context) { return new File(context.getCacheDir(), "approved-line-zips"); }
    static boolean active(File file, long now) {
        long age = now - file.lastModified();
        return file.isFile() && file.getName().matches("[a-f0-9]{32}-[A-Za-z0-9_-]{1,70}\\.zip")
                && age >= 0 && age < TTL_MS;
    }
    static void purgeExpired(Context context) {
        File[] files=directory(context).listFiles();
        if(files!=null) for(File file:files) if(file.isFile() && !active(file,System.currentTimeMillis())) file.delete();
    }
    static void clear(Context context) {
        File[] files = directory(context).listFiles();
        if (files != null) for (File file : files) {
            if (file.isFile()) {
                context.revokeUriPermission(android.provider.DocumentsContract.buildDocumentUri(
                        context.getPackageName()+".approved",file.getName()),
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                file.delete();
            }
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
    private File resolve(String id) throws FileNotFoundException {
        if (id == null || !id.matches("[a-f0-9]{32}-[A-Za-z0-9_-]{1,70}\\.zip")) throw new FileNotFoundException();
        File f = new File(directory(getContext()), id);
        if (!active(f,System.currentTimeMillis())) throw new FileNotFoundException();
        return f;
    }
    private void row(MatrixCursor c, String id, File f) {
        c.newRow().add(Document.COLUMN_DOCUMENT_ID,id)
                .add(Document.COLUMN_DISPLAY_NAME,f == null ? "已核准私密 ZIP" : id.substring(33))
                .add(Document.COLUMN_MIME_TYPE,f == null ? Document.MIME_TYPE_DIR : "application/zip")
                .add(Document.COLUMN_FLAGS,0).add(Document.COLUMN_SIZE,f == null ? null : f.length())
                .add(Document.COLUMN_LAST_MODIFIED,f == null ? null : f.lastModified());
    }
    @Override public Cursor queryDocument(String id,String[] projection) throws FileNotFoundException {
        MatrixCursor c = new MatrixCursor(projection == null ? DOC : projection);
        row(c,id,ROOT.equals(id) ? null : resolve(id)); return c;
    }
    @Override public Cursor queryChildDocuments(String parent,String[] projection,String sort) throws FileNotFoundException {
        if (!ROOT.equals(parent)) throw new FileNotFoundException();
        MatrixCursor c = new MatrixCursor(projection == null ? DOC : projection);
        File[] files = directory(getContext()).listFiles();
        if (files != null) for (File file : files) {
            if (active(file,System.currentTimeMillis())) row(c,file.getName(),file);
        }
        c.setNotificationUri(getContext().getContentResolver(),
                android.provider.DocumentsContract.buildChildDocumentsUri(getContext().getPackageName()+".approved",ROOT));
        return c;
    }
    @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read only");
        return ParcelFileDescriptor.open(resolve(id),ParcelFileDescriptor.MODE_READ_ONLY);
    }
}
