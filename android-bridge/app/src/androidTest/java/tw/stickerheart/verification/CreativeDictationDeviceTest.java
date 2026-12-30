package tw.stickerheart.verification;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.speech.SpeechRecognizer;
import android.view.*;
import android.widget.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class CreativeDictationDeviceTest {
    private Context context(){return InstrumentationRegistry.getInstrumentation().getTargetContext();}
    private static <T extends View> T find(View v,Class<T> type,String text){
        if(type.isInstance(v)&&v instanceof TextView&&text.contentEquals(((TextView)v).getText()))return type.cast(v);
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){T x=find(g.getChildAt(i),type,text);if(x!=null)return x;}}return null;
    }
    @Test public void installedOnlyTaiwanModelAndExactTextPolicy(){
        assertTrue(CreativeDictationPolicy.installedTaiwanModel(Arrays.asList("en-US","zh-Hant-TW"),Collections.emptyList()));
        assertTrue(CreativeDictationPolicy.installedTaiwanModel(Collections.singletonList("zh-TW"),Collections.emptyList()));
        assertFalse(CreativeDictationPolicy.installedTaiwanModel(Arrays.asList("zh-CN","zh-Hans-TW","zh-HK"),Collections.emptyList()));
        assertFalse(CreativeDictationPolicy.installedTaiwanModel(Collections.singletonList("zh-TW"),Collections.singletonList("zh-TW")));
        assertFalse(CreativeDictationPolicy.installedTaiwanModel(Collections.emptyList(),Collections.emptyList()));
        assertEquals("既有文字\n新聽寫文字",CreativeDictationPolicy.appendPrimary("既有文字",Arrays.asList("新聽寫文字","不應採用")));
        try{CreativeDictationPolicy.appendPrimary("既有文字",Arrays.asList(" ","其他"));fail("empty primary");}catch(IllegalArgumentException expected){}
        try{CreativeDictationPolicy.appendPrimary(new String(new char[12000]).replace('\0','字'),Collections.singletonList("新"));fail("silent truncation");}catch(IllegalArgumentException expected){}
    }
    @Test public void nativeEntryPreservesExistingAndDoesNotOpenMicAutomatically(){
        Context ctx=context();
        assertEquals(PackageManager.PERMISSION_DENIED,ctx.checkSelfPermission("android.permission.INTERNET"));
        assertEquals(PackageManager.PERMISSION_DENIED,ctx.checkSelfPermission("android.permission.RECORD_AUDIO"));
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Activity screen=inst.startActivitySync(new Intent(ctx,CreativeDictationActivity.class)
            .putExtra(CreativeDictationActivity.INITIAL_TEXT,"既有辨識文字").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            inst.runOnMainSync(()->{
                View root=screen.findViewById(android.R.id.content);
                Button start=find(root,Button.class,"開始本機聽寫"),stop=find(root,Button.class,"停止聽寫"),use=find(root,Button.class,"確認加入辨識文字");
                assertNotNull(start);assertNotNull(stop);assertNotNull(use);
                assertFalse("No microphone starts when screen opens",stop.isEnabled());
                assertNotNull(find(root,EditText.class,"既有辨識文字"));assertTrue(use.isEnabled());
                boolean available=false;if(Build.VERSION.SDK_INT>=33)try{available=SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx);}catch(RuntimeException ignored){}
                if(!available)assertFalse("No local service must fail closed",start.isEnabled());
            });
        }finally{inst.runOnMainSync(screen::finish);}
    }
}
