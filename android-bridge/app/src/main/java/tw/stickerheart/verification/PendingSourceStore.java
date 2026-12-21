package tw.stickerheart.verification;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.net.Uri;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** A private, versioned list of four source references; no sticker bytes or LINE credentials.
 * Each re-use still requires device authentication, full ZIP validation, and the same SHA-256.
 * The OS owns the read grant. No tree access, write grant, or cross-package private-data access. */
final class PendingSourceStore {
    static final String PREFS="pending_sources_v1";
    static final String KEY="sources";
    static final class Ref {
        final Uri uri;
        final String sha256;
        Ref(Uri uri,String sha256){
            if(uri==null || !"content".equals(uri.getScheme()) || uri.getAuthority()==null ||
                    uri.getAuthority().isEmpty() || sha256==null || !sha256.matches("[a-f0-9]{64}"))
                throw new IllegalArgumentException("Invalid source reference");
            this.uri=uri;this.sha256=sha256;
        }
    }
    private final ContentResolver resolver;
    private final SharedPreferences prefs;
    PendingSourceStore(Context context){
        resolver=context.getContentResolver();
        prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
    }
    private Set<Uri> grants(){
        Set<Uri> result=new HashSet<>();
        try{for(UriPermission p:resolver.getPersistedUriPermissions())if(p.isReadPermission())result.add(p.getUri());}
        catch(RuntimeException unavailable){return new HashSet<>();}
        return result;
    }
    private List<Ref> recorded(){
        ArrayList<Ref> refs=new ArrayList<>();
        try{
            JSONArray records=new JSONArray(prefs.getString(KEY,"[]"));
            if(records.length()!=4)return refs;
            Set<Uri> unique=new HashSet<>();
            Set<String> digests=new HashSet<>();
            for(int i=0;i<4;i++){
                JSONObject r=records.getJSONObject(i);
                Ref ref=new Ref(Uri.parse(r.getString("uri")),r.getString("sha256"));
                if(!unique.add(ref.uri)||!digests.add(ref.sha256))return new ArrayList<>();
                refs.add(ref);
            }
        }catch(Exception invalid){return new ArrayList<>();}
        return refs;
    }
    boolean hasRecord(){return prefs.contains(KEY);}
    int rememberedCount(){return recorded().size();}
    List<Ref> ready(){
        List<Ref> refs=recorded();
        Set<Uri> granted=grants();
        for(Ref ref:refs)if(!granted.contains(ref.uri))return new ArrayList<>();
        return refs;
    }
    private void release(Uri uri){
        try{resolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
        catch(SecurityException ignored){}
    }
    /** Retain only explicit validated selection, atomically replacing the old remembered batch.
     * If any provider refuses persistent permission, use the one-time handoff, not a fake saved batch. */
    boolean remember(List<Ref> refs){
        if(refs.size()!=4)return false;
        List<Ref> old=recorded();
        Set<Uri> before=grants(), next=new HashSet<>();
        Set<String> digests=new HashSet<>();
        ArrayList<Uri> newlyHeld=new ArrayList<>();
        boolean committed=false;
        try{
            JSONArray json=new JSONArray();
            for(Ref ref:refs){
                if(!next.add(ref.uri)||!digests.add(ref.sha256))return false;
                if(!before.contains(ref.uri)){
                    resolver.takePersistableUriPermission(ref.uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    newlyHeld.add(ref.uri);
                }
                JSONObject value=new JSONObject();
                value.put("uri",ref.uri.toString());
                value.put("sha256",ref.sha256);
                json.put(value);
            }
            if(!grants().containsAll(next))return false;
            committed=prefs.edit().putString(KEY,json.toString()).commit();
            if(committed)for(Ref r:old)if(!next.contains(r.uri))release(r.uri);
            return committed;
        }catch(Exception refused){return false;}
        finally{if(!committed)for(Uri uri:newlyHeld)release(uri);}
    }
    void forget(){
        List<Ref> refs=recorded();
        if(prefs.edit().remove(KEY).commit())for(Ref ref:refs)release(ref.uri);
    }
}
