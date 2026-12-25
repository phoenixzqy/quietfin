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
    private static final String[] ENGINES = {"DuckDuckGo", "Google", "Bing", "Brave"};
    private static final String[] SEARCH_URLS = {"https://duckduckgo.com/?q=", "https://www.google.com/search?q=",
        "https://www.bing.com/search?q=", "https://search.brave.com/search?q="};
    private final Set<WebView> pinned = new HashSet<>();
    private final Deque<String> closed = new ArrayDeque<>();
    private final ArrayList<WebView> tabs = new ArrayList<>();
    private final Set<WebView> desktopTabs = new HashSet<>();
    private final Set<WebView> restoring = new HashSet<>();
    private Library library;
    private LinearLayout root;
    private FrameLayout stage;
    private TabGroup split;
    private EditText address;
    private ScrollView suggestions;
    private TextView count,plus,reload,back,forward,more;
    private Chrome chrome;
    private View home;
    private ProgressBar progress;
    private FrameLayout viewport;
    private WebView active;
    private View movie;
    private WebChromeClient.CustomViewCallback callback;
    private String script, pending;
    private String pendingApp;
    private final Map<WebView,String> appTabs=new HashMap<>();
    private AlertDialog dialog;
    private GestureDetector gestures;
    private boolean canSeek;
    private boolean swallowTap;
    private boolean webInspection;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        library = new Library(getSharedPreferences("private", MODE_PRIVATE));
        pending = getIntent().getDataString();
        if(WebApps.ACTION.equals(getIntent().getAction()))pendingApp=getIntent().getStringExtra("appId");
        try (InputStream stream = getAssets().open("video.js"); Scanner scanner = new Scanner(stream)) {
            script = scanner.useDelimiter("\\A").next();
        } catch (IOException error) { throw new IllegalStateException(error); }
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Chrome.MIDNIGHT);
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
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setWebInspection(false);
        if(library.protectedMode())lock();else unlock("","",false);
    }

    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
    private Button button(String label, Runnable task) {
        Button button = new Button(this);
        button.setText(label); button.setTextColor(chrome.dark?Chrome.MIDNIGHT:Chrome.INK); button.setBackgroundColor(Chrome.CORAL);
        button.setOnClickListener(view -> task.run());
        return button;
    }

    private void clearSession() {
        cancelAutofill();
        hideSuggestions();
        setWebInspection(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (dialog != null) dialog.dismiss();
        leaveMovie();
        detachSplit();
        library.close(); active = null;
        if (stage != null) stage.removeAllViews();
        for (WebView page : tabs) page.destroy();
        tabs.clear(); appTabs.clear(); pinned.clear(); closed.clear(); desktopTabs.clear(); restoring.clear(); root.removeAllViews();
        stage=null;home=null;address=null;dialog=null;progress=null;plus=reload=back=forward=more=count=null;
    }

    private void lock() {
        clearSession();
        root.setBackgroundColor(Chrome.INK);
        ScrollView scroll=new ScrollView(this);root.addView(scroll,-1,-1);
        LinearLayout gate=new LinearLayout(this);gate.setOrientation(LinearLayout.VERTICAL);
        gate.setPadding(dp(28),dp(38),dp(28),dp(24));scroll.addView(gate);
        ImageView icon = new ImageView(this); icon.setImageResource(R.drawable.fin);
        gate.addView(icon, -1, dp(100));
        boolean setup=!library.hasPin(), migrate=setup&&library.protectedMode();
        gate.addView(chrome.text(setup?"Set your PIN":"Unlock Quietfin",26,Color.WHITE),-1,dp(64));
        gate.addView(chrome.text(setup?"Choose 6–12 digits. There is no recovery.":"Enter your PIN to open your profile.",14,Chrome.PEACH));
        EditText previous=passwordField();previous.setHint("Previous library password");
        if(migrate)gate.addView(previous);
        EditText pin=passwordField(), repeat=passwordField();
        for(EditText field:new EditText[]{pin,repeat})field.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setHint(setup?"New PIN":"PIN");repeat.setHint("Confirm PIN");gate.addView(pin);if(setup)gate.addView(repeat);
        String hint=library.hint();
        CheckBox consent=new CheckBox(this);consent.setChecked(!hint.isEmpty());
        consent.setTextColor(Color.WHITE);consent.setButtonTintList(android.content.res.ColorStateList.valueOf(Chrome.PEACH));
        consent.setText("Let anyone at this screen see the first and last digits after I unlock.");
        gate.addView(consent);
        gate.addView(button(setup?"Set PIN and open":"Unlock",()->{
            String value=pin.getText().toString();
            if(!value.matches("[0-9]{6,12}") || (setup&&!value.equals(repeat.getText().toString()))){toast(setup?"Use 6–12 matching digits":"Incorrect PIN");return;}
            unlock(value,previous.getText().toString(),consent.isChecked());
        }));
        if(!hint.isEmpty()){
            TextView toggle=chrome.text("Forgot PIN?",16,Chrome.PEACH);toggle.setGravity(Gravity.CENTER);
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
            boolean setup=library.protectedMode()&&!library.hasPin();
            library.open(setup?previous:pin);
            if(setup)library.protect(pin);
            if(library.hasPin())library.setHint(pin,allowHint);
        } catch (Exception error) { library.close(); toast("Incorrect PIN or previous password"); return; }
        root.removeAllViews();
        applyTheme();
        LinearLayout bar = new LinearLayout(this);
        bar.setPadding(dp(12),dp(6),dp(6),dp(6)); bar.setGravity(Gravity.CENTER_VERTICAL);
        address = new EditText(this); address.setSingleLine(); address.setSelectAllOnFocus(true);
        address.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        updateSearchHint();
        address.setSaveEnabled(false);
        address.setPadding(dp(18),0,dp(16),0); address.setTextSize(16);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        address.setOnFocusChangeListener((field,focused)->{
            if(focused)showSuggestions("");else hideSuggestions();
        });
        address.setOnClickListener(field->{if(suggestions==null)showSuggestions("");});
        address.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence value,int start,int count,int after){}
            public void onTextChanged(CharSequence value,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable value){
                if(address!=null&&address.hasFocus())showSuggestions(value.toString());
            }
        });
        address.setOnEditorActionListener((field, action, event) -> {
            String value = field.getText().toString().trim();
            if (value.isEmpty()) return true;
            if (!web(value)) value = android.util.Patterns.WEB_URL.matcher(value).matches() ? "https://" + value : SEARCH_URLS[engine()] + Uri.encode(value);
            browse(value);
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
            return true;
        });
        bar.addView(address, new LinearLayout.LayoutParams(0, dp(48), 1));
        reload=chrome.action("↻","Reload",()->active.reload());bar.addView(reload,dp(50),dp(48)); root.addView(bar);
        progress = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        root.addView(progress,-1,dp(2));
        stage = new FrameLayout(this); stage.setBackgroundColor(chrome.paper());
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout dock = new LinearLayout(this); dock.setPadding(dp(8),dp(4),dp(8),dp(4));
        back=chrome.action("←","Back",this::onBackPressed);chrome.add(dock,back);
        forward=chrome.action("→","Forward",()->{if(active.canGoForward())active.goForward();});chrome.add(dock,forward);
        plus=chrome.action("＋","New tab",this::newTab);chrome.add(dock,plus);
        count = chrome.action("1","Tabs",this::listTabs); count.setTextSize(17); chrome.add(dock,count);
        more=chrome.action("•••","More options",this::menu);chrome.add(dock,more);root.addView(dock);styleToolbar();
        JSONArray urls = library.data.optJSONArray("tabs");
        JSONArray pins = library.data.optJSONArray("pinned");
        for (int index=0; index<urls.length(); index++) {
            String url=urls.optString(index);
            WebView restored=create("");
            if (pins!=null && pins.optBoolean(index)) pinned.add(restored);
            if(web(url)){restoring.add(restored);restored.setTag(url);restored.loadUrl(url);}
        }
        if (tabs.isEmpty()) create("");
        int first=library.data.optInt("firstPane",-1), second=library.data.optInt("secondPane",-1);
        int selected=Math.max(0,Math.min(tabs.size()-1,library.data.optInt("index")));
        split=TabGroup.restore(library.data.optJSONObject("layout"),tabs,tabs.get(selected));
        if(split!=null)renderSplit(tabs.get(selected));
        else if(first>=0&&second>=0&&first!=second&&first<tabs.size()&&second<tabs.size()&&(selected==first||selected==second)
                &&web(tabUrl(tabs.get(first)))&&web(tabUrl(tabs.get(second)))){
            split=new TabGroup(new TabGroup(tabs.get(first),"Group 1"),new TabGroup(tabs.get(second),"Group 2"),library.data.optBoolean("stacked"));
            split.first.pages.addAll(tabs);split.first.pages.remove(tabs.get(second));
            split.ratio=(float)library.data.optDouble("ratio",.5);renderSplit(tabs.get(selected));
        }else select(tabs.get(selected));
        if (web(pending)) select(create(pending));
        pending = null;
        openPendingApp();
    }

    private boolean web(String url) { return url != null && URLUtil.isNetworkUrl(url); }

    private JSONObject installedApps(){
        JSONObject apps=library.data.optJSONObject("apps");
        if(apps==null){
            apps=new JSONObject();
            try{library.data.put("apps",apps);}catch(JSONException error){throw new IllegalStateException(error);}
        }
        return apps;
    }

    private void openPendingApp(){
        if(pendingApp==null||active==null)return;
        String id=pendingApp;pendingApp=null;
        JSONObject entry=installedApps().optJSONObject(id);
        if(entry==null||!WebApps.secure(entry.optString("start"))){toast("Web app not installed");return;}
        detachSplit();
        for(WebView page:tabs)if(id.equals(appTabs.get(page))&&WebApps.sameOrigin(tabUrl(page),entry.optString("start"))){select(page);return;}
        for(WebView page:tabs)if(entry.optString("start").equals(tabUrl(page))){appTabs.put(page,id);select(page);return;}
        WebView page=create(entry.optString("start"));appTabs.put(page,id);select(page);
    }

    private void installApp(){
        WebView page=active;
        String url=page.getUrl();
        if(!WebApps.secure(url)){toast("Open an HTTPS page first");return;}
        WebApps.inspect(page,manifest->{
            if(active!=page||!url.equals(page.getUrl())||isFinishing()||isDestroyed()||!resumed||dialog!=null&&dialog.isShowing())return;
            String candidate=manifest.optString("start");
            boolean supported=WebApps.sameOrigin(url,candidate)&&candidate.length()<=4096;
            String start=supported?candidate:url.split("[?#]",2)[0];
            String title=supported?manifest.optString("name").replaceAll("[\\p{Cntrl}\\p{Cf}]","").trim():"";
            String name=title.isEmpty()?Uri.parse(url).getHost():title.substring(0,Math.min(80,title.length()));
            dialog=sheet().setTitle("Install "+name+"?").setMessage("Site: "+Uri.parse(start).getAuthority()+
                (supported?"":"\nNo usable manifest. The current page will be saved without query parameters or fragments.")+
                "\nOpen from Installed web apps. You can also add a home-screen shortcut, which makes the app name visible outside Quietfin.")
                .setNegativeButton("Cancel",null).setPositiveButton("Install",(box,which)->{
                    if(active!=page||!url.equals(page.getUrl()))return;
                    JSONObject apps=installedApps();
                    String id=UUID.randomUUID().toString();
                    for(Iterator<String> keys=apps.keys();keys.hasNext();){
                        String key=keys.next();if(start.equals(apps.optJSONObject(key).optString("start")))id=key;
                    }
                    try{apps.put(id,new JSONObject().put("name",name).put("start",start));}
                    catch(JSONException error){throw new IllegalStateException(error);}
                    save();appOptions(id);
                }).show();
        });
    }

    private void appOptions(String id){
        JSONObject entry=installedApps().optJSONObject(id);
        String name=entry.optString("name");
        dialog=sheet().setTitle(name).setItems(new String[]{"Open","Add to home screen","Remove web app"},(box,which)->{
            if(which==0){pendingApp=id;openPendingApp();}
            if(which==1&&!WebApps.pin(this,id,name))toast("Home-screen shortcuts unavailable");
            if(which==2){
                installedApps().remove(id);appTabs.values().removeIf(id::equals);save();
                WebApps.disable(this,id);toast("Web app removed");
            }
        }).show();
    }

    private void appList(){
        JSONObject apps=installedApps();
        if(apps.length()==0){toast("No installed web apps");return;}
        ArrayList<String> ids=new ArrayList<>(),labels=new ArrayList<>();
        for(Iterator<String> keys=apps.keys();keys.hasNext();){
            String id=keys.next();JSONObject entry=apps.optJSONObject(id);
            ids.add(id);labels.add(entry.optString("name")+" · "+Uri.parse(entry.optString("start")).getHost());
        }
        dialog=sheet().setTitle("Installed web apps").setItems(labels.toArray(new String[0]),(box,index)->appOptions(ids.get(index))).show();
    }

    private int engine() {
        int index=Arrays.asList(ENGINES).indexOf(library.data.optString("engine"));
        return Math.max(index,0);
    }

    private void updateSearchHint() { address.setHint("Search "+ENGINES[engine()]+" or enter URL"); }

    private AlertDialog.Builder sheet() { return new AlertDialog.Builder(this,chrome.dialogTheme()); }

    private void styleToolbar(){
        for(TextView control:new TextView[]{back,forward,reload,more,count,address})control.setTextColor(chrome.foreground());
        address.setBackground(chrome.shape(chrome.card(),24));
        address.setHintTextColor(chrome.secondary());
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Chrome.CORAL));
        plus.setTextColor(chrome.dark?Chrome.MIDNIGHT:Chrome.INK);plus.setBackground(chrome.shape(Chrome.CORAL,26));
    }

    private void applyTheme() {
        String mode=library.data.optString("theme","System");
        int night=getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        chrome.dark=mode.equals("Dark") || (mode.equals("System") && night==android.content.res.Configuration.UI_MODE_NIGHT_YES);
        root.setBackgroundColor(chrome.dark?Chrome.MIDNIGHT:0xffe3e9ff);
        int bars=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        int flags=viewport.getSystemUiVisibility();
        viewport.setSystemUiVisibility(chrome.dark?flags&~bars:flags|bars);
        if(plus!=null)styleToolbar();
        if(stage!=null)stage.setBackgroundColor(chrome.paper());
        if(home!=null)select(active);
        else if(split!=null){split.applyTheme(chrome);focusPane(active);}
    }

    private void protection() {
        boolean enable=!library.hasPin();
        LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20),0,dp(20),0);
        EditText pin=passwordField(),repeat=passwordField();
        for(EditText field:new EditText[]{pin,repeat}){
            field.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            field.setTextColor(chrome.foreground());field.setHintTextColor(chrome.secondary());
        }
        pin.setHint(enable?"New PIN":"Current PIN");fields.addView(pin);
        if(enable){repeat.setHint("Confirm PIN");fields.addView(repeat);}
        dialog=sheet().setTitle(enable?"Turn on PIN protection":"Turn off PIN protection?")
            .setMessage(enable?"Choose 6–12 digits. A forgotten PIN cannot be recovered.":"Your library will be stored unencrypted and the app will no longer lock on pause.")
            .setView(fields).setNegativeButton("Cancel",null).setPositiveButton(enable?"Turn on":"Turn off",(box,which)->{
                String value=pin.getText().toString();
                if(active==null)return;
                try {
                    if(enable){
                        if(!value.matches("[0-9]{6,12}")||!value.equals(repeat.getText().toString())){toast("Use 6–12 matching digits");return;}
                        library.protect(value);
                    }else if(!library.unprotect(value)){toast("Incorrect PIN. Protection is still on.");return;}
                    toast(enable?"PIN protection on":"PIN protection off");
                }catch(java.security.GeneralSecurityException error){toast("Could not change PIN protection");}
            }).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.show();
    }

    private final class Panel {
        final LinearLayout column=new LinearLayout(Browser.this);
        LinearLayout pair;
        boolean compact;
        final String title;
        Panel(String title){
            this.title=title;
            column.setOrientation(LinearLayout.VERTICAL);
            column.setPadding(dp(16),0,dp(16),dp(12));
        }
        void section(String name){
            pair=null;
            TextView label=chrome.text(name,14,chrome.highlight());
            label.setAccessibilityHeading(true);label.setPadding(dp(4),dp(14),0,dp(6));column.addView(label);
        }
        void action(String name,String detail,Runnable task){
            LinearLayout row=new LinearLayout(Browser.this);row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(14),dp(9),dp(14),dp(9));row.setMinimumHeight(dp(50));row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(chrome.ripple()),chrome.shape(chrome.card(),14),null));
            row.addView(chrome.text(name,16,chrome.foreground()));
            if(detail!=null)row.addView(chrome.text(detail,13,chrome.secondary()));
            row.setFocusable(true);row.setOnClickListener(view->{dialog.dismiss();task.run();});
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.bottomMargin=dp(4);
            if(compact){
                if(pair==null||pair.getChildCount()==2){pair=new LinearLayout(Browser.this);column.addView(pair);}
                params.width=0;params.weight=1;params.height=-1;params.setMarginEnd(dp(4));pair.addView(row,params);
            }else column.addView(row,params);
        }
        void show(){
            ScrollView scroll=new ScrollView(Browser.this);scroll.addView(column);
            LinearLayout body=new LinearLayout(Browser.this);body.setOrientation(LinearLayout.VERTICAL);
            body.setBackground(chrome.shape(chrome.paper(),24));
            LinearLayout heading=new LinearLayout(Browser.this);heading.setPadding(dp(20),dp(6),dp(10),0);
            heading.addView(chrome.text(title,22,chrome.foreground()),new LinearLayout.LayoutParams(0,dp(54),1));
            TextView done=chrome.action("Done","Done",()->dialog.dismiss());done.setTextSize(15);done.setTextColor(chrome.foreground());
            heading.addView(done,dp(68),dp(54));body.addView(heading);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            dialog=sheet().setView(body).show();Window window=dialog.getWindow();window.setGravity(Gravity.BOTTOM);
            window.setBackgroundDrawable(chrome.shape(chrome.paper(),24));
            window.setLayout(Math.min(root.getWidth(),dp(600)),(int)(root.getHeight()*.86));
        }
    }

    private void cancelAutofill(){
        android.view.autofill.AutofillManager manager=getSystemService(android.view.autofill.AutofillManager.class);
        if(manager!=null)manager.cancel();
    }

    private void autofillSettings(){
        boolean enabled=library.data.optBoolean("systemAutofill",false);
        dialog=sheet().setTitle("Passwords and autofill")
            .setMessage("Android can offer saved passwords and contact details in web forms. Your selected provider handles saving and may sync data according to its settings. Quietfin does not receive a copy of its vault. Choose a local-only provider to keep data on this device.")
            .setPositiveButton(enabled?"Turn off":"Turn on",(box,which)->{
                cancelAutofill();
                try{library.data.put("systemAutofill",!enabled);}catch(JSONException error){throw new IllegalStateException(error);}
                for(WebView page:tabs)configureAutofill(page);
                save();settings();
            }).setNegativeButton("Cancel",null)
            .setNeutralButton("System settings",(box,which)->{
                try{startActivity(new Intent("android.settings.AUTOFILL_SETTINGS"));}
                catch(ActivityNotFoundException|SecurityException error){
                    toast("Search Settings for Passwords and autofill");
                    startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
                }
            }).show();
    }

    private void configureAutofill(WebView page){
        page.setImportantForAutofill(library.data.optBoolean("systemAutofill",false)?View.IMPORTANT_FOR_AUTOFILL_YES:View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    }

    private void settings() {
        Panel panel=new Panel("Settings");
        panel.section("Browsing");
        panel.action("Search engine",ENGINES[engine()],()->chooseSetting(0));
        panel.section("Appearance");
        panel.action("Theme",library.data.optString("theme","System"),()->chooseSetting(3));
        panel.action("Page text size",library.data.optInt("textZoom",100)+"%",()->chooseSetting(1));
        panel.section("Privacy and security");
        panel.action("Passwords and autofill",library.data.optBoolean("systemAutofill",false)?"Android provider · On":"Off",this::autofillSettings);
        panel.action("PIN protection",library.hasPin()?"On · Library encrypted":"Off · Library not encrypted",this::protection);
        panel.action("Secure DNS","Android Private DNS",this::privateDns);
        panel.section("Developer tools");
        panel.action("WebView inspection",webInspection?"Enabled for this session":"Off",this::toggleWebInspection);
        panel.show();
    }

    private void chooseSetting(int index){
            if(index==3){
                String[] themes={"System","Light","Dark"};
                int current=Arrays.asList(themes).indexOf(library.data.optString("theme","System"));
                dialog=sheet().setTitle("Theme").setSingleChoiceItems(themes,current,(picker,which)->{
                    picker.dismiss();
                    try{library.data.put("theme",themes[which]);}catch(JSONException error){throw new IllegalStateException(error);}
                    applyTheme();save();settings();
                }).setNegativeButton("Cancel",null).show();return;
            }
            boolean search=index==0;
            String[] choices=search?ENGINES:new String[]{"85%","100%","115%","130%","150%","175%","200%"};
            int selected=search?engine():Arrays.asList(choices).indexOf(library.data.optInt("textZoom",100)+"%");
            dialog=sheet().setTitle(search?"Search engine":"Page text size")
                .setSingleChoiceItems(choices,selected,(picker,which)->{
                    picker.dismiss();
                    try {
                        if(search){library.data.put("engine",choices[which]);updateSearchHint();if(home!=null)select(active);}
                        else {
                            int zoom=Integer.parseInt(choices[which].replace("%",""));
                            library.data.put("textZoom",zoom);
                            for(WebView page:tabs)page.getSettings().setTextZoom(zoom);
                        }
                    } catch(JSONException error){throw new IllegalStateException(error);}
                    save();settings();
                }).setNegativeButton("Cancel",null).show();
    }

    private void privateDns() {
        dialog=sheet().setTitle("Android Private DNS")
            .setMessage("Choose Private DNS provider hostname in Android settings and enter one.one.one.one for Cloudflare. This changes DNS for all apps and sends DNS queries to Cloudflare. Return to Quietfin and reload the affected page. Compatibility depends on your Android and WebView versions.")
            .setNegativeButton("Cancel",null).setPositiveButton("Open settings",(box,which)->{
                try { startActivity(new Intent("android.settings.PRIVATE_DNS_SETTINGS")); }
                catch(ActivityNotFoundException|SecurityException error){
                    try { startActivity(new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS)); }
                    catch(ActivityNotFoundException|SecurityException unavailable){toast("Open Android Settings and search for Private DNS.");}
                }
            }).show();
    }

    private void focusAddress() {
        address.requestFocus();address.selectAll();
        showSuggestions("");
        getSystemService(InputMethodManager.class).showSoftInput(address,0);
    }

    private void newTab() { select(create(""));if(split!=null)focusAddress(); }

    private void hideSuggestions(){
        if(suggestions!=null){stage.removeView(suggestions);suggestions=null;}
    }

    private void showSuggestions(String input){
        hideSuggestions();
        if(active==null||stage==null||library.data==null||!resumed)return;
        String query=input.trim().toLowerCase(Locale.ROOT).replaceFirst("^https?://","").replaceFirst("^www\\.","");
        JSONArray history=library.data.optJSONArray("history");
        Set<String> seen=new HashSet<>();
        ArrayList<List<String>> ranks=new ArrayList<>();
        for(int rank=0;rank<4;rank++)ranks.add(new ArrayList<>());
        for(int index=history.length()-1;index>=0;index--){
            String url=history.optString(index);
            Uri uri=Uri.parse(url);
            if(!web(url)||uri.getHost()==null||uri.getUserInfo()!=null)continue;
            String host=uri.getHost().toLowerCase(Locale.ROOT);
            if(host.startsWith("www."))host=host.substring(4);
            if(!seen.add(query.isEmpty()?host:url))continue;
            String title=library.field(url,"title",host).toLowerCase(Locale.ROOT);
            int rank=host.startsWith(query)?0:host.contains(query)?1:title.contains(query)?2:
                (host+uri.getEncodedPath()).toLowerCase(Locale.ROOT).contains(query)?3:-1;
            if(rank>=0)ranks.get(rank).add(url);
        }
        LinearLayout rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);
        for(List<String> matches:ranks)for(String url:matches){
            if(rows.getChildCount()>=6)break;
            String host=Uri.parse(url).getHost();
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14),dp(6),dp(14),dp(6));
            row.addView(chrome.siteIcon(library,url,host),dp(30),dp(30));
            LinearLayout info=new LinearLayout(this);info.setOrientation(LinearLayout.VERTICAL);info.setPadding(dp(12),0,0,0);
            TextView name=chrome.text(library.field(url,"title",host),15,chrome.foreground());
            TextView location=chrome.text(url,13,chrome.secondary());
            for(TextView label:new TextView[]{name,location}){label.setSingleLine();label.setEllipsize(android.text.TextUtils.TruncateAt.END);info.addView(label);}
            row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            TextView remove=chrome.action("×","Remove from history: "+name.getText(),()->{
                if(active==null||history!=library.data.optJSONArray("history"))return;
                for(int index=history.length()-1;index>=0;index--){
                    if(!url.equals(history.optString(index)))continue;
                    history.remove(index);library.data.optJSONArray("times").remove(index);
                    save();
                    if(home!=null){
                        stage.removeView(home);
                        showHome();
                    }
                    showSuggestions(input);return;
                }
            });
            remove.setTextColor(chrome.secondary());row.addView(remove,dp(48),dp(48));
            row.setOnClickListener(view->{
                getSystemService(InputMethodManager.class).hideSoftInputFromWindow(address.getWindowToken(),0);
                browse(url);
            });
            row.setMinimumHeight(dp(56));rows.addView(row,-1,-2);
        }
        if(rows.getChildCount()==0)return;
        suggestions=new ScrollView(this);suggestions.setBackgroundColor(chrome.card());suggestions.setElevation(dp(6));
        suggestions.addView(rows);stage.addView(suggestions,-1,-2);
    }

    private void browse(String url) {
        if (!web(url)) return;
        hideSuggestions();address.clearFocus();
        if (home != null) { stage.removeView(home); home=null; }
        restoring.remove(active); active.setTag(url); active.loadUrl(url); active.requestFocus();
    }

    private WebView create(String url) {
        WebView page = new WebView(this); tabs.add(page);
        configureAutofill(page);
        if(split!=null)split.owner(active).pages.add(page);
        WebSettings settings = page.getSettings();
        settings.setTextZoom(library.data.optInt("textZoom",100));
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
            dialog = sheet().setTitle("Download to public Downloads?").setMessage(name)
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

    private void releasePanes(){
        if(split==null)return;
        for(TabGroup group:split.groups())group.shown.onPause();
        split.release();stage.removeAllViews();
    }

    private void detachSplit(){releasePanes();split=null;}

    private View paneView(TabGroup node){
        if(node.first!=null){
            node.divider=new SplitPane(paneView(node.first),paneView(node.second),node.stacked,node.ratio,this::save);
            node.divider.applyTheme(chrome);
            return node.divider.layout;
        }
        node.frame=new FrameLayout(this){
            @Override public boolean dispatchTouchEvent(MotionEvent event){
                if(event.getActionMasked()==MotionEvent.ACTION_DOWN&&active!=node.shown)focusPane(node.shown);
                return super.dispatchTouchEvent(event);
            }
        };
        int edge=dp(2);node.frame.setPadding(edge,edge,edge,edge);
        node.frame.addView(node.shown,-1,-1);node.shown.onResume();
        return node.frame;
    }

    private void renderSplit(WebView selected){
        hideSuggestions();address.clearFocus();home=null;
        if(active!=null)active.onPause();
        stage.removeAllViews();stage.addView(paneView(split),-1,-1);focusPane(selected);
    }

    private void focusPane(WebView page){
        if(active!=page)cancelAutofill();
        hideSuggestions();address.clearFocus();active=page;page.requestFocus();address.setText(tabUrl(page));
        for(TabGroup group:split.groups()){
            group.frame.setBackgroundColor(group.shown==page?chrome.highlight():chrome.paper());
        }
        progress.setProgress(page.getProgress()==100?0:page.getProgress());
        count.setText(String.valueOf(tabs.size()));
        count.setContentDescription("Open tabs: "+tabs.size()+", active group: "+split.owner(page).name);
        save();
    }

    private void removeFromGroup(TabGroup group,WebView page){
        group.pages.remove(page);
        if(group.pages.isEmpty())split=split.replace(group,null);
        else if(group.shown==page)group.shown=group.pages.iterator().next();
    }

    private void displayGroups(WebView page){
        if(split.first==null){split=null;select(page);}
        else renderSplit(page);
    }

    private void divide(WebView page,WebView other,boolean stacked){
        if(split!=null&&split.groups().size()>=4){toast("Four groups maximum");return;}
        View bounds=split==null?stage:split.owner(page).frame;
        if(stacked?bounds.getHeight()<dp(240+SplitPane.GAP_DP):bounds.getWidth()<dp(304+SplitPane.GAP_DP)){
            toast("Not enough space. Rotate the device or resize the pane.");return;
        }
        if(split==null){split=new TabGroup(page,"Group 1");split.pages.addAll(tabs);}
        TabGroup group=split.owner(page);
        WebView moved=other==null?page:other;
        if(!group.pages.contains(moved))return;
        if(group.pages.size()==1)create("");
        releasePanes();
        if(group.shown==moved){
            ArrayList<WebView> siblings=new ArrayList<>();
            for(WebView tab:tabs)if(group.pages.contains(tab))siblings.add(tab);
            int index=siblings.indexOf(moved);
            group.shown=siblings.get(index+1<siblings.size()?index+1:index-1);
        }
        group.pages.remove(moved);
        Set<String> names=new HashSet<>();for(TabGroup item:split.groups())names.add(item.name);
        int number=1;while(names.contains("Group "+number))number++;
        split=split.replace(group,new TabGroup(group,new TabGroup(moved,"Group "+number),stacked));
        renderSplit(moved);
    }

    private void splitMenu(WebView page){
        select(page);
        Panel panel=new Panel("Split view");
        TabGroup group=split==null?null:split.owner(page);
        if(web(tabUrl(page))&&(split==null||split.groups().size()<4)){
            panel.section("Split this page");
            panel.action("Top and bottom","Move this tab below",()->divide(page,null,true));
            panel.action("Side by side","Move this tab to the right",()->divide(page,null,false));
            ArrayList<WebView> candidates=new ArrayList<>();ArrayList<String> titles=new ArrayList<>();
            for(WebView other:tabs)if(other!=page&&web(tabUrl(other))&&(group==null||group.pages.contains(other))){
                candidates.add(other);titles.add(library.field(tabUrl(other),"title",tabUrl(other)));
            }
            if(!candidates.isEmpty())panel.action("Use another tab",null,()->{
                dialog=sheet().setTitle("Choose a tab").setItems(titles.toArray(new String[0]),(box,index)->{
                    dialog=sheet().setTitle("Layout").setItems(new String[]{"Top and bottom","Side by side"},
                        (choice,which)->divide(page,candidates.get(index),which==0)).show();
                }).show();
            });
        }else if(split==null){toast("Open a page before splitting");return;}
        if(group!=null){
            TabGroup parent=split.parent(group);
            panel.section(group.name+" · "+split.groups().size()+" of 4 groups");
            panel.action("Rename group",null,()->renameGroup(group));
            panel.action(parent.stacked?"Switch to side by side":"Switch to top and bottom",null,()->{
                releasePanes();parent.stacked=!parent.stacked;renderSplit(page);
            });
            panel.action("Swap panes",null,()->{
                releasePanes();TabGroup previous=parent.first;parent.first=parent.second;parent.second=previous;
                parent.ratio=1-parent.ratio;renderSplit(page);
            });
            panel.action("Resize panes",null,()->dialog=sheet().setTitle("Pane sizes").setItems(
                new String[]{"One third / two thirds","Equal sizes","Two thirds / one third"},
                (sizes,index)->{parent.divider.resize(new float[]{1f/3,.5f,2f/3}[index]);save();}).show());
            panel.action("Exit split view","Keep all tabs",()->{detachSplit();select(page);});
        }
        panel.show();
    }

    private void renameGroup(TabGroup group){
        EditText input=new EditText(this);input.setSingleLine();input.setText(group.name);input.selectAll();
        input.setTextColor(chrome.foreground());input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});
        dialog=sheet().setTitle("Rename group").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Save",(box,which)->{
            String name=input.getText().toString().trim();if(!name.isEmpty())group.name=name;
            focusPane(active);listTabs();
        }).show();
    }

    private void select(WebView page) {
        if(active!=page)cancelAutofill();
        hideSuggestions();address.clearFocus();
        if(split!=null){
            TabGroup group=split.owner(page);
            if(group.shown==page){focusPane(page);return;}
            releasePanes();group.shown=page;group.folded=false;renderSplit(page);return;
        }
        if (active != null && active != page) active.onPause();
        stage.removeAllViews(); active = page; stage.addView(page,-1,-1); page.onResume();
        count.setText(String.valueOf(tabs.size())); count.setContentDescription("Open tabs: "+tabs.size());
        address.setText(tabUrl(page));
        home = null; progress.setProgress(page.getProgress()==100?0:page.getProgress());
        if (page.getUrl()==null && page.getTag()==null) showHome();
        page.requestFocus();
        save();
    }

    private void showHome(){
        home=chrome.home(library,ENGINES[engine()],this::browse,this::focusAddress,this::wallpapers);
        stage.addView(home);
    }

    private void wallpapers(){
        String[] names={"Starfall","Emerald nebula","First light","Pine valley","Amber dusk","Northern lights","Sea glass","Midnight tide","Sandstone","Ice fields"};
        ScrollView scroll=new ScrollView(this);
        LinearLayout gallery=new LinearLayout(this);gallery.setOrientation(LinearLayout.VERTICAL);scroll.addView(gallery);
        for(int offset=0;offset<names.length;offset+=2){
            LinearLayout row=new LinearLayout(this);gallery.addView(row);
            for(int index=offset;index<offset+2;index++){
                int choice=index;
                ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setPadding(dp(4),dp(4),dp(4),dp(4));image.setContentDescription(names[index]);image.setFocusable(true);
                if(library.data.optInt("wallpaper",0)==index)image.setBackgroundColor(Chrome.CORAL);
                image.setImageBitmap(chrome.wallpaper(choice,8));
                image.setOnClickListener(view->{
                    try{library.data.put("wallpaper",choice);}catch(JSONException error){throw new IllegalStateException(error);}
                    dialog.dismiss();select(active);
                });
                row.addView(image,new LinearLayout.LayoutParams(0,dp(92),1));
            }
        }
        dialog=sheet().setTitle("Wallpapers").setView(scroll).setNegativeButton("Cancel",null).show();
    }

    private String tabUrl(WebView page) {
        return web(page.getUrl())?page.getUrl():page.getTag() instanceof String?(String)page.getTag():"";
    }

    private void save() {
        if (active == null) return;
        JSONArray urls = new JSONArray(), pins=new JSONArray();
        for (WebView page : tabs) { urls.put(tabUrl(page));pins.put(pinned.contains(page)); }
        try { library.data.put("tabs",urls).put("pinned",pins).put("index",tabs.indexOf(active))
            .put("firstPane",-1).put("secondPane",-1).put("layout",split==null?null:split.encode(tabs)); }
        catch (JSONException error) { throw new IllegalStateException(error); }
        library.save();
    }

    private void listTabs() { list("tabs"); }

    private void closeTab(WebView page) {
        int index=tabs.indexOf(page);
        if(index<0)return;
        String url=tabUrl(page);
        if(web(url)){
            closed.addFirst(url);
            if(closed.size()>20)closed.removeLast();
        }
        tabs.remove(index);appTabs.remove(page);pinned.remove(page);desktopTabs.remove(page);restoring.remove(page);
        if(split!=null){
            TabGroup group=split.owner(page);releasePanes();removeFromGroup(group,page);
            WebView next=active!=page?active:group.pages.isEmpty()?split.groups().get(0).shown:group.shown;
            displayGroups(next);
        }
        else if(page==active)select(tabs.isEmpty()?create(""):tabs.get(Math.min(index,tabs.size()-1)));
        page.destroy();
    }

    private void tabActions(WebView page) {
        ArrayList<String> choices=new ArrayList<>(Arrays.asList(pinned.contains(page)?"Unpin tab":"Pin tab","Duplicate tab",
            split==null?"Close other unpinned tabs":"Close other unpinned tabs in group","Close tab","Split view"));
        TabGroup source=split==null?null:split.owner(page);
        if(source!=null)choices.add("Move to group");
        dialog=sheet().setTitle("Tab actions").setItems(choices.toArray(new String[0]),(box,index)->{
            switch(index){
                case 0:
                    if(!pinned.remove(page))pinned.add(page);
                    tabs.sort(Comparator.comparing(tab->!pinned.contains(tab)));
                    break;
                case 1: select(page);select(create(tabUrl(page)));return;
                case 2:
                    select(page);
                    for(WebView other:new ArrayList<>(tabs))if(other!=page&&!pinned.contains(other)&&(source==null||source.pages.contains(other)))closeTab(other);
                    break;
                case 3: closeTab(page);break;
                case 4: splitMenu(page);return;
                case 5:
                    List<TabGroup> targets=split.groups();targets.remove(source);
                    String[] names=new String[targets.size()];
                    for(int item=0;item<names.length;item++)names[item]=targets.get(item).name;
                    dialog=sheet().setTitle("Move to group").setItems(names,(picker,item)->{
                        TabGroup target=targets.get(item);releasePanes();removeFromGroup(source,page);
                        target.pages.add(page);target.shown=page;target.folded=false;displayGroups(page);
                    }).show();return;
            }
            select(active);listTabs();
        }).setNegativeButton("Cancel",null).show();
    }

    private ArrayList<String> bookmarkFolders(){
        ArrayList<String> names=new ArrayList<>();
        JSONArray folders=library.data.optJSONArray("folders");
        if(folders!=null)for(int index=0;index<folders.length();index++)names.add(folders.optString(index));
        return names;
    }

    private void editFolder(String previous,boolean remove){
        EditText input=new EditText(this);input.setSingleLine();input.setHint("Folder name");
        input.setTextColor(chrome.foreground());input.setHintTextColor(chrome.secondary());
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        input.setText(previous);input.selectAll();
        AlertDialog.Builder builder=sheet().setTitle(remove?"Delete folder?":previous.isEmpty()?"New folder":"Rename folder");
        if(remove)builder.setMessage("Bookmarks in “"+previous+"” will become unfiled.");else builder.setView(input);
        dialog=builder.setNegativeButton("Cancel",(box,which)->list("saved")).setPositiveButton(remove?"Delete":"Save",(box,which)->{
            String name=input.getText().toString().trim();
            ArrayList<String> folders=bookmarkFolders();
            if(!remove&&(name.isEmpty()||folders.stream().anyMatch(item->!item.equals(previous)&&item.equalsIgnoreCase(name)))){
                toast("Enter a unique folder name");editFolder(previous,false);return;
            }
            if(previous.isEmpty())folders.add(name);
            else{
                if(remove)folders.remove(previous);else folders.set(folders.indexOf(previous),name);
                JSONArray saved=library.data.optJSONArray("saved");
                for(int index=0;index<saved.length();index++){
                    String url=saved.optString(index);
                    if(previous.equals(library.field(url,"folder","")))library.update(url,"folder",remove?null:name);
                }
            }
            try{library.data.put("folders",new JSONArray(folders));}catch(JSONException error){throw new IllegalStateException(error);}
            save();list("saved");
        }).show();
    }

    private Spinner folderPicker(boolean all){
        ArrayList<String> names=bookmarkFolders();
        names.replaceAll(name->"Folder: "+name);names.add(0,"Unfiled");if(all)names.add(0,"All saved");
        Spinner picker=new Spinner(new ContextThemeWrapper(this,chrome.dialogTheme()));
        picker.setContentDescription("Bookmark folder");
        ArrayAdapter<String> adapter=new ArrayAdapter<>(picker.getContext(),android.R.layout.simple_spinner_item,names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);picker.setAdapter(adapter);
        return picker;
    }

    private void editBookmark(String url) {
        EditText title = new EditText(this); title.setSingleLine(); title.setSelectAllOnFocus(true);
        title.setText(library.field(url,"label",library.field(url,"title",Uri.parse(url).getHost())));
        title.setTextColor(chrome.foreground());
        LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);fields.addView(title);
        Spinner picker=folderPicker(false);fields.addView(picker,-1,dp(48));
        ArrayList<String> folders=bookmarkFolders();picker.setSelection(folders.indexOf(library.field(url,"folder",""))+1);
        dialog = sheet().setTitle("Edit bookmark").setMessage(url).setView(fields)
            .setNegativeButton("Cancel",null).setPositiveButton("Save",(box,which)->{
                String label=title.getText().toString().trim();
                library.update(url,"label",label.isEmpty()?null:label.substring(0,Math.min(160,label.length())));
                int selected=picker.getSelectedItemPosition();library.update(url,"folder",selected>0?folders.get(selected-1):null);
                save(); if (home!=null) select(active); list("saved");
            }).show();
    }

    private void list(String name) {
        hideSuggestions();
        boolean tabList=name.equals("tabs"), history=name.equals("history");
        JSONArray entries=library.data.optJSONArray(name), times=library.data.optJSONArray("times");
        LinearLayout column=new LinearLayout(this); column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(chrome.paper()); column.setPadding(dp(16),dp(12),dp(16),dp(12));
        LinearLayout header=new LinearLayout(this);
        header.addView(chrome.text(tabList?"Open tabs":history?"History":"Bookmarks",24,chrome.foreground()),new LinearLayout.LayoutParams(0,dp(56),1));
        TextView done=chrome.action("Done","Done",()->dialog.dismiss()); done.setTextColor(chrome.foreground()); done.setTextSize(16);
        header.addView(done,dp(64),dp(56)); column.addView(header);
        EditText filter=new EditText(this); filter.setHint("Search titles and addresses"); filter.setSingleLine();
        filter.setTextColor(chrome.foreground());filter.setHintTextColor(chrome.secondary());
        filter.setBackground(chrome.shape(chrome.card(),18)); filter.setPadding(dp(14),0,dp(14),0); filter.setTextSize(15);
        column.addView(filter,-1,dp(48));
        boolean bookmarks=name.equals("saved");
        ArrayList<String> folders=bookmarks?bookmarkFolders():new ArrayList<>();
        Spinner picker=bookmarks?folderPicker(true):null;
        if(bookmarks){
            LinearLayout bar=new LinearLayout(this);bar.addView(picker,new LinearLayout.LayoutParams(0,dp(48),1));
            TextView actions=chrome.action("Folders","Manage folders",()->{
                int selected=picker.getSelectedItemPosition();dialog.dismiss();
                if(selected<2){editFolder("",false);return;}
                String folder=folders.get(selected-2);
                dialog=sheet().setTitle(folder).setItems(new String[]{"New folder","Rename folder","Delete folder"},
                    (box,which)->editFolder(which==0?"":folder,which==2)).show();
            });
            actions.setTextColor(chrome.highlight());actions.setTextSize(15);bar.addView(actions,dp(86),dp(48));column.addView(bar);
        }
        ListView rows=new ListView(this); rows.setDivider(null); rows.setDividerHeight(dp(6)); rows.setPadding(0,dp(12),0,dp(12));
        column.addView(rows,new LinearLayout.LayoutParams(-1,0,1));
        TextView empty=chrome.text("Nothing to show",16,chrome.foreground()); empty.setGravity(Gravity.CENTER);
        column.addView(empty,new LinearLayout.LayoutParams(-1,0,1)); rows.setEmptyView(empty);
        ArrayList<Integer> indices=new ArrayList<>();
        List<TabGroup> groups=tabList&&split!=null?split.groups():Collections.emptyList();
        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return indices.size();}
            public Integer getItem(int position){return indices.get(position);}
            public long getItemId(int position){return getItem(position);}
            public View getView(int position,View recycled,ViewGroup parent){
                int index=getItem(position);
                if(index<0){
                    TabGroup group=groups.get(-index-1);
                    LinearLayout headerRow=new LinearLayout(Browser.this);
                    TextView label=chrome.text((group.folded?"▸  ":"▾  ")+group.name+" · "+group.pages.size(),16,chrome.highlight());
                    label.setSingleLine();label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    label.setContentDescription((group.folded?"Expand ":"Collapse ")+group.name+", "+group.pages.size()+" tabs");
                    label.setFocusable(true);label.setOnClickListener(view->{group.folded=!group.folded;save();filter.setText("");});
                    headerRow.addView(label,new LinearLayout.LayoutParams(0,dp(48),1));
                    TextView rename=chrome.action("Edit","Rename "+group.name,()->{dialog.dismiss();renameGroup(group);});
                    rename.setTextSize(14);rename.setTextColor(chrome.foreground());headerRow.addView(rename,dp(54),dp(48));
                    return headerRow;
                }
                String url=entries.optString(index);
                boolean current=tabList && tabs.get(index)==active;
                String host=Uri.parse(url).getHost(); if(host==null)host="Quietfin";
                String title=library.field(url,"title",url.isEmpty()?"New tab":host);
                if(name.equals("saved")) title=library.field(url,"label",title);
                LinearLayout row=new LinearLayout(Browser.this); row.setGravity(Gravity.CENTER_VERTICAL);
                int ink=current?Color.WHITE:chrome.foreground();
                row.setBackground(current?chrome.selectedTab():chrome.shape(chrome.card(),18)); row.setPadding(dp(12),dp(12),0,dp(12));
                row.addView(chrome.siteIcon(library,url,host),dp(34),dp(34));
                LinearLayout info=new LinearLayout(Browser.this); info.setOrientation(LinearLayout.VERTICAL); info.setPadding(dp(10),0,0,0);
                TextView heading=chrome.text(title,15,ink); heading.setMaxLines(2); heading.setEllipsize(android.text.TextUtils.TruncateAt.END); info.addView(heading);
                boolean fixed=tabList&&pinned.contains(tabs.get(index));
                String folder=bookmarks?library.field(url,"folder",""):"";
                TextView meta=chrome.text((folder.isEmpty()?"":folder+" · ")+(fixed?"Pinned · ":"")+(current?"Active · ":"")+host,13,current?ink:chrome.secondary()); meta.setSingleLine(); info.addView(meta);
                if(history) info.addView(chrome.text(times.optLong(index)==0?"Date unknown":java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT).format(new Date(times.optLong(index))),12,chrome.secondary()));
                row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
                row.setOnClickListener(view->{dialog.dismiss();if(tabList)select(tabs.get(index));else browse(url);});
                if(tabList){
                    WebView page=tabs.get(index);
                    Runnable actions=()->{dialog.dismiss();tabActions(page);};
                    row.setOnLongClickListener(view->{actions.run();return true;});
                    TextView more=chrome.action("⋮","Tab actions: "+title,actions);
                    more.setTextColor(ink);row.addView(more,dp(48),dp(48));
                }
                if(name.equals("saved")){
                    TextView edit=chrome.action("Edit","Edit bookmark",()->{dialog.dismiss();editBookmark(url);});
                    edit.setTextColor(chrome.foreground());edit.setTextSize(14);row.addView(edit,dp(48),dp(48));
                }
                TextView remove=chrome.action("×",(tabList?"Close tab: ":"Remove: ")+title,()->{
                    dialog.dismiss();
                    if(tabList){
                        closeTab(tabs.get(index));select(active);
                    }else{
                        entries.remove(index);if(history)times.remove(index);else{library.update(url,"label",null);library.update(url,"folder",null);}
                        save();if(home!=null)select(active);
                    }
                    list(name);
                });
                remove.setTextColor(ink);row.addView(remove,dp(48),dp(48));return row;
            }
        };
        rows.setAdapter(adapter);
        filter.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence text,int start,int count,int after){}
            public void onTextChanged(CharSequence text,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable text){
                indices.clear();String query=text.toString().toLowerCase(Locale.ROOT);
                if(!groups.isEmpty()&&query.isEmpty()){
                    for(int item=0;item<groups.size();item++){
                        TabGroup group=groups.get(item);indices.add(-item-1);
                        if(!group.folded)for(int index=0;index<tabs.size();index++)if(group.pages.contains(tabs.get(index)))indices.add(index);
                    }
                    adapter.notifyDataSetChanged();return;
                }
                for(int offset=0;offset<entries.length();offset++){
                    int index=tabList?offset:entries.length()-offset-1;String url=entries.optString(index);
                    String folder=bookmarks?library.field(url,"folder",""):"";
                    int selected=bookmarks?picker.getSelectedItemPosition():0;
                    if(selected>0&&!folder.equals(selected==1?"":folders.get(selected-2)))continue;
                    if((url+" "+library.field(url,"title","")+" "+library.field(url,"label","")+" "+folder).toLowerCase(Locale.ROOT).contains(query))indices.add(index);
                }
                adapter.notifyDataSetChanged();
            }
        });filter.setText("");
        if(tabList){
            if(!closed.isEmpty())column.addView(button("Reopen closed tab",()->{dialog.dismiss();select(create(closed.removeFirst()));}));
            column.addView(button("＋ New tab",()->{dialog.dismiss();newTab();}));
        }
        if(bookmarks){
            picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
                public void onItemSelected(AdapterView<?> parent,View view,int position,long id){filter.setText(filter.getText().toString());}
                public void onNothingSelected(AdapterView<?> parent){}
            });
            column.addView(button("Export JSON",()->{dialog.dismiss();exportBookmarks();}));
        }
        if(history)column.addView(button("Clear history",()->{
            dialog.dismiss();dialog=sheet().setTitle("Clear all history?")
                .setMessage("Your tabs, bookmarks and website logins stay intact.")
                .setNegativeButton("Cancel",(box,which)->list("history"))
                .setPositiveButton("Clear",(box,which)->{
                    closed.clear();
                    while(entries.length()>0){entries.remove(entries.length()-1);times.remove(times.length()-1);}
                    save();if(home!=null)select(active);list("history");
                }).show();
        }));
        dialog=sheet().setView(column).show();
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
                entries.put(new JSONObject().put("title",title).put("url",url).put("folder",library.field(url,"folder",null)));
            }
            output.setText(entries.toString(2));
        }catch(JSONException error){toast("Cannot export bookmarks");return;}
        output.setTextColor(chrome.foreground());
        dialog=sheet().setTitle("Export bookmarks").setView(output).setNegativeButton("Close",null)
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
        dialog = sheet().setTitle("Enable WebView inspection?")
                .setMessage("Authorized ADB computers can inspect and modify all open pages until you disable inspection or Quietfin locks. Use a test profile and a trusted computer.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Enable", (box, which) -> {
                    if (active == null) return;
                    setWebInspection(true);
                    toast("Open chrome://inspect/#devices on your computer");
                }).show();
    }

    private void menu() {
        hideSuggestions();
        Panel panel=new Panel("More options");
        panel.compact=root.getWidth()>=dp(340)&&getResources().getConfiguration().fontScale<=1.3f;
        panel.section("Browser");
        panel.action("Settings",null,this::settings);
        panel.action(library.hasPin()?"Lock":"Browse as guest",null,()->{if(library.hasPin())lock();else startActivity(new Intent(this,Guest.class));});
        if(split!=null||web(tabUrl(active)))panel.action("Split view",null,()->splitMenu(active));
        panel.section("Library");
        panel.action("Bookmarks",null,()->list("saved"));panel.action("History",null,()->list("history"));
        panel.action("Downloads",null,()->dialog=new Downloads(this,chrome).show());
        panel.action("Installed web apps",null,this::appList);
        String url=active.getUrl();
        if(web(url)){
            panel.section("This page");
            JSONArray saved=library.data.optJSONArray("saved");
            int found=-1;
            for(int item=0;item<saved.length();item++)if(saved.optString(item).equals(url)){found=item;break;}
            int bookmark=found;
            panel.action(bookmark<0?"Add bookmark":"Remove bookmark",null,()->{
                if(bookmark>=0){saved.remove(bookmark);library.update(url,"label",null);library.update(url,"folder",null);toast("Removed");}
                else{saved.put(url);toast("Saved");}save();
            });
            panel.action("Reload",null,active::reload);
            panel.action(desktopTabs.contains(active)?"Use mobile site":"Request desktop site",null,this::toggleDesktop);
            if(WebApps.secure(url))panel.action("Install web app…",null,this::installApp);
            panel.action("Open in another browser",null,()->{
                    Intent external = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                    external.addCategory(Intent.CATEGORY_BROWSABLE);
                    Intent chooser = Intent.createChooser(external,"Open in another browser");
                    chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS,new ComponentName[]{getComponentName()});
                    startActivity(chooser);
            });
        }
        panel.show();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if(active!=null && movie==null && event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0
                && event.isCtrlPressed() && !event.isAltPressed() && (dialog==null || !dialog.isShowing())) {
            switch(event.getKeyCode()) {
                case KeyEvent.KEYCODE_L: focusAddress();return true;
                case KeyEvent.KEYCODE_T:
                    if(!event.isShiftPressed())newTab();
                    else if(!closed.isEmpty())select(create(closed.removeFirst()));
                    return true;
                case KeyEvent.KEYCODE_W: closeTab(active);return true;
                case KeyEvent.KEYCODE_TAB:
                    int offset=event.isShiftPressed()?-1:1;
                    select(tabs.get((tabs.indexOf(active)+tabs.size()+offset)%tabs.size()));return true;
                case KeyEvent.KEYCODE_R: active.reload();return true;
                case KeyEvent.KEYCODE_H: list("history");return true;
                case KeyEvent.KEYCODE_J: dialog=new Downloads(this,chrome).show();return true;
                case KeyEvent.KEYCODE_COMMA: settings();return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private boolean resumed;

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if(library.protectedMode())lock();
        pendingApp=WebApps.ACTION.equals(intent.getAction())?intent.getStringExtra("appId"):null;
        pending = pendingApp==null&&web(intent.getDataString())?intent.getDataString():null;
    }
    @Override protected void onPause() {
        resumed=false;
        hideSuggestions();
        if (active != null) { save(); CookieManager.getInstance().flush(); }
        if(library.protectedMode())lock();
        else {
            setWebInspection(false);
            if(dialog!=null)dialog.dismiss();
            if(split!=null){for(TabGroup group:split.groups())group.shown.onPause();}
            else if(active!=null)active.onPause();
        }
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        resumed=true;
        if (active == null) return;
        if (web(pending)) { select(create(pending)); pending=null; }
        openPendingApp();
        if(split!=null){for(TabGroup group:split.groups())group.shown.onResume();}
        else active.onResume();
    }
    @Override protected void onDestroy() {
        clearSession();super.onDestroy();
    }
    @Override public void onBackPressed() {
        if(suggestions!=null){hideSuggestions();address.clearFocus();address.setText(tabUrl(active));}
        else if (movie!=null) leaveMovie();
        else if (active!=null && active.canGoBack()) active.goBack();
        else super.onBackPressed();
    }
}
