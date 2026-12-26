package tw.stickerheart.verification;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import java.util.Locale;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Actual on-device model execution against a synthetic bitmap, not LINE or a screen capture. */
@RunWith(AndroidJUnit4.class)
public final class VisualRecognitionDeviceTest {
    @Test public void bundledChineseAndLatinModelWorksWithoutNetworkPermission() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals(PackageManager.PERMISSION_DENIED,context.checkSelfPermission("android.permission.INTERNET"));
        assertEquals(PackageManager.PERMISSION_DENIED,context.checkSelfPermission("android.permission.ACCESS_NETWORK_STATE"));
        Bitmap bitmap=Bitmap.createBitmap(1400,500,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);canvas.drawColor(Color.WHITE);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(Color.BLACK);p.setTextSize(80);
        p.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));p.setTextLocale(Locale.TAIWAN);
        for(String glyph:new String[]{"項","目","管","理","新","增"})
            assertTrue("Synthetic CJK fixture missing glyph "+glyph,p.hasGlyph(glyph));
        canvas.drawText("項目管理",60,115,p);canvas.drawText("新增",60,255,p);
        p.setTextLocale(Locale.ENGLISH);p.setTextSize(68);
        canvas.drawText("Sticker Heart - Traffic Life",60,405,p);
        TextRecognizer recognizer=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        try{
            Text result=Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap,0)),45,TimeUnit.SECONDS);
            boolean heading=false,add=false,traffic=false;
            Rect suspect=null;int suspects=0;
            for(Text.TextBlock block:result.getTextBlocks())for(Text.Line line:block.getLines()){
                heading|=VisualManagerProof.managerHeading(line.getText());
                add|=VisualManagerProof.newLabel(line.getText());
                traffic|=VisualManagerProof.trafficTitle(line.getText());
                if(VisualManagerProof.suspiciousNewDuplicate(line.getText())){suspects++;suspect=line.getBoundingBox();}
            }
            // This diagnostic contains only the above synthetic fixture, not
            // a real page, user data, screenshot, or credentials.
            String actual="Synthetic OCR: "+result.getText();
            assertTrue("Missing exact manager heading: "+actual,heading);
            if(!add&&suspects==1&&suspect!=null)
                add=Tasks.await(VisualOcrRefinement.confirmNew(bitmap,suspect),45,TimeUnit.SECONDS);
            assertTrue("Missing exact New label after bounded crop: "+actual+" box="+suspect,add);
            assertTrue("Missing exact traffic title: "+actual,traffic);
        }finally{recognizer.close();bitmap.recycle();}
    }
    @Test public void directManagerIntentTargetsFixedOfficialHttpsInChrome(){
        android.content.Intent intent=MainActivity.directManagerIntent();
        assertEquals(android.content.Intent.ACTION_VIEW,intent.getAction());
        assertEquals("com.android.chrome",intent.getPackage());
        assertEquals("https://creator.line.me/my/",intent.getDataString());
        assertTrue(intent.hasCategory(android.content.Intent.CATEGORY_BROWSABLE));
        assertTrue(intent.getBooleanExtra(android.provider.Browser.EXTRA_CREATE_NEW_TAB,false));
        assertTrue(VisualManagerProof.managerAddress(intent.getDataString()));
        assertNull(intent.getData().getQuery());
        assertNull(intent.getData().getFragment());
        assertEquals(1,intent.getExtras().size());
    }
}