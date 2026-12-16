package de.lowfin.tv;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Local saved accounts, with account-authenticated portraits and a deliberately hidden server address. */
final class ProfilePicker {
    static void show(Activity activity,LowfinApp app,List<Account> accounts,Consumer<Account> select,Runnable add) {
        if(accounts.isEmpty())return;
        int columns=Math.min(3,accounts.size());
        LinearLayout content=Ui.column(activity);content.setPadding(Ui.dp(activity,8),Ui.dp(activity,8),Ui.dp(activity,8),Ui.dp(activity,8));
        GridLayout grid=new GridLayout(activity);grid.setColumnCount(columns);grid.setClipChildren(false);content.addView(grid,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog dialog=LowfinDialog.builder(activity,Ui.dp(activity,columns==1?360:columns==2?440:560)).setTitle(I18n.resource(R.string.account_switch_title)).setView(content).create();
        List<View> tiles=new ArrayList<>();List<ImageView> portraits=new ArrayList<>();int active=0;
        for(int i=0;i<accounts.size();i++) {
            Account account=accounts.get(i);boolean current=app.account!=null&&account.scope().equals(app.account.scope());if(current)active=i;
            LinearLayout tile=Ui.column(activity);tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(Gravity.CENTER);tile.setFocusable(true);tile.setClickable(true);tile.setId(View.generateViewId());tile.setPadding(Ui.dp(activity,8),Ui.dp(activity,12),Ui.dp(activity,8),Ui.dp(activity,8));
            ImageView image=new ImageView(activity);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setImageBitmap(placeholder(account.name,Ui.dp(activity,68)));image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);tile.addView(image,new LinearLayout.LayoutParams(Ui.dp(activity,68),Ui.dp(activity,68)));Ui.space(tile,10);
            TextView name=Ui.text(activity,account.name,14,Color.WHITE);name.setGravity(Gravity.CENTER);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);tile.addView(name,new LinearLayout.LayoutParams(-1,-2));
            TextView status=Ui.text(activity,current?I18n.resource(R.string.account_switch_active):"",11,Ui.MUTED);status.setGravity(Gravity.CENTER);tile.addView(status,new LinearLayout.LayoutParams(-1,-2));
            tile.setContentDescription(account.name+(current?", "+I18n.resource(R.string.account_switch_active):""));tile.setOnClickListener(v->{dialog.dismiss();select.accept(account);});
            Ui.fixedFocus(tile);
            GridLayout.LayoutParams size=new GridLayout.LayoutParams(GridLayout.spec(i/columns),GridLayout.spec(i%columns,1f));size.width=0;size.height=Ui.dp(activity,158);size.setMargins(Ui.dp(activity,5),Ui.dp(activity,5),Ui.dp(activity,5),Ui.dp(activity,5));grid.addView(tile,size);tiles.add(tile);portraits.add(image);
        }
        Ui.space(content,12);LinearLayout actions=Ui.row(activity);actions.setBaselineAligned(false);content.addView(actions,new LinearLayout.LayoutParams(-1,-2));
        Button addAccount=Ui.button(activity,I18n.resource(R.string.account_add),()->{dialog.dismiss();add.run();});
        Button cancel=Ui.button(activity,I18n.text("Abbrechen"),dialog::dismiss);
        for(Button action:new Button[]{addAccount,cancel}){action.setMaxLines(3);action.setGravity(Gravity.CENTER);Ui.fixedFocus(action);LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,-1,1);size.setMargins(Ui.dp(activity,3),0,Ui.dp(activity,3),0);actions.addView(action,size);}
        dialog.setOnDismissListener(d->{for(ImageView image:portraits)image.setTag(null);});dialog.show();
        for(int i=0;i<tiles.size();i++) {
            final int index=i;View tile=tiles.get(i);portraits.get(i).setTag(accounts.get(i).scope());
            tile.setOnKeyListener((v,key,event)->{
                if(key!=KeyEvent.KEYCODE_DPAD_LEFT&&key!=KeyEvent.KEYCODE_DPAD_RIGHT&&key!=KeyEvent.KEYCODE_DPAD_UP&&key!=KeyEvent.KEYCODE_DPAD_DOWN)return false;
                if(event.getAction()==KeyEvent.ACTION_DOWN){int next=index;if(key==KeyEvent.KEYCODE_DPAD_LEFT&&index%columns>0)next--;else if(key==KeyEvent.KEYCODE_DPAD_RIGHT&&index%columns<columns-1&&index+1<tiles.size())next++;else if(key==KeyEvent.KEYCODE_DPAD_UP&&index>=columns)next-=columns;else if(key==KeyEvent.KEYCODE_DPAD_DOWN){if(index+columns<tiles.size())next+=columns;else {addAccount.requestFocus();return true;}}tiles.get(next).requestFocus();}return true;
            });
            loadPortrait(activity,app,dialog,portraits.get(i),accounts.get(i));
        }
        final View initial=tiles.get(active);content.post(()->{if(dialog.isShowing())initial.requestFocus();});
    }
    private static Bitmap placeholder(String name,int size) {
        Bitmap bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(0xff303038);canvas.drawCircle(size/2f,size/2f,size/2f,paint);paint.setColor(Accent.color);paint.setTextSize(size*.43f);paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextAlign(Paint.Align.CENTER);String initial=name.isEmpty()?"?":name.substring(0,name.offsetByCodePoints(0,1)).toUpperCase(Locale.ROOT);canvas.drawText(initial,size/2f,size/2f-(paint.ascent()+paint.descent())/2,paint);return bitmap;
    }
    private static void loadPortrait(Activity activity,LowfinApp app,AlertDialog dialog,ImageView tile,Account account) {
        app.io.execute(()-> {
            Api api=new Api(account,new okhttp3.OkHttpClient.Builder().connectTimeout(3,TimeUnit.SECONDS).readTimeout(4,TimeUnit.SECONDS).callTimeout(5,TimeUnit.SECONDS).build());
            try(okhttp3.Response response=api.http.newCall(api.request(api.url("/Users/"+account.user+"/Images/Primary","width",128,"height",128,"maxWidth",128,"quality",82,"format","jpg")).get().build()).execute()) {
                if(!response.isSuccessful()||response.body()==null)return;
                byte[] bytes;try(java.io.InputStream input=response.body().byteStream();java.io.ByteArrayOutputStream output=new java.io.ByteArrayOutputStream()){byte[] block=new byte[4096];int n;while((n=input.read(block))!=-1){if(output.size()+n>8*1024*1024){android.util.Log.w("LowfinProfiles","Portrait exceeds 8 MB safety limit");return;}output.write(block,0,n);}bytes=output.toByteArray();}
                BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);if(options.outWidth<=0||options.outHeight<=0){android.util.Log.w("LowfinProfiles","Portrait response is not a decodable image");return;}options.inJustDecodeBounds=false;options.inSampleSize=1;while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>256)options.inSampleSize*=2;
                Bitmap source=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);if(source==null){android.util.Log.w("LowfinProfiles","Portrait decode returned no bitmap");return;}int size=Ui.dp(activity,68);Bitmap result=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(result);Path path=new Path();path.addCircle(size/2f,size/2f,size/2f,Path.Direction.CW);canvas.clipPath(path);float scale=Math.max((float)size/source.getWidth(),(float)size/source.getHeight());float width=source.getWidth()*scale,height=source.getHeight()*scale;canvas.drawBitmap(source,null,new RectF((size-width)/2,(size-height)/2,(size+width)/2,(size+height)/2),new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG));
                activity.runOnUiThread(()->{if(dialog.isShowing()){tile.setImageBitmap(result);}});
            }catch(Exception unavailable){android.util.Log.w("LowfinProfiles","Portrait unavailable: "+unavailable.getClass().getSimpleName());}
        });
    }
}
