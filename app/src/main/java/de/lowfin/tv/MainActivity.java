package de.lowfin.tv;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import androidx.recyclerview.widget.*;
import org.json.*;
import java.util.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class MainActivity extends Activity {
    private LowfinApp app;
    private RemotePlayback serverMessages;
    private ServerNotice serverNotice;
    private Api messageApi;
    private IdleScreensaver screensaver;
    private FrameLayout root;
    private LinearLayout body,drawer,heading;
    private TextView headingTitle;
    private PageControls pageControls;
    private FrameLayout contentStage;
    private View drawerShade,drawerReturnFocus,lastContentFocus;
    private Button menuButton;
    private boolean drawerOpen,drawerRightKey;
    private TextView status;
    private RecyclerView grid;
    private final Deque<Screen> history=new ArrayDeque<>();
    private Screen screen;
    private int generation;
    private Runnable homeReload,homeLatestReload;
    private boolean startupPending=true;
    private StartupOverlay startupOverlay;
    private UpdateSettings updateSettings;
    private SettingsGrid settingsGrid;
    private LiveGuide liveGuide;
    private LinearLayout sidebar;
    private final List<JSONObject> views=new ArrayList<>();
    private boolean viewsLoading;
    private volatile int viewsRequest;
    private long viewsChecked;
    private boolean liveAvailable,liveChecking;private Api liveApi;private long liveChecked;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView cacheStatusView;
    private TextView cacheInventoryView;
    private Button preloadButton;
    private Button stopPreloadButton;
    private boolean cacheInfoLoading;
    private Runnable detailStateRefresh,detailReload;
    private boolean detailNeedsReload;
    private final Runnable statusTick=new Runnable() { public void run() { updateStatus();handler.postDelayed(this,2000); } };
    private void updateStatus() {
        if(importActive)startServerMessages();
        if(root!=null) root.setKeepScreenOn(app.settings.getBoolean("keepAwakeDuringPrecache",false)&&(app.syncing||app.cacheChanges!=null&&app.cacheChanges.artworkActive()));
        if(detailStateRefresh!=null) detailStateRefresh.run();
        if(status!=null&&status.isShown()) setStatusText(status,app.syncing?(screen!=null&&screen.kind.equals("settings")?app.syncStatus:app.syncSummary):screen!=null&&screen.kind.equals("settings")?app.syncStatus:app.account==null?"":app.account.name+"  ·  HD");
        if(cacheStatusView!=null&&cacheStatusView.isShown()) { setStatusText(cacheStatusView,app.syncStatus); updatePreloadButton(); }
    }
    private static void setStatusText(TextView view,String value) { if(!android.text.TextUtils.equals(view.getText(),value)) view.setText(value); }
    private static final int PAGE=60,KEY_FILE_REQUEST=1201,KEY_STORAGE_REQUEST=1202,EPISODE_PLAYER_REQUEST=1203;
    private boolean importActive,importBusy;
    private Runnable libraryContinueReload;
    private boolean deferredHome,televisionPlayerPaused;
    private String lastImportNotice="",pendingKeyDocument;
    private TextView importStatus;
    private final Runnable importTick=new Runnable() { public void run() { if(!importActive) return; if((app.companion==null||!app.companion.serverProviders())&&app.keyImport.needsCheck()) checkKeyFile(false,null); handler.postDelayed(this,5000); } };

    private static final class Screen {
        final String kind,title,type,parent; JSONObject item;
        int page,detailScroll,pageSize; int jumpIndex=-1; String castFocus="",gridFocusId=""; int gridFocusIndex=-1,gridFocusOffset; Parcelable scroll; Ui.SettingsPosition settingsPosition; HomeAdapter.State homeState; LiveGuide.State guideState;
        Screen(String kind,String title,String type,String parent,JSONObject item) { this.kind=kind; this.title=title; this.type=type; this.parent=parent; this.item=item; }
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state); app=(LowfinApp)getApplication();screensaver=new IdleScreensaver(this,app); Ui.immersive(this);
        if(app.account==null) login(""); else {
            if(TvPlaybackLink.parse(getIntent(),app.account)!=null) {
                deferredHome=true; screen=new Screen("home",I18n.text("Deine Bibliothek"),null,null,null); generation++; shell(screen.title); handleHomeLink(getIntent()); return;
            }
            show(new Screen("home",I18n.text("Deine Bibliothek"),null,null,null),false); checkSession();
            loadViews();
            String last=app.settings.getString("lastChannel","");
            if(AppUpdater.OPEN.equals(getIntent().getAction()))openUpdates();
            else if(hasHomeLink(getIntent())) handleHomeLink(getIntent());
            else if(savedNone(state)&&app.settings.getBoolean("liveOnLaunch",false)&&!last.isEmpty()) play(Json.obj("Id",last,"Type","TvChannel","Name","Live TV"),0);
        }
    }
    private boolean savedNone(Bundle state) { return state==null; }
    private void startServerMessages() {
        if(deferredHome||app.playing) {stopServerMessages();return;}
        if(app.api==messageApi)return;
        stopServerMessages();if(app.api==null)return;
        messageApi=app.api;serverNotice=new ServerNotice(this,handler);
        serverMessages=new RemotePlayback(messageApi,handler,new RemotePlayback.Actions() {
            @Override public void command(String command,long positionMs) {}
            @Override public void message(String header,String text,long timeoutMs) {if(importActive&&serverNotice!=null)serverNotice.show(header,text,timeoutMs);}
        },false);serverMessages.start();
    }
    private void stopServerMessages() {
        if(serverMessages!=null) {serverMessages.close();serverMessages=null;}
        if(serverNotice!=null) {serverNotice.close();serverNotice=null;}
        messageApi=null;
    }
    @Override protected void onResume() { super.onResume();app.updater.check(false,null);startServerMessages();if(liveGuide!=null)liveGuide.resume();if(updateSettings!=null)updateSettings.resume();if(screensaver!=null) screensaver.resume(); if(detailNeedsReload) { detailNeedsReload=false;if(detailReload!=null) detailReload.run(); } if(deferredHome&&televisionPlayerPaused) { deferredHome=false; televisionPlayerPaused=false; show(new Screen("home",I18n.text("Deine Bibliothek"),null,null,null),false); loadViews(); checkSession(); } app.cacheListener=response->handler.post(()-> { if(!importActive||screen==null||grid==null||response.has("cacheScope")&&(app.account==null||!app.account.scope().equals(response.optString("cacheScope"))))return;if(grid.getAdapter() instanceof HomeAdapter)((HomeAdapter)grid.getAdapter()).metadata(response);else if(grid.getAdapter() instanceof MediaAdapter&&Json.array(response,"removed").length()>0){Set<String> removed=new HashSet<>();JSONArray ids=Json.array(response,"removed");for(int i=0;i<ids.length();i++)removed.add(ids.optString(i));MediaAdapter adapter=(MediaAdapter)grid.getAdapter();List<JSONObject> kept=new ArrayList<>(adapter.items);if(kept.removeIf(item->removed.contains(item.optString("Id"))))adapter.set(kept);} }); if(app.cacheChanges!=null) app.cacheChanges.resume(); checkLiveTv();if(app.api!=null&&!deferredHome&&!viewsLoading&&(viewsChecked==0||SystemClock.elapsedRealtime()-viewsChecked>=60000))loadViews(); Ui.immersive(this); importActive=true; handler.removeCallbacks(importTick); handler.post(importTick); handler.post(statusTick); if(homeReload!=null&&screen!=null&&screen.kind.equals("home")) homeReload.run();if(libraryContinueReload!=null&&screen!=null&&screen.kind.equals("seriesResume"))libraryContinueReload.run();offerPrecache(); }
    @Override protected void onPause() { stopServerMessages();if(liveGuide!=null)liveGuide.pause();if(updateSettings!=null)updateSettings.pause();if(screensaver!=null) screensaver.pause(); if(detailReload!=null) detailNeedsReload=true; if(deferredHome) televisionPlayerPaused=true; app.cacheListener=null; importActive=false; handler.removeCallbacks(importTick); handler.removeCallbacks(statusTick); super.onPause(); }
    @Override protected void onDestroy() { if(precacheChoice!=null)precacheChoice.dismiss();stopServerMessages();if(liveGuide!=null)liveGuide.close();if(updateSettings!=null)updateSettings.pause();if(screensaver!=null) screensaver.pause();generation++; handler.removeCallbacksAndMessages(null); super.onDestroy(); }
    private AlertDialog precacheChoice;
    private void offerPrecache() {
        if(app.account==null||!PrecacheSetup.pending(app.settings)||precacheChoice!=null)return;
        handler.post(()-> {
            if(!importActive||isFinishing()||isDestroyed()||app.account==null||!PrecacheSetup.pending(app.settings)||precacheChoice!=null)return;
            precacheChoice=LowfinDialog.builder(this).setTitle(I18n.resource(R.string.precache_setup_title)).setMessage(I18n.resource(R.string.precache_setup_message))
                .setPositiveButton(I18n.resource(R.string.precache_setup_enable),(dialog,which)->finishPrecacheChoice(true))
                .setNegativeButton(I18n.resource(R.string.precache_setup_skip),(dialog,which)->finishPrecacheChoice(false)).setCancelable(false).create();
            precacheChoice.setOnDismissListener(dialog->precacheChoice=null);precacheChoice.show();
        });
    }
    private void finishPrecacheChoice(boolean enabled) {
        PrecacheSetup.choose(app.settings,enabled);
        if(enabled) {if(app.cacheChanges!=null)app.cacheChanges.resume();checkSession();}
    }
    private void checkSession() {
        final Api api=app.api;
        app.io.execute(()-> {
            try { JSONObject user=api.get("/Users/Me");if(app.api==api){HomeLatest.configuration(app.settings,api.account,user);runOnUiThread(()->{if(app.api==api&&homeLatestReload!=null)homeLatestReload.run();});}
                final CompanionApi companion=app.companion; if(companion!=null&&app.api==api) companion.discover();
                final Library db=app.library;
                app.cacheIo.execute(()-> {
                    String last=db.state("lastSync"); long time=0; try { time=Long.parseLong(last); } catch(Exception ignored) {}
                    final boolean due=System.currentTimeMillis()-time>app.settings.getInt("cacheHours",24)*60*60*1000L;
                    runOnUiThread(()-> { if(app.api==api&&!isFinishing()&&!app.syncing&&due&&PrecacheSetup.enabled(app.settings)&&(companion==null||!companion.incrementalCache())) handler.postDelayed(()-> { if(app.api==api&&!app.syncing&&!isFinishing()&&PrecacheSetup.enabled(app.settings)&&(app.companion==null||!app.companion.incrementalCache())) startCache(); },10000); });
                });
            } catch(Api.Failure e) { if(e.status==401||e.status==403) runOnUiThread(()-> { if(app.api==api) { app.logout(); history.clear(); login(I18n.text("Bitte erneut anmelden")); } }); }
            catch(Exception e) { runOnUiThread(()-> { if(app.api==api) toast(I18n.text("Server nicht erreichbar. Gespeicherte Bibliothek bleibt verfügbar.")); }); }
        });
    }
    private void login(String error) {
        settingsGrid=null;
        if(updateSettings!=null) {updateSettings.pause();updateSettings=null;}
        generation++; screen=null; grid=null;
        LinearLayout outer=Ui.column(this); outer.setGravity(Gravity.CENTER); Accent.background(outer);
        LinearLayout form=Ui.column(this); outer.addView(form,new LinearLayout.LayoutParams(Ui.dp(this,470),-2));
        form.addView(Ui.title(this,"LOWFIN",36)); Ui.space(form,8);
        if(!Account.saved(this).isEmpty()) { form.addView(Ui.button(this,I18n.text("Gespeichertes Konto verwenden"),this::accountPicker));Ui.space(form,8); }
        form.addView(Ui.button(this,"Language / Sprache",this::languageChoice)); Ui.space(form,8);
        form.addView(Ui.text(this,I18n.text("Deine Medien. Direkt auf deinem TV."),17,Ui.MUTED)); Ui.space(form,24);
        EditText server=Ui.input(this,I18n.text("Server · https://jellyfin.example"),false);
        server.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        server.setText(app.settings.getString("lastServer","")); form.addView(server); Ui.space(form,10);
        EditText user=Ui.input(this,I18n.text("Benutzername"),false); form.addView(user); Ui.space(form,10);
        EditText password=Ui.input(this,I18n.text("Passwort"),true); form.addView(password); Ui.space(form,16);
        TextView hint=Ui.text(this,error,14,Ui.MUTED);
        Button signIn=Ui.button(this,I18n.text("Anmelden"),()-> {
            String address=server.getText().toString().trim().replaceAll("/+$","");
            okhttp3.HttpUrl u=okhttp3.HttpUrl.parse(address);
            if(u==null||u.host().isEmpty()||!u.username().isEmpty()||!u.password().isEmpty()||u.query()!=null||u.fragment()!=null) { hint.setText(I18n.text("Bitte eine vollständige Serveradresse ohne Zugangsdaten oder URL-Parameter angeben.")); return; }
            String username=user.getText().toString().trim(),secret=password.getText().toString();
            if(username.isEmpty()) { hint.setText(I18n.text("Benutzername fehlt")); return; }
            hint.setText(I18n.text("Verbindung wird hergestellt …"));
            final int g=generation;
            app.io.execute(()-> {
                try {
                    Api api=new Api(new Account(address,"","","",Account.device(this)));
                    JSONObject response=api.post("/Users/AuthenticateByName",Json.obj("Username",username,"Pw",secret));
                    JSONObject account=Json.object(response,"User");
                    Account a=new Account(address,account.getString("Id"),response.getString("AccessToken"),account.optString("Name",username),Account.device(this));
                    runOnUiThread(()-> { if(g!=generation||isFinishing()) return;
                        try { a.save(this); app.setAccount(a); if(app.cacheChanges!=null) app.cacheChanges.resume(); app.settings.edit().putString("lastServer",address).apply(); password.setText("");
                            views.clear(); viewsLoading=false; show(new Screen("home",I18n.text("Deine Bibliothek"),null,null,null),false); loadViews(); if(PrecacheSetup.enabled(app.settings)&&app.cacheChanges!=null) app.cacheChanges.resume();offerPrecache(); if(hasHomeLink(getIntent())) handleHomeLink(getIntent());
                        } catch(Exception e) { hint.setText(I18n.text("Sitzung konnte nicht sicher gespeichert werden.")); }
                    });
                } catch(Exception e) { runOnUiThread(()-> { if(g==generation) hint.setText(e instanceof Api.Failure?e.getMessage():I18n.text("Verbindung fehlgeschlagen. Adresse und Netzwerk prüfen.")); }); }
            });
        });
        Ui.editorAction(server,user,null); Ui.editorAction(user,password,null);
        Ui.editorAction(password,signIn::performClick); form.addView(signIn); Ui.space(form,12); form.addView(hint);
        if(app.account!=null) { Ui.space(form,8);form.addView(Ui.button(this,I18n.text("Zurück zum aktuellen Konto"),()-> { show(new Screen("home",I18n.text("Deine Bibliothek"),null,null,null),false);loadViews();checkSession(); })); }
        status=null; setContentView(outer); server.requestFocus();
    }
    private BackdropView detailBackdrop;
    private LinearLayout homeDescription;
    private TextView homeFilmTitle,homeFilmMeta,homeFilmOverview;
    private RatingsRow homeRatings;
    private Runnable ratingFocusUpdate;
    private int focusedHomeRow=-1;
    private long lastNavigationWarning=-2000;
    private final OverviewText overviewText=new OverviewText();
    private String focusedHomeId="";
    private Runnable homeBackdropUpdate;
    private void shell(String title) {
        if(liveGuide!=null){liveGuide.close();liveGuide=null;}
        settingsGrid=null;
        if(updateSettings!=null) {updateSettings.pause();updateSettings=null;}
        if(startupOverlay!=null) {startupOverlay.dismiss();startupOverlay=null;}
        pageControls=null;cacheStatusView=null;cacheInventoryView=null;preloadButton=null;stopPreloadButton=null;detailStateRefresh=null;detailReload=null;detailNeedsReload=false;
        root=new FrameLayout(this); boolean artworkScreen=screen!=null&&(screen.kind.equals("detail")||screen.kind.equals("home"));
        if(artworkScreen) root.setBackgroundColor(Ui.BG); else Accent.background(root);
        if(!artworkScreen) root.setPadding(Ui.dp(this,20),Ui.dp(this,18),Ui.dp(this,20),Ui.dp(this,18));
        drawerOpen=false; drawerReturnFocus=null; lastContentFocus=null;
        FrameLayout stage=new FrameLayout(this); contentStage=stage; root.addView(stage,new FrameLayout.LayoutParams(-1,-1)); detailBackdrop=null;
        if(screen!=null&&(screen.kind.equals("detail")||screen.kind.equals("home"))) {
            // Cache the static backdrop, color filter and two shades as one GPU layer.
            // Bound the extra texture to 1080p; larger displays retain normal rendering.
            FrameLayout artwork=new FrameLayout(this);
            // Include the static ambient gradient in the existing backdrop layer.
            // Otherwise every banner/focus frame redraws the full-screen shader below it.
            Accent.background(artwork);
            android.util.DisplayMetrics metrics=getResources().getDisplayMetrics();
            if((long)metrics.widthPixels*metrics.heightPixels<=1920L*1080) artwork.setLayerType(View.LAYER_TYPE_HARDWARE,null);
            stage.addView(artwork,new FrameLayout.LayoutParams(-1,-1));
            detailBackdrop=new BackdropView(this); artwork.addView(detailBackdrop,new FrameLayout.LayoutParams(-1,-1));
            View shade=new View(this); Accent.background(shade,(c,variant)-> { int tint=AccentBackground.colors(c,variant)[0]&0x00ffffff; return SmoothGradient.linear(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,0xbd000000|tint,0x66000000|tint); }); artwork.addView(shade,new FrameLayout.LayoutParams(-1,-1));
            View fade=new View(this); Accent.background(fade,(c,variant)-> { int tint=AccentBackground.colors(c,variant)[0]&0x00ffffff; return SmoothGradient.linear(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,0xef000000|tint,0x20000000|tint); }); artwork.addView(fade,new FrameLayout.LayoutParams(-1,-1));
        }
        LinearLayout content=Ui.column(this); content.setPadding(Ui.dp(this,artworkScreen?30:10),Ui.dp(this,artworkScreen?22:4),Ui.dp(this,artworkScreen?30:10),Ui.dp(this,artworkScreen?18:0)); stage.addView(content,new FrameLayout.LayoutParams(-1,-1));
        heading=Ui.row(this); menuButton=null; headingTitle=Ui.title(this,title,22); headingTitle.setMaxLines(1); headingTitle.setEllipsize(android.text.TextUtils.TruncateAt.END); heading.addView(headingTitle,new LinearLayout.LayoutParams(0,-2,1)); content.addView(heading); if(screen!=null&&screen.kind.equals("home"))heading.setVisibility(View.GONE);else Ui.space(content,8);
        body=Ui.column(this); content.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        drawerShade=new View(this); drawerShade.setBackgroundColor(0x99000000); drawerShade.setVisibility(View.GONE); drawerShade.setOnClickListener(v->setDrawer(false)); root.addView(drawerShade,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout left=Ui.column(this); drawer=left; left.setPadding(Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,14),Ui.dp(this,12)); Accent.background(left);
        TextView brand=Ui.title(this,"LOWFIN",20); brand.setLetterSpacing(.12f); left.addView(brand); Ui.space(left,16);
        ScrollView menu=new ScrollView(this); menu.setVerticalScrollBarEnabled(false); sidebar=Ui.column(this); menu.addView(sidebar); left.addView(menu,new LinearLayout.LayoutParams(-1,0,1));
        Ui.space(left,12); status=Ui.text(this,"",12,Ui.MUTED); status.setMaxLines(3); left.addView(status);
        root.addView(left,new FrameLayout.LayoutParams(Ui.dp(this,214),-1,Gravity.START)); left.setVisibility(View.GONE);
        buildSidebar(); grid=null; setContentView(root);
        root.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus,newFocus)-> {
            if(newFocus==null||newFocus==menuButton) return;
            for(android.view.ViewParent parent=newFocus.getParent();parent!=null;parent=parent.getParent()) if(parent==contentStage) { lastContentFocus=newFocus; break; }
        });
    }
    private void setDrawer(boolean open) {
        if(drawer==null||drawerOpen==open) return; drawerOpen=open; boolean animate=app.settings.getBoolean("animations",true);
        drawer.animate().withEndAction(null).cancel(); drawerShade.animate().withEndAction(null).cancel();
        if(open) {
            if(grid instanceof LibraryGrid)((LibraryGrid)grid).stopPendingNavigation();
            if(app.api!=null&&!deferredHome&&!viewsLoading&&(viewsChecked==0||SystemClock.elapsedRealtime()-viewsChecked>=60000))loadViews();
            drawerReturnFocus=root.findFocus()==menuButton?lastContentFocus:root.findFocus(); contentStage.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            drawer.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            drawerShade.setVisibility(View.VISIBLE); drawer.setVisibility(View.VISIBLE); updateStatus();
            drawer.setTranslationX(animate?-Ui.dp(this,214):0); drawerShade.setAlpha(animate?0:1);
            if(animate) { drawer.animate().translationX(0).setInterpolator(new android.view.animation.DecelerateInterpolator()).setDuration(app.settings.getBoolean("smoothNavigation",true)?230:140).start(); drawerShade.animate().alpha(1).setDuration(140).start(); }
            Button target=null;
            for(int i=0;i<sidebar.getChildCount();i++) if(sidebar.getChildAt(i) instanceof Button) { Button button=(Button)sidebar.getChildAt(i); if(target==null) target=button; if(Boolean.TRUE.equals(button.getTag())) { target=button; break; } }
            if(target!=null) {
                final Button selected=target; selected.requestFocus();
                drawer.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override public void onLayoutChange(View view,int left,int top,int right,int bottom,int oldLeft,int oldTop,int oldRight,int oldBottom) {
                        view.removeOnLayoutChangeListener(this); view.post(()-> { if(drawerOpen&&selected.isShown()&&root.findFocus()==null) { selected.clearFocus(); selected.requestFocus(); } });
                    }
                });
            }
        } else {
            contentStage.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            drawer.clearFocus(); drawer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            drawerShade.setVisibility(View.GONE); drawerShade.setAlpha(0);
            if(animate) {
                drawer.animate().translationX(-Ui.dp(this,214)).setInterpolator(new android.view.animation.DecelerateInterpolator()).setDuration(app.settings.getBoolean("smoothNavigation",true)?200:120).withEndAction(()-> { if(!drawerOpen) { drawer.setVisibility(View.GONE); drawer.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS); } }).start();
                drawerShade.animate().alpha(0).setDuration(120).withEndAction(()-> { if(!drawerOpen) drawerShade.setVisibility(View.GONE); }).start();
            } else { drawer.setVisibility(View.GONE); drawerShade.setVisibility(View.GONE); drawer.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS); }
            if(drawerReturnFocus!=null&&drawerReturnFocus!=menuButton&&drawerReturnFocus.isAttachedToWindow()&&drawerReturnFocus.isShown()) drawerReturnFocus.requestFocus();
            else if(grid instanceof ContinueGrid&&((ContinueGrid)grid).focusEmptyHeader()) { }
            else if(grid!=null&&grid.getAdapter() instanceof HomeAdapter) ((HomeAdapter)grid.getAdapter()).requestRow(focusedHomeRow>=0?focusedHomeRow:((HomeAdapter)grid.getAdapter()).firstRow());
            else if(grid!=null&&grid.getChildCount()>0) grid.getChildAt(0).requestFocus(); else if(liveGuide!=null)liveGuide.focusSelected();else if(settingsGrid!=null)settingsGrid.focusFirst();else if(body!=null&&screen!=null&&isSettingsPage(screen.kind))SettingsPage.focusFirst(body);else if(body!=null) { body.setFocusable(true); body.requestFocus(); }
        }
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event) { if(screensaver!=null&&screensaver.touch(event)) return true;return super.dispatchTouchEvent(event); }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) { if(screensaver!=null&&screensaver.motion()) return true;return super.dispatchGenericMotionEvent(event); }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if(ServerNotice.key(this,event))return true;
        if(screensaver!=null&&screensaver.key(event)) return true;
        long began=SystemClock.uptimeMillis();
        try { return dispatchRemoteEvent(event); }
        finally {
            if(event.getAction()==KeyEvent.ACTION_DOWN&&((event.getKeyCode()>=KeyEvent.KEYCODE_DPAD_UP&&event.getKeyCode()<=KeyEvent.KEYCODE_DPAD_CENTER)||event.getKeyCode()==KeyEvent.KEYCODE_BACK||event.getKeyCode()==KeyEvent.KEYCODE_MENU)) {
                long handled=SystemClock.uptimeMillis()-began,queued=Math.max(0,began-event.getEventTime());
                if((handled>=100||queued>=500)&&began-lastNavigationWarning>=2000) { lastNavigationWarning=began;android.util.Log.w("LowfinNavigation","Slow remote key="+event.getKeyCode()+" screen="+(screen==null?"none":screen.kind)+" queuedMs="+queued+" handledMs="+handled); }
            }
        }
    }
    private boolean dispatchRemoteEvent(KeyEvent event) {
        if(startupOverlay!=null&&startupOverlay.showing()&&event.getAction()==KeyEvent.ACTION_DOWN) {startupOverlay.dismiss();if(event.getKeyCode()==KeyEvent.KEYCODE_BACK) return true;}

        if(event.getAction()==KeyEvent.ACTION_DOWN&&screen!=null&&grid!=null&&grid.hasFocus()&&(event.getKeyCode()==KeyEvent.KEYCODE_DPAD_LEFT||event.getKeyCode()==KeyEvent.KEYCODE_DPAD_RIGHT||event.getKeyCode()==KeyEvent.KEYCODE_DPAD_UP||event.getKeyCode()==KeyEvent.KEYCODE_DPAD_DOWN||event.getKeyCode()==KeyEvent.KEYCODE_DPAD_CENTER||event.getKeyCode()==KeyEvent.KEYCODE_ENTER)) { screen.jumpIndex=-1;screen.gridFocusId="";screen.gridFocusIndex=-1; }
        if(!drawerOpen&&grid instanceof LibraryGrid&&((LibraryGrid)grid).hasPendingNavigation()&&(event.getKeyCode()==KeyEvent.KEYCODE_DPAD_UP||event.getKeyCode()==KeyEvent.KEYCODE_DPAD_DOWN||event.getKeyCode()==KeyEvent.KEYCODE_DPAD_CENTER||event.getKeyCode()==KeyEvent.KEYCODE_ENTER||event.getKeyCode()==KeyEvent.KEYCODE_NUMPAD_ENTER))return grid.dispatchKeyEvent(event);
        if(!drawerOpen&&pageControls!=null&&pageControls.navigate(root.findFocus(),event)) return true;
        if(!drawerOpen&&root!=null&&(event.getKeyCode()==KeyEvent.KEYCODE_DPAD_LEFT||event.getKeyCode()==KeyEvent.KEYCODE_DPAD_RIGHT)) {
            View focused=root.findFocus();
            for(View current=focused;current!=null;current=current.getParent() instanceof View?(View)current.getParent():null) {
                if(current instanceof CastList) { if(event.getAction()==KeyEvent.ACTION_DOWN) ((CastList)current).move(event.getKeyCode()==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1); return true; }
            }
        }
        if(!drawerOpen&&screen!=null&&screen.kind.equals("detail")&&event.getKeyCode()==KeyEvent.KEYCODE_DPAD_LEFT) {
            if(event.getAction()==KeyEvent.ACTION_DOWN) {
                View focused=root.findFocus();
                if(focused instanceof Button&&focused.getParent() instanceof LinearLayout) {
                    LinearLayout actions=(LinearLayout)focused.getParent(); int index=actions.indexOfChild(focused);
                    if(index>0) actions.getChildAt(index-1).requestFocus(); else setDrawer(true);
                } else setDrawer(true);
            }
            return true;
        }
        if(!drawerOpen&&liveGuide!=null&&liveGuide.navigate(event))return true;
        if(app.account!=null&&!drawerOpen&&grid==null&&settingsGrid==null&&liveGuide==null&&event.getKeyCode()==KeyEvent.KEYCODE_DPAD_LEFT) { if(event.getAction()==KeyEvent.ACTION_DOWN) setDrawer(true); return true; }
        if(!drawerOpen&&grid!=null&&grid.getLayoutManager() instanceof GridLayoutManager&&event.getKeyCode()==KeyEvent.KEYCODE_DPAD_LEFT) {
            View focused=root.findFocus(); View card=focused==null?null:grid.findContainingItemView(focused); int position=card==null?RecyclerView.NO_POSITION:grid.getChildAdapterPosition(card);
            GridLayoutManager layout=(GridLayoutManager)grid.getLayoutManager();
            if(position!=RecyclerView.NO_POSITION&&layout.getSpanSizeLookup().getSpanIndex(position,layout.getSpanCount())==0) { if(event.getAction()==KeyEvent.ACTION_DOWN) setDrawer(true); return true; }
        }
        if(screen!=null&&event.getKeyCode()==KeyEvent.KEYCODE_MENU) { if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0) setDrawer(!drawerOpen); return true; }
        if(event.getKeyCode()==KeyEvent.KEYCODE_DPAD_RIGHT&&(drawerOpen||drawerRightKey)) {
            if(event.getAction()==KeyEvent.ACTION_DOWN) { drawerRightKey=true; setDrawer(false); } else drawerRightKey=false;
            return true;
        }
        if(drawerOpen&&(event.getKeyCode()==KeyEvent.KEYCODE_DPAD_UP||event.getKeyCode()==KeyEvent.KEYCODE_DPAD_DOWN||event.getKeyCode()==KeyEvent.KEYCODE_DPAD_LEFT)) {
            if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getKeyCode()!=KeyEvent.KEYCODE_DPAD_LEFT) {
                List<Button> buttons=new ArrayList<>(); for(int i=0;i<sidebar.getChildCount();i++) if(sidebar.getChildAt(i) instanceof Button) buttons.add((Button)sidebar.getChildAt(i));
                int index=buttons.indexOf(root.findFocus()); int target=Math.max(0,Math.min(buttons.size()-1,index+(event.getKeyCode()==KeyEvent.KEYCODE_DPAD_UP?-1:1)));
                if(!buttons.isEmpty()) buttons.get(target).requestFocus();
            } return true;
        }
        if(!drawerOpen&&grid instanceof ContinueGrid&&((ContinueGrid)grid).ownsNavigation()&&((event.getKeyCode()>=KeyEvent.KEYCODE_DPAD_UP&&event.getKeyCode()<=KeyEvent.KEYCODE_DPAD_CENTER)||event.getKeyCode()==KeyEvent.KEYCODE_ENTER||event.getKeyCode()==KeyEvent.KEYCODE_NUMPAD_ENTER))return grid.dispatchKeyEvent(event);
        if(!drawerOpen&&screen!=null&&screen.kind.equals("home")&&grid!=null&&grid.getAdapter() instanceof HomeAdapter&&focusedHomeRow>=0&&(event.getKeyCode()==KeyEvent.KEYCODE_DPAD_UP||event.getKeyCode()==KeyEvent.KEYCODE_DPAD_DOWN)) {
            if(event.getAction()==KeyEvent.ACTION_DOWN) ((HomeAdapter)grid.getAdapter()).moveRow(focusedHomeRow,event.getKeyCode()==KeyEvent.KEYCODE_DPAD_UP?-1:1);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
    private void sideButton(String key,String label,Runnable action) {
        Button button=Ui.button(this,label,action); button.setGravity(Gravity.START|Gravity.CENTER_VERTICAL); button.setSingleLine(true); button.setStateListAnimator(null); button.setElevation(0); button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        boolean selected=screen!=null&&(label.equals(screen.title)||label.equals(I18n.text("Start"))&&screen.kind.equals("home")||label.equals(I18n.text("Suche"))&&screen.kind.equals("search")&&screen.type.equals("term"));
        selected=selected||"nav:live".equals(key)&&screen!=null&&screen.kind.equals("liveGuide");
        selected=selected||label.equals("Genres")&&screen!=null&&screen.kind.startsWith("genre");
        button.setTag(selected);button.setTag(R.id.sidebar_key,key); Ui.navigation(button,selected); sidebar.addView(button,new LinearLayout.LayoutParams(-1,Ui.dp(this,44))); Ui.space(sidebar,3);
    }
    private void accountButton() {
        Account account=app.account;if(account==null)return;
        Button button=Ui.button(this,account.name, this::accountPicker);
        button.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);button.setSingleLine(true);button.setEllipsize(android.text.TextUtils.TruncateAt.END);button.setStateListAnimator(null);button.setElevation(0);
        button.setTag(false);button.setTag(R.id.sidebar_key,"account");Ui.navigation(button,false);
        sidebar.addView(button,new LinearLayout.LayoutParams(-1,Ui.dp(this,52)));Ui.space(sidebar,7);loadProfileDrawable(button,account);
    }
    private void loadProfileDrawable(Button button,Account account) {
        Drawable fallback=getDrawable(android.R.drawable.ic_menu_myplaces).mutate();int side=Ui.dp(this,32);fallback.setBounds(0,0,side,side);button.setCompoundDrawablesRelative(fallback,null,null,null);button.setCompoundDrawablePadding(Ui.dp(this,10));
        Api api=app.api;if(api==null||!api.account.scope().equals(account.scope()))return;String identity=account.scope();
        app.io.execute(()-> { try(okhttp3.Response response=api.http.newCall(api.request(api.url("/Users/"+account.user+"/Images/Primary","maxWidth",96,"quality",82,"format","jpg")).get().build()).execute()) {
            if(!response.isSuccessful()||response.body()==null)return;byte[] bytes=response.body().bytes();Bitmap source=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(source==null)return;
            int size=Ui.dp(this,32);Bitmap circle=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(circle);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);float scale=Math.max((float)size/source.getWidth(),(float)size/source.getHeight());float width=source.getWidth()*scale,height=source.getHeight()*scale;RectF destination=new RectF((size-width)/2,(size-height)/2,(size+width)/2,(size+height)/2);android.graphics.Path clip=new android.graphics.Path();clip.addCircle(size/2f,size/2f,size/2f,android.graphics.Path.Direction.CW);canvas.save();canvas.clipPath(clip);canvas.drawBitmap(source,null,destination,paint);canvas.restore();
            BitmapDrawable drawable=new BitmapDrawable(getResources(),circle);drawable.setBounds(0,0,size,size);runOnUiThread(()-> { if(app.account!=null&&app.account.scope().equals(identity)&&button.isAttachedToWindow()) { button.setCompoundDrawablesRelative(drawable,null,null,null);button.invalidate(); } });
        } catch(Exception ignored) { } });
    }
    private void accountPicker() {
        List<Account> accounts=Account.saved(this);if(accounts.isEmpty())return;
        ProfilePicker.show(this,app,accounts,this::switchAccount,()->{history.clear();login("");});
    }
    private void switchAccount(Account selected) {
        if(app.account!=null&&app.account.scope().equals(selected.scope()))return;
        try { selected.activate(this); } catch(Exception error) { toast(I18n.text("Sitzung konnte nicht sicher geladen werden."));return; }
        stopServerMessages();generation++;history.clear();views.clear();viewsLoading=false;viewsChecked=0;liveApi=null;liveAvailable=false;app.setAccount(selected);show(new Screen("home",I18n.text("Deine Bibliothek"),null,null,null),false);loadViews();checkSession();
    }
    private List<String> sidebarEntries() {List<String> keys=new ArrayList<>(SidebarLayout.ALL);if(!liveAvailable||liveApi!=app.api)keys.remove("live");return keys;}
    private void buildSidebar() {
        String focusedKey=sidebar.findFocus()==null?null:(String)sidebar.findFocus().getTag(R.id.sidebar_key);
        sidebar.removeAllViews();
        accountButton();
        for(String key:SidebarLayout.read(app.settings,app.account,sidebarEntries())) {
            Runnable action;
            switch(key) {
                case "home":action=()->show(new Screen("home",I18n.text("Deine Bibliothek"),null,null,null),false);break;
                case "search":action=this::search;break;
                case "genres":action=()->show(new Screen("genres","Genres",null,null,null),false);break;
                case "live":action=()->show(new Screen("live","Live TV",null,null,null),false);break;
                case "random":action=()->{String parent=screen.kind.equals("browse")&&screen.type.contains("Movie")?screen.parent:null;setDrawer(false);randomMovieMenu(parent);};break;
                case "favorites":action=()->special(I18n.text("Favoriten"),"favorites");break;
                default:action=()->special(I18n.text("Später ansehen"),"watchLater");break;
            }
            sideButton("nav:"+key,SidebarLayout.label(key),action);
        }
        if(screen.kind.equals("genre"))sideButton("context:pin",HomeGenres.read(app.settings,app.account).contains(screen.parent)?I18n.text("Von Startseite lösen"):I18n.text("Auf Startseite anheften"),()->{HomeGenres.toggle(app.settings,app.account,screen.parent);show(screen,false);});
        Ui.space(sidebar,12);sidebar.addView(Ui.text(this,I18n.text("BIBLIOTHEKEN"),11,Ui.MUTED));Ui.space(sidebar,10);
        if(views.isEmpty()) {
            sideButton("fallback:movies",I18n.text("Filme"),()->show(new Screen("browse",I18n.text("Filme"),"Movie",null,null),false));sideButton("fallback:series",I18n.text("Serien"),()->show(new Screen("browse",I18n.text("Serien"),"Series",null,null),false));
        } else for(JSONObject library:views) {
            if("livetv".equals(library.optString("CollectionType")))continue;
            sideButton("library:"+LibraryOrder.normalize(library.optString("Id")),library.optString("Name"),()->show(new Screen("browse",library.optString("Name"),viewTypes(library),library.optString("Id"),library),false));
        }
        sideButton("settings",I18n.text("Einstellungen"),()->show(new Screen("settings",I18n.text("Einstellungen"),null,null,null),false));
        if(drawerOpen&&focusedKey!=null) {boolean restored=false;for(int i=0;i<sidebar.getChildCount();i++) {View button=sidebar.getChildAt(i);if(focusedKey.equals(button.getTag(R.id.sidebar_key))) {button.requestFocus();restored=true;break;}}if(!restored&&sidebar.getChildCount()>0)sidebar.getChildAt(0).requestFocus();}
    }
    private void sidebarSettings() {
        LinearLayout content=SettingsPage.content(this,body,"sidebarSettings");
        content.addView(Ui.title(this,I18n.resource(R.string.sidebar_items_group),16));content.addView(Ui.text(this,I18n.resource(R.string.sidebar_items_hint),13,Ui.MUTED));
        content.addView(Ui.button(this,I18n.resource(R.string.sidebar_items),()-> {
            final Account account=app.account;final List<String> visible=sidebarEntries();
            OrderEditor.open(this,app,I18n.resource(R.string.sidebar_items),()->{List<OrderEditor.Item> items=new ArrayList<>();for(String key:SidebarLayout.read(app.settings,account,visible))items.add(new OrderEditor.Item(key,SidebarLayout.label(key)));return items;},order->{if(app.account!=account)throw new IllegalStateException("Account changed");SidebarLayout.save(app.settings,account,visible,order);},this::buildSidebar);
        }));
        content.addView(Ui.title(this,I18n.resource(R.string.sidebar_libraries_group),16));content.addView(Ui.text(this,I18n.resource(R.string.sidebar_libraries_hint),13,Ui.MUTED));
        content.addView(Ui.button(this,I18n.resource(R.string.sidebar_libraries),()-> {
            final Api api=app.api;final LibraryOrder.Snapshot[] state={null};
            OrderEditor.open(this,app,I18n.resource(R.string.sidebar_libraries),()->{state[0]=LibraryOrder.load(api);return state[0].items;},order->{state[0]=LibraryOrder.save(api,state[0],order);},()->acceptLibraryOrder(api,state[0]));
        }));
    }
    private void acceptLibraryOrder(Api api,LibraryOrder.Snapshot state) {
        if(app.api!=api)return;final Library db=app.library;final int request=++viewsRequest;viewsLoading=false;viewsChecked=SystemClock.elapsedRealtime();publishViews(state.views);
        app.cacheIo.execute(()->{if(app.api==api&&request==viewsRequest){db.state("views",new JSONArray(state.views).toString());app.channels.refreshLibraries();}});
    }
    static String viewTypes(JSONObject library) { switch(library.optString("CollectionType")) { case "movies":return "Movie"; case "tvshows":return "Series"; case "homevideos":return "Video"; case "boxsets":return "BoxSet"; default:return "Movie,Series,Video,BoxSet"; } }
    private void checkLiveTv() {
        if(app==null||app.api==null) return;final Api api=app.api;final Library db=app.library;
        if(liveApi!=api) {liveApi=api;liveAvailable=false;liveChecking=false;liveChecked=0;}
        if(liveChecking||liveChecked!=0&&SystemClock.elapsedRealtime()-liveChecked<60000)return;
        liveChecking=true;final boolean bootstrap=liveChecked==0;
        app.io.execute(()-> {
            if(bootstrap) {String saved=db.state("liveTvAvailable");boolean cached="true".equals(saved);runOnUiThread(()->{if(app.api==api&&liveApi==api&&sidebar!=null){if(liveAvailable!=cached){liveAvailable=cached;buildSidebar();}}});}
            try {boolean available=new LiveTv(api).available();db.state("liveTvAvailable",""+available);runOnUiThread(()->{if(app.api==api&&liveApi==api){if(liveAvailable!=available){liveAvailable=available;if(sidebar!=null)buildSidebar();}}});}catch(Exception ignored){/* A temporary outage must not erase the last successful result. */}
            finally {runOnUiThread(()->{if(liveApi==api){liveChecking=false;liveChecked=SystemClock.elapsedRealtime();}});}
        });
    }
    private void publishViews(List<JSONObject> next) {
        if(SidebarViews.sameData(views,next))return;
        boolean rebuild=!SidebarViews.sameButtons(views,next);views.clear();views.addAll(next);
        if(rebuild)buildSidebar();
        if(screen!=null&&screen.kind.equals("home")&&grid!=null&&grid.getAdapter() instanceof HomeAdapter) {((HomeAdapter)grid.getAdapter()).libraries(views);if(homeLatestReload!=null)homeLatestReload.run();}
    }
    private void loadViews() {
        checkLiveTv();
        if(viewsLoading||app.api==null) return; viewsLoading=true; final Api api=app.api; final Library db=app.library;final int request=++viewsRequest;
        final boolean[] fresh={false};
        app.cacheIo.execute(()-> {
            try { String saved=db.state("views"); if(!saved.isEmpty()) { List<JSONObject> cached=list(new JSONArray(saved));
                runOnUiThread(()-> { if(app.api==api&&request==viewsRequest&&sidebar!=null&&!fresh[0]) { publishViews(cached); } });
            } } catch(Exception ignored) {}
        });
        app.navigationIo.execute(()-> {
            try { JSONArray a=Json.array(api.get("/Users/"+api.account.user+"/Views"),"Items"); List<JSONObject> result=list(a);final String serialized=a.toString();
                runOnUiThread(()-> { if(app.api==api&&request==viewsRequest&&sidebar!=null) {boolean changed=!SidebarViews.sameData(views,result);fresh[0]=true;viewsChecked=SystemClock.elapsedRealtime(); publishViews(result);if(changed)app.cacheIo.execute(()->{if(app.api==api&&request==viewsRequest){db.state("views",serialized);app.channels.refreshLibraries();}}); } });
            } catch(Exception e) { runOnUiThread(()-> { if(app.api==api&&request==viewsRequest) toast(I18n.text("Bibliotheken konnten nicht aktualisiert werden: ")+e.getMessage()); }); }
            finally { runOnUiThread(()-> { if(app.api==api&&request==viewsRequest) viewsLoading=false; }); }
        });
    }
    private void show(Screen next,boolean push) {
        long renderStarted=SystemClock.elapsedRealtime();
        Ui.SettingsPosition settingsPosition=screen!=null&&screen.kind.equals(next.kind)&&isSettingsPage(next.kind)?Ui.SettingsPosition.capture(body):next.settingsPosition;
        if(push&&screen!=null&&isSettingsPage(screen.kind)) screen.settingsPosition=Ui.SettingsPosition.capture(body);
        if(push&&screen!=null) {
            if(grid!=null) {
                if(grid.getAdapter() instanceof HomeAdapter) screen.homeState=((HomeAdapter)grid.getAdapter()).snapshot(focusedHomeRow);
                screen.scroll=grid.getLayoutManager().onSaveInstanceState();
                View focused=grid.findFocus();if(focused==null) focused=lastContentFocus;View card=focused==null?null:grid.findContainingItemView(focused);
                int index=card==null?RecyclerView.NO_POSITION:grid.getChildAdapterPosition(card);
                if(grid.getAdapter() instanceof MediaAdapter&&index>=0&&index<((MediaAdapter)grid.getAdapter()).items.size()) { screen.gridFocusIndex=index;screen.gridFocusId=((MediaAdapter)grid.getAdapter()).items.get(index).optString("Id");screen.gridFocusOffset=grid.getLayoutManager().getDecoratedTop(card)-((RecyclerView.LayoutParams)card.getLayoutParams()).topMargin-grid.getPaddingTop(); }
            }
            history.push(screen);
        }
        else if(!push) history.clear();
        if(homeBackdropUpdate!=null) handler.removeCallbacks(homeBackdropUpdate);
        focusedHomeRow=-1; focusedHomeId=""; homeDescription=null;
        screen=next; libraryContinueReload=null;homeReload=null;homeLatestReload=null; generation++; shell(next.kind.equals("detail")?"Details":next.title);
        switch(next.kind) {
            case "home": home(); break;
            case "recommendations": recommendationItems(); break;
            case "browse": browse(); break;
            case "seriesResume": seriesResume(); break;
            case "seriesContinueItems": seriesContinueItems(); break;
            case "genres": genres(); break;
            case "genre": genreItems(); break;
            case "detail": detail(next.item); break;
            case "person": person(); break;
            case "seasons": seasons(next.item); break;
            case "episodes": episodes(); break;
            case "live": live(); break;
            case "liveGuide": programmeGuide(); break;
            case "recordings": recordings(); break;
            case "settings": settings(); break;
            case "genreSettings": new Options(this,app,body,this::refreshOptions,next.kind).genres(); break;
            case "screensaverSettings": new Options(this,app,body,this::refreshOptions,next.kind).screensaver(); break;
            case "appearanceSettings": Options appearance=new Options(this,app,body,this::refreshOptions,next.kind);appearance.appearance();appearance.sidebar(()->show(new Screen("sidebarSettings",I18n.resource(R.string.sidebar_layout),null,null,null),true));break;
            case "homeSettings": new Options(this,app,body,this::refreshOptions,next.kind).home(); break;
            case "sidebarSettings": sidebarSettings();break;
            case "playbackSettings": case "liveSettings": case "cacheSettings": case "channelSettings": case "accountSettings": case "diagnosticsSettings": settingsSection(); break;
            case "ratings": ratingSettings(); break;
            case "updatesSettings": updateSettings=new UpdateSettings(this,app,body); break;
            case "search": results(); break;
        }
        if(isSettingsPage(next.kind)&&!next.kind.equals("settings"))headingTitle.setText(I18n.text("Einstellungen")+"  /  "+next.title);
        if(settingsPosition!=null) settingsPosition.restore(body);
        Motion.enter(contentStage,true);
        app.diagnostics.record(Diagnostics.Event.SCREEN_BUILD,SystemClock.elapsedRealtime()-renderStarted,0,0,0);
        android.util.Log.i("LowfinNavigation","Screen "+next.kind+" built in "+(SystemClock.elapsedRealtime()-renderStarted)+" ms");
    }
    private static boolean isSettingsPage(String kind) {
        return kind.equals("settings")||kind.endsWith("Settings")||kind.equals("ratings");
    }
    private int pageSize(Screen selected) {
        if(selected.pageSize==0)selected.pageSize=selected.kind.equals("browse")||selected.kind.equals("episodes")||selected.kind.equals("seriesResume")||selected.kind.equals("seriesContinueItems")?LibraryPageSize.read(app.settings):PAGE;
        return selected.pageSize;
    }
    private interface Work { List<JSONObject> run() throws Exception; }
    private void async(MediaAdapter adapter,Work work,TextView note) {
        int g=generation;final int limit=pageSize(screen); final PageControls paging=pageControls;final long queued=SystemClock.elapsedRealtime();
        (note==null?app.cacheIo:app.navigationIo).execute(()-> { if(g!=generation||isFinishing()) {app.diagnostics.record(Diagnostics.Event.NAV_DISCARDED,SystemClock.elapsedRealtime()-queued,0,0,0);return;} final long started=SystemClock.elapsedRealtime();try { List<JSONObject> data=work.run();final long received=SystemClock.elapsedRealtime(); runOnUiThread(()-> { if(g!=generation||isFinishing()||(note==null&&adapter.fresh)) {app.diagnostics.record(Diagnostics.Event.NAV_DISCARDED,started-queued,received-started,SystemClock.elapsedRealtime()-received,0);return;}
            app.diagnostics.record(note==null?Diagnostics.Event.NAV_CACHE:Diagnostics.Event.NAV_SERVER,started-queued,received-started,SystemClock.elapsedRealtime()-received,data.size());
            if(paging!=null) paging.update(data.size()>limit);
            List<JSONObject> displayed=paging!=null&&data.size()>limit?new ArrayList<>(data.subList(0,limit)):data;
            boolean first=adapter.items.isEmpty(); adapter.set(displayed,()-> { if(note!=null)adapter.serverCommitted=true;if(g==generation&&(first||screen.jumpIndex>=0||!screen.gridFocusId.isEmpty())) restoreFocus(); }); if(note!=null) { adapter.fresh=true; note.setText(data.isEmpty()?I18n.text("Keine Einträge"):""); }
        }); } catch(Exception e) {app.diagnostics.record(Diagnostics.Event.NAV_ERROR,started-queued,SystemClock.elapsedRealtime()-started,0,0); runOnUiThread(()-> { if(g==generation&&note!=null) note.setText(adapter.items.isEmpty()?I18n.text("Laden fehlgeschlagen: ")+e.getMessage():I18n.text("Gespeicherte Daten · Server aktuell nicht erreichbar")); }); } });
    }
    private static List<JSONObject> list(JSONArray a) { List<JSONObject> out=new ArrayList<>(); for(int i=0;i<a.length();i++) { JSONObject j=a.optJSONObject(i); if(j!=null) out.add(j); } return out; }
    private TextView note(String s) { TextView t=Ui.text(this,s,13,Ui.MUTED); body.addView(t); Ui.space(body,5); return t; }
    private MediaAdapter cards(boolean compact) {
        grid=new LibraryGrid(this);((LibraryGrid)grid).onOpenMenu(()->setDrawer(true)); int columns=app.settings.getInt("gridColumns",8);
        GridLayoutManager layout=ScrollMotion.grid(this,columns); grid.setLayoutManager(layout); grid.setItemAnimator(null); grid.setHasFixedSize(true); grid.setItemViewCacheSize(4);
        MediaAdapter adapter=new MediaAdapter(app.images,compact,this::open); adapter.wide=screen!=null&&"resume".equals(screen.type); adapter.onActions(this::itemActions); adapter.onOpenMenu(()->setDrawer(true)); grid.setAdapter(adapter);
        layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() { @Override public int getSpanSize(int position) { return adapter.span(position); } });
        layout.getSpanSizeLookup().setSpanIndexCacheEnabled(true);layout.getSpanSizeLookup().setSpanGroupIndexCacheEnabled(true);
        body.addView(grid,new LinearLayout.LayoutParams(-1,0,1)); return adapter;
    }
    private void restoreFocus() {
        if(grid==null) return;
        final boolean restoredScroll=screen.scroll!=null&&grid.getAdapter()!=null&&grid.getAdapter().getItemCount()>0;
        if(restoredScroll) { grid.getLayoutManager().onRestoreInstanceState(screen.scroll);screen.scroll=null; }
        final RecyclerView target=grid; final int focusGeneration=generation; final int requestedJump=screen.jumpIndex;
        final String requestedId=screen.gridFocusId;final int savedIndex=screen.gridFocusIndex,savedOffset=screen.gridFocusOffset;
        grid.post(()-> {
            if(grid!=target||focusGeneration!=generation||pageControls!=null&&pageControls.hasFocus()) return;
            if(requestedJump<0&&requestedId.isEmpty()&&target instanceof LibraryGrid&&(((LibraryGrid)target).userNavigated()||((LibraryGrid)target).headerFocused()||((LibraryGrid)target).hasPendingNavigation()))return;
            if(requestedJump<0&&!requestedId.isEmpty()&&target.getAdapter() instanceof MediaAdapter) {
                if(!requestedId.equals(screen.gridFocusId)) return;
                MediaAdapter adapter=(MediaAdapter)target.getAdapter();if(adapter.items.isEmpty()) { if(adapter.fresh&&pageControls!=null) pageControls.focusAvailable();return; }
                int found=-1;for(int i=0;i<adapter.items.size();i++) if(requestedId.equals(adapter.items.get(i).optString("Id"))) { found=i;break; }
                final int index=found>=0?found:Math.max(0,Math.min(savedIndex,adapter.items.size()-1));
                final Runnable[] attempt={null};final RecyclerView.OnChildAttachStateChangeListener[] listener={null};
                listener[0]=new RecyclerView.OnChildAttachStateChangeListener() {
                    public void onChildViewAttachedToWindow(View view) { target.post(attempt[0]); }
                    public void onChildViewDetachedFromWindow(View view) { }
                };
                attempt[0]=()-> {
                    if(grid!=target||generation!=focusGeneration||!requestedId.equals(screen.gridFocusId)||pageControls!=null&&pageControls.hasFocus()) { target.removeOnChildAttachStateChangeListener(listener[0]);return; }
                    if(target.hasPendingAdapterUpdates()) return;
                    int current=-1;for(int i=0;i<adapter.items.size();i++) if(requestedId.equals(adapter.items.get(i).optString("Id"))) { current=i;break; }
                    if(current<0) current=Math.max(0,Math.min(savedIndex,adapter.items.size()-1));
                    RecyclerView.ViewHolder holder=target.findViewHolderForAdapterPosition(current);
                    if(holder==null) { if(!target.isLayoutRequested()) target.scrollToPosition(current);return; }
                    if(holder.itemView.requestFocus()) { if(target.getLayoutManager() instanceof LinearLayoutManager) ((LinearLayoutManager)target.getLayoutManager()).scrollToPositionWithOffset(current,savedOffset);if(adapter.serverCommitted){screen.gridFocusId="";screen.gridFocusIndex=-1;}target.removeOnChildAttachStateChangeListener(listener[0]); }
                };
                target.addOnChildAttachStateChangeListener(listener[0]);
                if(!restoredScroll&&target.findViewHolderForAdapterPosition(index)==null) target.scrollToPosition(index);
                target.post(attempt[0]);return;
            }
            if(requestedJump>=0) {
            if(screen.jumpIndex!=requestedJump) return;
            int index=requestedJump; if(target.getAdapter()==null||index>=target.getAdapter().getItemCount()) return;
            target.scrollToPosition(index);
            Runnable focus=()-> { if(grid!=target||focusGeneration!=generation||screen.jumpIndex!=requestedJump||pageControls!=null&&pageControls.hasFocus()) return; RecyclerView.ViewHolder holder=target.findViewHolderForAdapterPosition(index);if(holder!=null) holder.itemView.requestFocus(); };
            target.addOnLayoutChangeListener(new View.OnLayoutChangeListener() { @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob) { target.removeOnLayoutChangeListener(this);focus.run(); } }); target.post(focus); return;
        } View existing=target.findFocus();if(existing!=null&&existing!=target) return;
        if(target.getChildCount()>0) target.getChildAt(0).requestFocus();
        else if(target.getAdapter()!=null&&target.getAdapter().getItemCount()>0) {
            // Committed list data can precede the first attached card. A nonempty
            // library must wait for layout instead of focusing its page controls.
            target.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
                private boolean posted;
                public void onChildViewAttachedToWindow(View view) {
                    if(posted)return;posted=true;
                    target.post(()-> {
                        posted=false;
                        View current=target.findFocus();
                        if(target instanceof LibraryGrid&&((LibraryGrid)target).userNavigated()){target.removeOnChildAttachStateChangeListener(this);return;}
                        if(grid!=target||generation!=focusGeneration||drawerOpen||pageControls!=null&&pageControls.hasFocus()||current!=null&&current!=target) {target.removeOnChildAttachStateChangeListener(this);return;}
                        if(target.getChildCount()>0&&target.getChildAt(0).requestFocus())target.removeOnChildAttachStateChangeListener(this);
                    });
                }
                public void onChildViewDetachedFromWindow(View view) {}
            });
            target.requestLayout();
        } else if(target.getAdapter() instanceof MediaAdapter&&((MediaAdapter)target.getAdapter()).serverCommitted) {if(pageControls==null||!pageControls.focusAvailable())if(target instanceof LibraryGrid)((LibraryGrid)target).focusEmptyHeader();} });
    }
    private void home() {
        final List<String> pinned=app.settings.getBoolean("genreRows",true)?HomeGenres.read(app.settings,app.account):new ArrayList<>();
        grid=new RecyclerView(this) {
            @Override public boolean requestChildRectangleOnScreen(View child,android.graphics.Rect rect,boolean immediate) { return false; }
        }; grid.setDefaultFocusHighlightEnabled(false);grid.setLayoutManager(new LinearLayoutManager(this) {
            @Override public boolean onRequestChildFocus(RecyclerView parent,RecyclerView.State state,View child,View focused) { return true; }
            @Override public boolean requestChildRectangleOnScreen(RecyclerView parent,View child,android.graphics.Rect rect,boolean immediate,boolean keepFocusedChildVisible) { return false; }
        }); grid.setItemAnimator(null); grid.setItemViewCacheSize(1);
        final HomeAdapter[] holder=new HomeAdapter[1];
        HomeAdapter adapter=new HomeAdapter(app.images,pinned,(j,row)-> { if(holder[0].libraries(row)) show(new Screen("browse",j.optString("Name"),viewTypes(j),j.optString("Id"),j),true); else if(row<2) play(j,row==0?Json.position(j):0); else open(j); },row->{
            if(row==0) special(I18n.text("Weiterschauen"),"resume"); else if(row==1) special(I18n.text("Als Nächstes"),"next");
            else if(holder[0].latest(row)||HomeAdapter.recommendation(row)) show(new Screen("recommendations",holder[0].labels.get(row),null,null,Json.obj("Items",new JSONArray(holder[0].rows.get(row)))),true);
            else if(row>=HomeAdapter.GENRE_START) show(new Screen("genre",pinned.get(row-HomeAdapter.GENRE_START),"Movie,Series",pinned.get(row-HomeAdapter.GENRE_START),null),true);
            else show(new Screen("browse",I18n.text("Filme"),"Movie",null,null),true);
        },this::homeFocus,row->{ setHomeFocusMode(row); holder[0].requestRow(row); }); holder[0]=adapter; adapter.onActions(this::itemActions); adapter.onOpenMenu(()->setDrawer(true));
        adapter.configure(app.settings,app.account,pinned,app.settings.getBoolean("homeLibraries",false),views);
        final boolean restored=adapter.restore(screen.homeState);
        adapter.bannerAllowed(()->importActive&&!drawerOpen&&screen!=null&&screen.kind.equals("home")&&app.api==app.images.api);
        grid.setAdapter(adapter);adapter.libraries(views); body.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        final LinearLayout homeBody=body;
        adapter.pairSizeChanged=()-> {if(body==homeBody&&grid!=null&&grid.getAdapter()==adapter)layoutHomeViewport();};
        homeBody.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)-> {if(body==homeBody&&grid!=null&&grid.getAdapter()==adapter&&adapter.pairedViewport(focusedHomeRow))layoutHomeViewport();});
        homeDescription=Ui.column(this); homeDescription.setPadding(Ui.dp(this,5),Ui.dp(this,10),Ui.dp(this,14),0); homeDescription.setVisibility(View.GONE);
        homeFilmTitle=Ui.title(this,"",21); homeFilmTitle.setSingleLine(true); homeFilmTitle.setEllipsize(android.text.TextUtils.TruncateAt.END); homeDescription.addView(homeFilmTitle);
        homeFilmMeta=Ui.text(this,"",11,Ui.MUTED); homeFilmMeta.setSingleLine(true); homeFilmMeta.setEllipsize(android.text.TextUtils.TruncateAt.END); homeDescription.addView(homeFilmMeta); Ui.space(homeDescription,6);
        homeRatings=new RatingsRow(this).singleLine(); homeRatings.reserve(app); homeDescription.addView(homeRatings); Ui.space(homeDescription,6);
        homeFilmOverview=Ui.text(this,"",14,0xffdddddf); homeFilmOverview.setMaxLines(3); homeFilmOverview.setEllipsize(android.text.TextUtils.TruncateAt.END); homeDescription.addView(homeFilmOverview,new LinearLayout.LayoutParams(-1,0,1));
        homeFilmOverview.addOnLayoutChangeListener((view,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom)-> {
            int lines=Math.max(1,Math.min(5,(bottom-top-homeFilmOverview.getPaddingTop()-homeFilmOverview.getPaddingBottom())/Math.max(1,homeFilmOverview.getLineHeight())));
            if(homeFilmOverview.getMaxLines()!=lines) homeFilmOverview.setMaxLines(lines);
        });
        body.addView(homeDescription,new LinearLayout.LayoutParams(-1,0,1));
        final Api api=app.api; final Library db=app.library; final int g=generation; final boolean[] fresh=new boolean[HomeAdapter.GENRE_START+pinned.size()];
        final long cacheQueued=SystemClock.elapsedRealtime();
        final List<List<JSONObject>> restoredRows=restored?new ArrayList<>(adapter.rows):null;
        app.cacheIo.execute(()-> {
            if(restored) {
                if(g!=generation||isFinishing()) return;
                List<List<JSONObject>> snapshots=new ArrayList<>();
                for(int row=0;row<restoredRows.size();row++) snapshots.add(adapter.libraries(row)||adapter.banner(row)||adapter.latest(row)?Collections.emptyList():restoredRows.get(row));
                List<List<JSONObject>> currentRows=db.latestRows(snapshots);
                for(int i=0;i<restoredRows.size();i++) {
                    if(g!=generation||isFinishing()) return;
                    int row=i;List<JSONObject> snapshot=restoredRows.get(row);
                    if(adapter.libraries(row)||adapter.banner(row)||adapter.latest(row)||snapshot.isEmpty()) continue;
                    List<JSONObject> current=currentRows.get(row);
                    runOnUiThread(()-> {if(g==generation&&!fresh[row]&&adapter.rows.get(row)==snapshot) adapter.update(row,current);});
                }
                return;
            }
            for(int i=0;i<fresh.length;i++) {
                if(g!=generation||isFinishing()) return;
                if(HomeAdapter.recommendation(i)) continue;
                int row=i; List<JSONObject> cached=new ArrayList<>(); String stored=db.state(row<2?"home-"+row:"homeGenre-"+pinned.get(row-HomeAdapter.GENRE_START));
                try { if(!stored.isEmpty()) cached=list(new JSONArray(stored)); } catch(JSONException ignored) {}
                if(cached.isEmpty()&&row==0) cached=db.resumable(null,null,18,0);
                if(row==0) { List<JSONObject> decorated=new ArrayList<>(); for(JSONObject current:db.withCompanionItems(cached)) if(Json.inContinue(current)) decorated.add(current); cached=decorated; }
                if(cached.isEmpty()&&row>=HomeAdapter.GENRE_START) cached=db.randomGenreMovies(pinned.get(row-HomeAdapter.GENRE_START),18);
                List<JSONObject> data=cached; runOnUiThread(()-> { if(g==generation&&!fresh[row]) { adapter.update(row,data); android.util.Log.i("LowfinHome","Cached shelf "+row+": "+data.size()+" items after "+(SystemClock.elapsedRealtime()-cacheQueued)+" ms"); } });
            }
            if(g!=generation||isFinishing()) return;
            try { String stored=db.state("homeRecommendations"); if(!stored.isEmpty()) { List<JSONObject> cachedRecommendations=HomeRecommendations.select(new JSONArray(stored)); runOnUiThread(()-> { if(g==generation&&!fresh[2]) adapter.recommendations(cachedRecommendations); }); } } catch(Exception ignored) { }
        });
        final long[] lastRefresh={0},lastGenreRefresh={restored?SystemClock.elapsedRealtime():0},lastRecommendationRefresh={restored?SystemClock.elapsedRealtime():0};
        // UI-thread state: fresh progress wins before recommendation/genre writes.
        final int[] primaryPending={0};
        final List<Runnable> pendingStores=new ArrayList<>();
        final Set<String> latestCached=new HashSet<>(),latestFresh=new HashSet<>(),latestLoading=new HashSet<>();
        homeLatestReload=()-> {
            if(g!=generation||isFinishing()||app.api!=api)return;
            adapter.latestLibraries(app.settings,api.account,views);
            for(Map.Entry<Integer,JSONObject> entry:adapter.latestLibraries().entrySet()) {
                final int row=entry.getKey();final JSONObject view=entry.getValue();final String id=view.optString("Id"),key=HomeLatest.cache(id);
                if(latestCached.add(id))app.cacheIo.execute(()-> {try {
                    String saved=db.state(key);if(saved.isEmpty())return;List<JSONObject> old=list(new JSONArray(saved));List<String> ids=new ArrayList<>();for(JSONObject item:old)ids.add(item.optString("Id"));
                    Map<String,JSONObject> current=db.itemsById(ids);List<JSONObject> cached=new ArrayList<>();for(JSONObject item:old)if(current.containsKey(item.optString("Id")))cached.add(current.get(item.optString("Id")));
                    runOnUiThread(()-> {if(g==generation&&app.api==api&&adapter.latest(row)&&!latestFresh.contains(id))adapter.update(row,cached);});
                }catch(Exception ignored) {}});
                long last=adapter.latestChecked.getOrDefault(id,0L);
                if(lastRefresh[0]==0||primaryPending[0]!=0||latestLoading.contains(id)||last>0&&SystemClock.elapsedRealtime()-last<120000)continue;
                latestLoading.add(id);
                app.latestIo.execute(()-> {long began=SystemClock.elapsedRealtime();try {
                    if(g!=generation||app.api!=api)return;
                    List<JSONObject> data=HomeLatest.load(api,db,view);JSONArray stored=new JSONArray(data);
                    if(g!=generation||app.api!=api)return;
                    db.put(stored,System.currentTimeMillis());db.state(key,stored.toString());
                    runOnUiThread(()-> {if(g==generation&&app.api==api&&adapter.latest(row)) {latestFresh.add(id);adapter.update(row,data);app.diagnostics.record(Diagnostics.Event.HOME_LATEST,SystemClock.elapsedRealtime()-began,data.size(),row,0);}});
                }catch(Exception ignored) { /* Keep the persistent shelf available offline. */ }
                finally {runOnUiThread(()-> {latestLoading.remove(id);if(g==generation)adapter.latestChecked.put(id,SystemClock.elapsedRealtime());});}});
            }
        };
        homeLatestReload.run();
        final Runnable supplementary=()-> {
            if(g!=generation||isFinishing()||app.api!=api) return;
            if(homeLatestReload!=null)homeLatestReload.run();
            if(lastRecommendationRefresh[0]==0||SystemClock.elapsedRealtime()-lastRecommendationRefresh[0]>120000) {
                lastRecommendationRefresh[0]=SystemClock.elapsedRealtime();
                app.io.execute(()-> { if(g!=generation) return; try {
                    List<JSONObject> recommendations=HomeRecommendations.load(api);
                    for(JSONObject bucket:recommendations) db.put(Json.array(bucket,"Items"),System.currentTimeMillis());
                    db.state("homeRecommendations",new JSONArray(recommendations).toString());
                    runOnUiThread(()-> { if(g==generation&&!isFinishing()) { fresh[2]=true; adapter.recommendations(recommendations); app.channels.publish(); } });
                } catch(Exception ignored) { /* Account-scoped cached recommendations remain visible offline. */ } });
            }
            if(lastGenreRefresh[0]==0||SystemClock.elapsedRealtime()-lastGenreRefresh[0]>120000) {
                lastGenreRefresh[0]=SystemClock.elapsedRealtime();
                for(int i=0;i<pinned.size();i++) { final int row=HomeAdapter.GENRE_START+i; final String genre=pinned.get(i);
                    app.io.execute(()-> { if(g!=generation) return; try {
                        JSONArray items=Json.array(api.get("/Users/"+api.account.user+"/Items","Recursive",true,"IncludeItemTypes","Movie","Genres",genre,"SortBy","Random","Limit",18,"Fields","Overview,Genres,ProviderIds,ParentId,PrimaryImageAspectRatio"),"Items");
                        db.put(items,System.currentTimeMillis()); db.state("homeGenre-"+genre,items.toString()); List<JSONObject> data=list(items);
                        runOnUiThread(()-> { if(g==generation) { fresh[row]=true; adapter.update(row,data); } });
                    } catch(Exception ignored) { /* Preserve the cached random selection. */ } });
                }
            }
        };
        final Runnable secondary=()-> {
            if(g!=generation||isFinishing()||app.api!=api) {pendingStores.clear();return;}
            for(Runnable store:pendingStores)app.cacheIo.execute(store);
            pendingStores.clear();supplementary.run();
        };
        homeReload=()-> {
            if(primaryPending[0]!=0||SystemClock.elapsedRealtime()-lastRefresh[0]<1500&&lastRefresh[0]!=0) return; lastRefresh[0]=SystemClock.elapsedRealtime();
            primaryPending[0]=2;
            // An unresponsive progress endpoint must not starve the rest of Home.
            handler.postDelayed(secondary,5000);
            final CompanionApi resumeCompanion=app.companion;
            for(int i=0;i<2;i++) { final int row=i; final long queued=SystemClock.elapsedRealtime();
                app.homeIo.execute(()-> {
                    if(g!=generation||isFinishing()||app.api!=api) return;
                    long started=SystemClock.elapsedRealtime();
                    try {
                        JSONObject response;
                        if(row==0) response=api.get("/Users/"+api.account.user+"/Items/Resume","MediaTypes","Video","Limit",18,"Fields","Overview,ParentId,PrimaryImageAspectRatio");
                        else response=api.get("/Shows/NextUp","UserId",api.account.user,"Limit",18,"Fields","Overview,ParentId,PrimaryImageAspectRatio","EnableResumable",false);
                        long received=SystemClock.elapsedRealtime();
                        JSONArray a=Json.array(response,"Items");
                        // Resume reconciliation needs fresh native user data in the database first.
                        // Next Up has no reconciliation dependency and can render before persistence.
                        if(row==0) db.put(a,System.currentTimeMillis());
                        long stored=SystemClock.elapsedRealtime();
                        List<JSONObject> loaded=list(a);
                        if(row==0&&resumeCompanion!=null&&app.api==api) loaded=resumeCompanion.mergeResume(loaded,18);
                        final List<JSONObject> data=loaded;
                        long reconciled=SystemClock.elapsedRealtime();
                        runOnUiThread(()-> { if(g==generation&&!isFinishing()&&app.api==api) { fresh[row]=true;adapter.updateProgress(row,data);app.diagnostics.record(row==0?Diagnostics.Event.HOME_RESUME:Diagnostics.Event.HOME_NEXT,started-queued,received-started,stored-received,reconciled-stored);android.util.Log.i("LowfinHome","Fresh shelf "+row+": "+data.size()+" items after "+(SystemClock.elapsedRealtime()-queued)+" ms (queue="+(started-queued)+", network="+(received-started)+", store="+(stored-received)+", companion="+(reconciled-stored)+")"); } });
                        runOnUiThread(()-> {
                            if(g!=generation||isFinishing()||app.api!=api)return;
                            pendingStores.add(()-> {
                                if(app.api!=api||g!=generation) return;
                                try {
                                    if(row==1) db.put(a,System.currentTimeMillis());
                                    db.state("home-"+row,new JSONArray(data).toString());
                                } catch(Exception ignored) { /* A cache failure must not discard a fresh visible shelf. */ }
                                finally { if(app.api==api) app.channels.publish(); }
                            });
                        });
                    } catch(Exception ignored) { /* Cached shelves remain usable offline. */ }
                    finally { runOnUiThread(()-> {
                        if(--primaryPending[0]!=0)return;
                        handler.removeCallbacks(secondary);secondary.run();
                    }); }
                });
            }
        }; int initialRow=restored?screen.homeState.row:adapter.firstRow();
        if(restored) {setHomeFocusMode(initialRow);adapter.restoreRow(initialRow);}else adapter.requestRow(initialRow);
        homeReload.run();
        if(startupPending) {
            startupPending=false;
            if(app.settings.getBoolean("startupLogo",true)) {
                startupOverlay=new StartupOverlay(this,contentStage,()->g==generation&&fresh[0]&&fresh[1]&&adapter.startupReady());root.addView(startupOverlay,new FrameLayout.LayoutParams(-1,-1));
            }
        }
    }
    private void setHomeFocusMode(int row) {
        if(grid==null||homeDescription==null||screen==null||!screen.kind.equals("home")) return;
        if(focusedHomeRow==row) return;
        boolean genre=((HomeAdapter)grid.getAdapter()).feature(row)&&app.settings.getBoolean("singleShelf",true); boolean changed=((HomeAdapter)grid.getAdapter()).feature(focusedHomeRow)!=genre; focusedHomeRow=row;
        ((HomeAdapter)grid.getAdapter()).setFocusedShelf(row);
        layoutHomeViewport();
        homeDescription.setVisibility(genre?View.VISIBLE:View.GONE);
        if(genre) { Motion.enterFromBottom(homeDescription); if(!ScrollMotion.enabled(grid)) ((LinearLayoutManager)grid.getLayoutManager()).scrollToPositionWithOffset(((HomeAdapter)grid.getAdapter()).position(row),0); }
        else if(changed&&detailBackdrop!=null) { focusedHomeId=""; detailBackdrop.setTag(null); detailBackdrop.setImageDrawable(null); }
    }
    private void layoutHomeViewport() {
        if(grid==null||!(grid.getAdapter() instanceof HomeAdapter)||screen==null||!screen.kind.equals("home"))return;
        HomeAdapter adapter=(HomeAdapter)grid.getAdapter();boolean pair=adapter.pairedViewport(focusedHomeRow),feature=adapter.feature(focusedHomeRow)&&app.settings.getBoolean("singleShelf",true);
        int height=pair?Math.min(adapter.pairHeight(),body.getHeight()>0?body.getHeight():adapter.pairHeight()):feature?Ui.dp(this,244):0;
        float weight=pair||feature?0:1;LinearLayout.LayoutParams size=(LinearLayout.LayoutParams)grid.getLayoutParams();
        if(size.height!=height||size.weight!=weight) {size.height=height;size.weight=weight;grid.setLayoutParams(size);}
        int gravity=Gravity.START|(pair?Gravity.CENTER_VERTICAL:Gravity.TOP);
        if(body.getGravity()!=gravity)body.setGravity(gravity);
        View content=(View)body.getParent();int top=Ui.dp(this,pair?20:22),bottom=Ui.dp(this,pair?20:18);
        if(content.getPaddingTop()!=top||content.getPaddingBottom()!=bottom)content.setPadding(content.getPaddingLeft(),top,content.getPaddingRight(),bottom);
        if(grid.getClipToPadding()!=pair)grid.setClipToPadding(pair);
    }
    private void homeFocus(JSONObject film,int row) {
        if(row<0||screen==null||!screen.kind.equals("home")) return;
        boolean sameFilm=row==focusedHomeRow&&film!=null&&film.optString("Id").equals(focusedHomeId);
        setHomeFocusMode(row); if(sameFilm) return;
        if(homeBackdropUpdate!=null) handler.removeCallbacks(homeBackdropUpdate);
        if(!((HomeAdapter)grid.getAdapter()).feature(row)) return;
        focusedHomeId=film==null?"":film.optString("Id");
        if(film==null) { if(homeRatings!=null) homeRatings.clear(); homeFilmTitle.setText(I18n.text("Keine Filme in dieser Reihe")); homeFilmMeta.setText(""); homeFilmOverview.setText(""); if(detailBackdrop!=null) detailBackdrop.setImageDrawable(null); return; }
        renderHomeFilm(film); if(ratingFocusUpdate!=null) handler.removeCallbacks(ratingFocusUpdate); final RatingsRow badges=homeRatings; final int ratingGeneration=generation;
        badges.prepare(app,film); ratingFocusUpdate=()-> { if(ratingGeneration==generation&&film.optString("Id").equals(focusedHomeId)) badges.load(app,film); }; handler.postDelayed(ratingFocusUpdate,250);
        final int g=generation; final String id=focusedHomeId; final Images images=app.images;
        homeBackdropUpdate=()-> { if(g==generation&&id.equals(focusedHomeId)&&focusedHomeRow>=2&&detailBackdrop!=null) images.backdrop(detailBackdrop,film); };
        handler.postDelayed(homeBackdropUpdate,180);
    }
    private void renderHomeFilm(JSONObject film) {
        homeFilmTitle.setText(film.optString("Name"));
        List<String> facts=new ArrayList<>(); if(film.optInt("ProductionYear")>0) facts.add(""+film.optInt("ProductionYear"));
        if(film.optLong("RunTimeTicks")>0) facts.add(film.optLong("RunTimeTicks")/600000000+" min");
        if(!film.optString("OfficialRating").isEmpty()) facts.add(film.optString("OfficialRating")); String genreText=Json.genres(film); if(!genreText.isEmpty()) facts.add(genreText); homeFilmMeta.setText(String.join("  ·  ",facts));
        homeFilmOverview.setText(overviewText.render(film.optString("Overview",I18n.text("Keine Beschreibung vorhanden"))));
    }
    private void recommendationItems() {
        MediaAdapter adapter=cards(false); adapter.set(list(Json.array(screen.item,"Items"))); restoreFocus();
    }
    private void special(String title,String kind) {
        Screen s=new Screen("search",title,kind,null,null); show(s,true);
    }
    private void browse() {
        final Screen s=screen;final int limit=pageSize(s);
        final List<View> topControls=new ArrayList<>();
        if("Series".equals(s.type))topControls.addAll(seriesControls(s,false));
        TextView note=note(I18n.text("Wird geladen …")); MediaAdapter adapter=cards(false); pager();
        addLetterButton(adapter);
        ((LibraryGrid)grid).topControls(topControls.toArray(new View[0]));
        final Api api=app.api; final Library db=app.library;
        async(adapter,()->db.browse(s.type,s.parent,null,s.page*limit,limit+1),null);
        async(adapter,()-> { JSONArray a=Json.array(api.items(s.page*limit,limit+1,s.type,s.parent,null),"Items"); long stamp=System.currentTimeMillis(),storeStarted=app.diagnostics.enabled()?SystemClock.elapsedRealtime():-1;
            db.put(a,stamp,s.parent);if(storeStarted>=0)app.diagnostics.record(Diagnostics.Event.LIBRARY_STORE,SystemClock.elapsedRealtime()-storeStarted,a.length(),s.parent==null?0:1,0);return list(a); },note);
    }
    private List<View> seriesControls(Screen selected,boolean started) {
        LinearLayout tabs=Ui.row(this);tabs.setClipChildren(false);tabs.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),Ui.dp(this,5));
        Button all=LibraryHeader.button(this,I18n.text("Alle Serien"),!started,false,()->{if(started){if(!history.isEmpty()&&history.peek().kind.equals("browse")&&Objects.equals(history.peek().parent,selected.parent))onBackPressed();else show(new Screen("browse",selected.title,"Series",selected.parent,null),false);}});
        Button resume=LibraryHeader.button(this,I18n.text("Weiterschauen"),started,false,()->{if(!started)show(new Screen("seriesResume",selected.title,null,selected.parent,null),true);});Ui.addButton(tabs,all);Ui.addButton(tabs,resume);body.addView(tabs);return Arrays.asList(all,resume);
    }
    private void addLetterButton(MediaAdapter adapter) {
        Button jump=LibraryHeader.button(this,I18n.resource(R.string.jump_to_letter),false,true,()->letterMenu());jump.setFocusable(false);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,Ui.dp(this,34));params.setMargins(Ui.dp(this,16),0,0,0);heading.addView(jump,params);
        if(grid instanceof LibraryGrid) ((LibraryGrid)grid).letterShortcut(jump);
        final RecyclerView target=grid;final int g=generation;
        final boolean firstEntry=screen.scroll==null&&screen.gridFocusId.isEmpty()&&screen.jumpIndex<0;
        target.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            public void onGlobalLayout() {
                if(grid!=target||generation!=g) { target.getViewTreeObserver().removeOnGlobalLayoutListener(this);return; }
                if(adapter.getItemCount()==0||target.hasPendingAdapterUpdates()) return;
                if(firstEntry&&target instanceof LibraryGrid&&((LibraryGrid)target).userNavigated()){target.getViewTreeObserver().removeOnGlobalLayoutListener(this);return;}
                if(firstEntry) {
                    RecyclerView.ViewHolder first=target.findViewHolderForAdapterPosition(0);
                    if(first==null||!first.itemView.requestFocus()) return;
                } else if(!target.hasFocus()) return;
                // LibraryGrid enables this only for an explicit Up from row one.
                target.getViewTreeObserver().removeOnGlobalLayoutListener(this);
            }
        });
    }
    private void letterMenu() {
        LinearLayout content=Ui.column(this);content.setPadding(Ui.dp(this,8),Ui.dp(this,8),Ui.dp(this,8),Ui.dp(this,8));
        GridLayout letters=new GridLayout(this);letters.setColumnCount(7);content.addView(letters,new LinearLayout.LayoutParams(-1,-2));
        final AlertDialog[] dialog={null};
        for(int i=0;i<27;i++) { final String letter=i==0?"#":String.valueOf((char)('A'+i-1));Button key=Ui.quiet(this,letter,()-> { dialog[0].dismiss();jumpToLetter(letter); });Ui.fixedFocus(key);
            GridLayout.LayoutParams params=new GridLayout.LayoutParams(GridLayout.spec(i/7),GridLayout.spec(i%7,1f));params.width=0;params.height=Ui.dp(this,42);params.setMargins(Ui.dp(this,3),Ui.dp(this,3),Ui.dp(this,3),Ui.dp(this,3));letters.addView(key,params);
        }
        TextView hint=Ui.text(this,I18n.resource(R.string.jump_letter_hint),12,Ui.MUTED);content.addView(hint);
        dialog[0]=LowfinDialog.builder(this).setTitle(I18n.resource(R.string.jump_to_letter)).setView(content).setNegativeButton(I18n.text("Abbrechen"),null).show();letters.getChildAt(0).requestFocus();
    }
    private void jumpToLetter(String letter) {
        final Screen selected=screen;final int limit=pageSize(selected);final int g=generation;final Api api=app.api;final Library db=app.library;
        app.navigationIo.execute(()-> {
            int offset;
            try { offset=api.letterOffset(selected.type,selected.parent,letter); }
            catch(Exception error) { if(error instanceof Api.Failure&&(((Api.Failure)error).status==401||((Api.Failure)error).status==403)) { runOnUiThread(()-> { if(g==generation) toast(error.getMessage()); });return; } offset=db.letterOffset(selected.type,selected.parent,letter); }
            final int target=offset;
            runOnUiThread(()-> { if(g!=generation||screen!=selected||app.api!=api||isFinishing()) return;if(target<0) { toast(I18n.resource(R.string.jump_letter_empty));return; }
                selected.page=target/limit;selected.jumpIndex=target%limit;selected.scroll=null;generation++;shell(selected.title);browse();
            });
        });
    }
    private void seriesResume() {
        final Screen selected=screen;final Api api=app.api;final Library db=app.library;final int g=generation;
        List<View> controls=seriesControls(selected,true);
        ContinueGrid shelves=new ContinueGrid(this);grid=shelves;grid.setLayoutManager(new LinearLayoutManager(this) {
            @Override public boolean onRequestChildFocus(RecyclerView parent,RecyclerView.State state,View child,View focused){return true;}
            @Override public boolean requestChildRectangleOnScreen(RecyclerView parent,View child,android.graphics.Rect rect,boolean immediate,boolean keepFocusedChildVisible){return false;}
        });grid.setItemAnimator(null);
        final HomeAdapter[] holder=new HomeAdapter[1];
        HomeAdapter adapter=new HomeAdapter(app.images,Collections.emptyList(),(item,row)->play(item,row==0?Json.position(item):0),
            row->show(new Screen("seriesContinueItems",selected.title+" · "+I18n.text(row==0?"Fortsetzen":"Als Nächstes"),row==0?"resume":"next",selected.parent,null),true),
            (item,row)->{focusedHomeRow=row;shelves.enterRows();},row->holder[0].requestRow(row));holder[0]=adapter;
        adapter.libraryContinue(()->shelves.enterHeader(controls.get(1)));adapter.onActions(this::itemActions);adapter.onOpenMenu(()->setDrawer(true));
        boolean restored=adapter.restore(selected.homeState);grid.setAdapter(adapter);body.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        shelves.topControls(controls,()->setDrawer(true));
        if(restored) {focusedHomeRow=selected.homeState.row;adapter.restoreRow(focusedHomeRow);}
        LibraryContinue source=new LibraryContinue(api,db,app.companion,selected.parent);
        final boolean[] fresh={false,false},loading={false,false},cached={restored,restored};
        libraryContinueReload=()-> {
            if(g!=generation||app.api!=api)return;
            for(int index=0;index<2;index++) {final int row=index;if(loading[row])continue;loading[row]=true;
                app.navigationIo.execute(()-> {
                    if(!cached[row]) {cached[row]=true;try {List<JSONObject> saved=source.cached(row==1,0,18);runOnUiThread(()-> {if(g==generation&&app.api==api&&!fresh[row])adapter.update(row,saved);});}catch(Exception ignored){}}
                    try {List<JSONObject> data=source.load(row==1,0,18);runOnUiThread(()-> {if(g==generation&&app.api==api){fresh[row]=true;adapter.update(row,data);}});}
                    catch(Exception error) {runOnUiThread(()-> {if(g==generation&&app.api==api&&adapter.rows.get(row).isEmpty())toast(I18n.text("Server nicht erreichbar. Gespeicherte Bibliothek bleibt verfügbar."));});}
                    finally {runOnUiThread(()-> {loading[row]=false;if(g==generation&&!drawerOpen&&!loading[0]&&!loading[1])shelves.focusEmptyHeader();});}
                });
            }
        };
        libraryContinueReload.run();
    }

    private void seriesContinueItems() {
        final Screen selected=screen;final int limit=pageSize(selected);final boolean next="next".equals(selected.type);
        TextView status=note(I18n.text("Wird geladen …"));MediaAdapter adapter=cards(false);pager();
        LibraryContinue source=new LibraryContinue(app.api,app.library,app.companion,selected.parent);
        async(adapter,()->source.cached(next,selected.page*limit,limit+1),null);
        async(adapter,()->source.load(next,selected.page*limit,limit+1),status);
    }
    private void genres() {
        TextView note=note(I18n.text("Genres werden geladen …")); grid=new RecyclerView(this); grid.setLayoutManager(ScrollMotion.grid(this,3)); grid.setItemAnimator(null);
        GenreAdapter adapter=new GenreAdapter(genre->show(new Screen("genre",genre.optString("Name"),"Movie,Series",genre.optString("Name"),genre),true)); grid.setAdapter(adapter); body.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        final Api api=app.api; final Library db=app.library; final int g=generation; final boolean[] fresh={false};
        app.io.execute(()-> {
            List<JSONObject> saved=db.genres(); try { String state=db.state("genres"); if(!state.isEmpty()) saved=list(new JSONArray(state)); } catch(JSONException ignored) {}
            List<JSONObject> cached=saved; runOnUiThread(()-> { if(g==generation&&!fresh[0]) { adapter.set(cached); if(!cached.isEmpty()) note.setText(""); restoreFocus(); } });
            try { List<JSONObject> all=new ArrayList<>(); int offset=0;
                while(true) { JSONObject response=api.get("/Genres","UserId",api.account.user,"IncludeItemTypes","Movie,Series","StartIndex",offset,"Limit",200,"SortBy","SortName","SortOrder","Ascending","EnableImages",false); JSONArray page=Json.array(response,"Items"); all.addAll(list(page)); offset+=page.length(); if(page.length()==0||offset>=response.optInt("TotalRecordCount",offset)) break; }
                db.state("genres",new JSONArray(all).toString()); runOnUiThread(()-> { if(g==generation) { fresh[0]=true; adapter.set(all); note.setText(all.isEmpty()?I18n.text("Keine Genres gefunden"):""); restoreFocus(); } });
            } catch(Exception e) { runOnUiThread(()-> { if(g==generation) note.setText(adapter.items.isEmpty()?I18n.text("Keine gespeicherten Genres · Server nicht erreichbar"):I18n.text("Gespeicherte Genres")); }); }
        });
    }
    private void genreItems() {
        final Screen s=screen;
        TextView note=note(I18n.text("Titel werden geladen …")); MediaAdapter adapter=cards(false); pager(); final Api api=app.api; final Library db=app.library;
        async(adapter,()->db.genreItems(s.parent,s.page*PAGE,PAGE+1),null);
        async(adapter,()-> { JSONArray items=Json.array(api.get("/Users/"+api.account.user+"/Items","Recursive",true,"IncludeItemTypes","Movie,Series","Genres",s.parent,"StartIndex",s.page*PAGE,"Limit",PAGE+1,"SortBy","SortName","SortOrder","Ascending","Fields","Overview,Genres,PrimaryImageAspectRatio"),"Items"); db.put(items,System.currentTimeMillis()); return list(items); },note);
    }
    private void chooseChannelLibraries(String type) {
        if(views.isEmpty()) { toast(I18n.text("Bibliotheken werden geladen. Bitte gleich erneut öffnen.")); loadViews(); return; }
        List<JSONObject> available=new ArrayList<>(); for(JSONObject view:views) if(!view.optString("CollectionType").equals("livetv")) available.add(view);
        List<String> saved=ChannelLibraries.selection(app.settings,app.account,type),chosen=new ArrayList<>();
        String[] labels=new String[available.size()]; boolean[] checked=new boolean[labels.length];
        for(int i=0;i<labels.length;i++) { JSONObject view=available.get(i); labels[i]=view.optString("Name"); checked[i]=saved==null||saved.contains(view.optString("Id")); if(checked[i]) chosen.add(view.optString("Id")); }
        Account account=app.account;
        ScrollView selectionScroll=new ScrollView(this); LinearLayout selectionRows=Ui.column(this); int selectionPadding=Ui.dp(this,12); selectionRows.setPadding(selectionPadding,selectionPadding,selectionPadding,selectionPadding); selectionScroll.addView(selectionRows);
        for(int i=0;i<labels.length;i++) { final int index=i; Ui.space(selectionRows,6); selectionRows.addView(Ui.toggle(this,labels[i],checked[i],on->{ String id=available.get(index).optString("Id"); if(on&&!chosen.contains(id)) chosen.add(id); else if(!on) chosen.remove(id); })); }
        LowfinDialog.builder(this).setTitle((type.equals("Movie")?I18n.text("Film"):I18n.text("Serien"))+I18n.text("-Zeile · Bibliotheken"))
            .setView(selectionScroll)
            .setPositiveButton(I18n.text("Speichern"),(dialog,which)-> { app.settings.edit().putString(ChannelLibraries.key(account,type),new JSONArray(chosen).toString()).apply(); app.channels.publish(); app.channels.refresh(null); })
            .setNeutralButton(I18n.text("Alle Bibliotheken"),(dialog,which)-> { app.settings.edit().remove(ChannelLibraries.key(account,type)).apply(); app.channels.publish(); app.channels.refresh(null); })
            .setNegativeButton(I18n.text("Abbrechen"),null).show();
    }
    private void randomMovieMenu(String parent) {
        LowfinDialog.builder(this).setTitle(I18n.text("Zufälliger Film")).setItems(new String[]{I18n.resource(R.string.random_all_movies),I18n.resource(R.string.random_by_genre)},(dialog,which)-> { if(which==0) randomMovie(parent,null); else randomGenreMenu(parent); }).setNegativeButton(I18n.text("Abbrechen"),null).show();
    }
    private void randomGenreMenu(String parent) {
        final Api api=app.api; final Library db=app.library; final int g=generation;
        app.io.execute(()-> {
            List<String> names=new ArrayList<>();
            try {
                int offset=0;
                while(true) {
                    JSONObject response=api.get("/Genres","UserId",api.account.user,"ParentId",parent,"IncludeItemTypes","Movie","StartIndex",offset,"Limit",200,"SortBy","SortName","SortOrder","Ascending","EnableImages",false);
                    JSONArray page=Json.array(response,"Items"); for(JSONObject genre:list(page)) if(!genre.optString("Name").isEmpty()) names.add(genre.optString("Name"));
                    offset+=page.length(); if(page.length()==0||offset>=response.optInt("TotalRecordCount",offset)) break;
                    if(g!=generation||isFinishing()) return;
                }
            } catch(Exception error) { names=db.movieGenres(parent); }
            String[] labels=new java.util.TreeSet<>(names).toArray(new String[0]);
            runOnUiThread(()-> { if(g!=generation||isFinishing()) return; if(labels.length==0) { toast(I18n.text("Keine Genres gefunden")); return; }
                LowfinDialog.builder(this).setTitle(I18n.resource(R.string.random_by_genre)).setItems(labels,(dialog,which)->randomMovie(parent,labels[which])).setNegativeButton(I18n.text("Abbrechen"),null).show();
            });
        });
    }
    private void randomMovie(String parent,String genre) {
        final Api api=app.api; final Library db=app.library; final int g=generation;
        List<String> names=new ArrayList<>(); if(genre==null&&grid!=null&&grid.getAdapter() instanceof MediaAdapter) for(JSONObject film:((MediaAdapter)grid.getAdapter()).items) if("Movie".equals(film.optString("Type"))) names.add(film.optString("Name"));
        final boolean[] freshNames={false}; MovieSlot slot=new MovieSlot(this,names); AlertDialog roulette=LowfinDialog.builder(this,MovieSlot.dialogWidth(this)).setView(slot).setNegativeButton(I18n.text("Abbrechen"),null).create();
        roulette.setOnDismissListener(dialog->slot.stop()); roulette.show();
        app.cacheIo.execute(()-> { List<JSONObject> cached=db.randomMovies(parent,genre,80); List<String> titles=new ArrayList<>(); for(JSONObject film:cached) titles.add(film.optString("Name")); runOnUiThread(()-> { if(g==generation&&roulette.isShowing()&&!freshNames[0]&&!titles.isEmpty()) slot.setNames(titles); }); });
        app.io.execute(()-> {
            JSONObject chosen=null; List<String> titles=new ArrayList<>();
            try { JSONArray candidates=Json.array(api.get("/Users/"+api.account.user+"/Items","Recursive",true,"IncludeItemTypes","Movie","ParentId",parent,"Genres",genre,"SortBy","Random","Limit",80,"Fields","Overview,Genres,PrimaryImageAspectRatio"),"Items"); List<JSONObject> films=new ArrayList<>(); for(JSONObject candidate:list(candidates)) if("Movie".equals(candidate.optString("Type"))) { films.add(candidate); titles.add(candidate.optString("Name")); } if(!films.isEmpty()) { chosen=films.get(new Random().nextInt(films.size())); db.put(chosen); } }
            catch(Exception e) { List<JSONObject> saved=db.randomMovies(parent,genre,1); chosen=saved.isEmpty()?null:saved.get(0); }
            JSONObject film=chosen; List<String> slotTitles=titles; runOnUiThread(()-> {
                if(g!=generation||isFinishing()||!roulette.isShowing()) { roulette.dismiss(); return; }
                if(film==null) { roulette.dismiss(); toast(I18n.text("Keine Filme in dieser Bibliothek gefunden")); }
                else { freshNames[0]=true; if(!slotTitles.isEmpty()) slot.setNames(slotTitles); else slot.setNames(Collections.singletonList(film.optString("Name"))); slot.finish(film.optString("Name"),()-> { if(g==generation&&!isFinishing()&&roulette.isShowing()) { roulette.dismiss(); open(film); } }); }
            });
        });
    }
    private void pager() {
        pageControls=new PageControls(this,screen.page,direction->{ if(direction<0&&screen.page==0) return; screen.page+=direction; screen.jumpIndex=-1; screen.scroll=null; generation++; shell(screen.title); renderCurrent(); });
        pageControls.attachGrid(grid); body.addView(pageControls);
    }
    private void renderCurrent() { if(screen.kind.equals("person")) person(); else if(screen.kind.equals("seriesResume")) seriesResume(); else if(screen.kind.equals("seriesContinueItems")) seriesContinueItems(); else if(screen.kind.equals("genre")) genreItems(); else if(screen.kind.equals("genres")) genres(); else if(screen.kind.equals("episodes")) episodes(); else if(screen.kind.equals("search")) results(); else browse(); }
    private void open(JSONObject item) {
        if(screen!=null) screen.jumpIndex=-1;
        String type=item.optString("Type");
        if(screen!=null&&(screen.kind.equals("seriesResume")||screen.kind.equals("seriesContinueItems"))&&"Episode".equals(type)) { play(item,"next".equals(screen.type)?0:Json.position(item)); return; }
        if(type.equals("Person")) show(new Screen("person",I18n.resource(R.string.person_title),null,item.optString("Id"),item),true);
        else if(type.equals("Series")) show(new Screen("detail",item.optString("Name"),null,item.optString("Id"),item),true);
        else if(type.equals("BoxSet")) show(new Screen("browse",item.optString("Name"),"Movie,Series",item.optString("Id"),item),true);
        else if(type.equals("Season")) show(new Screen("episodes",item.optString("Name"),"Episode",item.optString("Id"),item),true);
        else if(type.equals("TvChannel")) play(item,0);
        else show(new Screen("detail",Json.label(item),null,null,item),true);
    }
    private void seasons(JSONObject series) {
        LinearLayout controls=Ui.row(this);
        Ui.addButton(controls,Ui.button(this,I18n.text("Seriendetails"),()->show(new Screen("detail",series.optString("Name"),null,null,series),true)));
        TextView count=Ui.text(this,I18n.text("Staffeln"),12,Ui.MUTED); controls.addView(count,new LinearLayout.LayoutParams(0,-2,1));
        EditText number=Ui.input(this,I18n.resource(R.string.season_number_hint),false); number.setTextSize(13); number.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        controls.addView(number,new LinearLayout.LayoutParams(Ui.dp(this,100),Ui.dp(this,36)));
        body.addView(controls); Ui.space(body,8);
        MediaAdapter adapter=cards(false); List<JSONObject> data=adapter.items;
        GridLayoutManager layout=(GridLayoutManager)grid.getLayoutManager(); RecyclerView seasons=grid;
        Ui.addButton(controls,Ui.button(this,I18n.text("Zur Staffel"),()-> { int target; try { target=Integer.parseInt(number.getText().toString()); } catch(Exception e) { return; }
            for(int i=0;i<data.size();i++) if(data.get(i).optInt("IndexNumber")==target) { int pos=i; layout.scrollToPositionWithOffset(pos,0); seasons.post(()-> { View v=layout.findViewByPosition(pos); if(v!=null) v.requestFocus(); }); return; }
            toast(I18n.text("Staffel nicht gefunden"));
        }));
        Ui.editorAction(number,()->controls.getChildAt(controls.getChildCount()-1).performClick());
        final int g=generation; final Api api=app.api; final Library db=app.library; final String id=series.optString("Id"); final boolean[] fresh={false};
        app.cacheIo.execute(()-> {
            if(g!=generation||isFinishing()) return;
            List<JSONObject> cached=db.query("type='Season' AND (parent=? OR series=?)",new String[]{id,id},"episode",500,0);
            runOnUiThread(()-> { if(g==generation&&!fresh[0]) { adapter.set(cached); count.setText(cached.size()+I18n.text(" Staffeln")); restoreFocus(); } });
        });
        app.navigationIo.execute(()-> {
            if(g!=generation||isFinishing()) return;
            try { JSONArray a=Json.array(api.get("/Shows/"+id+"/Seasons","UserId",api.account.user,"Fields","Overview,ParentId,RecursiveItemCount,PrimaryImageAspectRatio"),"Items");
                List<JSONObject> all=list(a); all.sort(Comparator.comparingInt(j->j.optInt("IndexNumber"))); db.put(a,System.currentTimeMillis());
                runOnUiThread(()-> { if(g==generation) { fresh[0]=true; adapter.set(all); count.setText(all.size()+I18n.text(" Staffeln")); restoreFocus(); } });
            } catch(Exception e) { runOnUiThread(()-> { if(g==generation&&data.isEmpty()) toast(I18n.text("Staffeln konnten nicht geladen werden")); }); }
        });
    }
    private void episodes() {
        final Screen s=screen;final int g=generation;final int limit=pageSize(s);
        SeasonHeader header=new SeasonHeader(this);body.addView(header);Ui.space(body,10);header.bind(s.item,app.images);
        TextView n=note(I18n.text("Folgen werden geladen …")); MediaAdapter adapter=cards(true); adapter.episodeRuntime=true; pager();
        final Api api=app.api; final Library db=app.library;
        async(adapter,()->db.browse("Episode",s.parent,null,s.page*limit,limit+1),null);
        async(adapter,()-> { String series=s.item.optString("SeriesId",s.item.optString("ParentId"));
            JSONArray a=Json.array(api.get("/Shows/"+series+"/Episodes","UserId",api.account.user,"SeasonId",s.parent,"StartIndex",s.page*limit,"Limit",limit+1,"Fields","Overview,ParentId,PrimaryImageAspectRatio"),"Items");
            db.put(a,System.currentTimeMillis()); return list(a); },n);
        app.navigationIo.execute(()-> {
            if(g!=generation||isFinishing())return;
            try {JSONObject season=api.item(s.parent);db.put(season);
                runOnUiThread(()-> {if(g==generation&&screen==s&&app.api==api&&!isFinishing())header.bind(season,app.images);});
            } catch(Exception ignored) { /* The selected season's cached artwork and overview remain available. */ }
        });
    }
    private void detail(JSONObject original) {
        ScrollView page=new ScrollView(this); page.setFillViewport(true); page.setVerticalScrollBarEnabled(false);
        LinearLayout detail=Ui.column(this); detail.setPadding(0,Ui.dp(this,8),Ui.dp(this,8),Ui.dp(this,16)); page.addView(detail); body.addView(page,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout hero=Ui.row(this); hero.setGravity(Gravity.TOP); detail.addView(hero);
        ArtworkView image=new ArtworkView(this); image.ratio(Artwork.ratio(original,false)); image.crop(Artwork.crop(original,false));
        hero.addView(image,new LinearLayout.LayoutParams(Ui.dp(this,Artwork.ratio(original,false)>1?224:126),-2));
        LinearLayout content=Ui.column(this); content.setPadding(Ui.dp(this,22),0,0,0); hero.addView(content,new LinearLayout.LayoutParams(0,-2,1));
        TextView eyebrow=Ui.text(this,"",11,Ui.MUTED); eyebrow.setLetterSpacing(.12f); content.addView(eyebrow); Ui.space(content,5);
        TextView title=Ui.title(this,"",27); title.setMaxLines(2); title.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(title); Ui.space(content,8);
        DetailLogo titleLogo=new DetailLogo(this,title);
        FrameLayout.LayoutParams logoFrame=new FrameLayout.LayoutParams(Ui.dp(this,DetailLogo.WIDTH_DP),Ui.dp(this,DetailLogo.HEIGHT_DP),Gravity.TOP|Gravity.END);
        logoFrame.setMargins(0,Ui.dp(this,16),Ui.dp(this,30),0); contentStage.addView(titleLogo,logoFrame);
        final JSONObject[] seriesLogo={null}; final String[] seriesLogoRequest={""};
        TextView meta=Ui.text(this,"",13,Ui.MUTED); content.addView(meta); Ui.space(content,8);
        TextView videoInfo=Ui.text(this,"",12,Ui.MUTED); content.addView(videoInfo); Ui.space(content,8);
        TextView genres=Ui.text(this,"",12,Ui.MUTED); genres.setSingleLine(true); genres.setEllipsize(android.text.TextUtils.TruncateAt.END); content.addView(genres); Ui.space(content,8);
        TextView plays=Ui.text(this,"",12,Ui.MUTED); plays.setMaxLines(2); content.addView(plays); Ui.space(content,8);
        RatingsRow ratings=RatingsRow.details(this); content.addView(ratings); Ui.space(content,12);
        Ui.space(detail,16);
        LinearLayout playActions=Ui.row(this); detail.addView(playActions,new LinearLayout.LayoutParams(-1,-2));
        final AudioTracks.Choice[] selectedAudio={null};
        Ui.space(detail,24); View divider=new View(this); divider.setBackgroundColor(0xff28282c); detail.addView(divider,new LinearLayout.LayoutParams(-1,Ui.dp(this,1))); Ui.space(detail,18);
        detail.addView(Ui.text(this,I18n.text("ÜBER DIESEN TITEL"),11,Ui.MUTED)); Ui.space(detail,8);
        TextView overview=Ui.text(this,"",14,0xffccccd1); overview.setLineSpacing(Ui.dp(this,3),1); detail.addView(overview);
        Ui.space(detail,24); TextView castHeading=Ui.text(this,I18n.resource(R.string.cast_title),16,Ui.MUTED); detail.addView(castHeading);
        RecyclerView castList=new CastList(this); castList.setLayoutManager(new LinearLayoutManager(this,LinearLayoutManager.HORIZONTAL,false)); castList.setItemAnimator(null); castList.setItemViewCacheSize(2);
        CastAdapter castAdapter=new CastAdapter(app.images,person->{ screen.castFocus=person.optString("Id"); screen.detailScroll=page.getScrollY(); open(person); }); castList.setAdapter(castAdapter); detail.addView(castList,new LinearLayout.LayoutParams(-1,Ui.dp(this,190)));
        final JSONObject[] item={original}; final Runnable[] redraw=new Runnable[1];
        final String[] statsRequest={""},statsText={""};
        redraw[0]=()-> {
            JSONObject j=item[0]; screen.item=j; java.util.List<JSONObject> actors=Cast.actors(j); castAdapter.set(actors); castList.setVisibility(actors.isEmpty()?View.GONE:View.VISIBLE); castHeading.setVisibility(actors.isEmpty()?View.GONE:View.VISIBLE); ratings.load(app,j); boolean series="Series".equals(j.optString("Type")),episode="Episode".equals(j.optString("Type"));
            Ui.textIfChanged(eyebrow,series?I18n.text("SERIE"):episode?j.optString("SeriesName",I18n.text("FOLGE")).toUpperCase(java.util.Locale.GERMAN):I18n.text("FILM")); Ui.textIfChanged(title,j.optString("Name"));
            titleLogo.setContentDescription(Json.label(j));
            if(Artwork.logo(j)!=null) app.images.logo(titleLogo,j);
            else if(seriesLogo[0]!=null&&seriesLogo[0].optString("Id").equals(j.optString("SeriesId"))) app.images.logo(titleLogo,seriesLogo[0]);
            else {
                titleLogo.setTag(null); titleLogo.setImageDrawable(null);
                String seriesId=j.optString("SeriesId");
                if(episode&&!seriesId.isEmpty()&&!seriesLogoRequest[0].equals(seriesId)) {
                    seriesLogoRequest[0]=seriesId; final int logoGeneration=generation; final Api logoApi=app.api; final Library logoDb=app.library;
                    app.navigationIo.execute(()-> { try {
                        if(logoGeneration!=generation) return;
                        JSONObject cached=logoDb.item(seriesId); JSONObject data=Artwork.logo(cached==null?new JSONObject():cached)!=null?cached:logoApi.item(seriesId);
                        if(data!=cached) logoDb.put(data);
                        runOnUiThread(()-> { if(logoGeneration==generation&&app.api==logoApi) { seriesLogo[0]=data; if(Artwork.logo(data)!=null) app.images.logo(titleLogo,data); } });
                    } catch(Exception ignored) { } });
                }
            }
            java.util.List<String> facts=new ArrayList<>(); if(episode) facts.add(I18n.text("Staffel ")+j.optInt("ParentIndexNumber")+I18n.text(" · Folge ")+j.optInt("IndexNumber"));
            if(j.optInt("ProductionYear")>0) facts.add(""+j.optInt("ProductionYear")); if(j.optLong("RunTimeTicks")>0) facts.add(j.optLong("RunTimeTicks")/600000000+" min"); if(!Json.str(j,"OfficialRating").isEmpty()) facts.add(Json.str(j,"OfficialRating"));
            String videoText=VideoDetails.describe(j,java.util.Locale.forLanguageTag(I18n.language())); Ui.textIfChanged(videoInfo,videoText); videoInfo.setVisibility(videoText.isEmpty()?View.GONE:View.VISIBLE);
            Ui.textIfChanged(meta,String.join("  ·  ",facts)); String genreText=Json.genres(j); Ui.textIfChanged(genres,genreText); genres.setVisibility(genreText.isEmpty()?View.GONE:View.VISIBLE);
            JSONObject userData=Json.object(j,"UserData");
            boolean countAvailable=userData.has("PlayCount")&&!userData.isNull("PlayCount")&&userData.optLong("PlayCount",-1)>=0;
            plays.setVisibility(series||episode||"Movie".equals(j.optString("Type"))?View.VISIBLE:View.GONE);
            String playText=I18n.text("Wiedergaben (Jellyfin): ")+(countAvailable?Long.toString(userData.optLong("PlayCount")):"—")+I18n.text(" · inkl. abgebrochener");
            Tracearr stats=app.tracearr;
            if(stats!=null&&stats.enabled()&&(series||episode||"Movie".equals(j.optString("Type")))) {
                playText=statsRequest[0].equals(j.optString("Id"))&&!statsText[0].isEmpty()?statsText[0]:I18n.text("Tracearr · Statistiken werden geladen …");
                if(!statsRequest[0].equals(j.optString("Id"))) {
                    String id=j.optString("Id"); statsRequest[0]=id; final int statsGeneration=generation;
                    app.io.execute(()-> {
                        String text;
                        try { JSONObject summary=stats.summary(j); text=I18n.quantity(R.plurals.completed_plays,summary.optInt("count"),summary.optInt("count")); }
                        catch(Exception e) { text=I18n.text("Tracearr · Statistik nicht verfügbar"); }
                        final String result=text; runOnUiThread(()-> { if(generation==statsGeneration&&app.tracearr==stats&&statsRequest[0].equals(id)) { statsText[0]=result; Ui.textIfChanged(plays,result); } });
                    });
                }
            }
            Ui.textIfChanged(plays,playText);
            if(detailBackdrop!=null) app.images.backdrop(detailBackdrop,j);
            Ui.textIfChanged(overview,j.optString("Overview",I18n.text("Keine Beschreibung vorhanden"))); image.ratio(Artwork.ratio(j,false)); image.crop(Artwork.crop(j,false)); image.getLayoutParams().width=Ui.dp(this,Artwork.ratio(j,false)>1?224:126); app.images.show(image,j);
            int focusPlay=-1; for(int i=0;i<playActions.getChildCount();i++) if(playActions.getChildAt(i).hasFocus()) focusPlay=i;
            playActions.removeAllViews();
            if(series) Ui.addButton(playActions,detailAction(I18n.text("Staffeln ansehen"),R.drawable.detail_seasons,false,true,()->show(new Screen("seasons",j.optString("Name"),null,j.optString("Id"),j),true)));
            else if(Json.position(j)>0) { Ui.addButton(playActions,detailAction(I18n.text("Fortsetzen"),R.drawable.detail_resume,false,true,()->play(j,Json.position(j),selectedAudio[0]))); Ui.addButton(playActions,detailAction(I18n.text("Von vorn"),R.drawable.detail_restart,false,false,()->play(j,0,selectedAudio[0],true))); }
            else Ui.addButton(playActions,detailAction(I18n.text("Abspielen"),R.drawable.detail_play,false,true,()->play(j,0,selectedAudio[0])));
            List<JSONObject> trailers=Trailers.youtube(j);
            if(!trailers.isEmpty()) Ui.addButton(playActions,detailAction("Trailer",R.drawable.detail_trailer,false,false,()->showTrailers(j,trailers)));
            if(!series&&!AudioTracks.embedded(j).isEmpty()) {
                Button audioButton=detailAction(I18n.text("Tonspur"),R.drawable.detail_audio,false,false,()-> {
                    List<AudioTracks.Choice> tracks=AudioTracks.embedded(item[0]);
                    String[] labels=new String[tracks.size()+1]; labels[0]=I18n.text("Automatisch");
                    for(int n=0;n<tracks.size();n++) labels[n+1]=tracks.get(n).label;
                    int checked=0; for(int n=0;n<tracks.size();n++) if(selectedAudio[0]!=null&&tracks.get(n).index==selectedAudio[0].index&&tracks.get(n).sourceId.equals(selectedAudio[0].sourceId)) checked=n+1;
                    LowfinDialog.builder(this).setTitle(I18n.text("Tonspur")).setSingleChoiceItems(labels,checked,(dialog,which)-> { selectedAudio[0]=which==0?null:tracks.get(which-1); dialog.dismiss(); redraw[0].run(); }).setNegativeButton(I18n.text("Abbrechen"),null).show();
                });
                audioButton.setContentDescription(I18n.text("Tonspur")+(selectedAudio[0]==null?"":" · "+selectedAudio[0].label));Ui.addButton(playActions,audioButton);
            }
            WatchLater later=new WatchLater(this,app.account);boolean saved=later.contains(j.optString("Id"));
            detailStateRefresh=()-> { if(later.contains(j.optString("Id"))!=saved) redraw[0].run(); };
            Button laterButton=detailAction(I18n.resource(saved?R.string.detail_watch_later_saved:R.string.detail_watch_later),R.drawable.detail_watch_later,saved,false,()-> {
                later.set(item[0],!saved);redraw[0].run();
            });
            laterButton.setContentDescription(I18n.text(saved?"Aus Später ansehen entfernen":"Zu Später ansehen hinzufügen"));Ui.addButton(playActions,laterButton);
            boolean favorite=Json.object(j,"UserData").optBoolean("IsFavorite");
            Button favoriteButton=detailAction(I18n.resource(favorite?R.string.detail_favorite_saved:R.string.detail_favorite),R.drawable.detail_favorite,favorite,false,()->mutate(j,"/Users/"+app.account.user+"/FavoriteItems/"+j.optString("Id"),favorite?"DELETE":"POST",()->refreshItem(item,redraw[0])));
            favoriteButton.setContentDescription(I18n.text(favorite?"Aus Favoriten entfernen":"Zu Favoriten hinzufügen"));Ui.addButton(playActions,favoriteButton);
            boolean played=Json.played(j);
            Button watchedButton=detailAction(played?I18n.resource(R.string.detail_mark_unwatched):I18n.text("Als gesehen"),R.drawable.detail_watched,played,false,()->mutate(j,"/Users/"+app.account.user+"/PlayedItems/"+j.optString("Id"),played?"DELETE":"POST",()->refreshItem(item,redraw[0])));
            watchedButton.setContentDescription(I18n.text(played?"Als ungesehen markieren":"Als gesehen markieren"));Ui.addButton(playActions,watchedButton);
            if(series)Ui.addButton(playActions,detailAction(I18n.resource(R.string.series_playback_title),R.drawable.detail_seasons,false,false,()->SeriesPlayback.menu(this,app,j.optString("Id"))));
            JSONObject companionState=j.optJSONObject("LowfinCompanion");
            if(CompanionUi.media(j)&&app.companion!=null&&app.companion.available()&&companionState!=null)
                Ui.addButton(playActions,detailAction(I18n.resource(R.string.companion_title),R.drawable.detail_companion,false,false,()->CompanionUi.itemMenu(this,app,j.optString("Id"),companionState,updated->{ item[0]=CompanionPolicy.decorate(item[0],updated); redraw[0].run(); app.channels.refresh(null); })));
            for(int n=0;n<playActions.getChildCount();n++) { Button button=(Button)playActions.getChildAt(n); button.setSingleLine(false);button.setMaxLines(2);button.setTextSize(11);button.setGravity(Gravity.CENTER);button.setEllipsize(android.text.TextUtils.TruncateAt.END);
                button.setPadding(Ui.dp(this,5),Ui.dp(this,2),Ui.dp(this,5),Ui.dp(this,2));button.setCompoundDrawablePadding(Ui.dp(this,5));
                LinearLayout.LayoutParams size=(LinearLayout.LayoutParams)button.getLayoutParams();size.width=0;size.weight=1;size.height=Ui.dp(this,38);size.rightMargin=n+1<playActions.getChildCount()?Ui.dp(this,6):0;
                View.OnFocusChangeListener appearance=button.getOnFocusChangeListener();
                button.setOnFocusChangeListener((view,focused)-> {
                    if(appearance!=null) appearance.onFocusChange(view,focused);
                    if(focused) page.post(()-> {
                        if(!button.hasFocus()||!page.isAttachedToWindow()) return;
                        if(app.settings.getBoolean("animations",true)&&app.settings.getBoolean("scrollAnimations",false)) page.smoothScrollTo(0,0);
                        else page.scrollTo(0,0);
                    });
                });
                button.setOnKeyListener((view,key,event)-> {
                    if(key!=KeyEvent.KEYCODE_DPAD_RIGHT) return false;
                    if(event.getAction()==KeyEvent.ACTION_DOWN) {
                        int next=playActions.indexOfChild(view)+1;
                        if(next<playActions.getChildCount()) playActions.getChildAt(next).requestFocus();
                    }
                    return true;
                });
            }
            if(focusPlay>=0) playActions.getChildAt(Math.min(focusPlay,playActions.getChildCount()-1)).requestFocus();
        };
        detailReload=()->refreshItem(item,redraw[0]);
        redraw[0].run(); refreshItem(item,redraw[0]); playActions.getChildAt(0).requestFocus();
        if(!screen.castFocus.isEmpty()) {
            String actor=screen.castFocus; int scroll=screen.detailScroll; List<JSONObject> actors=Cast.actors(item[0]);
            for(int i=0;i<actors.size();i++) if(actor.equals(actors.get(i).optString("Id"))) { int index=i; castList.scrollToPosition(index); castList.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override public void onLayoutChange(View v,int l,int t,int r,int b,int oldL,int oldT,int oldR,int oldB) { View card=castList.getLayoutManager().findViewByPosition(index); if(card!=null) { castList.removeOnLayoutChangeListener(this); page.scrollTo(0,scroll); card.requestFocus(); } }
                }); page.post(()->page.scrollTo(0,scroll)); break; }
        }
    }
    private Button detailAction(String label,int icon,boolean active,boolean primary,Runnable click) {
        Button button=Ui.button(this,label,click);button.setStateListAnimator(null);button.setElevation(0);
        android.graphics.drawable.Drawable symbol=getDrawable(icon).mutate();
        int size=Ui.dp(this,14);symbol.setBounds(0,0,size,size);button.setCompoundDrawablesRelative(symbol,null,null,null);button.setCompoundDrawablePadding(Ui.dp(this,5));
        android.graphics.drawable.GradientDrawable shape=(android.graphics.drawable.GradientDrawable)button.getBackground();shape.setCornerRadius(Ui.dp(this,10));
        Accent.bind(button,(view,color)-> {
            boolean focused=view.isFocused();
            int fill=primary?(focused?0xfff5f5f7:0x28000000|(color&0xffffff)):
                focused?0x38000000|(color&0xffffff):active?0x20000000|(color&0xffffff):0x12ffffff;
            shape.setColor(fill);shape.setStroke(focused?Ui.dp(this,2):primary?Ui.dp(this,1):0,color);
            int foreground=primary&&focused?0xff111113:active&&!focused?color:0xffeeeeF2;
            button.setTextColor(foreground);symbol.setTint(foreground);
        });
        button.setOnFocusChangeListener((view,focused)-> {Accent.apply(view);Motion.focus(view,focused,false);});
        // Native compound drawables otherwise hug the far edge of wide weighted buttons.
        // Center short icon/label groups; retain the full text area for wrapping labels.
        button.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)-> {
            int minimum=Ui.dp(this,5),content=(int)Math.ceil(android.text.Layout.getDesiredWidth(button.getText(),button.getPaint()))+size+button.getCompoundDrawablePadding();
            int inset=Math.max(minimum,(r-l-content)/2);
            if(button.getPaddingLeft()!=inset||button.getPaddingRight()!=inset)button.setPadding(inset,button.getPaddingTop(),inset,button.getPaddingBottom());
        });
        button.setSelected(active);return button;
    }
    private void person() {
        final Screen selected=screen; final int g=generation; final Api api=app.api; final Library db=app.library;
        LinearLayout header=Ui.row(this); header.setGravity(Gravity.TOP); body.addView(header);
        ImageView portrait=CastAdapter.portrait(this); header.addView(portrait,new LinearLayout.LayoutParams(Ui.dp(this,96),Ui.dp(this,96)));
        LinearLayout info=Ui.column(this); info.setPadding(Ui.dp(this,18),0,0,0); header.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        TextView name=Ui.title(this,selected.item.optString("Name"),24); info.addView(name);
        TextView facts=Ui.text(this,"",12,Ui.MUTED); info.addView(facts);
        TextView biography=Ui.text(this,I18n.resource(R.string.person_no_info),13,Ui.MUTED); biography.setMaxLines(3); biography.setEllipsize(android.text.TextUtils.TruncateAt.END); info.addView(biography);
        Button more=Ui.button(this,I18n.resource(R.string.person_more),()-> { ScrollView scroll=new ScrollView(this); TextView full=Ui.text(this,biography.getText().toString(),15,Ui.MUTED); full.setPadding(Ui.dp(this,20),Ui.dp(this,12),Ui.dp(this,20),Ui.dp(this,12)); scroll.addView(full); LowfinDialog.builder(this).setTitle(name.getText()).setView(scroll).setPositiveButton(I18n.text("Schließen"),null).show(); }); more.setTextSize(12); info.addView(more,new LinearLayout.LayoutParams(-2,-2)); more.setVisibility(View.GONE);
        java.util.function.Consumer<JSONObject> render=data->{ name.setText(data.optString("Name",selected.item.optString("Name"))); app.images.show(portrait,data); String text=Json.str(data,"Overview"); biography.setText(text.isEmpty()?I18n.resource(R.string.person_no_info):text); more.setVisibility(text.isEmpty()?View.GONE:View.VISIBLE); List<String> lines=new ArrayList<>(); for(String field:new String[]{"PremiereDate","EndDate"}) { String date=Json.str(data,field); if(date.length()>=10) lines.add(I18n.resource(field.equals("PremiereDate")?R.string.person_born:R.string.person_died)+" "+date.substring(0,10)); } String location=String.join(" · ",listStrings(Json.array(data,"ProductionLocations"))); if(!location.isEmpty()) lines.add(location); facts.setText(String.join("  ·  ",lines)); };
        render.accept(selected.item); final boolean[] freshPerson={false};
        app.cacheIo.execute(()-> { try { String saved=db.state("person-"+selected.parent); if(saved.isEmpty()) return; JSONObject cached=new JSONObject(saved); runOnUiThread(()-> { if(g==generation&&!freshPerson[0]) { selected.item=cached; render.accept(cached); } }); } catch(Exception ignored) { } });
        app.navigationIo.execute(()-> { try { if(g!=generation) return; JSONObject data=api.item(selected.parent); db.state("person-"+selected.parent,data.toString()); runOnUiThread(()-> { if(g==generation&&app.api==api) { freshPerson[0]=true; selected.item=data; render.accept(data); } }); } catch(Exception ignored) { } });
        Ui.space(body,12); body.addView(Ui.text(this,I18n.resource(R.string.person_library),16,Ui.MUTED)); TextView status=note(""); MediaAdapter adapter=cards(false); pager();
        String key="person-titles-"+selected.parent+"-"+selected.page;
        async(adapter,()-> { String saved=db.state(key); return saved.isEmpty()?new ArrayList<>():Cast.titles(new JSONArray(saved)); },null);
        async(adapter,()-> { JSONArray data=Json.array(api.get("/Users/"+api.account.user+"/Items","Recursive",true,"PersonIds",selected.parent,"PersonTypes","Actor,GuestStar","IncludeItemTypes","Movie,Series","StartIndex",selected.page*PAGE,"Limit",PAGE+1,"SortBy","SortName","Fields","Overview,Genres,ParentId,PrimaryImageAspectRatio"),"Items"); List<JSONObject> titles=Cast.titles(data); db.put(new JSONArray(titles),System.currentTimeMillis()); db.state(key,new JSONArray(titles).toString()); return titles; },status);
    }
    private static List<String> listStrings(JSONArray values) { List<String> result=new ArrayList<>(); for(int i=0;i<values.length();i++) if(!values.optString(i).isEmpty()) result.add(values.optString(i)); return result; }
    private void showTrailers(JSONObject film,List<JSONObject> trailers) {
        java.util.function.Consumer<JSONObject> launch=trailer->startActivity(new Intent(this,TrailerActivity.class).putExtra("videoId",trailer.optString("Id")).putExtra("title",film.optString("Name")+" · Trailer"));
        if(trailers.size()==1) launch.accept(trailers.get(0));
        else { String[] labels=new String[trailers.size()]; for(int i=0;i<labels.length;i++) labels[i]=trailers.get(i).optString("Name"); choice(I18n.text("Trailer wählen"),labels,index->launch.accept(trailers.get(index))); }
    }
    private void refreshItem(JSONObject[] holder,Runnable render) {
        final int g=generation; final Api api=app.api; final Library db=app.library; String id=holder[0].optString("Id");
        final CompanionApi companion=app.companion;
        app.navigationIo.execute(()-> { if(g!=generation||isFinishing()) return; try { JSONObject j=api.item(id); db.put(j);
            if(companion!=null&&CompanionUi.media(j)) try { companion.state(id); } catch(Exception ignored) { }
            final JSONObject loaded=db.withCompanion(j); runOnUiThread(()-> { if(g==generation&&app.api==api) { holder[0]=loaded; render.run(); } }); } catch(Exception ignored) {} });
    }
    private void mutate(JSONObject item,String path,String method,Runnable after) {
        final Api api=app.api; int g=generation;
        final CompanionApi companion=app.companion;
        app.reports.execute(()-> { try {
            if(path.contains("/PlayedItems/")&&CompanionUi.media(item)&&companion!=null&&companion.discover()) {
                JSONObject previous=companion.state(item.optString("Id")); if(CompanionPolicy.active(previous)) companion.action(item.optString("Id"),previous,method.equals("DELETE")?"MarkUnseen":"MarkSeen"); else api.call(method,path,null);
            } else api.call(method,path,null);
            if(app.api==api&&path.contains("/PlayedItems/")) app.channels.refresh(null); runOnUiThread(()-> { if(g==generation) after.run(); }); }
            catch(Exception e) { runOnUiThread(()-> { if(g==generation) toast(e.getMessage()); }); } });
    }
    private List<JSONObject> watchLaterItems(int page,Api api,Library db) {
        List<JSONObject> saved=new WatchLater(this,api.account).items(),result=new ArrayList<>();
        for(int i=page*PAGE;i<Math.min(saved.size(),(page+1)*PAGE+1);i++) result.add(saved.get(i));
        return db.latestItems(result);
    }
    private void channelProgram(JSONObject channel) {if(app.api!=null)new ChannelGuide(this,app,channel).show();}
    private void itemActions(JSONObject item) {
        if("TvChannel".equals(item.optString("Type"))) {channelProgram(item);return;}
        if(app.account==null||!Arrays.asList("Movie","Series","Season","Episode","Video").contains(item.optString("Type"))) return;
        final boolean season="Season".equals(item.optString("Type"));
        final Api api=app.api; final Library db=app.library; final int g=generation;
        final WatchLater later=new WatchLater(this,api.account); final View origin=root.findFocus();
        boolean played=Json.played(item),favorite=Json.object(item,"UserData").optBoolean("IsFavorite"),saved=later.contains(item.optString("Id"));
        List<String> labels=new ArrayList<>(Arrays.asList(I18n.text("Fortsetzen"),I18n.text("Von vorn"),I18n.text(played?"Als ungesehen markieren":"Als gesehen markieren"),I18n.text(saved?"Aus Später ansehen entfernen":"Zu Später ansehen hinzufügen"),I18n.text(favorite?"Aus Favoriten entfernen":"Zu Favoriten hinzufügen")));
        String seriesId="Series".equals(item.optString("Type"))?item.optString("Id"):item.optString("SeriesId");
        if(!seriesId.isEmpty()) labels.add(I18n.text("Zur Serienseite"));
        final int episodeDetailAction="Episode".equals(item.optString("Type"))?labels.size():-1;
        if(episodeDetailAction>=0) labels.add(I18n.text("Zur Folge gehen"));
        if(season) labels=new ArrayList<>(Collections.singletonList(I18n.text(played?"Als ungesehen markieren":"Als gesehen markieren")));
        AlertDialog dialog=LowfinDialog.builder(this).setTitle(Json.label(item)).setItems(labels.toArray(new String[0]),(d,which)-> {
            if(app.api!=api||g!=generation) return;
            if(season) {
                app.io.execute(()-> { try {
                    api.call(played?"DELETE":"POST","/Users/"+api.account.user+"/PlayedItems/"+item.optString("Id"),null);
                    JSONObject updated=new JSONObject(item.toString()),user=Json.object(updated,"UserData"); user.put("Played",!played); user.put("PlaybackPositionTicks",0); updated.put("UserData",user); db.put(updated);
                    int offset=0; while(true) {
                        List<JSONObject> episodes=db.query("type='Episode' AND parent=?",new String[]{item.optString("Id")},"id",100,offset); if(episodes.isEmpty()) break;
                        for(JSONObject episode:episodes) { JSONObject data=Json.object(episode,"UserData"); data.put("Played",!played); data.put("PlaybackPositionTicks",0); episode.put("UserData",data); db.put(episode); } offset+=episodes.size();
                    }
                    if(app.api==api) app.channels.refresh(null);
                    runOnUiThread(()-> { if(app.api!=api||g!=generation) return; try { item.put("UserData",user); } catch(JSONException ignored) { } rebindActionCard(origin); Motion.feedback(origin); toast(I18n.text("Gespeichert")); });
                } catch(Exception e) { runOnUiThread(()-> { if(app.api==api&&g==generation) toast(I18n.text("Aktion fehlgeschlagen")); }); } });
                return;
            }
            if(which==0||which==1) { actionPlay(item,which==1,api,g); return; }
            if(which==3) { later.set(item,!saved); toast(I18n.text(saved?"Aus Später ansehen entfernt":"Zu Später ansehen hinzugefügt")); if(screen!=null&&"watchLater".equals(screen.type)) refreshActionCards(); else Motion.feedback(origin); return; }
            if(which==episodeDetailAction) { show(new Screen("detail",Json.label(item),null,null,item),true); return; }
            if(which==5) { actionSeries(seriesId,api,g); return; }
            String flag=which==2?"Played":"IsFavorite",category=which==2?"PlayedItems":"FavoriteItems"; boolean value=which==2?!played:!favorite;
            final CompanionApi companion=app.companion;
            app.reports.execute(()-> { try {
                JSONObject companionResult=null;
                if(which==2&&CompanionUi.media(item)&&companion!=null&&companion.discover()) {
                    JSONObject previous=companion.state(item.optString("Id")); if(CompanionPolicy.active(previous)) companionResult=companion.action(item.optString("Id"),previous,value?"MarkSeen":"MarkUnseen");
                    else api.call(value?"POST":"DELETE","/Users/"+api.account.user+"/"+category+"/"+item.optString("Id"),null);
                } else api.call(value?"POST":"DELETE","/Users/"+api.account.user+"/"+category+"/"+item.optString("Id"),null);
                JSONObject updated=new JSONObject(item.toString()),user=Json.object(updated,"UserData"); user.put(flag,value); updated.put("UserData",user); db.put(updated);
                final JSONObject savedCompanion=companionResult;
                if(app.api==api&&which==2) app.channels.refresh(null);
                runOnUiThread(()-> { if(app.api!=api||g!=generation) return; try { item.put("UserData",user); if(savedCompanion!=null) item.put("LowfinCompanion",savedCompanion); } catch(JSONException ignored) { } toast(I18n.text("Gespeichert")); rebindActionCard(origin); Motion.feedback(origin); app.channels.publish(); if(screen!=null&&"favorites".equals(screen.type)) refreshActionCards(); });
            } catch(Exception e) { runOnUiThread(()-> { if(app.api==api&&g==generation) toast(I18n.text("Aktion fehlgeschlagen")); }); } });
        }).setNegativeButton(I18n.text("Abbrechen"),null).create();
        final boolean[] openingGesture={true};
        dialog.setOnKeyListener((d,key,event)-> {
            if(ServerNotice.key(this,event))return true;
            if(key!=KeyEvent.KEYCODE_DPAD_CENTER&&key!=KeyEvent.KEYCODE_ENTER&&key!=KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
            if(!openingGesture[0]) return false;
            if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0) { openingGesture[0]=false; return false; }
            if(event.getAction()==KeyEvent.ACTION_UP) openingGesture[0]=false;
            return true;
        });
        dialog.setOnDismissListener(d->{ if(origin!=null&&origin.isAttachedToWindow()&&app.api==api&&g==generation) origin.requestFocus(); });
        dialog.show(); dialog.getListView().requestFocus(); dialog.getListView().setSelection(0); Motion.enter(dialog.getListView(),true);
    }
    private void rebindActionCard(View origin) {
        if(origin==null||!(origin.getParent() instanceof RecyclerView)) return;
        RecyclerView list=(RecyclerView)origin.getParent(); int position=list.getChildAdapterPosition(origin);
        if(position!=RecyclerView.NO_POSITION&&list.getAdapter()!=null) list.getAdapter().notifyItemChanged(position);
    }
    private void refreshActionCards() {
        if(grid==null||!(grid.getAdapter() instanceof MediaAdapter)) return;
        final Screen s=screen; final MediaAdapter adapter=(MediaAdapter)grid.getAdapter(); final Api api=app.api; final Library db=app.library;
        adapter.fresh=false;
        async(adapter,()-> "watchLater".equals(s.type)?watchLaterItems(s.page,api,db):db.query("favorite=1",null,"name",PAGE+1,s.page*PAGE),null);
    }
    private void actionPlay(JSONObject item,boolean restart,Api api,int g) {
        if(!"Series".equals(item.optString("Type"))) { play(item,restart?0:Json.position(item),null,restart); return; }
        app.io.execute(()-> { try {
            JSONObject response=restart?api.get("/Shows/"+item.optString("Id")+"/Episodes","UserId",api.account.user,"Limit",1,"IsMissing",false,"Fields","Overview,MediaSources,MediaStreams,ParentId"):
                api.get("/Shows/NextUp","UserId",api.account.user,"SeriesId",item.optString("Id"),"EnableResumable",true,"Limit",1,"Fields","Overview,MediaSources,MediaStreams,ParentId");
            JSONObject episode=Json.array(response,"Items").optJSONObject(0);
            runOnUiThread(()-> { if(app.api!=api||g!=generation) return; if(episode==null) toast(I18n.text("Keine abspielbare Folge gefunden")); else play(episode,restart?0:Json.position(episode),null,restart); });
        } catch(Exception e) { runOnUiThread(()-> { if(app.api==api&&g==generation) toast(I18n.text("Aktion fehlgeschlagen")); }); } });
    }
    private void actionSeries(String id,Api api,int g) {
        final Library db=app.library; app.io.execute(()-> { try { JSONObject series=api.item(id); db.put(series); runOnUiThread(()-> { if(app.api==api&&g==generation) show(new Screen("detail",series.optString("Name"),null,id,series),true); }); }
            catch(Exception e) { runOnUiThread(()-> { if(app.api==api&&g==generation) toast(I18n.text("Aktion fehlgeschlagen")); }); } });
    }
    private void play(JSONObject item,long position) { play(item,position,null); }
    private void play(JSONObject item,long position,AudioTracks.Choice audio) {
        play(item,position,audio,false);
    }
    private void play(JSONObject item,long position,AudioTracks.Choice audio,boolean restart) {
        if(app.account==null) return;
        Intent intent=new Intent(this,PlayerActivity.class).putExtra("item",item.toString()).putExtra("position",position).putExtra("restart",restart);
        if(audio!=null) intent.putExtra("audioStreamIndex",audio.index).putExtra("mediaSourceId",audio.sourceId);
        if(screen!=null&&"detail".equals(screen.kind)&&"Episode".equals(item.optString("Type"))) {
            intent.putExtra("returnEpisodeDetail",true); startActivityForResult(intent,EPISODE_PLAYER_REQUEST);
        } else startActivity(intent);
    }
    private void programmeGuide() {
        if(screen.guideState==null)screen.guideState=new LiveGuide.State();
        liveGuide=new LiveGuide(this,app,screen.guideState,item->play(item,0),()->setDrawer(true),this::onBackPressed);
        body.addView(liveGuide,new LinearLayout.LayoutParams(-1,0,1));liveGuide.resume();
    }
    private void live() {
        Button programme=Ui.button(this,I18n.resource(R.string.epg_title),()->show(new Screen("liveGuide",I18n.resource(R.string.epg_title),null,null,null),true));
        SettingsRow.style(programme);Ui.addButton(heading,programme);
        TextView n=note(""); MediaAdapter adapter=cards(true);
        ((LibraryGrid)grid).letterShortcut(programme);
        final Api api=app.api; final Library db=app.library;
        async(adapter,()->db.browse("TvChannel",null,null,0,500),null);
        async(adapter,()-> { JSONArray a=api.liveChannels(); db.replaceChannels(a); if(app.api==api) app.syncStatus=db.state("cacheStatus"); return list(a); },n);
    }
    private void recordings() {
        TextView n=note(I18n.text("Aufnahmen werden geladen …")); MediaAdapter adapter=cards(true); final Api api=app.api;
        async(adapter,()->list(Json.array(api.get("/LiveTv/Recordings","UserId",api.account.user,"Fields","Overview,MediaSources,MediaStreams"),"Items")),n);
    }
    private void search() {
        EditText input=Ui.input(this,I18n.text("Titel suchen"),false);
        AlertDialog dialog=LowfinDialog.builder(this).setTitle(I18n.text("Bibliothek durchsuchen")).setView(input).setPositiveButton(I18n.text("Suchen"),(d,w)->show(new Screen("search",input.getText().toString(),"term",null,null),true)).setNegativeButton(I18n.text("Abbrechen"),null).create(); Ui.editorAction(input,()->dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()); dialog.show(); input.requestFocus();
    }
    private void results() {
        final Screen s=screen; final Api api=app.api; final Library db=app.library;
        TextView n=note(I18n.text("Wird geladen …")); MediaAdapter adapter=cards(false); pager();
        async(adapter,()-> {
            if("resume".equals(s.type)) return db.resumable(null,null,PAGE+1,s.page*PAGE);
            if("watchLater".equals(s.type)) return watchLaterItems(s.page,api,db);
            if("favorites".equals(s.type)) return db.query("favorite=1",null,"name",PAGE+1,s.page*PAGE);
            return db.query("type IN ('Movie','Series','Episode') AND name LIKE ?",new String[]{"%"+s.title+"%"},"name",PAGE+1,s.page*PAGE);
        },null);
        async(adapter,()-> {
            JSONObject response;
            if(s.type.equals("watchLater")) return watchLaterItems(s.page,api,db);
            if(s.type.equals("resume")) response=api.get("/Users/"+api.account.user+"/Items/Resume","MediaTypes","Video","StartIndex",s.page*PAGE,"Limit",PAGE+1,"Fields","Overview,ParentId,PrimaryImageAspectRatio");
            else if(s.type.equals("next")) response=api.get("/Shows/NextUp","UserId",api.account.user,"StartIndex",s.page*PAGE,"Limit",PAGE+1,"Fields","Overview,ParentId,PrimaryImageAspectRatio");
            else if(s.type.equals("favorites")) response=api.get("/Users/"+api.account.user+"/Items","Recursive",true,"Filters","IsFavorite","IncludeItemTypes","Movie,Series,Episode","StartIndex",s.page*PAGE,"Limit",PAGE+1);
            else response=api.items(s.page*PAGE,PAGE+1,"Movie,Series,Episode",null,s.title);
            JSONArray a=Json.array(response,"Items"); db.put(a,System.currentTimeMillis());
            if("resume".equals(s.type)&&s.page==0&&app.api==api&&app.companion!=null) return app.companion.mergeResume(list(a),PAGE+1);
            return db.withCompanionItems(list(a));
        },n);
    }
    private void refreshOptions() { Deque<Screen> saved=new ArrayDeque<>(history); show(screen,false); history.addAll(saved); }
    private void settings() {
        settingsGrid=new SettingsGrid(this,()->setDrawer(true));body.addView(settingsGrid,new LinearLayout.LayoutParams(-1,0,1));
        settingsCategory("homeSettings",I18n.text("Startseite"),R.drawable.settings_home);
        settingsCategory("genreSettings",I18n.text("Genre-Reihen"),R.drawable.settings_genres);
        settingsCategory("appearanceSettings",I18n.text("Darstellung"),R.drawable.settings_appearance);
        settingsCategory("screensaverSettings",I18n.resource(R.string.screensaver_title),R.drawable.settings_screensaver);
        settingsCategory("playbackSettings",I18n.text("Wiedergabe"),R.drawable.settings_playback);
        settingsCategory("liveSettings",I18n.text("Live TV"),R.drawable.settings_live);
        settingsCategory("cacheSettings",I18n.text("Bibliothek und Cache"),R.drawable.settings_cache);
        settingsCategory("channelSettings",I18n.text("Android-TV-Hauptmenü"),R.drawable.settings_channels);
        settingsCategory("ratings","API",R.drawable.settings_api);
        settingsCategory("accountSettings",I18n.text("Konto und Sprache"),R.drawable.settings_account);
        settingsCategory("diagnosticsSettings",I18n.resource(R.string.diagnostics_title),R.drawable.settings_diagnostics);
        settingsCategory("updatesSettings",I18n.resource(R.string.updates_title),R.drawable.settings_updates);
        settingsGrid.focusFirst();
    }
    private void settingsCategory(String kind,String title,int icon) {settingsGrid.add(kind,title,icon,()->show(new Screen(kind,title,null,null,null),true));}
    private void settingsSection() {
        LinearLayout content=SettingsPage.content(this,body,screen.kind);
        switch(screen.kind) {
            case "diagnosticsSettings":
                content.addView(Ui.text(this,I18n.resource(R.string.diagnostics_title),16,Ui.MUTED));Ui.space(content,10);
                content.addView(Ui.toggle(this,I18n.resource(R.string.diagnostics_record),app.diagnostics.enabled(),app.diagnostics::setEnabled));Ui.space(content,8);
                content.addView(Ui.text(this,I18n.resource(R.string.diagnostics_hint),13,Ui.MUTED));Ui.space(content,8);
                content.addView(Ui.button(this,I18n.resource(R.string.diagnostics_show),()-> {
                    String report;try {report=app.diagnostics.snapshot().toString(2);}catch(JSONException e) {report="{}";}
                    LowfinDialog.builder(this).setTitle(I18n.resource(R.string.diagnostics_title)).setMessage(report).setPositiveButton(I18n.text("OK"),null).show();
                }));Ui.space(content,8);
                content.addView(Ui.button(this,I18n.resource(R.string.diagnostics_clear),()-> {app.diagnostics.clear();toast(I18n.resource(R.string.diagnostics_cleared));}));
                break;
            case "playbackSettings":
                new Options(this,app,content,this::refreshOptions,true).playback(this::videoCacheChoice);
                final CompanionApi companion=app.companion; final int companionGeneration=generation;
                if(companion!=null) app.io.execute(()-> { try { JSONObject general=companion.global(); if(general==null) return;
                    runOnUiThread(()->{ if(generation!=companionGeneration||app.companion!=companion||isFinishing()) return; Ui.space(content,16); content.addView(Ui.text(this,I18n.resource(R.string.companion_global_hint),13,Ui.MUTED)); Ui.space(content,8); content.addView(Ui.button(this,I18n.resource(R.string.companion_long_videos),()->CompanionUi.global(this,app,general,this::refreshOptions))); });
                } catch(Exception ignored) { } });
                break;
            case "channelSettings":
        content.addView(Ui.title(this,I18n.resource(R.string.settings_group_publishing),16));
        content.addView(Ui.toggle(this,I18n.resource(R.string.settings_tv_channels),app.settings.getBoolean("homeChannels",true),enabled-> {
            app.settings.edit().putBoolean("homeChannels",enabled).apply();
            if(enabled) { app.channels.schedule(); app.channels.refresh(null); } else app.channels.cancelAndClear();
        })); Ui.space(content,8); content.addView(Ui.text(this,app.channels.status(),13,Ui.MUTED));
        content.addView(Ui.title(this,I18n.resource(R.string.settings_group_libraries),16));content.addView(Ui.button(this,I18n.text("TV-Filmzeile · Bibliotheken wählen"),()->chooseChannelLibraries("Movie")));
        Ui.space(content,8); content.addView(Ui.button(this,I18n.text("TV-Serienzeile · Bibliotheken wählen"),()->chooseChannelLibraries("Series")));
        content.addView(Ui.title(this,I18n.resource(R.string.settings_group_rows),16));for(String[] channel:new String[][]{{"resume",I18n.text("Fortsetzen")},{"next",I18n.text("Als Nächstes")},{"movies",I18n.text("Filme")},{"series",I18n.text("Serien")}}) {
            Ui.space(content,8); content.addView(Ui.toggle(this,I18n.resource(R.string.settings_tv_channel)+" · "+channel[1],app.channels.enabled(channel[0]),on->{ app.channels.setEnabled(channel[0],on); if(on) app.channels.requestVisible(this,channel[0]); }));
        }
        for(int i=0;i<HomeRecommendations.ROWS;i++) {
            final String key="recommendation-"+i;
            Ui.space(content,8); content.addView(Ui.toggle(this,I18n.resource(R.string.settings_tv_channel)+" · "+I18n.text("Film-Empfehlungen")+" "+(i+1),app.channels.enabled(key),on->{ app.channels.setEnabled(key,on); if(on) app.channels.requestVisible(this,key); }));
        }
        Ui.space(content,8); content.addView(Ui.text(this,I18n.resource(R.string.settings_tv_channel_hint),13,Ui.MUTED));
                break;
            case "cacheSettings":
        content.addView(Ui.title(this,I18n.resource(R.string.settings_group_storage),16));
        cacheInventoryView=Ui.text(this,I18n.resource(R.string.cache_storage_loading),14,Ui.MUTED);content.addView(cacheInventoryView);
        TextView cacheStatus=Ui.text(this,app.syncStatus,14,Ui.MUTED); cacheStatusView=cacheStatus; content.addView(cacheStatus); Ui.space(content,10);
        final Library db=app.library; final int g=generation;
        app.cacheIo.execute(()-> { try { String saved=db.state("cacheStatus"); runOnUiThread(()-> { if(g==generation&&!saved.isEmpty()) cacheStatus.setText(saved); }); } catch(Exception ignored) {} });
        preloadButton=Ui.button(this,I18n.text("Bibliothek und Cover vollständig vorladen"),this::startCache); content.addView(preloadButton); preloadButton.setEnabled(false); Ui.space(content,8);
        stopPreloadButton=Ui.button(this,I18n.text("Vorladen stoppen"),()-> { stopService(new Intent(this,SyncService.class)); toast(I18n.text("Cache wird gestoppt")); });content.addView(stopPreloadButton);updatePreloadButton();Ui.space(content,8);
        int budget=app.settings.getInt("cacheMb",1024);
        content.addView(Ui.button(this,I18n.text("Cover-Speicher: ")+(budget==0?I18n.text("gesamter freier Speicher"):budget+" MB"),()->choice(I18n.text("Speicherbudget · 64 MB bleiben frei"),new String[]{"256 MB","512 MB","1024 MB","2048 MB","4096 MB",I18n.text("Ohne feste Grenze")},i->{ app.settings.edit().putInt("cacheMb",new int[]{256,512,1024,2048,4096,0}[i]).apply(); refreshOptions(); })));
        new Options(this,app,content,this::refreshOptions,true).cache();content.addView(Ui.title(this,I18n.resource(R.string.settings_group_cleanup),16));
        content.addView(Ui.button(this,I18n.text("Covercache löschen"),()-> { final Images images=app.images; app.io.execute(()-> { images.clear(); db.resetPrecacheCompletion(); runOnUiThread(()->toast(I18n.text("Covercache gelöscht"))); }); }));
        content.addView(Ui.button(this,I18n.resource(R.string.precache_clear_all),this::confirmClearPrecache));break;
            case "liveSettings":
        toggle(content,I18n.text("Live TV beim Öffnen des Clients starten"),"liveOnLaunch",false);
        content.addView(Ui.button(this,I18n.text("Aufnahmen"),()->show(new Screen("recordings",I18n.text("Aufnahmen"),null,null,null),true)));
        new Options(this,app,content,this::refreshOptions,true).live(); break;
            case "accountSettings":
        content.addView(Ui.button(this,I18n.text("Sprache")+": "+(I18n.language().equals("de")?"Deutsch":"English"),this::languageChoice));
        Ui.space(content,20); content.addView(Ui.text(this,I18n.text("Angemeldet als ")+app.account.name+" · "+app.account.server,14,Ui.MUTED)); Ui.space(content,8);
        content.addView(Ui.button(this,I18n.text("Abmelden / Konto wechseln"),()-> { app.logout(); history.clear(); login(""); }));
                break;
        }
    }
    private void languageChoice() {
        LowfinDialog.builder(this).setTitle("Language / Sprache").setSingleChoiceItems(new String[]{"English","Deutsch"},I18n.language().equals("de")?1:0,(dialog,which)-> { I18n.select(which==0?"en":"de"); dialog.dismiss(); if(app.account!=null) restartRatings(); if(app.account==null) login(""); else { app.channels.publish(); if(screen!=null&&screen.kind.equals("accountSettings")) { screen=new Screen("accountSettings",I18n.text("Konto und Sprache"),null,null,null); refreshOptions(); } else show(new Screen("settings",I18n.text("Einstellungen"),null,null,null),false); } }).setNegativeButton(I18n.text("Abbrechen"),null).show();
    }
    private void tracearrControls(LinearLayout content) {
        Tracearr stats=app.tracearr;
        content.addView(Ui.text(this,I18n.text("Tracearr zählt nach seiner Abschlussregel. Serien: vollständige Durchläufe aller aktuell verfügbaren Folgen, einschließlich Specials. Historie vor Beginn der Aufzeichnung fehlt."),13,Ui.MUTED)); Ui.space(content,12);
        toggle(content,I18n.text("Tracearr-Statistiken anzeigen"),stats.key("enabled"),false);
        if(app.companion!=null&&app.companion.serverProviders()) { Ui.space(content,8); content.addView(Ui.text(this,I18n.resource(R.string.companion_providers_hint),13,Ui.MUTED)); return; }
        Ui.space(content,8); content.addView(Ui.button(this,I18n.text("Tracearr-Verbindung bearbeiten"),this::tracearrConnection));
        Ui.space(content,8); content.addView(Ui.button(this,I18n.text("Tracearr-Server wählen und Verbindung prüfen"),this::tracearrCheck));
        Ui.space(content,8); content.addView(Ui.text(this,I18n.text("Benötigt Tracearr Public API v2. API-Token unter Settings → Data & API → API erzeugen. Nach dem TXT-Import die Verbindung prüfen."),12,Ui.MUTED));
    }
    private void tracearrConnection() {
        Tracearr stats=app.tracearr; Account account=app.account;
        LinearLayout form=Ui.column(this); form.setPadding(Ui.dp(this,16),Ui.dp(this,8),Ui.dp(this,16),0);
        EditText url=Ui.input(this,I18n.text("Tracearr-Adresse"),false),token=Ui.input(this,I18n.text("Tracearr API-Token"),true); form.addView(url); Ui.space(form,8); form.addView(token);
        AlertDialog dialog=LowfinDialog.builder(this).setTitle(I18n.text("Tracearr-Verbindung bearbeiten")).setView(form).setPositiveButton(I18n.text("Speichern"),null).setNegativeButton(I18n.text("Abbrechen"),null).create();
        app.io.execute(()-> { String address=stats.url(),key=stats.secret.get("token"); runOnUiThread(()-> { if(dialog.isShowing()&&app.account==account) { if(url.getText().length()==0) url.setText(address); if(token.getText().length()==0) token.setText(key); } }); });
        dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String address; try { address=Tracearr.validUrl(url.getText().toString()); } catch(Exception e) { url.setError(I18n.text("Bitte eine vollständige Serveradresse ohne Zugangsdaten oder URL-Parameter angeben.")); return; }
            String key=token.getText().toString().trim(); if(!key.isEmpty()&&!key.startsWith("trr_pub_")) { token.setError(I18n.text("Tracearr Public API-Token erforderlich")); return; }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            app.io.execute(()-> { try {
                RatingKeys credentials=new RatingKeys(this); boolean changedAddress=!address.equals(stats.url());
                credentials.put("tracearr-"+account.scope(),key); credentials.put("tracearr-"+account.scope()+"-url",address);
                if(changedAddress) credentials.put("tracearr-"+account.scope()+"-server_id","");
                android.content.SharedPreferences.Editor edit=app.settings.edit().putString(stats.key("url"),address).putBoolean(stats.key("enabled"),false).putBoolean(stats.key("localToken"),true);
                if(changedAddress) edit.putString(stats.key("server"),"");
                if(!edit.commit()) throw new java.io.IOException("Save failed");
                runOnUiThread(()-> { if(app.account!=account) return; app.tracearr=app.createTracearr(account); dialog.dismiss(); refreshOptions(); });
            } catch(Exception e) { runOnUiThread(()-> { if(dialog.isShowing()) { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true); token.setError(I18n.text("API-Key konnte nicht sicher gespeichert werden.")); } }); } });
        })); Ui.editorAction(url,token,null); Ui.editorAction(token,()->dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()); dialog.show();
    }
    private void tracearrCheck() {
        Tracearr stats=app.tracearr; final int g=generation;
        app.io.execute(()-> { try {
            JSONArray servers=stats.servers(); if(servers.length()==0) throw new java.io.IOException("No Jellyfin server");
            runOnUiThread(()-> { if(g!=generation||app.tracearr!=stats) return;
                String[] names=new String[servers.length()]; for(int i=0;i<names.length;i++) names[i]=servers.optJSONObject(i).optString("server_name")+" · "+servers.optJSONObject(i).optString("server_id");
                LowfinDialog.builder(this).setTitle(I18n.text("Jellyfin-Server in Tracearr wählen")).setItems(names,(d,which)-> {
                    app.settings.edit().putString(stats.key("server"),servers.optJSONObject(which).optString("server_id")).apply();
                    app.io.execute(()-> { try { new RatingKeys(this).put("tracearr-"+stats.jellyfin.account.scope()+"-server_id",servers.optJSONObject(which).optString("server_id")); stats.check(); runOnUiThread(()-> { if(app.tracearr==stats&&g==generation) { app.settings.edit().putBoolean(stats.key("enabled"),true).apply(); toast(I18n.text("Tracearr verbunden")); refreshOptions(); } }); }
                        catch(Exception e) { runOnUiThread(()-> { if(g==generation) toast(I18n.text("Tracearr-Verbindung oder Benutzerzuordnung fehlgeschlagen")); }); } });
                }).setNegativeButton(I18n.text("Abbrechen"),null).show();
            });
        } catch(Exception e) { runOnUiThread(()-> { if(g==generation) toast(I18n.text("Tracearr nicht erreichbar · Adresse, API-Token und API-v2-Unterstützung prüfen")); }); } });
    }
    private void ratingSettings() {
        LinearLayout content=SettingsPage.content(this,body,"ratings");
        boolean server=app.companion!=null&&app.companion.serverProviders();
        final CompanionApi discovery=app.companion; final int settingsGeneration=generation;
        if(discovery!=null) app.io.execute(()-> { discovery.refreshDiscovery(); if(server!=discovery.serverProviders()) runOnUiThread(()-> { if(generation==settingsGeneration&&app.companion==discovery&&screen!=null&&screen.kind.equals("ratings")) refreshOptions(); }); });
        if(server) { content.addView(Ui.text(this,I18n.resource(R.string.companion_providers_hint),13,Ui.MUTED)); Ui.space(content,12); }
        if(!server) {
        content.addView(Ui.title(this,I18n.text("API-Keys aus TXT-Datei"),18)); Ui.space(content,8);
        importStatus=Ui.text(this,app.keyImport.status(),13,Ui.MUTED); content.addView(importStatus); Ui.space(content,8);
        content.addView(Ui.button(this,I18n.text("Download-Datei jetzt prüfen"),()->checkKeyFile(true,null))); Ui.space(content,8);
        content.addView(Ui.button(this,I18n.text("TXT-Datei auswählen"),this::selectKeyFile)); Ui.space(content,18);
        content.addView(Ui.button(this,I18n.text("API-Key-Datei neu erstellen"),this::recreateKeyFile)); Ui.space(content,18);
        }
        content.addView(Ui.title(this,I18n.text("Bewertungsanbieter"),18)); Ui.space(content,8);
        for(String provider:new String[]{"omdb","mdblist","tmdb"}) {
            String name=provider.equals("omdb")?"OMDb":provider.equals("mdblist")?"MDBList":"TMDB";
            Ui.space(content,8); content.addView(Ui.toggle(this,name,app.settings.getBoolean("rating-provider-"+provider,true),on-> { app.settings.edit().putBoolean("rating-provider-"+provider,on).apply(); restartRatings(); }));
            if(server) continue;
            Button button=Ui.button(this,name+I18n.text(" · API-Key bearbeiten"),()->ratingKeyDialog(provider,name));
            android.graphics.drawable.Drawable mark=getDrawable(provider.equals("tmdb")?R.drawable.rating_tmdb:provider.equals("omdb")?R.drawable.provider_omdb:R.drawable.provider_mdblist); RatingsRow.fitIcon(mark,this,26,18); button.setCompoundDrawables(mark,null,null,null); button.setCompoundDrawablePadding(Ui.dp(this,8));
            Ui.space(content,8); content.addView(button);
        }
        Ui.space(content,12); content.addView(Ui.toggle(this,I18n.resource(R.string.rating_cache_label),app.settings.getBoolean("ratingCache",true),on-> { app.settings.edit().putBoolean("ratingCache",on).apply(); restartRatings(); }));
        Ui.space(content,20); content.addView(Ui.title(this,"Tracearr",18)); Ui.space(content,8); tracearrControls(content);
        Ui.space(content,12); content.addView(Ui.text(this,I18n.text("OMDb liefert IMDb, Rotten Tomatoes und Metacritic. MDBList ergänzt weitere Quellen. TMDB liefert die eigene Nutzerbewertung. Fehlende Werte werden ausgeblendet."),13,Ui.MUTED));
        Ui.space(content,20); content.addView(Ui.title(this,I18n.text("Sichtbare Bewertungen"),18));
        for(int i=0;i<Ratings.IDS.length;i++) { String id=Ratings.IDS[i],name=I18n.text(Ratings.NAMES[i]); Ui.space(content,6);
            SettingSwitch button=Ui.toggle(this,name,Ratings.enabled(app.settings,id),on-> { app.settings.edit().putBoolean("rating-show-"+id,on).apply(); restartRatings(); });
            int icon=RatingsRow.icon(id); if(icon!=0) { android.graphics.drawable.Drawable drawable=getDrawable(icon); RatingsRow.fitIcon(drawable,this,26,18); button.setCompoundDrawables(drawable,null,null,null); button.setCompoundDrawablePadding(Ui.dp(this,8)); } content.addView(button);
        }
        Ui.space(content,16); content.addView(Ui.text(this,app.ratings.status,12,Ui.MUTED));
        Ui.space(content,14); content.addView(Ui.text(this,I18n.text("This product uses the TMDB API but is not endorsed or certified by TMDB.\nOMDb · www.omdbapi.com · Daten: CC BY-NC 4.0\nMDBList · mdblist.com"),11,Ui.MUTED));
    }
    private void checkKeyFile(boolean explicit,String document) {
        if(app==null) return;
        if(importBusy) { if(document!=null) pendingKeyDocument=document; return; }
        if(document==null&&Build.VERSION.SDK_INT<29&&!app.keyImport.configured()&&checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
            if(explicit||!app.settings.getBoolean("keyStorageAsked",false)) { app.settings.edit().putBoolean("keyStorageAsked",true).apply(); requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE,android.Manifest.permission.WRITE_EXTERNAL_STORAGE},KEY_STORAGE_REQUEST); }
            return;
        }
        importBusy=true;
        app.io.execute(()-> {
            RatingKeyImport.Result result=document==null?app.keyImport.check():app.keyImport.selected(document);
            runOnUiThread(()-> {
                importBusy=false; if(result.changed&&app.account!=null) { restartRatings(); app.tracearr=app.createTracearr(app.account); }
                if(pendingKeyDocument!=null&&!isFinishing()) { String pending=pendingKeyDocument; pendingKeyDocument=null; checkKeyFile(true,pending); }
                if(isFinishing()||!importActive) return;
                if(result.changed&&app.account!=null) {
                    if(screen!=null&&screen.kind.equals("ratings")) refreshOptions();
                    else if(screen!=null&&screen.kind.equals("detail")) reloadRatingRows(body,screen.item);
                    else if(ratingFocusUpdate!=null) ratingFocusUpdate.run();
                }
                String notice=app.keyImport.status(); if(importStatus!=null&&importStatus.isAttachedToWindow()) importStatus.setText(notice);
                boolean important=result.state==RatingKeyImport.State.CREATED||result.state==RatingKeyImport.State.IMPORTED||result.state==RatingKeyImport.State.INVALID||result.state==RatingKeyImport.State.DELETE_PENDING;
                if(explicit||important&&!notice.equals(lastImportNotice)) { toast(notice); lastImportNotice=notice; }
            });
        });
    }
    private void reloadRatingRows(View view,JSONObject item) {
        if(view instanceof RatingsRow) ((RatingsRow)view).load(app,item);
        else if(view instanceof ViewGroup) { ViewGroup group=(ViewGroup)view; for(int i=0;i<group.getChildCount();i++) reloadRatingRows(group.getChildAt(i),item); }
    }
    private void recreateKeyFile() {
        if(importBusy) return; importBusy=true;
        app.io.execute(()-> { RatingKeyImport.Result result=app.keyImport.recreate(); runOnUiThread(()-> { importBusy=false; if(isFinishing()) return; toast(I18n.text(result.state==RatingKeyImport.State.ERROR?"TXT-Import nicht möglich. Datei und vorhandene Keys bleiben erhalten.":"Download/Lowfin-API-Keys.txt ausfüllen und speichern. Leere Anbieter sind optional.")); if(screen!=null&&isSettingsPage(screen.kind)) refreshOptions(); }); });
    }
    private void selectKeyFile() {
        try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),KEY_FILE_REQUEST); }
        catch(ActivityNotFoundException e) { toast(I18n.text("Kein Dateiauswahldialog verfügbar. Die Download-Datei verwenden.")); }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==EPISODE_PLAYER_REQUEST) {
            if(result==RESULT_OK&&data!=null&&screen!=null&&"detail".equals(screen.kind)&&app.account!=null&&app.account.scope().equals(data.getStringExtra("accountScope"))) {
                try {
                    JSONObject episode=new JSONObject(data.getStringExtra("item"));
                    if("Episode".equals(episode.optString("Type"))&&!episode.optString("Id").isEmpty()) {
                        Deque<Screen> saved=new ArrayDeque<>(history);
                        show(new Screen("detail",Json.label(episode),null,null,episode),false); history.addAll(saved);
                    }
                } catch(Exception ignored) { }
            }
            return;
        }
        if(request!=KEY_FILE_REQUEST||result!=RESULT_OK||data==null||data.getData()==null) return;
        int flags=data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try { if(flags==(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION)) getContentResolver().takePersistableUriPermission(data.getData(),Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            else if((flags&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0) getContentResolver().takePersistableUriPermission(data.getData(),Intent.FLAG_GRANT_READ_URI_PERMISSION);
            else if((flags&Intent.FLAG_GRANT_WRITE_URI_PERMISSION)!=0) getContentResolver().takePersistableUriPermission(data.getData(),Intent.FLAG_GRANT_WRITE_URI_PERMISSION); } catch(SecurityException ignored) { }
        checkKeyFile(true,data.getData().toString());
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==UpdateSettings.NOTIFICATIONS) {app.updater.notifyRelease();if(updateSettings!=null)updateSettings.refresh();}
        if(request==KEY_STORAGE_REQUEST&&checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)==android.content.pm.PackageManager.PERMISSION_GRANTED) checkKeyFile(true,null);
    }
    private void restartRatings() { if(app.ratings!=null) app.ratings.close(); app.ratings=new Ratings(this,app.library,app.api); }
    private void ratingKeyDialog(String provider,String name) {
        LinearLayout form=Ui.column(this); form.setPadding(Ui.dp(this,16),Ui.dp(this,8),Ui.dp(this,16),0);
        EditText input=Ui.input(this,name.equals("TMDB")?I18n.text("API-Key oder Read Access Token"):"API-Key",true); input.setSingleLine(true); form.addView(input);
        TextView hint=Ui.text(this,I18n.text("API-Key wird verschlüsselt auf diesem Gerät gespeichert. Leeres Feld entfernt den Key."),12,Ui.MUTED); form.addView(hint);
        AlertDialog dialog=LowfinDialog.builder(this).setTitle(name+I18n.text(" verbinden")).setView(form).setPositiveButton(I18n.text("Speichern"),null).setNegativeButton(I18n.text("Abbrechen"),null).create();
        final RatingKeys keys=new RatingKeys(this); app.io.execute(()-> { String saved=keys.get(provider); runOnUiThread(()-> { if(dialog.isShowing()&&input.getText().length()==0) input.setText(saved); }); });
        dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{ String value=input.getText().toString(); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            app.io.execute(()-> { try { keys.put(provider,value); runOnUiThread(()-> { dialog.dismiss(); restartRatings(); if(screen.kind.equals("ratings")) show(screen,false); toast(I18n.text("API-Key gespeichert")); }); }
                catch(Exception e) { runOnUiThread(()-> { hint.setText(I18n.text("API-Key konnte nicht sicher gespeichert werden.")); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true); }); } });
        })); Ui.editorAction(input,()-> { Button save=dialog.getButton(AlertDialog.BUTTON_POSITIVE); if(save!=null&&save.isEnabled()) save.performClick(); }); dialog.show();
    }
    private void videoCacheChoice() {
        int[] values={128,256,500,1024,2048};
        choice(I18n.text("Videocache auf dem Gerätespeicher"),new String[]{"128 MB","256 MB","500 MB","1024 MB","2048 MB",I18n.text("Eigener Wert …")},index->{
            if(index<values.length) { app.settings.edit().putInt("videoCacheMb",values[index]).apply(); refreshOptions(); return; }
            EditText input=Ui.input(this,I18n.text("Größe in MB"),false); input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); input.setText(""+app.settings.getInt("videoCacheMb",500));
            AlertDialog dialog=LowfinDialog.builder(this).setTitle(I18n.text("Videocache in MB")).setView(input).setPositiveButton(I18n.text("Speichern"),null).setNegativeButton(I18n.text("Abbrechen"),null).create();
            dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{
                try { int size=Integer.parseInt(input.getText().toString()); if(size<16||size>16384) { input.setError(I18n.text("16 bis 16384 MB eingeben")); return; }
                    app.settings.edit().putInt("videoCacheMb",size).apply(); dialog.dismiss(); refreshOptions();
                } catch(NumberFormatException e) { input.setError(I18n.text("Eine Größe in MB eingeben")); }
            })); Ui.editorAction(input,()-> { Button save=dialog.getButton(AlertDialog.BUTTON_POSITIVE); if(save!=null&&save.isEnabled()) save.performClick(); }); dialog.show();
        });
    }
    private void toggle(LinearLayout parent,String label,String key,boolean defaultValue) {
        boolean enabled=app.settings.getBoolean(key,defaultValue);
        parent.addView(Ui.toggle(this,label,enabled,on->app.settings.edit().putBoolean(key,on).apply()));
    }
    private void choice(String title,String[] labels,java.util.function.IntConsumer action) { LowfinDialog.builder(this).setTitle(title).setItems(labels,(d,w)->action.accept(w)).setNegativeButton(I18n.text("Abbrechen"),null).show(); }
    private void confirmClearPrecache() {
        LowfinDialog.builder(this).setTitle(I18n.resource(R.string.precache_clear_all)).setMessage(I18n.resource(R.string.precache_clear_confirm))
            .setNegativeButton(I18n.text("Abbrechen"),null).setPositiveButton(I18n.resource(R.string.precache_clear_action),(dialog,which)-> {
                AlertDialog progress=LowfinDialog.builder(this).setTitle(I18n.resource(R.string.precache_clearing)).setMessage(I18n.resource(R.string.precache_clearing_hint)).setCancelable(false).show();
                app.clearPrecache(()-> { progress.dismiss();if(!isFinishing()&&!isDestroyed()) { history.clear();views.clear();show(new Screen("cacheSettings",I18n.text("Bibliothek und Cache"),null,null,null),false);loadViews();toast(I18n.resource(R.string.precache_cleared)); } },error-> { progress.dismiss();if(!isFinishing()&&!isDestroyed()) toast(I18n.resource(R.string.precache_clear_failed)); });
            }).show();
    }
    private void updatePreloadButton() {
        final Button button=preloadButton;final Library db=app.library;final Images images=app.images;final int g=generation;
        if(stopPreloadButton!=null) {stopPreloadButton.setEnabled(app.syncing);stopPreloadButton.setAlpha(app.syncing?1f:.4f);}
        if(button==null||db==null||images==null||cacheInfoLoading) return;
        cacheInfoLoading=true;
        app.cacheIo.execute(()-> {
            boolean complete=false;String summary=null;
            try {
                complete=db.precacheComplete();int count=db.count();long bytes=db.storageBytes();long[] artwork=images.storageSnapshot();
                if(artwork[2]!=0) summary=String.format(Locale.forLanguageTag(I18n.language()),I18n.resource(R.string.cache_storage_summary),count,
                    android.text.format.Formatter.formatFileSize(this,bytes),artwork[0],android.text.format.Formatter.formatFileSize(this,artwork[1]),android.text.format.Formatter.formatFileSize(this,bytes+artwork[1]));
            } catch(Exception ignored) { /* Keep the previous snapshot during cache replacement. */ }
            final boolean finished=complete;final String text=summary;
            runOnUiThread(()-> {
                cacheInfoLoading=false;
                if(g==generation&&preloadButton==button&&app.library==db) {
                    boolean enabled=!finished&&!app.syncing;button.setEnabled(enabled);button.setAlpha(enabled?1f:.4f);
                    if(text!=null&&cacheInventoryView!=null)Ui.textIfChanged(cacheInventoryView,text);
                }
            });
        });
    }
    private void startCache() { if(app.account!=null) { if(PrecacheSetup.pending(app.settings))PrecacheSetup.choose(app.settings,true);startForegroundService(new Intent(this,SyncService.class)); toast(I18n.text("Bibliothek wird im Hintergrund vorgeladen")); } }
    private void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_LONG).show(); }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent);if(app.account!=null&&AppUpdater.OPEN.equals(intent.getAction()))openUpdates();else if(app.account!=null&&hasHomeLink(intent)) handleHomeLink(intent); }
    private void openUpdates() {setIntent(new Intent(this,MainActivity.class));show(new Screen("updatesSettings",I18n.resource(R.string.updates_title),null,null,null),true);}
    private boolean hasHomeLink(Intent intent) { return intent!=null&&(intent.hasExtra(HomeChannels.EXTRA_ITEM)||(intent.getData()!=null&&"lowfin".equals(intent.getData().getScheme()))); }
    private void handleHomeLink(Intent intent) {
        TvPlaybackLink playback=TvPlaybackLink.parse(intent,app.account);
        if(playback!=null) {
            setIntent(new Intent(this,MainActivity.class));
            Intent player=new Intent(this,PlayerActivity.class).putExtra("item",Json.obj("Id",playback.id,"Type","Video","Name","").toString()).putExtra("resumeFromHome",playback.resume);
            android.util.Log.i("LowfinPlayer","TV card: opening player directly"); startActivity(player); return;
        }
        String id=intent.getStringExtra(HomeChannels.EXTRA_ITEM),scope=intent.getStringExtra(HomeChannels.EXTRA_SCOPE),mode=intent.getStringExtra(HomeChannels.EXTRA_MODE);
        android.net.Uri data=intent.getData();
        if(data!=null&&"lowfin".equals(data.getScheme())&&"item".equals(data.getHost())) { id=data.getLastPathSegment(); scope=data.getQueryParameter("scope"); mode=data.getQueryParameter("mode"); }
        if(id==null||!id.matches("[a-zA-Z0-9_-]{1,80}")||scope==null||!scope.equals(app.account.scope())) { toast(I18n.text("Diese TV-Karte gehört zu einem anderen oder abgemeldeten Konto.")); return; }
        final String itemId=id,action=mode==null?"open":mode; final Api api=app.api; final Library db=app.library; final int g=generation;
        // Consume once: a normal Activity recreation must not start it again.
        setIntent(new Intent(this,MainActivity.class));
        app.io.execute(()-> { try { JSONObject j=api.item(itemId); db.put(j);
            runOnUiThread(()-> { if(g!=generation||app.api!=api||isFinishing()) return; if(action.equals("play")) play(j,0); else if(action.equals("resume")) play(j,Json.position(j)); else open(j); });
        } catch(Exception e) { runOnUiThread(()-> { if(g==generation) toast(I18n.text("TV-Karte konnte nicht geöffnet werden: ")+e.getMessage()); }); } });
    }
    private AlertDialog exitDialog;
    private void confirmExit() {
        if(exitDialog!=null&&exitDialog.isShowing()) return;
        exitDialog=LowfinDialog.builder(this).setTitle(I18n.text("Lowfin beenden?")).setMessage(I18n.text("Möchtest du die App wirklich beenden?"))
            .setPositiveButton(I18n.text("Beenden"),(dialog,which)->finish()).setNegativeButton(I18n.text("Weiter ansehen"),null).create();
        exitDialog.setOnShowListener(dialog->{ Button stay=exitDialog.getButton(AlertDialog.BUTTON_NEGATIVE); stay.setFocusableInTouchMode(true); stay.requestFocus(); stay.post(stay::requestFocus); }); exitDialog.show();
    }
    @Override public void onBackPressed() {
        if(drawerOpen) { setDrawer(false); return; }
        if(screen==null&&app.account!=null) { show(new Screen("home",I18n.text("Deine Bibliothek"),null,null,null),false);loadViews();checkSession();return; }
        if(!history.isEmpty()) { Screen prev=history.pop(); if(isSettingsPage(prev.kind)) { Deque<Screen> remaining=new ArrayDeque<>(history); show(prev,false); history.addAll(remaining); return; } screen=prev; generation++; shell(prev.kind.equals("detail")?"Details":prev.title); switch(prev.kind) {
            case "person": person(); break; case "seriesResume": seriesResume(); break;
            case "seriesContinueItems": seriesContinueItems(); break; case "seasons": seasons(prev.item); break; case "detail": detail(prev.item); break; case "live": live(); break; case "liveGuide": programmeGuide(); break; case "home": home(); break;
            case "recommendations": recommendationItems(); break; case "settings":settings();break; case "ratings":ratingSettings();break; case "recordings":recordings();break; default: renderCurrent();
        } Motion.enter(contentStage,false); } else if(app.account!=null&&screen!=null&&!screen.kind.equals("home")) {
            show(new Screen("home",I18n.text("Deine Bibliothek"),null,null,null),false);
        } else if(screen!=null&&screen.kind.equals("home")&&grid!=null&&grid.getAdapter() instanceof HomeAdapter&&focusedHomeRow!=((HomeAdapter)grid.getAdapter()).firstRow()) {
            int first=((HomeAdapter)grid.getAdapter()).firstRow();setHomeFocusMode(first); ((HomeAdapter)grid.getAdapter()).requestRow(first);
        } else confirmExit();
    }
}
