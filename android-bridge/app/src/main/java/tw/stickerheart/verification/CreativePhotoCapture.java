package tw.stickerheart.verification;

import android.content.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.provider.MediaStore;
import androidx.core.content.FileProvider;
import java.io.*;
import java.util.UUID;

/** One private full-size camera output. The exact returned bytes are imported, not a thumbnail. */
final class CreativePhotoCapture {
    static final String DIRECTORY="creative-camera-v1";
    private static final Object LOCK=new Object();
    private final File directory;
    CreativePhotoCapture(File directory){this.directory=directory;}
    private void ensure()throws IOException{
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("camera storage unavailable");
    }
    private File exact(String name)throws IOException{
        if(name==null||!name.matches("shot-[0-9a-f]{32}\\.jpg"))throw new IOException("invalid camera name");
        File file=new File(directory,name);
        if(!file.getCanonicalFile().equals(new File(directory.getCanonicalFile(),name))||!file.isFile())throw new IOException("camera output unavailable");
        return file;
    }
    String pending()throws IOException{
        synchronized(LOCK){
            ensure();String[] names=directory.list();if(names==null)throw new IOException("camera staging unavailable");
            String found=null;
            for(String name:names){exact(name);if(found!=null)throw new IOException("more than one pending photo");found=name;}
            return found;
        }
    }
    String create()throws IOException{
        synchronized(LOCK){
            if(pending()!=null)throw new IOException("pending photo must be preserved");
            String name="shot-"+UUID.randomUUID().toString().replace("-","")+".jpg";
            if(!new File(directory,name).createNewFile())throw new IOException("cannot create camera output");
            return name;
        }
    }
    Uri uri(Context context,String name)throws IOException{
        synchronized(LOCK){return FileProvider.getUriForFile(context,context.getPackageName()+".creativecamera",exact(name));}
    }
    Intent intent(Context context,String name)throws IOException{
        Uri output=uri(context,name);
        Intent intent=new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT,output)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("Private photo output",output));
        return intent;
    }
    void revoke(Context context,String name)throws IOException{
        context.revokeUriPermission(uri(context,name),Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
    long size(String name)throws IOException{synchronized(LOCK){return exact(name).length();}}
    Bitmap preview(String name)throws IOException{
        synchronized(LOCK){File file=exact(name);if(file.length()==0||file.length()>CreativeAssetStore.IMAGE_LIMIT)throw new IOException("camera output size");
            try(FileInputStream in=new FileInputStream(file)){return LocalCreativeOcr.decode(in);}}
    }
    CreativeAssetStore.Asset save(CreativeAssetStore store,String name)throws IOException{
        synchronized(LOCK){
            File output=exact(name);CreativeAssetStore.Asset asset;
            try(FileInputStream in=new FileInputStream(output)){asset=store.importOriginal(CreativeAssetStore.Kind.IMAGE,in,CreativeMedia::validateImage);}
            // An undeleted staged original can be retried safely via SHA-256 deduplication.
            output.delete();return asset;
        }
    }
    void discard(String name)throws IOException{
        synchronized(LOCK){if(!exact(name).delete())throw new IOException("cannot discard photo");}
    }
}
