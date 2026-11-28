package de.lowfin.tv;

import android.view.*;
import android.widget.TextView;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RatingsRowTest {
    private LowfinApp app;private RatingsRow row;
    @Before public void setup() { app=(LowfinApp)RuntimeEnvironment.getApplication();app.settings.edit().clear().putBoolean("animations",false).commit();row=new RatingsRow(app); }
    private int height(int width) { row.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));row.layout(0,0,width,row.getMeasuredHeight());return row.getMeasuredHeight(); }
    private org.json.JSONObject allScores(){return Json.obj("imdb",8.1,"tomatoes",88,"tomatoesaudience",76,"metacritic",70,"tmdb",7.9,"trakt",82,"letterboxd",3.8,"mdblist",83);}
    @Test public void provisionalAndNarrowMeasuresCannotPermanentlyInflateDetailOrScreensaverHeight() {
        for(boolean details:new boolean[]{true,false}) {
            row=details?RatingsRow.details(app):new RatingsRow(app,true);row.show(app,allScores());int normal=height(Ui.dp(app,800));
            row.measure(View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
            assertEquals("Unconstrained premeasure must not persist a tall rating stack",normal,height(Ui.dp(app,800)));
            int narrow=height(Ui.dp(app,70));assertTrue(narrow>normal);
            assertEquals("A wider viewport must release the narrow layout reservation",normal,height(Ui.dp(app,800)));
            row.clear();assertEquals("Hiding ratings at the same width must keep the corrected spacing",normal,height(Ui.dp(app,800)));
        }
    }
    @Test @Config(sdk=28) public void weightedDetailHeroKeepsActionsNextToThePosterAfterBaselinePremeasure() {
        android.widget.LinearLayout page=Ui.column(app),hero=Ui.row(app),metadata=Ui.column(app);page.addView(hero);
        android.widget.FrameLayout poster=new android.widget.FrameLayout(app);hero.addView(poster,new android.widget.LinearLayout.LayoutParams(Ui.dp(app,126),Ui.dp(app,189)));
        hero.addView(metadata,new android.widget.LinearLayout.LayoutParams(0,-2,1));metadata.addView(Ui.text(app,"Movie metadata",13,Ui.MUTED));
        row=RatingsRow.details(app);row.show(app,allScores());metadata.addView(row);
        View actions=new View(app);page.addView(actions,new android.widget.LinearLayout.LayoutParams(-1,Ui.dp(app,38)));
        int width=Ui.dp(app,960);page.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));page.layout(0,0,width,page.getMeasuredHeight());
        assertTrue("Ratings must not push actions far below the poster",actions.getTop()<=poster.getHeight()+Ui.dp(app,4));
        assertTrue("Final ratings should occupy a compact row",row.getMeasuredHeight()<Ui.dp(app,70));
    }
    @Test @Config(sdk=28,qualifiers="w960dp-h540dp-land-tvdpi") public void olderTvFeatureRatingsFitAllProvidersAndKeepStableGeometry() {singleLineFit();}
    @Test public void featureRatingsRestoreOriginalSizeOnLargerDisplays() {singleLineFit();}
    private void singleLineFit() {
        row=new RatingsRow(app).singleLine();row.reserve(app);int width=Ui.dp(app,600),reservedHeight=height(width);int[] edges=new int[row.getChildCount()];
        for(int i=0;i<row.getChildCount();i++)edges[i]=row.getChildAt(i).getRight();
        row.show(app,Json.obj("imdb",10,"tomatoes",100,"tomatoesaudience",100,"metacritic",100,"tmdb",10,"trakt",100,"letterboxd",5,"mdblist",100));assertEquals(reservedHeight,height(width));assertEquals(8,row.getChildCount());
        for(int i=0;i<row.getChildCount();i++) {
            TextView cell=(TextView)row.getChildAt(i);assertEquals(0,cell.getTop());assertTrue(cell.getRight()<=width);assertEquals(edges[i],cell.getRight());assertEquals(1f,cell.getScaleX(),0);assertEquals(1f,cell.getScaleY(),0);assertNotNull(cell.getCompoundDrawables()[0]);
            assertTrue(cell.getText().length()>0);assertEquals(0,cell.getLayout().getEllipsisCount(0));
        }
        float small=((TextView)row.getChildAt(0)).getTextSize();height(Ui.dp(app,1800));assertTrue(((TextView)row.getChildAt(0)).getTextSize()>small);assertEquals(12*app.getResources().getDisplayMetrics().scaledDensity,((TextView)row.getChildAt(0)).getTextSize(),.01f);
        row.clear();assertEquals(reservedHeight,height(width));
    }
    @Test public void repeatedEmptyFocusPreparationDoesNotRewritePlaceholderText() {
        row.reserve(app);java.util.concurrent.atomic.AtomicInteger writes=new java.util.concurrent.atomic.AtomicInteger();
        for(int i=0;i<row.getChildCount();i++) ((TextView)row.getChildAt(i)).addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){writes.incrementAndGet();}public void afterTextChanged(android.text.Editable value){}});
        row.clear();writes.set(0);row.clear();row.clear();assertEquals(0,writes.get());
        row.show(app,Json.obj("imdb",7.8));assertTrue(writes.get()>0);writes.set(0);row.clear();assertTrue(writes.get()>0);assertTrue(((TextView)row.getChildAt(0)).getText().toString().endsWith("—"));
    }
    @Test public void denseBannerRetainsAllProviderNamesAndFitsTheDescriptionColumnWithoutDistortion() {
        row=new RatingsRow(app,true,true);row.reserve(app);row.show(app,Json.obj("imdb",10,"tomatoes",100,"tomatoesaudience",100,"metacritic",100,"tmdb",10,"trakt",100,"letterboxd",5,"mdblist",100));height(Ui.dp(app,696));
        String[] names={"IMDb","RT",I18n.text("Publikum"),"MC","TMDB","Trakt","LB","MDBList"};assertEquals(names.length,row.getChildCount());
        for(int i=0;i<names.length;i++) {TextView chip=(TextView)row.getChildAt(i);assertTrue(chip.getText().toString(),chip.getText().toString().contains(names[i]));assertEquals(0,chip.getTop());assertTrue(chip.getRight()<=row.getWidth());assertEquals(1f,chip.getScaleX(),0);assertEquals(1f,chip.getScaleY(),0);assertEquals(9*app.getResources().getDisplayMetrics().scaledDensity,chip.getTextSize(),.01f);assertNotNull(chip.getCompoundDrawables()[0]);}
        RatingsRow screensaver=new RatingsRow(app,true);screensaver.reserve(app);assertEquals(10*app.getResources().getDisplayMetrics().scaledDensity,((TextView)screensaver.getChildAt(0)).getTextSize(),.01f);
    }
    @Test public void compactBannerSlotsAreSmallerAndStayFixedWhileScoresChange() {
        row.reserve(app);int ordinary=height(900);RatingsRow full=row;row=new RatingsRow(app,true);row.reserve(app);int compact=height(900);assertTrue(compact<ordinary);assertEquals(full.getChildCount(),row.getChildCount());
        View first=row.getChildAt(0);row.show(app,Json.obj("imdb",10,"tomatoes",100,"tmdb",8.1,"mdblist",100));assertEquals(compact,height(900));assertSame(first,row.getChildAt(0));row.clear();assertEquals(compact,height(900));
        for(int i=0;i<row.getChildCount();i++)assertFalse(row.getChildAt(i).isFocusable());
    }
    @Test public void spreadBannerUsesBothTextEdgesWithoutMovingSlotsWhenScoresArrive(){
        row=new RatingsRow(app,true,true).spread();row.reserve(app);height(Ui.dp(app,696));int[] positions=new int[row.getChildCount()*2];
        for(int i=0;i<row.getChildCount();i++){positions[2*i]=row.getChildAt(i).getLeft();positions[2*i+1]=row.getChildAt(i).getRight();}
        assertEquals(0,positions[0]);assertEquals(row.getWidth(),positions[positions.length-1]);
        row.show(app,Json.obj("imdb",7.8,"tomatoes",91,"mdblist",87));height(Ui.dp(app,696));
        for(int i=0;i<row.getChildCount();i++){View cell=row.getChildAt(i);assertEquals(positions[2*i],cell.getLeft());assertEquals(positions[2*i+1],cell.getRight());assertEquals(1f,cell.getScaleX(),0);}
        row.clear();height(Ui.dp(app,696));assertEquals(positions[positions.length-1],row.getChildAt(row.getChildCount()-1).getRight());
        for(String id:Ratings.IDS)app.settings.edit().putBoolean("rating-show-"+id,id.equals("imdb")||id.equals("mdblist")).commit();row.reserve(app);height(Ui.dp(app,696));assertEquals(2,row.getChildCount());assertEquals(0,row.getChildAt(0).getLeft());assertEquals(row.getWidth(),row.getChildAt(1).getRight());
    }
    @Test public void detailMetadataRetainsFullTextAccessibleNamesAndViewsWithoutChipBackgrounds(){
        row=RatingsRow.details(app);row.show(app,Json.obj("imdb",7.8,"mdblist",87));height(Ui.dp(app,640));TextView first=(TextView)row.getChildAt(0);assertNull(first.getBackground());assertEquals("IMDb\n7,8/10",first.getText().toString());assertEquals("IMDb 7,8/10",first.getContentDescription());assertTrue(first.getText() instanceof android.text.Spanned);assertFalse(first.isFocusable());
        java.util.concurrent.atomic.AtomicInteger writes=new java.util.concurrent.atomic.AtomicInteger();first.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){writes.incrementAndGet();}public void afterTextChanged(android.text.Editable text){}});
        row.show(app,Json.obj("imdb",7.8,"mdblist",87));assertSame(first,row.getChildAt(0));assertEquals(0,writes.get());row.show(app,Json.obj("imdb",7.9,"mdblist",87));assertEquals(1,writes.get());assertTrue(first.getText().toString().contains("7,9"));row.show(app,Json.obj());assertEquals(View.VISIBLE,row.getVisibility());
    }
    @Test public void hiddenBannerCanRejectLateResultsWithoutDiscardingSharedCachedScores() throws Exception {
        Library db=new Library(app,"ratings-cancel-"+java.util.UUID.randomUUID());Ratings repository=new Ratings(app.settings,db,new Api(new Account("http://127.0.0.1:1","user","token","User","device")),provider->"","http://127.0.0.1:1/","http://127.0.0.1:1/","http://127.0.0.1:1/");app.ratings=repository;
        java.util.concurrent.ThreadPoolExecutor worker=org.robolectric.util.ReflectionHelpers.getField(repository,"worker");java.util.concurrent.CountDownLatch occupied=new java.util.concurrent.CountDownLatch(2),release=new java.util.concurrent.CountDownLatch(1);
        try {
            db.state("ratings-values-first",Json.obj("scores",Json.obj("imdb",7.8)).toString());org.json.JSONObject film=Json.obj("Id","first","Type","Movie");row=new RatingsRow(app,true);row.reserve(app);
            for(int i=0;i<2;i++)worker.execute(()->{occupied.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}});assertTrue(occupied.await(2,java.util.concurrent.TimeUnit.SECONDS));row.load(app,film);row.cancelLoad();release.countDown();await(()->repository.peek(film)!=null);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertTrue(((TextView)row.getChildAt(0)).getText().toString().endsWith("—"));row.load(app,film);assertTrue(((TextView)row.getChildAt(0)).getText().toString().contains("7,8"));
        } finally {release.countDown();repository.close();worker.awaitTermination(2,java.util.concurrent.TimeUnit.SECONDS);app.ratings=null;db.close();}
    }
    @Test public void detailBadgesKeepTheirViewsForRepeatedScoresAndUpdateChangedValuesAndProviders() {
        row.show(app,Json.obj("imdb",7.8,"tmdb",8.1));height(400);TextView imdb=(TextView)row.getChildAt(0);View tmdb=row.getChildAt(1),shape=imdb;
        android.graphics.drawable.Drawable background=imdb.getBackground(),icon=imdb.getCompoundDrawables()[0];java.util.concurrent.atomic.AtomicInteger writes=new java.util.concurrent.atomic.AtomicInteger();
        imdb.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){writes.incrementAndGet();}public void afterTextChanged(android.text.Editable value){}});
        for(int n=0;n<20;n++) row.show(app,Json.obj("imdb",7.8,"tmdb",8.1));
        assertSame(imdb,row.getChildAt(0));assertSame(tmdb,row.getChildAt(1));assertSame(background,imdb.getBackground());assertSame(icon,imdb.getCompoundDrawables()[0]);assertEquals(0,writes.get());
        row.show(app,Json.obj("imdb",7.9,"tmdb",8.1));assertSame(imdb,row.getChildAt(0));assertEquals(1,writes.get());assertTrue(imdb.getText().toString().contains("7,9"));
        app.settings.edit().putBoolean("rating-show-imdb",false).apply();row.show(app,Json.obj("imdb",7.9,"tomatoes",91,"tmdb",8.1));assertEquals(2,row.getChildCount());assertEquals("tomatoes",row.getChildAt(0).getTag());assertEquals("tmdb",row.getChildAt(1).getTag());assertNotSame(shape,row.getChildAt(0));
        row.show(app,Json.obj());assertEquals(0,row.getChildCount());assertEquals(View.VISIBLE,row.getVisibility());
    }
    @Test public void sameItemRefreshKeepsBadgesButItemSwitchClearsThemAndRejectsLateOldResults() throws Exception {
        Library db=new Library(app,"ratings-row-"+java.util.UUID.randomUUID());Ratings repository=new Ratings(app.settings,db,new Api(new Account("http://127.0.0.1:1","user","token","User","device")),provider->"","http://127.0.0.1:1/","http://127.0.0.1:1/","http://127.0.0.1:1/");app.ratings=repository;
        java.util.concurrent.ThreadPoolExecutor worker=org.robolectric.util.ReflectionHelpers.getField(repository,"worker");java.util.concurrent.CountDownLatch occupied=new java.util.concurrent.CountDownLatch(2),release=new java.util.concurrent.CountDownLatch(1);
        try {
            db.state("ratings-values-first",Json.obj("scores",Json.obj("imdb",7.8)).toString());db.state("ratings-values-second",Json.obj("scores",Json.obj("imdb",8.9)).toString());
            org.json.JSONObject first=Json.obj("Id","first","Type","Movie"),second=Json.obj("Id","second","Type","Movie");row.load(app,first);await(()->row.getChildCount()==1);View badge=row.getChildAt(0);repository.clearMemory();
            for(int i=0;i<2;i++) worker.execute(()-> {occupied.countDown();try {release.await();} catch(InterruptedException e) {Thread.currentThread().interrupt();}});assertTrue(occupied.await(2,java.util.concurrent.TimeUnit.SECONDS));
            row.load(app,first);assertSame(badge,row.getChildAt(0));assertEquals(View.VISIBLE,row.getVisibility());row.load(app,second);assertEquals(0,row.getChildCount());assertEquals(View.VISIBLE,row.getVisibility());
            java.util.List<String> added=new java.util.ArrayList<>();row.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener(){public void onChildViewAdded(View parent,View child){added.add(((TextView)child).getText().toString());}public void onChildViewRemoved(View parent,View child){}});
            release.countDown();await(()->row.getChildCount()==1&&((TextView)row.getChildAt(0)).getText().toString().contains("8,9"));assertEquals(1,added.size());assertTrue(added.get(0).contains("8,9"));assertNotSame(badge,row.getChildAt(0));
        } finally {release.countDown();repository.close();worker.awaitTermination(2,java.util.concurrent.TimeUnit.SECONDS);app.ratings=null;db.close();}
    }
    private void await(java.util.function.BooleanSupplier ready) throws Exception {
        long until=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while(System.nanoTime()<until) {Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();if(ready.getAsBoolean()) return;Thread.sleep(5);}fail("Rating result did not arrive");
    }
    @Test public void repeatedScoresDoNotRewriteChipsButChangedAndMissingValuesStillUpdate() {
        row.reserve(app);row.show(app,Json.obj("imdb",7.8));TextView chip=(TextView)row.getChildAt(0);java.util.concurrent.atomic.AtomicInteger writes=new java.util.concurrent.atomic.AtomicInteger();chip.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){writes.incrementAndGet();}public void afterTextChanged(android.text.Editable value){}});
        row.show(app,Json.obj("imdb",7.8));assertEquals(0,writes.get());row.show(app,Json.obj("imdb",7.9));assertEquals(1,writes.get());row.show(app,Json.obj());assertEquals(2,writes.get());assertTrue(chip.getText().toString().endsWith("—"));assertEquals(.4f,chip.getAlpha(),0);
    }
    @Test public void fixedSlotsKeepTheirGeometryAcrossLoadingMissingScoresAndFilmChanges() {
        row.reserve(app);int before=height(900);assertEquals(8,row.getChildCount());View chip=row.getChildAt(0);int width=chip.getWidth(),top=chip.getTop();
        row.show(app,Json.obj("imdb",10,"tomatoes",100,"tmdb",8.1));assertEquals(before,height(900));assertSame(chip,row.getChildAt(0));assertEquals(width,chip.getWidth());assertEquals(top,chip.getTop());
        row.clear();assertEquals(before,height(900));assertEquals(View.VISIBLE,row.getVisibility());assertTrue(((TextView)chip).getText().toString().endsWith("—"));assertFalse(((TextView)chip).getText().toString().contains("10,0"));
        row.show(app,Json.obj());assertEquals(before,height(900));
        int narrow=height(400);row.show(app,Json.obj("imdb",7.4,"mdblist",100));assertEquals(narrow,height(400));
    }
    @Test public void sourceSwitchesDetermineReservedSlotsAndAllDisabledRemovesTheRow() {
        for(String id:Ratings.IDS) app.settings.edit().putBoolean("rating-show-"+id,false).commit();row.reserve(app);assertEquals(0,row.getChildCount());assertEquals(View.GONE,row.getVisibility());
        app.settings.edit().putBoolean("rating-show-imdb",true).commit();row.reserve(app);assertEquals(1,row.getChildCount());assertEquals(View.VISIBLE,row.getVisibility());
    }
    @Test public void ordinaryDetailBadgesRetainTheirHeightWithoutScores() {
        row.show(app,Json.obj("imdb",7.8));assertEquals(View.VISIBLE,row.getVisibility());row.clear();assertEquals(View.VISIBLE,row.getVisibility());assertEquals(0,row.getChildCount());
    }
}
