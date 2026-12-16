package de.lowfin.tv;
import android.app.Activity;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
public class UpdaterSleepTest {
    @Test public void retryCountdownDisablesCheckAndReenablesAfterTheDeadlineWithoutAnHttpRequest(){
        LowfinApp app=(LowfinApp)RuntimeEnvironment.getApplication();I18n.init(app);
        app.updater.prefs.edit().putLong("rateLimitUntil",System.currentTimeMillis()+3600000).commit();
        try(org.robolectric.android.controller.ActivityController<Activity> activity=Robolectric.buildActivity(Activity.class).setup()){
            LinearLayout body=Ui.column(activity.get());activity.get().setContentView(body);UpdateSettings settings=new UpdateSettings(activity.get(),app,body);
            try{Button check=(Button)find(body,I18n.resource(R.string.updates_check));assertNotNull(check);assertFalse(check.isEnabled());assertTrue(hasCountdown(body));
                app.updater.prefs.edit().putLong("rateLimitUntil",System.currentTimeMillis()-1).commit();Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));assertTrue(check.isEnabled());assertFalse(hasCountdown(body));assertFalse(app.updater.busy());
            }finally{settings.pause();app.updater.prefs.edit().remove("rateLimitUntil").commit();}
        }
    }
    private static View find(View view,String text){if(view instanceof TextView&&text.contentEquals(((TextView)view).getText()))return view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=find(group.getChildAt(i),text);if(found!=null)return found;}}return null;}
    private static boolean hasCountdown(View view){if(view instanceof TextView&&view.getVisibility()==View.VISIBLE&&((TextView)view).getText().toString().matches(".*\\d\\d:\\d\\d:\\d\\d.*"))return true;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(hasCountdown(group.getChildAt(i)))return true;}return false;}
}
