package de.lowfin.tv;

import android.app.*;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.datasource.DataSource;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.ui.PlayerView;
import okhttp3.HttpUrl;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

@androidx.media3.common.util.UnstableApi
public final class PlayerActivity extends Activity {
    private LowfinApp app;
    private Api api;
    private Library library;
    private CompanionApi companion;
    private CompanionApi.Session companionSession;
    private RemotePlayback remotePlayback;
    private ServerNotice serverNotice;
    private String timingNoticeItem="";
    private PlaybackDuck<ExoPlayer> noticeDuck;
    private boolean explicitRestart,restoredPosition;
    private final EpisodeCompletion episodeCompletion=new EpisodeCompletion();
    private long transitionBegan=-1,contentTransitionBegan=-1,introSeekBegan=-1,introContentBegan=-1;
    private int preparedGeneration=-1;
    private JSONObject item,source;
    private JSONArray segments=new JSONArray();
    private final Set<String> skipped=new HashSet<>();
    private PlayerView view;
    private ExoPlayer player;
    private java.util.concurrent.CompletableFuture<Boolean> seasonRule=java.util.concurrent.CompletableFuture.completedFuture(false);
    private boolean seasonRuleWaiting;
    private EpisodePreloader episodePreloader;
    private EpisodeSourcePreparation nextPreparedSource,incomingPreparedSource,loadingPreparedSource,activePreparedSource;
    private AdaptiveLoadControl playbackLoadControl;
    private String sourcePreparationAttempted="";
    private String sourcePreparationReason="not-requested",sourcePreparationFailure="";
    private long sourcePreparationHeap,sourcePreparationRam=-1,sourcePreparationBuffer,sourcePreparationRemaining;
    private boolean sourcePreparationCandidate;
    private JSONObject previousSourcePreparation=new JSONObject();
    private final ArrayDeque<JSONObject> sourcePreparationDecisions=new ArrayDeque<>();
    private boolean preparedSourceUsed;
    private EpisodePreloader.Metadata nextEpisodeMetadata;
    private boolean prefetchedMetadataUsed;
    private VideoCache.ReadStats videoReads;
    private PlaybackStartupTrace startupTrace;
    private final PlaybackStartupTrace.History startupHistory=new PlaybackStartupTrace.History();
    private DecoderInputReserve.State decoderInputReserve;
    private boolean decoderInputReserveDisabled;
    private boolean nextPreloadHandoff,prefetchedStart,nextPlayerHandoff,playerRetained,playerWasReused;
    private String playerProfile;
    private Player.Listener playbackListener;
    private androidx.media3.exoplayer.analytics.AnalyticsListener playbackAnalytics;
    private volatile LoudnessAudioProcessor audioLeveler;
    private boolean audioNormalizationDisabled;
    private boolean audioLevelerStereo;
    private JSONArray loudnessMeasurements=new JSONArray();
    private PlayerChrome chrome;
    private TextView message;
    private BufferBar bufferBar;
    private PlaybackLoading loading;
    private final SeekGesture seekGesture=new SeekGesture();
    private final PlayerMenuPress menuPress=new PlayerMenuPress();
    private int seekDirection;
    private String logoRequest="";
    private JSONObject logoSeries;
    private Button skip;
    private JSONObject offeredSegment;
    private long requestedPosition;
    private int audio=-1,subtitle=-1;
    private boolean initialAudioApplied;
    private volatile int generation;
    private String sourceId,sessionId,liveId,method="DirectPlay";
    private boolean live,started,forceHls,released,subtitleChosen,revealControlsOnStart=true;
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private long lastReport,denoiseReadySince;
    private long loadBegan;
    private boolean firstFrameLogged,denoiseActive,denoiseDisabled;
    private List<String> liveCandidates=Collections.emptyList();
    private int liveCandidate;
    private final LiveBufferWatchdog liveBuffer=new LiveBufferWatchdog();
    private final Runnable hideControls=()-> { if(player!=null&&player.getPlayWhenReady()&&!seekGesture.active()) hideChrome(); };
    private final Runnable tick=new Runnable() { @Override public void run() {
        if(released||player==null) return;
        if(chrome!=null&&chrome.getVisibility()==View.VISIBLE&&!seekGesture.active()) chrome.update(player.getCurrentPosition(),player.getBufferedPosition(),player.getDuration(),player.getPlayWhenReady(),live);
        if(live&&player.getPlaybackState()==Player.STATE_BUFFERING) {
            int action=liveBuffer.poll(SystemClock.elapsedRealtime());
            if(action==LiveBufferWatchdog.RECONNECT) { retryLiveTransport(); message.setText(I18n.text("Live-Stream wird erneut verbunden …")); }
            else if(action==LiveBufferWatchdog.FAIL) { player.stop(); message.setText(I18n.text("Der Sender liefert keine abspielbaren Daten.\nOptionen → Stream erneut verbinden oder einen anderen Sender wählen.")); loading.stop(); message.setVisibility(View.VISIBLE); showChrome(true); }
        }
        if(player.getPlaybackState()==Player.STATE_READY) {
            long position=player.getCurrentPosition();
            if(!live) {pollNextPreload(position);applySegments(position);}
            if(started&&SystemClock.elapsedRealtime()-lastReport>=10000) { report("/Progress",position); lastReport=SystemClock.elapsedRealtime(); }
        }
        handler.removeCallbacks(this); handler.postDelayed(this,500);
    }};
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved); app=(LowfinApp)getApplication(); library=app.library; seekGesture.configure(app.settings.getInt("seekSeconds",5),app.settings.getBoolean("seekAcceleration",true));
        if(app.account==null) { released=true; finish(); return; }
        api=new Api(app.account);
        episodePreloader=new EpisodePreloader(api,app.videoCache,this::preloadRequest,(state,bytes,elapsed,budget)-> {
            app.diagnostics.record(Diagnostics.Event.NEXT_PRELOAD,state,bytes,elapsed,budget);
            android.util.Log.i("LowfinPlayer","Next episode preload: state="+state+" bytes="+bytes+" elapsedMs="+elapsed+" budget="+budget);
        },next->PlaybackPolicy.autoSkip("Intro",next,app.settings));
        companion=app.companion;
        explicitRestart=saved==null&&getIntent().getBooleanExtra("restart",false); restoredPosition=saved!=null;
        try { item=new JSONObject(getIntent().getStringExtra("item")); } catch(Exception e) { finish(); return; }
        requestedPosition=saved!=null?saved.getLong("position"):getIntent().getLongExtra("position",0);
        audio=saved!=null?saved.getInt("audioStreamIndex",-1):getIntent().getIntExtra("audioStreamIndex",-1);
        sourceId=saved!=null?saved.getString("mediaSourceId",""):getIntent().getStringExtra("mediaSourceId");
        live="TvChannel".equals(item.optString("Type"));
        app.playing=true; getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); Ui.immersive(this);
        layout(); load(requestedPosition,false);
        noticeDuck=new PlaybackDuck<>(handler,()->player,p->p.getVolume(),(p,volume)->p.setVolume((float)volume));
        serverNotice=new ServerNotice(this,handler,()-> {if(!released)noticeDuck.lower();});
        remotePlayback=new RemotePlayback(api,handler,new RemotePlayback.Actions() {
            @Override public void command(String command,long positionMs) {remoteCommand(command,positionMs);}
            @Override public void message(String header,String text,long timeoutMs) {if(!released)serverNotice.show(header,text,timeoutMs);}
        });remotePlayback.start();
    }
    private void remoteCommand(String command,long target) {
        if(released)return;
        if("Stop".equals(command)) { release();finish();return; }
        if(player==null)return;
        seekGesture.reset();
        switch(command) {
            case "Pause":player.pause();break;
            case "Unpause":player.play();break;
            case "PlayPause":if(player.getPlayWhenReady())player.pause();else player.play();break;
            case "Seek":if(!live)seekTo(target);break;
        }
        showChrome(false);
    }
    private void layout() {
        FrameLayout root=new FrameLayout(this); root.setBackgroundColor(Color.BLACK);
        view=new PlayerView(this); view.setUseController(false); view.setKeepContentOnPlayerReset(true); view.setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);
        root.addView(view,new FrameLayout.LayoutParams(-1,-1));
        chrome=new PlayerChrome(this,live,"Episode".equals(item.optString("Type")),new PlayerChrome.Actions() {
            @Override public void toggle() { if(player!=null) { if(player.getPlayWhenReady()) player.pause(); else player.play(); showChrome(false); } }
            @Override public void seek(long delta) { seekTo(position()+delta); }
            @Override public boolean seekHeld(int direction,KeyEvent event) { return heldSeek(direction,event); }
            @Override public void seekTo(long target) { PlayerActivity.this.seekTo(target); }
            @Override public void options() { optionsMenu(); }
            @Override public void next() { nextEpisode(false); }
            @Override public void channels() { PlayerActivity.this.channels(); }
        });
        FrameLayout.LayoutParams bottom=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM); root.addView(chrome,bottom); root.addView(chrome.identity,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP|Gravity.LEFT)); updateChromeTitle();
        message=Ui.text(this,I18n.text("Stream wird geöffnet …"),14,Color.WHITE); message.setGravity(Gravity.CENTER); message.setPadding(Ui.dp(this,20),Ui.dp(this,12),Ui.dp(this,20),Ui.dp(this,12)); message.setBackground(Ui.background(0xe619191c,0));
        FrameLayout.LayoutParams center=new FrameLayout.LayoutParams(Ui.dp(this,420),-2,Gravity.CENTER); root.addView(message,center);
        bufferBar=new BufferBar(this); bufferBar.setVisibility(View.GONE); root.addView(bufferBar,new FrameLayout.LayoutParams(Ui.dp(this,160),Ui.dp(this,20),Gravity.CENTER));
        loading=new PlaybackLoading(handler,bufferBar);
        skip=Ui.quiet(this,I18n.text("Überspringen"),this::skipOfferedSegment); skip.setVisibility(View.GONE);
        FrameLayout.LayoutParams skipLayout=new FrameLayout.LayoutParams(-2,Ui.dp(this,36),Gravity.END|Gravity.BOTTOM); skipLayout.setMargins(0,0,Ui.dp(this,32),Ui.dp(this,192)); root.addView(skip,skipLayout);
        setContentView(root); view.setOnClickListener(v->{ if(chrome.getVisibility()==View.VISIBLE) hideChrome(); else showChrome(true); }); view.requestFocus();
    }
    private void updateChromeTitle() {
        chrome.title.setText(item.optString("Type").equals("Episode")?item.optString("SeriesName",item.optString("Name")):item.optString("Name"));
        JSONObject artwork=Artwork.logo(item)!=null?item:logoSeries!=null&&logoSeries.optString("Id").equals(item.optString("SeriesId"))?logoSeries:null;
        if(live&&app.images!=null) app.images.channelLogo(chrome.logo,item);
        else if(artwork!=null&&app.images!=null) app.images.logo(chrome.logo,artwork); else chrome.logo.setImageDrawable(null);
        String series=item.optString("SeriesId");
        if(!series.isEmpty()&&Artwork.logo(item)==null&&!series.equals(logoRequest)) {
            logoRequest=series; final Api logoApi=app.api;
            app.io.execute(()-> { try { JSONObject data=logoApi.item(series); runOnUiThread(()-> { if(!released&&series.equals(item.optString("SeriesId"))) { logoSeries=data; app.images.logo(chrome.logo,data); } }); } catch(Exception ignored) {} });
        }
        String caption="";
        if(!live) {
            if("Episode".equals(item.optString("Type"))) caption=Json.label(item);
            else {
                List<String> facts=new ArrayList<>();int year=item.optInt("ProductionYear");if(year>0)facts.add(String.valueOf(year));
                String genres=Json.genres(item);if(!genres.isEmpty())facts.add(genres);caption=String.join(" · ",facts);
            }
        }
        chrome.caption.setText(caption);chrome.caption.setVisibility(caption.isEmpty()?View.GONE:View.VISIBLE);
    }
    private void showChrome(boolean focus) {
        chrome.setVisibility(View.VISIBLE); chrome.identity.setVisibility(View.VISIBLE); if(player!=null&&!seekGesture.active()) chrome.update(position(),player.getBufferedPosition(),player.getDuration(),player.getPlayWhenReady(),live);
        if(focus) chrome.play.requestFocus(); handler.removeCallbacks(hideControls); handler.postDelayed(hideControls,app.settings.getInt("controlsSeconds",5)*1000L);
    }
    private void hideChrome() { chrome.setVisibility(View.GONE); chrome.identity.setVisibility(View.GONE); handler.removeCallbacks(hideControls); view.requestFocus(); }
    private void seekTo(long target) {
        seekTo(target,true);
    }
    private void seekTo(long target,boolean revealControls) {
        if(player==null||live) return;long duration=player.getDuration();
        if(player.isCurrentMediaItemSeekable()&&duration>0) player.seekTo(Math.max(0,Math.min(target,duration)));
        if(revealControls) showChrome(false);
    }
    private void skipOfferedSegment() {
        if(player==null||offeredSegment==null||skip.getVisibility()!=View.VISIBLE) return;
        long target=PlaybackPolicy.segmentTarget(offeredSegment,position(),player.getDuration(),player.isCurrentMediaItemSeekable());
        if(target>=0) seekTo(target,false);
        offeredSegment=null;skip.setVisibility(View.GONE);view.requestFocus();
    }
    private void optionsMenu() {
        handler.removeCallbacks(hideControls);
        String[] labels=live?new String[]{I18n.text("Tonspur"),I18n.text("Untertitel"),I18n.text("Medienversion"),I18n.text("Sender wechseln"),I18n.text("Aktuelles Programm"),I18n.text("Stream erneut verbinden"),I18n.text("Über Server abspielen")}:new String[]{I18n.text("Tonspur"),I18n.text("Untertitel"),I18n.text("Medienversion"),I18n.text("Kapitel"),I18n.text("Über Server abspielen")};
        LowfinDialog.builder(this).setTitle(I18n.text("Wiedergabeoptionen")).setItems(labels,(d,index)-> {
            if(index==0) streams("Audio"); else if(index==1) streams("Subtitle"); else if(index==2) versions();
            else if(live&&index==3) channels(); else if(live&&index==4) guide(); else if(!live&&index==3) chapters();
            else if(live&&index==5) { if(player!=null) { liveBuffer.reset(); player.stop(); player.prepare(); player.play(); } else load(0,true); }
            else { forceHls=true; load(position(),true); }
        }).setNegativeButton(I18n.text("Schließen"),null).show();
    }
    private void load(long position,boolean keepSelections) { load(position,keepSelections,true); }
    private void load(long position,boolean keepSelections,boolean revealControls) {
        EpisodeSourcePreparation previous=incomingPreparedSource!=null?incomingPreparedSource:nextPreparedSource;
        previousSourcePreparation=Json.obj("decision",sourcePreparationDecision(),"decisions",new JSONArray(new ArrayList<>(sourcePreparationDecisions)),"state",previous==null?new JSONObject():previous.status());
        sourcePreparationDecisions.clear();
        sourcePreparationReason="not-requested";sourcePreparationFailure="";sourcePreparationRam=-1;
        sourcePreparationHeap=sourcePreparationBuffer=sourcePreparationRemaining=0;sourcePreparationCandidate=false;
        if(loadingPreparedSource!=null)loadingPreparedSource.close();loadingPreparedSource=incomingPreparedSource;incomingPreparedSource=null;
        cancelNextSource();retireActiveSource();sourcePreparationAttempted="";preparedSourceUsed=false;
        seasonRuleWaiting=false;seasonRule=java.util.concurrent.CompletableFuture.completedFuture(false);
        revealControlsOnStart=revealControls;preparedGeneration=-1;introSeekBegan=-1;introContentBegan=-1;contentTransitionBegan=transitionBegan;
        boolean retain=nextPlayerHandoff;nextPlayerHandoff=false;
        if(noticeDuck!=null)noticeDuck.close();
        handler.removeCallbacks(tick);
        if(episodePreloader!=null)episodePreloader.reset();prefetchedStart=nextPreloadHandoff;nextPreloadHandoff=false;videoReads=null;
        seekGesture.reset(); loading.stop(); cleanupSession(); final int g=++generation; started=false; requestedPosition=position; segments=new JSONArray(); skipped.clear(); offeredSegment=null;skip.setVisibility(View.GONE);
        detachPlaybackListeners();
        playerRetained=retain&&player!=null;
        if(playerRetained)player.pause();
        if(player!=null&&!playerRetained) { view.setPlayer(null); player.release(); player=null; }
        message.setVisibility(View.GONE); loading.begin(prefetchedStart&&!revealControls&&!live); updateChromeTitle(); if(revealControlsOnStart) showChrome(false); else hideChrome();
        loadBegan=SystemClock.elapsedRealtime(); firstFrameLogged=false;
        final PlaybackStartupTrace requestedTrace=app.diagnostics.enabled()?new PlaybackStartupTrace(loadBegan):null;startupTrace=requestedTrace;
        if(requestedTrace!=null){requestedTrace.transition(contentTransitionBegan);startupHistory.add(requestedTrace);}
        final String id=item.optString("Id"); final boolean isLive=live;
        final EpisodePreloader.Metadata metadataHint=nextEpisodeMetadata;nextEpisodeMetadata=null;prefetchedMetadataUsed=false;
        final boolean restart=explicitRestart,keepPosition=keepSelections||restoredPosition; explicitRestart=false; restoredPosition=false;
        final String requestedSource=sourceId; final int requestedAudio=audio,requestedSubtitle=subtitle; final boolean force=forceHls;
        final boolean parallelStart=PlaybackStart.overlap(prefetchedStart,restart,isLive,force,item.optString("Type"));
        if(!isLive)loadSegments(id,g);
        if(isLive) app.settings.edit().putString("lastChannel",id).apply();
        final VideoCache requestedCache=app.videoCache;
        app.io.execute(()-> {
            if(g!=generation||released) return;
            long began=SystemClock.elapsedRealtime(); DeviceCodecs.warmUp();
            if(!isLive&&g==generation&&!released) requestedCache.warmUp();
            android.util.Log.i("LowfinPlayer","Local startup preparation: "+(SystemClock.elapsedRealtime()-began)+" ms (overlaps metadata/negotiation)");
        });
        network.execute(()-> {
            JSONObject negotiated=null,chosen=null; String negotiatedLive=null,negotiatedSession=null;
            PlaybackStart startup=null;
            try {
                if(g!=generation||released) return;
                // Companion prepare reads identity only and fetches fresh rules; no prefetched rule/session is reused.
                if(parallelStart)startup=new PlaybackStart(prepareCompanion(Json.obj("Id",id,"Type","Episode"),0,true,false,isLive,g),0,true);
                long stage=SystemClock.elapsedRealtime();if(requestedTrace!=null)requestedTrace.mark(PlaybackStartupTrace.Step.METADATA_REQUEST);
                JSONObject detailed=parallelStart&&metadataHint!=null?metadataHint.value(id,TimeUnit.NANOSECONDS.toMillis(System.nanoTime())):null;
                final boolean usedMetadata=detailed!=null;if(detailed==null)detailed=api.item(id);
                if(requestedTrace!=null)requestedTrace.mark(PlaybackStartupTrace.Step.METADATA);
                final SeriesPlayback seriesSettings=new SeriesPlayback(this,api.account,app.companion);
                final String seriesId="Episode".equals(detailed.optString("Type"))?detailed.optString("SeriesId"):"";
                final java.util.concurrent.CompletableFuture<Boolean> requestedSeasonRule=seriesId.isEmpty()?java.util.concurrent.CompletableFuture.completedFuture(false):java.util.concurrent.CompletableFuture.supplyAsync(()->seriesSettings.refresh(seriesId),app.io);

                android.util.Log.i("LowfinPlayer","Item metadata: "+(SystemClock.elapsedRealtime()-stage)+" ms");
                final long initialPosition=PlaybackPolicy.startPosition(detailed,position,getIntent().getBooleanExtra("resumeFromHome",false),restart,keepPosition);
                if(g!=generation||released)return;
                if(startup==null)startup=new PlaybackStart(prepareCompanion(detailed,initialPosition,restart,keepPosition,isLive,g),initialPosition,false);
                final long negotiationPosition=startup.requestPosition();
                android.util.Log.i("LowfinPlayer","Playback preparation overlapped="+parallelStart);
                int audioIndex=requestedAudio,subtitleIndex=keepSelections?requestedSubtitle:-1;
                if(!keepSelections) {
                    JSONArray sources=Json.array(detailed,"MediaSources");
                    JSONObject first=sources.optJSONObject(0);
                    for(int i=0;i<sources.length();i++) { JSONObject s=sources.optJSONObject(i); if(s!=null&&Json.str(s,"Id").equals(requestedSource)) first=s; }
                    if(first!=null) { if(requestedAudio<0) audioIndex=first.optInt("DefaultAudioStreamIndex",-1); subtitleIndex=-1; }
                }
                if(g!=generation||released) return;
                stage=SystemClock.elapsedRealtime();
                JSONObject request=PlaybackPolicy.request(api.account.user,app.settings.getInt("height",720),app.settings.getInt("bitrate",4000000),isLive,force,negotiationPosition,audioIndex,subtitleIndex,requestedSource,app.settings.getBoolean("stereo",true));
                if(!force) { LocalPlayback.negotiate(request); request.put("EnableTranscoding",app.settings.getBoolean("serverFallback",false)); }
                PlaybackOptions.negotiate(request,app.settings);
                if(!isLive) HdrPolicy.configure(this,request,app.settings.getBoolean("hdrPlayback",false));
                if(isLive) { LiveStreams.configure(request,force); }
                android.util.Log.i("LowfinPlayer","Device profile preparation: "+(SystemClock.elapsedRealtime()-stage)+" ms");
                stage=SystemClock.elapsedRealtime();
                if(requestedTrace!=null)requestedTrace.mark(PlaybackStartupTrace.Step.NEGOTIATION_REQUEST);
                negotiated=api.post("/Items/"+id+"/PlaybackInfo",request,"UserId",api.account.user);
                if(requestedTrace!=null)requestedTrace.mark(PlaybackStartupTrace.Step.NEGOTIATION);
                android.util.Log.i("LowfinPlayer","Playback negotiation: "+(SystemClock.elapsedRealtime()-stage)+" ms");
                negotiatedSession=Json.str(negotiated,"PlaySessionId");
                if(!Json.str(negotiated,"ErrorCode").isEmpty()) throw new IllegalStateException(I18n.text("Wiedergabe nicht möglich: ")+Json.str(negotiated,"ErrorCode"));
                JSONArray sources=Json.array(negotiated,"MediaSources"); chosen=sources.optJSONObject(0);
                if(chosen==null) throw new IllegalStateException(I18n.text("Keine abspielbare Medienquelle"));
                negotiatedLive=Json.str(chosen,"LiveStreamId");
                stage=SystemClock.elapsedRealtime();
                final CompanionApi.Prepared companionPrepared=startup.complete();
                if(requestedTrace!=null)requestedTrace.mark(PlaybackStartupTrace.Step.COMPANION);
                final long startPosition=companionPrepared.position;
                android.util.Log.i("LowfinPlayer","Companion wait after negotiation: "+(SystemClock.elapsedRealtime()-stage)+" ms");
                if(g!=generation||released){closeNegotiated(negotiatedLive,negotiatedSession);return;}
                if(isLive) { chosen=LiveStreams.openIfNeeded(api,chosen,request,negotiatedSession); negotiatedLive=chosen.optString("LiveStreamId"); }
                String playMethod="DirectPlay",stream;
                boolean hls=false;
                List<String> liveUrls=isLive?LiveStreams.candidates(api,id,chosen,negotiatedSession,force,app.settings.getBoolean("serverFallback",false)):Collections.emptyList();
                if(isLive&&!liveUrls.isEmpty()) { stream=liveUrls.get(0); hls=stream.toLowerCase(Locale.ROOT).contains(".m3u8"); playMethod=LiveStreams.server(api,stream)?"DirectStream":"DirectPlay"; if(force) playMethod="Transcode"; }
                else if(isLive) throw new IllegalStateException(I18n.text("Keine direkte Live-Stream-Adresse verfügbar. Optional Server-Transcoding in den Einstellungen zulassen."));
                else if((force||!chosen.optBoolean("SupportsDirectPlay"))&&!Json.str(chosen,"TranscodingUrl").isEmpty()) {
                    stream=resolve(Json.str(chosen,"TranscodingUrl")); playMethod=chosen.optString("TranscodingSubProtocol").equals("hls")||stream.contains("m3u8")?"Transcode":"DirectStream"; hls=stream.contains("m3u8");
                    HttpUrl.Builder url=HttpUrl.get(stream).newBuilder();
                    if(!isLive) { url.removeAllQueryParameters("startTimeTicks"); url.setQueryParameter("StartTimeTicks","0"); }
                    if(force||app.settings.getBoolean("serverFallback",false)) { int height=app.settings.getInt("height",720); url.setQueryParameter("MaxWidth",String.valueOf(PlaybackPolicy.width(height))); url.setQueryParameter("MaxHeight",""+height); }
                    if(force&&app.settings.getBoolean("stereo",true)) { url.setQueryParameter("MaxAudioChannels","2"); url.setQueryParameter("AudioChannels","2"); }
                    stream=url.build().toString();
                } else if(!force&&(chosen.optBoolean("SupportsDirectPlay")||chosen.optBoolean("SupportsDirectStream"))) {
                    playMethod=chosen.optBoolean("SupportsDirectPlay")&&!isLive?"DirectPlay":"DirectStream";
                    stream=api.url("/Videos/"+id+"/stream","Static",true,"MediaSourceId",chosen.optString("Id"),"LiveStreamId",negotiatedLive.isEmpty()?null:negotiatedLive,
                        "DeviceId",api.account.device,"PlaySessionId",negotiatedSession).toString();
                } else throw new IllegalStateException(I18n.text("Kein direkt abspielbarer Stream. Optional ‚Über Server abspielen‘ wählen."));
                JSONObject full=detailed,src=chosen; String url=stream,playSession=negotiatedSession,liveStream=negotiatedLive,mode=playMethod; boolean useHls=hls;
                final int selectedAudio=audioIndex,selectedSubtitle=subtitleIndex;
                if(requestedTrace!=null)requestedTrace.mark(PlaybackStartupTrace.Step.STREAM_URL);
                final Runnable persistMetadata=PlaybackMetadata.snapshot(library,full,requestedTrace==null?null:()->requestedTrace.mark(PlaybackStartupTrace.Step.LIBRARY_WRITE));
                if(requestedTrace!=null)requestedTrace.mark(PlaybackStartupTrace.Step.LIBRARY_SNAPSHOT);
                stage=SystemClock.elapsedRealtime();
                VideoCache.ReadStats reads=new VideoCache.ReadStats();
                String revision=!isLive&&!useHls?EpisodePreloadPolicy.revision(id,src):"";
                if(requestedTrace!=null)requestedTrace.mark(PlaybackStartupTrace.Step.CACHE_KEY);
                boolean allowCache=true;
                if(!isLive&&!useHls&&!PlaybackStart.needsEncoderCleanup(isLive,mode,src,liveStream))allowCache=requestedCache.repairLength(api,url,revision,src.optLong("Size"));
                if(!allowCache)android.util.Log.i("LowfinPlayer","Using uncached stream after unavailable cache-length validation");
                if(requestedTrace!=null)requestedTrace.mark(PlaybackStartupTrace.Step.CACHE_CHECK);
                DataSource.Factory rawData=requestedCache.factory(api,isLive,useHls,revision,reads,allowCache);
                DataSource.Factory data=requestedTrace==null?rawData:requestedTrace.wrap(rawData);
                final boolean preparedCacheAllowed=allowCache;
                if(requestedTrace!=null)requestedTrace.mark(PlaybackStartupTrace.Step.DATA_SOURCE);
                android.util.Log.i("LowfinPlayer","Stream data source ready: "+(SystemClock.elapsedRealtime()-stage)+" ms");
                runOnUiThread(()-> {
                    if(g!=generation||released) { closeNegotiated(liveStream,playSession); return; }
                    // This UI turn orders the startup write before every later stop snapshot.
                    // A cancelled load never queues stale startup data after its replacement.
                    app.cacheIo.execute(persistMetadata);
                    if(requestedTrace!=null)requestedTrace.mark(PlaybackStartupTrace.Step.LIBRARY_QUEUE);
                    if(!preparedCacheAllowed&&loadingPreparedSource!=null){loadingPreparedSource.close();loadingPreparedSource=null;}
                    seasonRule=requestedSeasonRule;prefetchedMetadataUsed=usedMetadata;videoReads=reads;item=full; source=src; sourceId=src.optString("Id"); sessionId=playSession; liveId=liveStream; method=mode;
                    companionSession=companionPrepared.session; requestedPosition=startPosition;
                    liveCandidates=liveUrls; liveCandidate=0; audio=selectedAudio; subtitle=selectedSubtitle; prepare(url,useHls,isLive?0:startPosition,g,data); updateChromeTitle();
                    app.channels.engaged(api.account,id);
                });

            } catch(Exception e) {
                closeNegotiated(negotiatedLive,negotiatedSession);
                runOnUiThread(()-> { if(g==generation&&!released) { if(loadingPreparedSource!=null){loadingPreparedSource.close();loadingPreparedSource=null;} loading.stop(); message.setVisibility(View.VISIBLE); if(playerRetained) {view.setPlayer(null);player.release();player=null;playerRetained=false;} message.setText(I18n.text("Stream konnte nicht gestartet werden.\n")+friendly(e)+I18n.text("\nZurück oder ‚Über Server abspielen‘ wählen.")); showChrome(true); } });
            } finally {if(startup!=null)startup.cancelPending();}
        });
    }
    private void loadSegments(String id,int g) {
        app.io.execute(()-> {
            if(g!=generation||released)return;
            JSONArray result;
            try {
                Api segmentApi=new Api(api.account,api.http.newBuilder().connectTimeout(3,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS).callTimeout(5,TimeUnit.SECONDS).build());
                result=Json.array(segmentApi.get("/MediaSegments/"+id),"Items");
                if(g!=generation||released)return;
                library.state("segments-"+id,result.toString());
            }catch(Exception unavailable) {
                if(g!=generation||released)return;
                try {result=new JSONArray(library.state("segments-"+id));}catch(Exception absent){return;}
            }
            final JSONArray found=result;
            runOnUiThread(()-> {if(g==generation&&!released){segments=found;tryOpeningIntro(g);applyReadySegments(g);}});
        });
    }
    private void tryOpeningIntro(int g) {
        if(!IntroStartup.current(g,generation,preparedGeneration,released,live)||player==null||!IntroStartup.preparing(player.getPlaybackState())||!prefetchedStart||firstFrameLogged||!"DirectPlay".equals(method))return;
        JSONObject intro=IntroStartup.active(segments,position(),player.getDuration(),player.isCurrentMediaItemSeekable(),PlaybackPolicy.autoSkip("Intro",item,app.settings));
        if(intro!=null)skipAutomaticSegment(intro,PlaybackPolicy.segmentTarget(intro,position(),player.getDuration(),true));
    }
    private void applyReadySegments(int g) {
        if(IntroStartup.current(g,generation,preparedGeneration,released,live)&&player!=null&&player.getPlaybackState()==Player.STATE_READY)applySegments(position());
    }
    private Future<CompanionApi.Prepared> prepareCompanion(JSONObject detailed,long initialPosition,boolean restart,boolean keepPosition,boolean isLive,int g) {
        if(isLive||companion==null)return CompletableFuture.completedFuture(new CompanionApi.Prepared(null,initialPosition));
        final long began=SystemClock.elapsedRealtime();
        return app.reports.submit(()-> {
            if(g!=generation||released)throw new CancellationException();
            try {return companion.prepare(detailed,initialPosition,restart,keepPosition);}
            finally {android.util.Log.i("LowfinPlayer","Companion/previous reports: "+(SystemClock.elapsedRealtime()-began)+" ms");}
        });
    }
    private String resolve(String value) {
        HttpUrl parsed=HttpUrl.get(api.account.server+"/").resolve(value);
        HttpUrl base=HttpUrl.get(api.account.server);
        if(parsed==null||!parsed.host().equals(base.host())||parsed.port()!=base.port()||!parsed.scheme().equals(base.scheme())) throw new IllegalArgumentException(I18n.text("Streamadresse außerhalb des Jellyfin-Servers"));
        // Jellyfin returns /Videos/... even when hosted below /jellyfin.
        if(value.startsWith("/")&&!base.encodedPath().equals("/")&&!parsed.encodedPath().startsWith(base.encodedPath()+"/")) return api.account.server+value;
        return parsed.toString();
    }
    private String friendly(Exception e) { return e instanceof Api.Failure?e.getMessage():e instanceof java.io.IOException?I18n.text("Verbindung zum Server prüfen"):e.getMessage(); }
    private void detachPlaybackListeners() {
        if(player!=null) {if(playbackListener!=null)player.removeListener(playbackListener);if(playbackAnalytics!=null)player.removeAnalyticsListener(playbackAnalytics);}
        playbackListener=null;playbackAnalytics=null;
    }
    private void prepare(String url,boolean hls,long position,int g,DataSource.Factory data) {
        long prepareBegan=SystemClock.elapsedRealtime(); liveBuffer.reset();denoiseReadySince=0;
        final PlaybackStartupTrace trace=startupTrace;
        boolean reserve=DecoderInputReserve.eligible(live,hls,item.optString("Type"),method,app.settings.getBoolean("nextEpisodePreload",true),app.settings.getBoolean("nextEpisode",true),decoderInputReserveDisabled);
        String profile=EpisodePlayerReuse.profile(app.settings,audioNormalizationDisabled)+":"+reserve;
        boolean reused=playerRetained&&player!=null&&EpisodePlayerReuse.compatible(playerProfile,profile,live,hls,method,app.settings.getBoolean("videoDenoise",false));
        playerRetained=false;playerWasReused=reused;
        if(player!=null&&!reused) {detachPlaybackListeners();view.setPlayer(null);player.release();player=null;}
        detachPlaybackListeners();
        androidx.media3.extractor.ExtractorsFactory extractors=LocalPlayback.extractors(live,issue->runOnUiThread(()-> {
            if(g!=generation||released||serverNotice==null||timingNoticeItem.equals(item.optString("Id"))) return;
            timingNoticeItem=item.optString("Id");
            serverNotice.show(I18n.resource(R.string.ts_timing_title),timingIssueText(issue),0);
        }));
        if(!reused)audioLeveler=!live&&!audioNormalizationDisabled&&app.settings.getBoolean("audioNormalization",true)?new LoudnessAudioProcessor(app.settings.getInt("audioNormalizationStrength",2)):null;
        audioLevelerStereo=app.settings.getBoolean("stereo",true);
        loudnessMeasurements=new JSONArray();
        if(audioLeveler!=null)audioLeveler.clearMeasurement();
        DefaultMediaSourceFactory mediaSources=new DefaultMediaSourceFactory(data,extractors).setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(6));
        if(!reused) {
            decoderInputReserve=reserve?new DecoderInputReserve.State():null;
            playbackLoadControl=new AdaptiveLoadControl(this,live);
            player=new ExoPlayer.Builder(this,LocalPlayback.renderers(this,audioLevelerStereo,audioLeveler,decoderInputReserve).setExtensionRendererMode(live||audioLeveler!=null?DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON:DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)).setMediaSourceFactory(mediaSources).setLoadControl(playbackLoadControl).build();
        }
        playerProfile=profile;
        if(reused) {player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().clearOverrides().build());player.setRepeatMode(Player.REPEAT_MODE_OFF);player.setShuffleModeEnabled(false);player.setVolume(1f);}
        PlaybackOptions.applySpeed(player,app.settings,app.account,live);
        chrome.setPlaybackSpeed(player.getPlaybackParameters().speed);
        denoiseActive=!denoiseDisabled&&DenoisePolicy.allowed(app.settings.getBoolean("videoDenoise",false),live,source);
        if(denoiseActive) try { player.setVideoEffects(Collections.singletonList(new DenoiseEffect())); }
        catch(RuntimeException error) { denoiseActive=false;denoiseDisabled=true;android.util.Log.w("LowfinPlayer","Noise reduction setup unavailable");player.release();player=null;prepare(url,hls,position,g,data);return; }
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setMaxVideoSize(PlaybackPolicy.width(app.settings.getInt("height",720)),app.settings.getInt("height",720))
            .setMaxVideoFrameRate(PlaybackOptions.fps(app.settings)==0?Integer.MAX_VALUE:PlaybackOptions.fps(app.settings)).setMaxAudioChannelCount(PlaybackOptions.channels(app.settings)==0?Integer.MAX_VALUE:PlaybackOptions.channels(app.settings)).setPreferredAudioLanguages(app.settings.getString("audioLanguage",I18n.language())).setPreferredTextLanguages(app.settings.getString("subtitleLanguage",I18n.language())).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,subtitle<0&&(subtitleChosen||!app.settings.getBoolean("defaultSubtitles",false))).setIgnoredTextSelectionFlags(C.SELECTION_FLAG_DEFAULT|C.SELECTION_FLAG_FORCED).build());
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);
        player.setHandleAudioBecomingNoisy(true); view.setPlayer(player);
        MediaItem.Builder media=new MediaItem.Builder().setUri(url); if(hls) media.setMimeType(MimeTypes.APPLICATION_M3U8);
        if(subtitle>=0) {
            JSONArray streams=Json.array(source,"MediaStreams");
            for(int i=0;i<streams.length();i++) { JSONObject s=streams.optJSONObject(i); if(s==null||s.optInt("Index",-2)!=subtitle||!s.optString("Type").equals("Subtitle")) continue;
                if(s.optString("DeliveryMethod").equals("External")&&!s.optString("DeliveryUrl").isEmpty()) {
                    String codec=s.optString("Codec"); String mime=codec.equals("vtt")?MimeTypes.TEXT_VTT:MimeTypes.APPLICATION_SUBRIP;
                    try { media.setSubtitleConfigurations(Collections.singletonList(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(resolve(s.optString("DeliveryUrl"))))
                        .setMimeType(mime).setLanguage(s.optString("Language")).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build())); } catch(Exception ignored) {}
                }
            }
        }
        android.util.Log.i("LowfinPlayer","Player/decoder setup: "+(SystemClock.elapsedRealtime()-prepareBegan)+" ms");
        initialAudioApplied=false;
        playbackAnalytics=new androidx.media3.exoplayer.analytics.AnalyticsListener() {
            @Override public void onRenderedFirstFrame(EventTime time,Object output,long timestamp) {
                if(g==generation&&!released&&trace!=null&&trace.rendered(timestamp))android.util.Log.i("LowfinPlayer","Playback startup timing: "+trace.snapshot());
            }
            @Override public void onAudioInputFormatChanged(EventTime time,Format format,androidx.media3.exoplayer.DecoderReuseEvaluation evaluation) {
                if(g==generation&&!released&&trace!=null)trace.audioFormat(format,evaluation);
            }
            @Override public void onVideoInputFormatChanged(EventTime time,Format format,androidx.media3.exoplayer.DecoderReuseEvaluation evaluation) {
                if(g==generation&&!released&&trace!=null)trace.videoFormat(format.width,format.height,evaluation==null?-1:evaluation.result,evaluation==null?-1:evaluation.discardReasons);
            }
            @Override public void onAudioDecoderInitialized(EventTime time,String name,long timestamp,long duration) {
                if(g==generation&&!released&&trace!=null)trace.audioDecoder(name,duration);
            }
            @Override public void onVideoDecoderInitialized(EventTime time,String name,long timestamp,long duration) {
                if(g==generation&&!released&&trace!=null)trace.decoder(true,duration);
                if(g==generation&&!released) android.util.Log.i("LowfinPlayer","Video decoder: "+name+" initMs="+duration);
            }
            @Override public void onDroppedVideoFrames(EventTime time,int count,long elapsed) {
                if(g==generation&&!released) {
                    android.util.Log.w("LowfinPlayer","Dropped video frames="+count+" intervalMs="+elapsed);
                    app.diagnostics.record(Diagnostics.Event.VIDEO_DROPPED,count,elapsed,0,0);
                    if(denoiseActive&&denoiseOverloaded(count,elapsed)) handler.post(()-> {
                        if(g==generation&&!released&&denoiseOverloaded(count,elapsed)) fallbackDenoise("frame-drop-rate dropped="+count+" intervalMs="+elapsed);
                    });
                }
            }
        };
        player.addAnalyticsListener(playbackAnalytics);
        playbackListener=new Player.Listener() {
            @Override public void onPlaybackParametersChanged(PlaybackParameters parameters) {if(g==generation&&!released)chrome.setPlaybackSpeed(parameters.speed);}
            @Override public void onTimelineChanged(Timeline timeline,int reason){if(g==generation&&!released){tryOpeningIntro(g);applyReadySegments(g);}}
            @Override public void onPlayWhenReadyChanged(boolean playWhenReady,int reason) {
                if(g==generation&&!released) denoiseReadySince=playWhenReady&&player.getPlaybackState()==Player.STATE_READY?SystemClock.elapsedRealtime():0;
                if(g==generation&&!released&&started) { report("/Progress",position()); lastReport=SystemClock.elapsedRealtime(); }
            }
            @Override public void onRenderedFirstFrame() { if(g==generation&&!released&&!firstFrameLogged) { firstFrameLogged=true;retireActiveSource();loading.firstFrame();app.diagnostics.record(Diagnostics.Event.FIRST_FRAME,SystemClock.elapsedRealtime()-loadBegan,0,0,0); android.util.Log.i("LowfinPlayer","First video frame after "+(SystemClock.elapsedRealtime()-loadBegan)+" ms"); if(transitionBegan>=0) {android.util.Log.i("LowfinPlayer","Full episode transition first frame after "+(SystemClock.elapsedRealtime()-transitionBegan)+" ms");transitionBegan=-1;} } }
            @Override public void onTracksChanged(Tracks tracks) {
                if(g!=generation||released) return;
                if(trace!=null&&!tracks.getGroups().isEmpty())trace.mark(PlaybackStartupTrace.Step.TRACKS);
                if(!initialAudioApplied&&audio>=0&&method.equals("DirectPlay")) {
                    initialAudioApplied=true;
                    if(!selectLocalAudio(audio)) initialAudioApplied=false;
                }
                applyAudioLoudness();
            }
            @Override public void onPlaybackStateChanged(int state) {
                if(g!=generation||released) return;
                app.diagnostics.record(Diagnostics.Event.PLAYER_STATE,state,position(),Math.max(0,player.getBufferedPosition()-position()),0);
                if(state==Player.STATE_BUFFERING||state==Player.STATE_READY)
                    android.util.Log.i("LowfinPlayer","Playback state="+state+" positionMs="+position()+" bufferedAheadMs="+Math.max(0,player.getBufferedPosition()-position())+" durationMs="+player.getDuration()+" seekable="+player.isCurrentMediaItemSeekable());
                if(state!=Player.STATE_READY) denoiseReadySince=0;
                if(state==Player.STATE_BUFFERING) { cancelNextSource();if(episodePreloader!=null)episodePreloader.stopDownloading();if(live) liveBuffer.begin(SystemClock.elapsedRealtime()); message.setVisibility(View.GONE); loading.buffering(); }
                if(state==Player.STATE_READY) {
                    if(trace!=null)trace.mark(PlaybackStartupTrace.Step.READY);
                    denoiseReadySince=player.getPlayWhenReady()?SystemClock.elapsedRealtime():0;
                    if(getIntent().getBooleanExtra("returnEpisodeDetail",false)&&"Episode".equals(item.optString("Type")))
                        setResult(RESULT_OK,new Intent().putExtra("item",item.toString()).putExtra("accountScope",api.account.scope()));
                    liveBuffer.reset();
                    loading.ready(player.getCurrentTracks().isTypeSelected(C.TRACK_TYPE_VIDEO)); message.setVisibility(View.GONE);
                    if(!player.getCurrentTracks().isTypeSelected(C.TRACK_TYPE_VIDEO))retireActiveSource();
                    if(!started)applyAudioLoudness();
                    if(!started&&revealControlsOnStart) showChrome(false);
                    if(!started) { if(live&&lastReport==0) chrome.resetLiveClock(); started=true; report("",player.getCurrentPosition()); lastReport=SystemClock.elapsedRealtime(); }
                    if(introSeekBegan>=0) {
                        loading.introReady(firstFrameLogged);
                        if(trace!=null){trace.finishIntroSeek();android.util.Log.i("LowfinPlayer","Intro seek timing: "+trace.snapshot());}
                        android.util.Log.i("LowfinPlayer","Intro seek ready after "+(SystemClock.elapsedRealtime()-introSeekBegan)+" ms");introSeekBegan=-1;
                        if(introContentBegan>=0)android.util.Log.i("LowfinPlayer","Full episode content ready after "+(SystemClock.elapsedRealtime()-introContentBegan)+" ms");
                    }
                    applyReadySegments(g);
                }
                if(state==Player.STATE_ENDED&&!live) finishEpisode();
            }
            @Override public void onPlayerError(PlaybackException error) {
                loading.stop();
                if(g!=generation||released) return;
                PlaybackDiagnostics.record(app,error,player,live,method);
                app.diagnostics.record(Diagnostics.Event.PLAYER_ERROR,error.errorCode,position(),Math.max(0,player.getBufferedPosition()-position()),0);
                if(DecoderInputReserve.retryStandard(error,decoderInputReserve,decoderInputReserveDisabled)) {
                    decoderInputReserveDisabled=true;nextPlayerHandoff=false;long resume=Math.max(requestedPosition,position());
                    android.util.Log.w("LowfinPlayer","Decoder input reserve unavailable; retrying standard capacity");
                    load(resume,true,revealControlsOnStart);return;
                }
                if(playerWasReused&&!live) {
                    playerWasReused=false;long resume=Math.max(requestedPosition,position());
                    android.util.Log.w("LowfinPlayer","Episode player reuse fallback; code="+error.errorCode);
                    load(resume,true,revealControlsOnStart);return;
                }
                if(audioLeveler!=null&&!audioNormalizationDisabled&&LocalPlayback.audioFailure(error)) {
                    audioNormalizationDisabled=true;long resume=position();
                    toast(I18n.resource(R.string.audio_normalization_fallback));
                    android.util.Log.w("LowfinPlayer","Volume leveling disabled for this playback; retrying original audio; code="+error.errorCode);
                    load(resume,true,revealControlsOnStart);return;
                }
                if(denoiseActive&&(error.errorCode==PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED||error.errorCode==PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED)) { fallbackDenoise("video-processing-error code="+error.errorCode);return; }
                if(live&&liveCandidate+1<liveCandidates.size()) { retryLiveTransport(); return; }
                if(!forceHls&&app.settings.getBoolean("serverFallback",false)) { long p=Math.max(requestedPosition,position()); forceHls=true; message.setText(I18n.text("Kompatibler Serverstream wird versucht …")); load(p,true,revealControlsOnStart); }
                else { message.setText(I18n.text("Wiedergabefehler: ")+error.getErrorCodeName()+I18n.text("\nZurück oder erneut ‚Über Server abspielen‘ wählen.")); loading.stop(); message.setVisibility(View.VISIBLE); showChrome(true); }
            }
        };
        player.addListener(playbackListener);
        android.util.Log.i("LowfinPlayer","Episode player reused="+reused);
        androidx.media3.exoplayer.source.MediaSource prepared=null;
        if(reused&&loadingPreparedSource!=null&&subtitle<0&&!app.settings.getBoolean("defaultSubtitles",false)
            &&app.settings.getBoolean("nextEpisodePreload",true)&&app.settings.getInt("videoCacheMb",500)>0)
            prepared=loadingPreparedSource.take(player,api.account.scope(),item.optString("Id"),EpisodePreloadPolicy.revision(item.optString("Id"),source),url,position,trace);
        if(prepared!=null) {
            activePreparedSource=loadingPreparedSource;loadingPreparedSource=null;preparedSourceUsed=true;
            player.setMediaSource(prepared,position);player.prepare();player.setPlayWhenReady(true);
        }else {
            if(loadingPreparedSource!=null){loadingPreparedSource.close();loadingPreparedSource=null;}
            EpisodePlayerReuse.replace(player,mediaSources,media.build(),position);
        }
        if(trace!=null)trace.mark(PlaybackStartupTrace.Step.PLAYER_PREPARE);
        preparedGeneration=g;tryOpeningIntro(g);applyReadySegments(g);
        requestAudioLoudness(g);
        handler.removeCallbacks(tick); handler.post(tick);
    }
    private void requestAudioLoudness(int g) {
        if(audioLeveler==null||live||!"DirectPlay".equals(method)||companion==null||sourceId==null||sourceId.isEmpty()) return;
        final LoudnessAudioProcessor processor=audioLeveler;final ExoPlayer current=player;final CompanionApi client=companion;
        final String id=item.optString("Id"),version=sourceId;
        // Calibration never delays stream negotiation or first frame. One bounded read per source,
        // not per track switch or playback progress report.
        app.io.execute(()-> {
            try {
                JSONArray result=client.audioLoudness(id,version);
                runOnUiThread(()-> { if(!released&&g==generation&&player==current&&audioLeveler==processor&&version.equals(sourceId)&&id.equals(item.optString("Id"))) { loudnessMeasurements=result;applyAudioLoudness(); } });
            } catch(Exception ignored) { /* Local leveling remains available without Companion. */ }
        });
    }
    private void applyAudioLoudness() {
        if(audioLeveler==null||player==null) return;
        audioLeveler.clearMeasurement();
        if(live||!"DirectPlay".equals(method)||source==null) return;
        Format selected=null;
        for(Tracks.Group group:player.getCurrentTracks().getGroups()) if(group.getType()==C.TRACK_TYPE_AUDIO) for(int track=0;track<group.length;track++) if(group.isTrackSelected(track)) {
            if(selected!=null) return;selected=group.getTrackFormat(track);
        }
        if(selected==null) return;
        int index=LoudnessTracks.stream(Json.array(source,"MediaStreams"),selected);
        String profile=audioLevelerStereo?LoudnessTracks.STEREO:LoudnessTracks.NATIVE;
        JSONObject measurement=LoudnessTracks.measurement(loudnessMeasurements,index,profile);
        if(measurement!=null) audioLeveler.measurement(measurement.optDouble("integratedLufs",Double.NaN),measurement.optDouble("truePeakDb",Double.NaN));
    }
    private boolean denoiseOverloaded(int count,long interval) {
        return player!=null&&DenoisePolicy.overloaded(count,interval,denoiseReadySince==0?0:SystemClock.elapsedRealtime()-denoiseReadySince,player.isPlaying(),player.getPlaybackState()==Player.STATE_READY);
    }
    private void fallbackDenoise(String reason) {
        if(!denoiseActive||released) return;
        denoiseDisabled=true;denoiseActive=false;long resume=position();
        toast(I18n.resource(R.string.denoise_fallback));android.util.Log.w("LowfinPlayer","Noise reduction disabled for playback; reason="+reason+"; retrying native output");
        load(resume,true,revealControlsOnStart);
    }
    private void retryLiveTransport() {
        if(player==null) return;
        if(liveCandidate+1<liveCandidates.size()) {
            String next=liveCandidates.get(++liveCandidate); view.setPlayer(null); player.release(); player=null;
            method=LiveStreams.server(api,next)?"DirectStream":"DirectPlay"; boolean hls=next.toLowerCase(Locale.ROOT).contains(".m3u8");
            prepare(next,hls,0,generation,app.videoCache.factory(api,true,hls));
        } else { player.stop(); player.prepare(); player.play(); }
    }
    private long position() { return player==null?requestedPosition:Math.max(0,player.getCurrentPosition()); }
    private void applySegments(long position) {
        boolean offer=false;
        for(int i=0;i<segments.length();i++) {
            JSONObject s=segments.optJSONObject(i); if(s==null||!PlaybackPolicy.active(s,position)) continue;
            String type=s.optString("Type"); long end=PlaybackPolicy.segmentTarget(s,position,player.getDuration(),player.isCurrentMediaItemSeekable());
            if(end<0) continue;
            if(PlaybackPolicy.autoSkip(type,item,app.settings)) {
                if(skipAutomaticSegment(s,end))return;
                continue;
            }
            boolean newlyVisible=skip.getVisibility()!=View.VISIBLE;
            offer=true; offeredSegment=s; String label=type.equals("Recap")?I18n.text("Rückblick"):type.equals("Preview")?I18n.text("Vorschau"):type.equals("Commercial")?I18n.text("Werbung"):type.equals("Intro")?"Intro":type.equals("Outro")?"Outro":type;
            skip.setText(I18n.language().equals("en")?I18n.text("Überspringen")+" "+label:label+I18n.text(" überspringen")); skip.setVisibility(View.VISIBLE);
            if(newlyVisible&&"Intro".equalsIgnoreCase(type)&&chrome.getVisibility()!=View.VISIBLE&&view.hasFocus()) skip.requestFocus();
            break;
        }
        if(!offer) { offeredSegment=null;if(skip.hasFocus()) view.requestFocus(); skip.setVisibility(View.GONE); }
    }
    /** True means a terminal handoff changed the current playback generation. */
    private boolean skipAutomaticSegment(JSONObject segment,long end) {
        if(end<0||player==null)return false;
        String type=segment.optString("Type"),key=segment.optString("Id",type+":"+segment.optLong("StartTicks"));
        if(!skipped.add(key))return false;
        boolean terminal=EpisodeCompletion.canAdvance(segment,position(),player.getDuration(),player.isCurrentMediaItemSeekable(),true,app.settings.getBoolean("nextEpisode",true),item,true);
        if(terminal)transitionBegan=SystemClock.elapsedRealtime();
        JSONObject readyNext=terminal&&episodePreloader!=null?episodePreloader.candidate(item.optString("Id")):null;
        if(readyNext!=null) {
            episodeCompletion.finishAt(player.getDuration());android.util.Log.i("LowfinPlayer","Terminal outro: direct episode handoff");finishEpisode(readyNext);return true;
        }
        if("Intro".equalsIgnoreCase(type)) {
            introContentBegan=PlaybackPolicy.active(segment,requestedPosition)?contentTransitionBegan:-1;
            introSeekBegan=SystemClock.elapsedRealtime();loading.introSeek();if(startupTrace!=null)startupTrace.beginIntroSeek();
            android.util.Log.i("LowfinPlayer","Intro seek requested: beforeFirstFrame="+!firstFrameLogged+" targetMs="+end);
        }
        player.seekTo(end);return false;
    }
    private JSONObject reportBody(long pos) {
        return Json.obj("ItemId",item.optString("Id"),"MediaSourceId",sourceId,"PlaySessionId",sessionId,"PositionTicks",pos*10000,
            "IsPaused",player==null||!player.getPlayWhenReady(),"IsMuted",player!=null&&player.getVolume()==0,"CanSeek",!live,
            "PlayMethod",method,"AudioStreamIndex",audio,"SubtitleStreamIndex",subtitle,"EventName","TimeUpdate","PlaybackStartTimeTicks",0);
    }
    private void report(String endpoint,long pos) {
        if(sessionId==null||sessionId.isEmpty()) return; final JSONObject body=reportBody(pos);
        final CompanionApi.Session managed=companionSession;
        final Api reportingApi=api;final CompanionApi reportingCompanion=companion;final Library reportingLibrary=library;final JSONObject reportingItem=item;
        final WatchLater later=new WatchLater(app,reportingApi.account);
        final String saved="Movie".equals(reportingItem.optString("Type"))?later.snapshot(reportingItem.optString("Id")):"";
        app.reports.execute(()-> { try {
            if(managed==null) reportingApi.report(endpoint,body);
            else reportingCompanion.report(managed,endpoint.isEmpty()?"Start":endpoint.equals("/Stopped")?"Stopped":"Progress",body);
            if(!saved.isEmpty()) {
                if(managed!=null&&!endpoint.isEmpty()) later.completed(CompanionPolicy.decorate(reportingItem,managed.state),false,saved);
                else if(endpoint.equals("/Stopped")) {
                    // One verification only for a queued movie, after Jellyfin processes the stop event.
                    JSONObject current=reportingApi.item(reportingItem.optString("Id"));reportingLibrary.put(current);later.completed(current,false,saved);
                }
            }
        } catch(Exception ignored) { /* Managed reports stay in the durable outbox; never double-report through native routes. */ } });
    }
    private void cleanupSession() {
        long stopPosition=episodeCompletion.takeStopPosition(position());
        if(sessionId!=null) {
            report("/Stopped",stopPosition);
            JSONObject cached=item; long pos=stopPosition,duration=player==null?0:player.getDuration();
            try { JSONObject user=Json.object(cached,"UserData"); if(companionSession==null) { user.put("PlaybackPositionTicks",pos*10000); if(duration>0&&pos>duration*.95) { user.put("Played",true); user.put("PlaybackPositionTicks",0); } } cached.put("UserData",user); if(!live) { final Library db=library; final JSONObject saved=new JSONObject(cached.toString()); app.cacheIo.execute(()->db.put(saved)); } } catch(Exception ignored) {}
            if(PlaybackStart.needsEncoderCleanup(live,method,source,liveId))closeNegotiated(liveId,sessionId);
            else android.util.Log.i("LowfinPlayer","Static file cleanup: encoder request omitted");
        }
        sessionId=null; liveId=null; companionSession=null;
    }
    private void closeNegotiated(String liveStream,String session) {
        if((liveStream==null||liveStream.isEmpty())&&(session==null||session.isEmpty())) return;
        app.reports.execute(()-> {
            if(liveStream!=null&&!liveStream.isEmpty()) try { api.post("/LiveStreams/Close",null,"LiveStreamId",liveStream); } catch(Exception ignored) {}
            if(session!=null&&!session.isEmpty()) try { api.call("DELETE","/Videos/ActiveEncodings",null,"DeviceId",api.account.device,"PlaySessionId",session); } catch(Exception ignored) {}
        });
    }
    private void streams(String type) {
        if(live&&player!=null) { liveTracks(type); return; }
        if(source==null) return; List<String> names=new ArrayList<>(); List<Integer> indices=new ArrayList<>();
        if(type.equals("Subtitle")) { names.add(I18n.text("Aus")); indices.add(-1); }
        JSONArray streams=Json.array(source,"MediaStreams");
        for(int i=0;i<streams.length();i++) { JSONObject s=streams.optJSONObject(i); if(s==null||!type.equals(s.optString("Type"))) continue;
            names.add(s.optString("DisplayTitle",s.optString("Language",I18n.text("Spur ")+s.optInt("Index")))); indices.add(s.optInt("Index"));
        }
        if(names.isEmpty()) { toast(I18n.text("Keine weiteren Spuren")); return; }
        LowfinDialog.builder(this).setTitle(type.equals("Audio")?I18n.text("Tonspur"):I18n.text("Untertitel")).setItems(names.toArray(new String[0]),(d,w)-> { if(type.equals("Subtitle")) subtitleChosen=true; long p=position(); if(type.equals("Subtitle")&&indices.get(w)==-1&&player!=null) { subtitle=-1; player.setTrackSelectionParameters(SubtitlePolicy.off(player.getTrackSelectionParameters())); return; } if(type.equals("Audio")&&method.equals("DirectPlay")&&selectLocalAudio(indices.get(w))) { audio=indices.get(w); return; } if(type.equals("Audio")) audio=indices.get(w); else subtitle=indices.get(w); forceHls=app.settings.getBoolean("serverFallback",false); load(p,true,revealControlsOnStart); }).setNegativeButton(I18n.text("Abbrechen"),null).show();
    }
    private void liveTracks(String type) {
        boolean text=type.equals("Subtitle"); int trackType=text?C.TRACK_TYPE_TEXT:C.TRACK_TYPE_AUDIO;
        ExoPlayer current=player; List<String> labels=new ArrayList<>(); List<TrackSelectionOverride> selections=new ArrayList<>();
        if(text) { labels.add(I18n.text("Aus")); selections.add(null); }
        for(Tracks.Group group:current.getCurrentTracks().getGroups()) if(group.getType()==trackType) for(int track=0;track<group.length;track++) {
            if(!group.isTrackSupported(track)) continue; Format format=group.getTrackFormat(track);
            String label=format.label!=null?format.label:format.language!=null?format.language:I18n.text("Spur ")+(selections.size()+1);
            labels.add(label+(format.sampleMimeType==null?"":" · "+format.sampleMimeType.replace("audio/","").replace("application/",""))); selections.add(new TrackSelectionOverride(group.getMediaTrackGroup(),track));
        }
        if(labels.isEmpty()) { toast(I18n.text("Keine weiteren Spuren")); return; }
        LowfinDialog.builder(this).setTitle(text?I18n.text("Untertitel"):I18n.text("Tonspur")).setItems(labels.toArray(new String[0]),(dialog,which)-> {
            if(player!=current) return; TrackSelectionOverride selection=selections.get(which);
            if(text) subtitleChosen=true;
            if(text&&selection==null) { subtitle=-1; current.setTrackSelectionParameters(SubtitlePolicy.off(current.getTrackSelectionParameters())); }
            else { current.setTrackSelectionParameters(current.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(trackType,false).clearOverridesOfType(trackType).setOverrideForType(selection).build()); if(text) subtitle=which-1; else audio=which; }
        }).setNegativeButton(I18n.text("Abbrechen"),null).show();
    }
    private boolean selectLocalAudio(int streamIndex) {
        if(player==null||source==null) return false;
        int ordinal=0,target=-1; JSONArray streams=Json.array(source,"MediaStreams");
        for(int i=0;i<streams.length();i++) { JSONObject stream=streams.optJSONObject(i); if(stream==null||!"Audio".equals(stream.optString("Type"))||stream.optBoolean("IsExternal")) continue; if(stream.optInt("Index",-1)==streamIndex) target=ordinal; ordinal++; }
        if(target<0) return false; ordinal=0;
        for(Tracks.Group group:player.getCurrentTracks().getGroups()) if(group.getType()==C.TRACK_TYPE_AUDIO) for(int track=0;track<group.length;track++) {
            if(ordinal++==target) { if(!group.isTrackSupported(track)) return false;
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(),track)).build()); return true;
            }
        }
        return false;
    }
    private void versions() {
        JSONArray sources=Json.array(item,"MediaSources"); if(sources.length()<2) { toast(I18n.text("Eine Medienversion vorhanden")); return; }
        String[] labels=new String[sources.length()]; for(int i=0;i<sources.length();i++) labels[i]=sources.optJSONObject(i).optString("Name",I18n.text("Version ")+(i+1));
        LowfinDialog.builder(this).setTitle(I18n.text("Medienversion")).setItems(labels,(d,w)-> { sourceId=sources.optJSONObject(w).optString("Id"); audio=-1; forceHls=false; load(position(),false); }).show();
    }
    private void chapters() {
        JSONArray chapters=Json.array(item,"Chapters"); if(chapters.length()==0) { toast(I18n.text("Keine Kapitel")); return; }
        String[] labels=new String[chapters.length()]; for(int i=0;i<chapters.length();i++) labels[i]=chapters.optJSONObject(i).optString("Name",I18n.text("Kapitel ")+(i+1));
        LowfinDialog.builder(this).setTitle(I18n.text("Kapitel")).setItems(labels,(d,w)-> { if(player!=null) seekTo(chapters.optJSONObject(w).optLong("StartPositionTicks")/10000); }).show();
    }
    private JSONObject preloadRequest(JSONObject detailed) throws Exception {
        JSONObject first=Json.array(detailed,"MediaSources").optJSONObject(0);
        JSONObject request=PlaybackPolicy.request(api.account.user,app.settings.getInt("height",720),app.settings.getInt("bitrate",4000000),false,false,0,first==null?-1:first.optInt("DefaultAudioStreamIndex",-1),-1,null,app.settings.getBoolean("stereo",true));
        LocalPlayback.negotiate(request);PlaybackOptions.negotiate(request,app.settings);HdrPolicy.configure(this,request,app.settings.getBoolean("hdrPlayback",false));return request;
    }
    private void pollNextPreload(long position) {
        if(episodePreloader==null||!seasonRule.isDone())return;
        if(!app.settings.getBoolean("nextEpisodePreload",true)||!app.settings.getBoolean("nextEpisode",true)||!"Episode".equals(item.optString("Type"))||!"DirectPlay".equals(method)) {cancelNextSource();episodePreloader.reset();return;}
        long duration=player.getDuration(),end=EpisodePreloadPolicy.end(duration,segments,app.settings.getBoolean("skipOutro",true));
        int seconds=EpisodePreloadPolicy.seconds(app.settings.getInt("nextEpisodePreloadSeconds",30));
        if(EpisodePreloadPolicy.eligible(position,duration,Math.max(0,player.getBufferedPosition()-position),end,player.isPlaying(),seconds))episodePreloader.start(item,seconds,seasonRule.getNow(false));
        episodePreloader.refreshMetadata(item.optString("Id"),end-position,player.isPlaying(),Math.max(0,player.getBufferedPosition()-position));
        long remaining=end-position;
        if(remaining>5000&&remaining<=20000) {
            String earlierReason=sourcePreparationReason;
            Runtime runtime=Runtime.getRuntime();sourcePreparationHeap=runtime.maxMemory()-runtime.totalMemory()+runtime.freeMemory();
            sourcePreparationRemaining=remaining;sourcePreparationBuffer=Math.max(0,player.getBufferedPosition()-position);
            EpisodePreloader.Source candidate=episodePreloader.source(item.optString("Id"));
            sourcePreparationCandidate=candidate!=null;
            if(!player.isPlaying())sourcePreparationReason="not-playing";
            else if(nextPreparedSource!=null)sourcePreparationReason="source-created";
            else if(playbackLoadControl==null)sourcePreparationReason="no-load-control";
            else if(app.settings.getBoolean("videoDenoise",false))sourcePreparationReason="video-effects-enabled";
            else if(app.settings.getBoolean("defaultSubtitles",false))sourcePreparationReason="default-subtitles-enabled";
            else if(sourcePreparationBuffer<10000)sourcePreparationReason="buffer-headroom";
            else if(sourcePreparationHeap<48L*1024*1024)sourcePreparationReason="heap-headroom";
            else if(candidate==null)sourcePreparationReason="no-mp4-candidate";
            else if(candidate.revision.equals(sourcePreparationAttempted))sourcePreparationReason="attempt-unavailable";
            else {
                try {
                    ActivityManager.MemoryInfo memory=new ActivityManager.MemoryInfo();ActivityManager manager=(ActivityManager)getSystemService(ACTIVITY_SERVICE);
                    if(manager==null)sourcePreparationReason="no-memory-info";
                    else {
                        manager.getMemoryInfo(memory);sourcePreparationRam=memory.availMem-memory.threshold;
                        if(memory.lowMemory)sourcePreparationReason="android-low-memory";
                        else if(sourcePreparationRam<64L*1024*1024)sourcePreparationReason="system-headroom";
                        else {sourcePreparationAttempted=candidate.revision;sourcePreparationReason="starting";nextPreparedSource=new EpisodeSourcePreparation(this,player,playbackLoadControl.getAllocator(),app.videoCache,candidate);sourcePreparationReason="source-created";}
                    }
                }catch(RuntimeException unavailable){sourcePreparationReason="setup-failed";StringBuilder symbols=new StringBuilder(unavailable.getClass().getSimpleName());StackTraceElement[] frames=unavailable.getStackTrace();for(int i=0;i<Math.min(3,frames.length);i++)symbols.append(" ").append(frames[i].getClassName()).append(".").append(frames[i].getMethodName());sourcePreparationFailure=symbols.toString();}
            }
            if(!earlierReason.equals(sourcePreparationReason)&&app.diagnostics.enabled()){if(sourcePreparationDecisions.size()==8)sourcePreparationDecisions.removeFirst();sourcePreparationDecisions.addLast(sourcePreparationDecision());}
        }
    }
    private JSONObject sourcePreparationDecision(){return Json.obj("reason",sourcePreparationReason,"failureClass",sourcePreparationFailure,"heapFreeBytes",sourcePreparationHeap,"ramHeadroomBytes",sourcePreparationRam,"bufferedAheadMs",sourcePreparationBuffer,"remainingMs",sourcePreparationRemaining,"candidateAvailable",sourcePreparationCandidate);}
    private void cancelNextSource(){if(nextPreparedSource!=null){nextPreparedSource.close();nextPreparedSource=null;}}
    private void cancelSourcePreparation(){cancelNextSource();if(loadingPreparedSource!=null){loadingPreparedSource.close();loadingPreparedSource=null;}if(incomingPreparedSource!=null){incomingPreparedSource.close();incomingPreparedSource=null;}}
    private void retireActiveSource(){if(activePreparedSource!=null){activePreparedSource.close();activePreparedSource=null;}}
    private void finishEpisode(){finishEpisode(null);}
    private void finishEpisode(JSONObject preparedNext) {
        WatchLater later=new WatchLater(this,api.account);later.completed(item,true,later.snapshot(item.optString("Id")));
        if(app.settings.getBoolean("nextEpisode",true)&&"Episode".equals(item.optString("Type")))nextEpisode(true,preparedNext);
        else {message.setText(I18n.text("Wiedergabe beendet"));loading.stop();message.setVisibility(View.VISIBLE);showChrome(true);}
    }
    private void nextEpisode(boolean automatic){nextEpisode(automatic,null);}
    private void nextEpisode(boolean automatic,JSONObject preparedNext) {
        if(!"Episode".equals(item.optString("Type"))) return;
        if(automatic&&!seasonRule.isDone()) {
            if(seasonRuleWaiting)return;seasonRuleWaiting=true;final int waitingGeneration=generation;
            if(player!=null)player.pause();
            seasonRule.thenAccept(stop->runOnUiThread(()-> {if(waitingGeneration!=generation||released)return;seasonRuleWaiting=false;nextEpisode(true,preparedNext);}));return;
        }
        final boolean stopAtSeasonEnd=automatic&&seasonRule.getNow(false);
        if(!automatic||transitionBegan<0)transitionBegan=SystemClock.elapsedRealtime();
        final String id=item.optString("Id"),series=item.optString("SeriesId"); int g=generation;final long transitionRequest=transitionBegan;
        JSONObject prefetched=preparedNext!=null?preparedNext:episodePreloader==null?null:episodePreloader.candidate(id);
        EpisodePreloader.Metadata metadataHint=automatic&&episodePreloader!=null?episodePreloader.metadata(id,prefetched):null;
        JSONObject refreshed=metadataHint==null||prefetched==null?null:metadataHint.value(prefetched.optString("Id"),TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
        if(refreshed!=null)prefetched=refreshed;
        if(episodePreloader!=null)episodePreloader.cancel();
        if(prefetched!=null&&SeriesPlayback.stop(automatic,stopAtSeasonEnd,item,prefetched)) {transitionBegan=-1;finish();return;}
        nextPlayerHandoff=EpisodePlayerReuse.retain(automatic,prefetched!=null,player!=null&&(player.getPlaybackState()==Player.STATE_ENDED||episodeCompletion.terminal()),!live&&"DirectPlay".equals(method),app.settings.getBoolean("videoDenoise",false));
        if(nextPlayerHandoff){incomingPreparedSource=nextPreparedSource;nextPreparedSource=null;}
        if(prefetched!=null) {cleanupSession();item=prefetched;audio=-1;sourceId=null;forceHls=false;explicitRestart=true;nextPreloadHandoff=true;nextEpisodeMetadata=metadataHint;load(0,false,!automatic);return;}
        network.execute(()-> { try {
            JSONObject next=library.next(item);
            // Resolve from server so an incompletely cached library cannot skip an episode.
            JSONArray episodes=Json.array(api.get("/Shows/"+series+"/Episodes","UserId",api.account.user,"StartItemId",id,"Limit",2,"Fields","Overview,ParentId"),"Items");
            if(episodes.length()>1&&id.equals(episodes.optJSONObject(0).optString("Id"))) next=episodes.optJSONObject(1);
            else if(episodes.length()==1&&id.equals(episodes.optJSONObject(0).optString("Id"))) next=null;
            if(stopAtSeasonEnd&&next!=null)next=api.item(next.optString("Id"));
            JSONObject chosen=next;
            runOnUiThread(()-> { if(g!=generation||released) return; if(chosen==null) { if(transitionBegan==transitionRequest)transitionBegan=-1;toast(I18n.text("Keine weitere Folge")); if(automatic) finish(); return; }
                if(SeriesPlayback.stop(automatic,stopAtSeasonEnd,item,chosen)) {nextPlayerHandoff=false;transitionBegan=-1;finish();return;}
                cleanupSession(); item=chosen; audio=-1; sourceId=null; forceHls=false; explicitRestart=true; load(0,false,!automatic);
            });
        } catch(Exception e) { runOnUiThread(()-> { if(g==generation) {if(transitionBegan==transitionRequest)transitionBegan=-1;toast(I18n.text("Nächste Folge konnte nicht geladen werden"));} }); } });
    }
    private void channels() {
        int g=generation;
        network.execute(()-> { try { List<JSONObject> list=new ArrayList<>(); JSONArray channels=Json.array(api.get("/LiveTv/Channels","UserId",api.account.user,"SortBy","SortName"),"Items");
            for(int i=0;i<channels.length();i++) { JSONObject c=channels.optJSONObject(i); if(c!=null) list.add(c); }
            runOnUiThread(()-> { if(g!=generation||released) return; LowfinDialog.builder(this).setTitle(I18n.text("Sender wechseln")).setAdapter(new ChannelPicker(this,app.images,list),(d,w)->switchChannel(list.get(w))).setNegativeButton(I18n.text("Abbrechen"),null).show(); });
        } catch(Exception e) { runOnUiThread(()->toast(I18n.text("Senderliste nicht verfügbar"))); } });
    }
    private void switchChannel(JSONObject channel) { cleanupSession(); item=channel; chrome.resetLiveClock(); live=true; audio=-1; sourceId=null; forceHls=false; load(0,false); }
    private void zap(int direction) {
        int g=generation; String id=item.optString("Id");
        network.execute(()-> { try {
            JSONArray channels=Json.array(api.get("/LiveTv/Channels","UserId",api.account.user,"SortBy","SortName"),"Items");
            for(int i=0;i<channels.length();i++) if(id.equals(channels.optJSONObject(i).optString("Id"))) { JSONObject c=channels.optJSONObject((i+direction+channels.length())%channels.length()); runOnUiThread(()-> { if(g==generation&&!released) switchChannel(c); }); return; }
        } catch(Exception ignored) {} });
    }
    private void guide() {
        int g=generation; final String id=item.optString("Id");
        network.execute(()-> { try {
            JSONArray programs=Json.array(api.get("/LiveTv/Programs","UserId",api.account.user,"ChannelIds",id,"MinEndDate",java.time.Instant.now().toString(),"Limit",12,"SortBy","StartDate","SortOrder","Ascending","Fields","Overview"),"Items");
            String[] labels=new String[programs.length()];
            for(int i=0;i<programs.length();i++) { JSONObject p=programs.optJSONObject(i); String time=p.optString("StartDate"); try { time=java.time.Instant.parse(time).atZone(java.time.ZoneId.systemDefault()).toLocalTime().toString(); } catch(Exception ignored) {} labels[i]=time+"  "+p.optString("Name"); }
            runOnUiThread(()-> { if(g!=generation||released) return; LowfinDialog.builder(this).setTitle(I18n.text("Programm · ")+item.optString("Name")).setItems(labels,(d,w)->program(programs.optJSONObject(w))).setNegativeButton(I18n.text("Schließen"),null).show(); });
        } catch(Exception e) { runOnUiThread(()->toast(I18n.text("Programm nicht verfügbar"))); } });
    }
    private void program(JSONObject p) {
        LowfinDialog.builder(this).setTitle(p.optString("Name")).setMessage(p.optString("Overview",I18n.text("Keine Beschreibung")))
            .setPositiveButton(I18n.text("Aufnehmen"),(d,w)-> { network.execute(()-> { try { JSONObject timer=api.get("/LiveTv/Timers/Defaults","ProgramId",p.optString("Id")); timer.put("ProgramId",p.optString("Id")); api.post("/LiveTv/Timers",timer); runOnUiThread(()->toast(I18n.text("Aufnahme geplant"))); } catch(Exception e) { runOnUiThread(()->toast(I18n.text("Aufnahme konnte nicht geplant werden"))); } }); }).setNegativeButton(I18n.text("Schließen"),null).show();
    }
    static String timingIssueText(AdaptiveTsExtractor.Issue issue) {
        AdaptiveTsExtractor.Failure reason=issue.reason;
        int resource=reason==AdaptiveTsExtractor.Failure.UNKNOWN_LENGTH?R.string.ts_timing_unknown_length:reason==AdaptiveTsExtractor.Failure.SEARCH_LIMIT?R.string.ts_timing_search_limit:reason==AdaptiveTsExtractor.Failure.ALREADY_STARTED?R.string.ts_timing_already_started:R.string.ts_timing_missing;
        return String.format(Locale.forLanguageTag(I18n.language()),I18n.resource(resource),issue.window/1024)+"\n\n"+I18n.resource(R.string.ts_timing_actions);
    }
    private void toast(String s) { if(!released) Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
    private boolean heldSeek(int direction,KeyEvent event) {
        if(player==null||live) return true;
        if(event.getAction()==KeyEvent.ACTION_DOWN) {
            long now=SystemClock.elapsedRealtime(),length=player.getDuration();
            if(!seekGesture.active()) { seekDirection=direction; seekGesture.begin(event.getKeyCode(),direction,position(),now,length); }
            else seekGesture.repeat(now,length);
            showChrome(false); handler.removeCallbacks(hideControls);
            chrome.preview(seekGesture.target(),length,seekGesture.currentStep(Math.max(0,event.getEventTime()-event.getDownTime())),player.getPlayWhenReady());
        } else if(event.getAction()==KeyEvent.ACTION_UP&&seekGesture.active()) {
            long target=seekGesture.target(); seekGesture.reset();
            if(!event.isCanceled()) seekTo(target); else showChrome(false);
        }
        return true;
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if(ServerNotice.key(this,e)) {menuPress.cancel();return true;}
        boolean introAvailable=player!=null&&skip!=null&&skip.getVisibility()==View.VISIBLE&&offeredSegment!=null&&"Intro".equalsIgnoreCase(offeredSegment.optString("Type"))&&PlaybackPolicy.segmentTarget(offeredSegment,position(),player.getDuration(),player.isCurrentMediaItemSeekable())>=0;
        if(chrome!=null&&menuPress.handle(e,chrome.getVisibility()==View.VISIBLE,introAvailable,this::skipOfferedSegment,()-> { if(player!=null) player.pause(); },key-> {
            showChrome(true);
            if(!live&&(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT)) chrome.timeline.requestFocus();
        })) return true;
        int remote=e.getKeyCode();
        if(seekGesture.active()&&remote==seekGesture.key()) return heldSeek(seekDirection,e);
        boolean arrow=remote==KeyEvent.KEYCODE_DPAD_LEFT||remote==KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean mediaSeek=remote==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD||remote==KeyEvent.KEYCODE_MEDIA_REWIND;
        if(!live&&(mediaSeek||arrow&&(chrome.timeline.hasFocus()||view.hasFocus()))) {
            if(e.getAction()==KeyEvent.ACTION_DOWN) { heldSeek(remote==KeyEvent.KEYCODE_DPAD_RIGHT||remote==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD?1:-1,e); chrome.timeline.requestFocus(); }
            return true;
        }
        if(e.getAction()==KeyEvent.ACTION_DOWN) {
            int key=e.getKeyCode();
            if(live&&(key==KeyEvent.KEYCODE_CHANNEL_UP||key==KeyEvent.KEYCODE_CHANNEL_DOWN)) { zap(key==KeyEvent.KEYCODE_CHANNEL_UP?1:-1); return true; }
            if(key==KeyEvent.KEYCODE_MENU) { if(e.getRepeatCount()==0) { showChrome(false); chrome.options.requestFocus(); } return true; }
            if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN) {
                if(chrome.getVisibility()!=View.VISIBLE||view.hasFocus()) { showChrome(true); if(key==KeyEvent.KEYCODE_DPAD_UP&&skip.getVisibility()==View.VISIBLE) skip.requestFocus(); return true; }
                if(!live&&key==KeyEvent.KEYCODE_DPAD_UP&&!chrome.timeline.hasFocus()&&!skip.hasFocus()) { chrome.timeline.requestFocus(); return true; }
                if(key==KeyEvent.KEYCODE_DPAD_UP&&chrome.timeline.hasFocus()) { if(skip.getVisibility()==View.VISIBLE) skip.requestFocus(); return true; }
                if(key==KeyEvent.KEYCODE_DPAD_DOWN&&chrome.timeline.hasFocus()) { chrome.play.requestFocus(); return true; }
                if(key==KeyEvent.KEYCODE_DPAD_DOWN&&chrome.hasFocus()) { hideChrome(); return true; }
            }
            if(key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER) { if(view.hasFocus()||chrome.timeline.hasFocus()||chrome.play.hasFocus()) return menuPress.activate(e,()-> { chrome.play.requestFocus(); chrome.play.performClick(); }); }
            if((key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PLAY||key==KeyEvent.KEYCODE_MEDIA_PAUSE)&&player!=null) {
                if(key==KeyEvent.KEYCODE_MEDIA_PAUSE||key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE&&player.getPlayWhenReady()) player.pause(); else player.play(); showChrome(false); return true;
            }
            if(chrome.getVisibility()==View.VISIBLE&&key!=KeyEvent.KEYCODE_BACK) { handler.removeCallbacks(hideControls); handler.postDelayed(hideControls,app.settings.getInt("controlsSeconds",5)*1000L); }
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public void onBackPressed() { if(seekGesture.active()) { seekGesture.reset(); showChrome(true); } else if(chrome!=null&&chrome.getVisibility()==View.VISIBLE) hideChrome(); else finish(); }
    @Override protected void onSaveInstanceState(Bundle state) { state.putLong("position",position()); state.putInt("audioStreamIndex",audio); state.putString("mediaSourceId",sourceId); super.onSaveInstanceState(state); }
    @Override protected void onStop() { super.onStop(); release(); finish(); }
    private void release() {
        if(released) return; released=true; if(loading!=null)loading.close(); generation++; handler.removeCallbacksAndMessages(null);
        if(episodePreloader!=null)episodePreloader.close();
        cancelNextSource();retireActiveSource();if(incomingPreparedSource!=null)incomingPreparedSource.close();if(loadingPreparedSource!=null)loadingPreparedSource.close();
        if(remotePlayback!=null) {remotePlayback.close();remotePlayback=null;}
        if(serverNotice!=null)serverNotice.close();
        if(noticeDuck!=null)noticeDuck.close();
        // Cancel obsolete loads before queuing the final stop report and stream cleanup.
        // Otherwise cancelAll can race with those freshly queued requests.
        if(api!=null)api.http.dispatcher().cancelAll();network.shutdownNow();cleanupSession();
        detachPlaybackListeners();
        if(player!=null) { view.setPlayer(null); player.release(); player=null; }
        app.playing=false; getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        app.reports.execute(()->app.channels.refresh(null));
    }
    @Override public void onTrimMemory(int level) {super.onTrimMemory(level);if(level!=android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN&&level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW){cancelSourcePreparation();if(episodePreloader!=null)episodePreloader.stopDownloading();}}
    @Override public void onLowMemory() {super.onLowMemory();cancelSourcePreparation();if(episodePreloader!=null)episodePreloader.stopDownloading();}
    @Override protected void onDestroy() { release(); super.onDestroy(); }
    @Override public void dump(String prefix,java.io.FileDescriptor fd,java.io.PrintWriter writer,String[] args) {
        if(args!=null&&Arrays.asList(args).contains("--lowfin-preload")) {
            if(app==null||!app.diagnostics.enabled()){writer.println("preloadDiagnosticsEnabled=false");return;}
            writer.println("nextEpisodePreload="+(episodePreloader==null?"{}":episodePreloader.status().toString()));
            writer.println("prefetchedHandoff="+prefetchedStart);
            writer.println("prefetchedMetadataUsed="+prefetchedMetadataUsed);
            writer.println("preparedSourceUsed="+preparedSourceUsed);
            writer.println("nextSourcePreparation="+(nextPreparedSource==null?"{}":nextPreparedSource.status()));
            writer.println("sourcePreparationDecision="+sourcePreparationDecision());
            writer.println("sourcePreparationDecisions="+new JSONArray(new ArrayList<>(sourcePreparationDecisions)));
            writer.println("previousSourcePreparation="+previousSourcePreparation);
            writer.println("episodePlayerReused="+playerWasReused);
            writer.println("decoderInputReserve="+(decoderInputReserve==null?"{}":decoderInputReserve.snapshot()));
            writer.println("decoderInputReserveDisabled="+decoderInputReserveDisabled);
            writer.println("playbackStartup="+(startupTrace==null?"{}":startupTrace.snapshot().toString()));
            writer.println("playbackStartupHistory="+startupHistory.snapshot());
            writer.println("cachedPlaybackBytes="+(videoReads==null?0:videoReads.cachedBytes.get()));return;
        }
        if(args!=null&&Arrays.asList(args).contains("--lowfin-audio")) {
            if(app==null||!app.diagnostics.enabled()) { writer.println("audioDiagnosticsEnabled=false");return; }
            LoudnessAudioProcessor processor=audioLeveler;
            writer.println("audioProcessorPresent="+(processor!=null));
            if(processor!=null) {
                writer.println("companionCalibration="+processor.measured());
                writer.println("calibrationDb="+processor.calibrationDb());
                writer.println("processedAudioFrames="+processor.processedFrames());
            }
            return;
        }
        super.dump(prefix,fd,writer,args);
    }
}
