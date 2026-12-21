package tw.stickerheart.verification;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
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
        Bitmap bitmap=Bitmap.createBitmap(1000,300,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);canvas.drawColor(Color.WHITE);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(Color.BLACK);p.setTextSize(54);
        canvas.drawText("項目管理",40,75,p);canvas.drawText("新增",40,155,p);
        canvas.drawText("Sticker Heart - Traffic Life",40,235,p);
        TextRecognizer recognizer=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        try{
            Text result=Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap,0)),45,TimeUnit.SECONDS);
            String actual=result.getText().replaceAll("\\s+","");
            assertTrue(actual.contains("項目管理"));assertTrue(actual.contains("新增"));
            assertTrue(actual.contains("StickerHeart-TrafficLife"));
        }finally{recognizer.close();bitmap.recycle();}
    }
}