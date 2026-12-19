package app.quietfin;

import android.app.*;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

public class Browser extends Activity {
    private final ArrayList<WebView> tabs = new ArrayList<>();
    private final Set<WebView> desktopTabs = new HashSet<>();
    private final Set<WebView> restoring = new HashSet<>();
    private Library library;
    private LinearLayout root;
    private FrameLayout stage;
    private EditText address;
    private TextView count;
    private Chrome chrome;
    private View home;
    private ProgressBar progress;
    private FrameLayout viewport;
    private WebView active;
    private View movie;
    private WebChromeClient.CustomViewCallback callback;
    private String script, pending;
    private AlertDialog dialog;
    private GestureDetector gestures;
    private boolean canSeek;
    private boolean swallowTap;
    private boolean webInspection;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        library = new Library(getSharedPreferences("private", MODE_PRIVATE));
        pending = getIntent().getDataString();
        try (InputStream stream = getAssets().open("video.js"); Scanner scanner = new Scanner(stream)) {
            script = scanner.useDelimiter("\\A").next();
        } catch (IOException error) { throw new IllegalStateException(error); }
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff092d39);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        chrome = new Chrome(this);
        viewport = new FrameLayout(this);
        viewport.addView(root,-1,-1);
        setContentView(viewport);
        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public boolean onDoubleTap(MotionEvent event) {
                float fraction = event.getX() / movie.getWidth();
                if (event.getY() > movie.getHeight() - dp(60)) return false;
                int delta = fraction < .3 ? -15 : fraction > .7 ? 15 : 0;
                if (delta == 0 || !canSeek) return false;
                swallowTap = true;
                active.evaluateJavascript("window.quietfinSeek(" + delta + ")", result -> {
                    if ("true".equals(result)) toast(delta > 0 ? "+15 s" : "−15 s");
                });
                return true;
            }
        });
        lock();
    }

    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
    private Button button(String label, Runnable task) {
        Button button = new Button(this);
        button.setText(label); button.setTextColor(0xff092d39); button.setBackgroundColor(0xff4ee6bf);
        button.setOnClickListener(view -> task.run());
        return button;
    }

    private void lock() {
        setWebInspection(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (dialog != null) dialog.dismiss();
        leaveMovie();
        library.close(); active = null;
        if (stage != null) stage.removeAllViews();
        for (WebView page : tabs) page.destroy();
        tabs.clear(); desktopTabs.clear(); restoring.clear(); root.removeAllViews();
        stage=null;home=null;address=null;dialog=null;
        ScrollView scroll=new ScrollView(this);root.addView(scroll,-1,-1);
        LinearLayout gate=new LinearLayout(this);gate.setOrientation(LinearLayout.VERTICAL);
        gate.setPadding(dp(28),dp(38),dp(28),dp(24));scroll.addView(gate);
        ImageView icon = new ImageView(this); icon.setImageResource(R.drawable.fin);
        gate.addView(icon, -1, dp(100));
        boolean setup=!library.hasPin(), migrate=setup&&library.protectedMode();
        gate.addView(chrome.text(setup?"Set your PIN":"Unlock Quietfin",26,Color.WHITE),-1,dp(64));
        gate.addView(chrome.text(setup?"Choose 6–12 digits. There is no recovery.":"Enter your PIN to open your profile.",14,Chrome.MINT));
        EditText previous=passwordField();previous.setHint("Previous library password");
        if(migrate)gate.addView(previous);
        EditText pin=passwordField(), repeat=passwordField();
        for(EditText field:new EditText[]{pin,repeat})field.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setHint(setup?"New PIN":"PIN");repeat.setHint("Confirm PIN");gate.addView(pin);if(setup)gate.addView(repeat);
        String hint=library.hint();
        CheckBox consent=new CheckBox(this);consent.setChecked(!hint.isEmpty());
        consent.setTextColor(Color.WHITE);consent.setButtonTintList(android.content.res.ColorStateList.valueOf(Chrome.MINT));
        consent.setText("Let anyone at this screen see the first and last digits after I unlock.");
        gate.addView(consent);
        gate.addView(button(setup?"Set PIN and open":"Unlock",()->{
            String value=pin.getText().toString();
            if(!value.matches("[0-9]{6,12}") || (setup&&!value.equals(repeat.getText().toString()))){toast(setup?"Use 6–12 matching digits":"Incorrect PIN");return;}
            unlock(value,previous.getText().toString(),consent.isChecked());
        }));
        if(!hint.isEmpty()){
            TextView toggle=chrome.text("Forgot PIN?",16,Chrome.MINT);toggle.setGravity(Gravity.CENTER);
            toggle.setOnClickListener(view->toggle.setText(toggle.getText().equals("Forgot PIN?")?
                "First: "+hint.charAt(0)+" · Last: "+hint.charAt(1)+"   Hide hint":"Forgot PIN?"));
            gate.addView(toggle,-1,dp(52));
        }
        TextView guest=chrome.action("Browse as guest →","Browse as guest",()->{
            Intent intent=new Intent(this,Guest.class);
            if(web(pending))intent.setData(Uri.parse(pending));pending=null;startActivity(intent);
        });guest.setTextSize(16);gate.addView(guest,-1,dp(64));
    }

    private EditText passwordField() {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setTextColor(Color.WHITE);field.setHintTextColor(Color.LTGRAY);field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return field;
    }

    private void unlock(String pin,String previous,boolean allowHint) {
        try {
            boolean setup=!library.hasPin();
            library.open(setup?previous:pin);
            if(setup)library.protect(pin);
            library.setHint(pin,allowHint);
        } catch (Exception error) { library.close(); toast("Incorrect PIN or previous password"); return; }
        root.removeAllViews();
        LinearLayout bar = new LinearLayout(this);
        bar.setPadding(dp(12),dp(6),dp(6),dp(6)); bar.setGravity(Gravity.CENTER_VERTICAL);
        address = new EditText(this); address.setSingleLine(); address.setSelectAllOnFocus(true);
        address.setTextColor(Color.WHITE); address.setHintTextColor(0xffc5ddd9); address.setHint("Search or enter URL");
        address.setBackground(chrome.shape(0xff204652,24)); address.setPadding(dp(18),0,dp(16),0); address.setTextSize(16);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        address.setOnEditorActionListener((field, action, event) -> {
            String value = field.getText().toString().trim();
            if (value.isEmpty()) return true;
            if (!web(value)) value = android.util.Patterns.WEB_URL.matcher(value).matches() ? "https://" + value : "https://duckduckgo.com/?q=" + Uri.encode(value);
            browse(value);
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
            return true;
        });
        bar.addView(address, new LinearLayout.LayoutParams(0, dp(48), 1));
        bar.addView(chrome.action("↻","Reload",()->active.reload()),dp(50),dp(48)); root.addView(bar);
        progress = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Chrome.MINT));
        root.addView(progress,-1,dp(2));
        stage = new FrameLayout(this); stage.setBackgroundColor(0xfff2faf7);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout dock = new LinearLayout(this); dock.setPadding(dp(8),dp(4),dp(8),dp(4));
        chrome.add(dock,chrome.action("←","Back",this::onBackPressed));
        chrome.add(dock,chrome.action("→","Forward",()->{if(active.canGoForward())active.goForward();}));
        TextView plus = chrome.action("＋","New tab",()->select(create("")));
        plus.setTextColor(Chrome.INK); plus.setBackground(chrome.shape(Chrome.MINT,26)); chrome.add(dock,plus);
        count = chrome.action("1","Tabs",this::listTabs); count.setTextSize(17); chrome.add(dock,count);
        chrome.add(dock,chrome.action("•••","More options",this::menu)); root.addView(dock);
        JSONArray urls = library.data.optJSONArray("tabs");
        for (int index=0; index<urls.length(); index++) {
            String url=urls.optString(index);
            WebView restored=create("");
            if(web(url)){restoring.add(restored);restored.setTag(url);restored.loadUrl(url);}
        }
        if (tabs.isEmpty()) create("");
        select(tabs.get(Math.min(tabs.size()-1, library.data.optInt("index"))));
        if (web(pending)) select(create(pending));
        pending = null;
    }

    private boolean web(String url) { return url != null && URLUtil.isNetworkUrl(url); }

    private void browse(String url) {
        if (!web(url)) return;
        if (home != null) { stage.removeView(home); home=null; }
        restoring.remove(active); active.setTag(url); active.loadUrl(url); active.requestFocus();
    }

    private WebView create(String url) {
        WebView page = new WebView(this); tabs.add(page);
        WebSettings settings = page.getSettings();
        settings.setJavaScriptEnabled(true); settings.setDomStorageEnabled(true);
        settings.setLoadsImagesAutomatically(true); settings.setBlockNetworkImage(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptThirdPartyCookies(page,false);
        settings.setAllowFileAccess(false); settings.setAllowContentAccess(false);
        settings.setBuiltInZoomControls(true); settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true); settings.setLoadWithOverviewMode(true);
        page.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request.isForMainFrame() && !web(request.getUrl().toString());
            }
            @Override public void doUpdateVisitedHistory(WebView view, String location, boolean reload) {
                if (!tabs.contains(view) || !web(location)) return;
                view.setTag(location);
                if (view == active && !address.hasFocus()) address.setText(location);
                if (restoring.remove(view)) { save(); return; }
                JSONArray history = library.data.optJSONArray("history");
                JSONArray times = library.data.optJSONArray("times");
                if (location.equals(history.optString(history.length()-1))) {
                    history.remove(history.length()-1); times.remove(times.length()-1);
                }
                history.put(location); times.put(System.currentTimeMillis());
                if (history.length()>500) { history.remove(0); times.remove(0); }
                save();
            }
        });
        page.setWebChromeClient(new WebChromeClient() {
            @Override public void onReceivedTitle(WebView view,String title) {
                if (!tabs.contains(view) || !web(view.getUrl()) || title==null) return;
                library.update(view.getUrl(),"title",title.substring(0,Math.min(title.length(),240))); save();
            }
            @Override public void onReceivedIcon(WebView view,android.graphics.Bitmap icon) {
                if (!tabs.contains(view) || !web(view.getUrl()) || icon==null) return;
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                android.graphics.Bitmap.createScaledBitmap(icon,32,32,true).compress(android.graphics.Bitmap.CompressFormat.PNG,100,bytes);
                library.update(view.getUrl(),"icon",android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP)); save();
            }
            @Override public void onProgressChanged(WebView view, int percent) {
                if (active == view) progress.setProgress(percent==100?0:percent);
            }
            @Override public void onShowCustomView(View view, CustomViewCallback done) {
                if (page != active || movie != null) { done.onCustomViewHidden(); return; }
                movie = view; callback = done;
                viewport.setBackgroundColor(Color.BLACK);
                FrameLayout overlay = new FrameLayout(Browser.this);
                overlay.setBackgroundColor(Color.BLACK);
                overlay.setClickable(true);
                overlay.addView(movie,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
                viewport.addView(overlay,-1,-1);
                getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
                immersive(true);
                page.evaluateJavascript(script, result -> {
                    if (movie != view) return;
                    double ratio;
                    try { ratio = Double.parseDouble(result); } catch (NumberFormatException error) { return; }
                    page.evaluateJavascript("!!(window.quietfinSeek && window.quietfinSeek(0))", value -> {
                        if (movie == view) canSeek = "true".equals(value);
                    });
                    if (ratio > 1.1) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    else if (ratio > 0 && ratio < .9) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
                });
            }
            @Override public void onHideCustomView() { leaveMovie(); }
        });
        page.setDownloadListener((link, agent, disposition, type, size) -> {
            if (page != active || !web(link)) return;
            String name = URLUtil.guessFileName(link, disposition, type).replace('/', '_');
            dialog = new AlertDialog.Builder(this).setTitle("Download to public Downloads?").setMessage(name)
                .setNegativeButton("Cancel",null).setPositiveButton("Download",(box,which)->{
                    DownloadManager.Request request = new DownloadManager.Request(Uri.parse(link));
                    try {
                        request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,name);
                        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                        getSystemService(DownloadManager.class).enqueue(request);
                    }
                    catch (RuntimeException error) { toast("Download unavailable"); }
                }).show();
        });
        if (web(url)) { page.setTag(url); page.loadUrl(url); }
        return page;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (movie != null) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) swallowTap = false;
            gestures.onTouchEvent(event);
            if (swallowTap) return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private void immersive(boolean enable) {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = window.getInsetsController();
            if (enable) {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.systemBars());
            } else controller.show(WindowInsets.Type.systemBars());
        } else {
            window.getDecorView().setSystemUiVisibility(enable ? View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : View.SYSTEM_UI_FLAG_VISIBLE);
        }
    }

    private void leaveMovie() {
        if (movie == null) return;
        ViewGroup overlay = (ViewGroup)movie.getParent();
        overlay.removeView(movie); viewport.removeView(overlay); movie = null; canSeek = false;
        immersive(false); root.setVisibility(View.VISIBLE); root.requestApplyInsets();
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        callback.onCustomViewHidden(); callback = null;
    }

    private void select(WebView page) {
        if (active != null && active != page) active.onPause();
        stage.removeAllViews(); active = page; stage.addView(page); page.onResume();
        count.setText(String.valueOf(tabs.size())); address.setText(page.getUrl());
        home = null; progress.setProgress(page.getProgress()==100?0:page.getProgress());
        if (page.getUrl()==null && page.getTag()==null) {
            home = chrome.home(library,library.data.optJSONArray("saved"),library.data.optJSONArray("history"),
                ()->list("saved"),()->list("history"),this::browse,()->{
                    address.requestFocus(); getSystemService(InputMethodManager.class).showSoftInput(address,0);
                });
            stage.addView(home);
        }
        page.requestFocus();
        save();
    }

    private void save() {
        if (active == null) return;
        JSONArray urls = new JSONArray();
        for (WebView page : tabs) urls.put(web(page.getUrl()) ? page.getUrl() : page.getTag()==null ? "" : page.getTag());
        try { library.data.put("tabs",urls).put("index",tabs.indexOf(active)); }
        catch (JSONException error) { throw new IllegalStateException(error); }
        library.save();
    }

    private void listTabs() { list("tabs"); }

    private void editBookmark(String url) {
        EditText title = new EditText(this); title.setSingleLine(); title.setSelectAllOnFocus(true);
        title.setText(library.field(url,"label",library.field(url,"title",Uri.parse(url).getHost())));
        dialog = new AlertDialog.Builder(this).setTitle("Edit bookmark").setMessage(url).setView(title)
            .setNegativeButton("Cancel",null).setPositiveButton("Save",(box,which)->{
                String label=title.getText().toString().trim();
                library.update(url,"label",label.isEmpty()?null:label.substring(0,Math.min(160,label.length())));
                save(); if (home!=null) select(active); list("saved");
            }).show();
    }

    private void list(String name) {
        boolean tabList=name.equals("tabs"), history=name.equals("history");
        JSONArray entries=library.data.optJSONArray(name), times=library.data.optJSONArray("times");
        LinearLayout column=new LinearLayout(this); column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(Chrome.PAPER); column.setPadding(dp(16),dp(12),dp(16),dp(12));
        LinearLayout header=new LinearLayout(this);
        header.addView(chrome.text(tabList?"Open tabs":history?"History":"Bookmarks",24,Chrome.INK),new LinearLayout.LayoutParams(0,dp(56),1));
        TextView done=chrome.action("Done","Done",()->dialog.dismiss()); done.setTextColor(Chrome.INK); done.setTextSize(16);
        header.addView(done,dp(64),dp(56)); column.addView(header);
        EditText filter=new EditText(this); filter.setHint("Search titles and addresses"); filter.setSingleLine();
        filter.setBackground(chrome.shape(Color.WHITE,18)); filter.setPadding(dp(14),0,dp(14),0); filter.setTextSize(15);
        column.addView(filter,-1,dp(48));
        ListView rows=new ListView(this); rows.setDivider(null); rows.setDividerHeight(dp(6)); rows.setPadding(0,dp(12),0,dp(12));
        column.addView(rows,new LinearLayout.LayoutParams(-1,0,1));
        TextView empty=chrome.text("Nothing to show",16,Chrome.INK); empty.setGravity(Gravity.CENTER);
        column.addView(empty,new LinearLayout.LayoutParams(-1,0,1)); rows.setEmptyView(empty);
        ArrayList<Integer> indices=new ArrayList<>();
        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return indices.size();}
            public Integer getItem(int position){return indices.get(position);}
            public long getItemId(int position){return getItem(position);}
            public View getView(int position,View recycled,ViewGroup parent){
                int index=getItem(position); String url=entries.optString(index);
                boolean current=tabList && tabs.get(index)==active;
                String host=Uri.parse(url).getHost(); if(host==null)host="Quietfin";
                String title=library.field(url,"title",url.isEmpty()?"New tab":host);
                if(name.equals("saved")) title=library.field(url,"label",title);
                LinearLayout row=new LinearLayout(Browser.this); row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(chrome.shape(current?0xffd5f6eb:Color.WHITE,18)); row.setPadding(dp(12),dp(12),0,dp(12));
                row.addView(chrome.siteIcon(library,url,host),dp(34),dp(34));
                LinearLayout info=new LinearLayout(Browser.this); info.setOrientation(LinearLayout.VERTICAL); info.setPadding(dp(10),0,0,0);
                TextView heading=chrome.text(title,15,Chrome.INK); heading.setMaxLines(2); heading.setEllipsize(android.text.TextUtils.TruncateAt.END); info.addView(heading);
                TextView meta=chrome.text((current?"Active · ":"")+host,13,0xff486766); meta.setSingleLine(); info.addView(meta);
                if(history) info.addView(chrome.text(times.optLong(index)==0?"Date unknown":java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT).format(new Date(times.optLong(index))),12,0xff486766));
                row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
                row.setOnClickListener(view->{dialog.dismiss();if(tabList)select(tabs.get(index));else browse(url);});
                if(name.equals("saved")){
                    TextView edit=chrome.action("Edit","Edit bookmark",()->{dialog.dismiss();editBookmark(url);});
                    edit.setTextColor(Chrome.INK);edit.setTextSize(14);row.addView(edit,dp(48),dp(48));
                }
                TextView remove=chrome.action("×",tabList?"Close tab":"Remove",()->{
                    dialog.dismiss();
                    if(tabList){
                        WebView old=tabs.remove(index);desktopTabs.remove(old);restoring.remove(old);
                        select(old!=active?active:tabs.isEmpty()?create(""):tabs.get(Math.min(index,tabs.size()-1)));old.destroy();
                    }else{
                        entries.remove(index);if(history)times.remove(index);else library.update(url,"label",null);
                        save();if(home!=null)select(active);
                    }
                    list(name);
                });
                remove.setTextColor(Chrome.INK);row.addView(remove,dp(48),dp(48));return row;
            }
        };
        rows.setAdapter(adapter);
        filter.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence text,int start,int count,int after){}
            public void onTextChanged(CharSequence text,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable text){
                indices.clear();String query=text.toString().toLowerCase(Locale.ROOT);
                for(int offset=0;offset<entries.length();offset++){
                    int index=tabList?offset:entries.length()-offset-1;String url=entries.optString(index);
                    if((url+" "+library.field(url,"title","")+" "+library.field(url,"label","")).toLowerCase(Locale.ROOT).contains(query))indices.add(index);
                }
                adapter.notifyDataSetChanged();
            }
        });filter.setText("");
        if(tabList)column.addView(button("＋ New tab",()->{dialog.dismiss();select(create(""));}));
        if(name.equals("saved"))column.addView(button("Export JSON",()->{dialog.dismiss();exportBookmarks();}));
        if(history)column.addView(button("Clear history",()->{
            dialog.dismiss();dialog=new AlertDialog.Builder(this).setTitle("Clear all history?")
                .setMessage("Your tabs, bookmarks and website logins stay intact.")
                .setNegativeButton("Cancel",(box,which)->list("history"))
                .setPositiveButton("Clear",(box,which)->{
                    while(entries.length()>0){entries.remove(entries.length()-1);times.remove(times.length()-1);}
                    save();if(home!=null)select(active);list("history");
                }).show();
        }));
        dialog=new AlertDialog.Builder(this).setView(column).show();
        dialog.getWindow().setLayout(-1,(int)(getResources().getDisplayMetrics().heightPixels*.86));
        dialog.getWindow().setGravity(Gravity.BOTTOM);
    }

    private void exportBookmarks() {
        JSONArray saved=library.data.optJSONArray("saved"), entries=new JSONArray();
        EditText output=new EditText(this);output.setKeyListener(null);output.setTextIsSelectable(true);output.setSaveEnabled(false);
        output.setMaxLines(14);output.setTextSize(14);
        try {
            for(int index=saved.length()-1;index>=0;index--){
                String url=saved.getString(index);
                String title=library.field(url,"label",library.field(url,"title",Uri.parse(url).getHost()));
                entries.put(new JSONObject().put("title",title).put("url",url));
            }
            output.setText(entries.toString(2));
        }catch(JSONException error){toast("Cannot export bookmarks");return;}
        dialog=new AlertDialog.Builder(this).setTitle("Export bookmarks").setView(output).setNegativeButton("Close",null)
            .setPositiveButton("Copy JSON",(box,which)->{
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Bookmarks",output.getText().toString()));
                toast("Copied");
            }).show();
    }

    private void toggleDesktop() {
        WebSettings settings = active.getSettings();
        if (desktopTabs.remove(active)) {
            settings.setUserAgentString(null);
        } else {
            String agent = WebSettings.getDefaultUserAgent(this)
                .replaceFirst("\\([^)]*Android[^)]*\\)", "(X11; Linux x86_64)")
                .replace("Version/4.0 ", "").replace(" Mobile Safari/", " Safari/");
            desktopTabs.add(active);
            settings.setUserAgentString(agent);
        }
        if (web(active.getUrl())) active.reload();
    }

    private void setWebInspection(boolean enabled) {
        WebView.setWebContentsDebuggingEnabled(enabled);
        webInspection = enabled;
    }

    private void toggleWebInspection() {
        if (webInspection) { setWebInspection(false); return; }
        dialog = new AlertDialog.Builder(this).setTitle("Enable WebView inspection?")
                .setMessage("Authorized ADB computers can inspect and modify all open pages until you disable inspection or Quietfin locks. Use a test profile and a trusted computer.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Enable", (box, which) -> {
                    if (active == null) return;
                    setWebInspection(true);
                    toast("Open chrome://inspect/#devices on your computer");
                }).show();
    }

    private void menu() {
        String[] labels = {"Back", "Forward", "Reload", "☆   Add / remove bookmark", "Bookmarks", "History", "Lock", "Open in another browser", desktopTabs.contains(active)?"Use mobile site":"Request desktop site", webInspection?"Disable WebView inspection":"Enable WebView inspection"};
        dialog = new AlertDialog.Builder(this).setItems(labels, (box,index)->{
            switch(index) {
                case 0: if (active.canGoBack()) active.goBack(); break;
                case 1: if (active.canGoForward()) active.goForward(); break;
                case 2: active.reload(); break;
                case 3:
                    if (!web(active.getUrl())) return;
                    JSONArray saved = library.data.optJSONArray("saved");
                    for (int item=0;item<saved.length();item++) if (saved.optString(item).equals(active.getUrl())) {
                        saved.remove(item); library.update(active.getUrl(),"label",null); save(); toast("Removed"); return;
                    }
                    saved.put(active.getUrl()); save(); toast("Saved"); break;
                case 4: list("saved"); break;
                case 5: list("history"); break;
                case 8: toggleDesktop(); break;
                case 9: toggleWebInspection(); break;
                case 7:
                    if (!web(active.getUrl())) return;
                    Intent external = new Intent(Intent.ACTION_VIEW, Uri.parse(active.getUrl()));
                    external.addCategory(Intent.CATEGORY_BROWSABLE);
                    Intent chooser = Intent.createChooser(external,"Open in another browser");
                    chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS,new ComponentName[]{getComponentName()});
                    startActivity(chooser); break;
                case 6: lock(); break;
            }
        }).show();
        Window sheet = dialog.getWindow();
        sheet.setGravity(Gravity.BOTTOM);
        sheet.setBackgroundDrawable(chrome.shape(Color.WHITE,26));
        sheet.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        lock();
        if (web(intent.getDataString())) pending = intent.getDataString();
    }
    @Override protected void onPause() {
        if (active != null) { save(); CookieManager.getInstance().flush(); }
        lock();
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        if (active == null) return;
        if (web(pending)) { select(create(pending)); pending=null; }
        active.onResume();
    }
    @Override public void onBackPressed() {
        if (movie!=null) leaveMovie();
        else if (active!=null && active.canGoBack()) active.goBack();
        else super.onBackPressed();
    }
}
