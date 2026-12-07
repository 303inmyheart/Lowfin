package de.lowfin.tv;

import android.app.*;
import android.view.*;
import android.widget.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
public class PlaybackSpeedSettingsTest {
    @Test public void playbackPageUsesLocalizedRemoteSliderAndSavesOnlyAfterConfirmation() {
        LowfinApp app=(LowfinApp)RuntimeEnvironment.getApplication();I18n.init(app);
        String oldLanguage=I18n.language();app.settings.edit().remove("playbackSpeedPercent").commit();
        try(org.robolectric.android.controller.ActivityController<Activity> activity=Robolectric.buildActivity(Activity.class).setup()) {
            for(String language:new String[]{"en","de"}) {
                I18n.select(language);app.settings.edit().remove("playbackSpeedPercent").commit();
                SettingsColumn content=new SettingsColumn(activity.get());activity.get().setContentView(content);AtomicInteger reloads=new AtomicInteger();
                new Options(activity.get(),app,content,reloads::incrementAndGet,true).playback();
                Button setting=null;
                for(int i=0;i<content.getChildCount();i++)if(content.getChildAt(i) instanceof Button&&((Button)content.getChildAt(i)).getText().toString().startsWith(I18n.resource(R.string.playback_speed)+":")){setting=(Button)content.getChildAt(i);break;}
                assertNotNull(setting);assertTrue(setting.getText().toString().contains(language.equals("de")?"1,00×":"1.00×"));
                assertEquals(Ui.dp(activity.get(),4),((LinearLayout.LayoutParams)setting.getLayoutParams()).topMargin);
                setting.performClick();AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();RangeChoice.Slider slider=find(dialog.getWindow().getDecorView());
                assertNotNull(slider);assertEquals(10,slider.getMin());assertEquals(40,slider.getMax());assertTrue(slider.hasFocus());
                slider.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,new KeyEvent(1000,1000,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT,0));
                slider.onKeyUp(KeyEvent.KEYCODE_DPAD_RIGHT,new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_RIGHT));
                assertEquals(21,slider.getProgress());assertTrue(slider.getContentDescription().toString().endsWith(language.equals("de")?"1,05×":"1.05×"));assertFalse(app.settings.contains("playbackSpeedPercent"));
                slider.setProgress(30);dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(150,PlaybackOptions.speedPercent(app.settings));assertEquals(1,reloads.get());
                setting.performClick();dialog=ShadowAlertDialog.getLatestAlertDialog();find(dialog.getWindow().getDecorView()).setProgress(10);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(150,PlaybackOptions.speedPercent(app.settings));assertEquals(1,reloads.get());
            }
        }finally {I18n.select(oldLanguage);app.settings.edit().remove("playbackSpeedPercent").commit();}
    }
    private RangeChoice.Slider find(View view) {
        if(view instanceof RangeChoice.Slider)return (RangeChoice.Slider)view;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){RangeChoice.Slider result=find(((ViewGroup)view).getChildAt(i));if(result!=null)return result;}
        return null;
    }
}
