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
    private Library library;
    private LinearLayout root;
    private FrameLayout stage;
    private EditText address;
    private Button count;
    private WebView active;
    private View movie;
    private WebChromeClient.CustomViewCallback callback;
    private String script, pending;
    private AlertDialog dialog;
    private long pausedAt;
    private GestureDetector gestures;
    private boolean canSeek;
    private boolean swallowTap;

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
        setContentView(root);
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
        if (library.protectedMode()) lock(); else unlock("");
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
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (dialog != null) dialog.dismiss();
        leaveMovie();
        library.close(); active = null;
        if (stage != null) stage.removeAllViews();
        for (WebView page : tabs) page.destroy();
        tabs.clear(); root.removeAllViews();
        ImageView icon = new ImageView(this); icon.setImageResource(R.drawable.fin);
        root.addView(icon, -1, dp(180));
        EditText password = passwordField(); password.setTextColor(Color.WHITE);
        password.setHintTextColor(Color.LTGRAY); root.addView(password);
        root.addView(button("Unlock Quietfin", () -> unlock(password.getText().toString())));
    }

    private EditText passwordField() {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setHint("Password · 8+ characters"); field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return field;
    }

    private void unlock(String password) {
        try { library.open(password); }
        catch (Exception error) { toast("Wrong password or damaged library"); return; }
        root.removeAllViews();
        LinearLayout bar = new LinearLayout(this);
        address = new EditText(this); address.setSingleLine(); address.setSelectAllOnFocus(true);
        address.setTextColor(Color.WHITE); address.setHintTextColor(Color.LTGRAY); address.setHint("Search or enter URL");
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        address.setOnEditorActionListener((field, action, event) -> {
            String value = field.getText().toString().trim();
            if (value.isEmpty()) return true;
            if (!web(value)) value = android.util.Patterns.WEB_URL.matcher(value).matches() ? "https://" + value : "https://duckduckgo.com/?q=" + Uri.encode(value);
            active.loadUrl(value); active.requestFocus();
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
            return true;
        });
        bar.addView(address, new LinearLayout.LayoutParams(0, dp(52), 1));
        count = button("1", this::listTabs); bar.addView(count, dp(48), dp(52));
        bar.addView(button("⋮", this::menu), dp(48), dp(52)); root.addView(bar);
        stage = new FrameLayout(this); stage.setBackgroundColor(0xfff2faf7);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        JSONArray urls = library.data.optJSONArray("tabs");
        for (int index=0; index<urls.length(); index++) create(urls.optString(index));
        if (tabs.isEmpty()) create("");
        select(tabs.get(Math.min(tabs.size()-1, library.data.optInt("index"))));
        if (web(pending)) select(create(pending));
        pending = null;
    }

    private boolean web(String url) { return url != null && URLUtil.isNetworkUrl(url); }

    private WebView create(String url) {
        WebView page = new WebView(this); tabs.add(page);
        WebSettings settings = page.getSettings();
        settings.setJavaScriptEnabled(true); settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false); settings.setAllowContentAccess(false);
        settings.setBuiltInZoomControls(true); settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true); settings.setLoadWithOverviewMode(true);
        page.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request.isForMainFrame() && !web(request.getUrl().toString());
            }
            @Override public void doUpdateVisitedHistory(WebView view, String location, boolean reload) {
                if (!tabs.contains(view) || !web(location)) return;
                if (view == active) address.setText(location);
                JSONArray history = library.data.optJSONArray("history");
                if (!location.equals(history.optString(history.length()-1))) history.put(location);
                if (history.length()>500) history.remove(0);
                save();
            }
        });
        page.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback done) {
                if (page != active || movie != null) { done.onCustomViewHidden(); return; }
                movie = view; callback = done; root.setVisibility(View.GONE);
                addContentView(movie, new ViewGroup.LayoutParams(-1,-1));
                movie.setSystemUiVisibility(5894);
                page.evaluateJavascript(script, result -> {
                    if (movie != view) return;
                    double ratio;
                    try { ratio = Double.parseDouble(result); } catch (NumberFormatException error) { return; }
                    canSeek = ratio > 0;
                    if (ratio > 1.1) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    else if (ratio > 0 && ratio < .9) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
                });
            }
            @Override public void onHideCustomView() { leaveMovie(); }
        });
        page.setDownloadListener((link, agent, disposition, type, size) -> {
            if (!web(link)) return;
            String name = URLUtil.guessFileName(link, disposition, type).replace('/', '_');
            dialog = new AlertDialog.Builder(this).setTitle("Download to public Downloads?").setMessage(name)
                .setNegativeButton("Cancel",null).setPositiveButton("Download",(box,which)->{
                    DownloadManager.Request request = new DownloadManager.Request(Uri.parse(link));
                    request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,name);
                    request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    try { getSystemService(DownloadManager.class).enqueue(request); }
                    catch (RuntimeException error) { toast("Download unavailable"); }
                }).show();
        });
        if (web(url)) page.loadUrl(url);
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

    private void leaveMovie() {
        if (movie == null) return;
        ((ViewGroup)movie.getParent()).removeView(movie); movie = null; canSeek = false;
        root.setVisibility(View.VISIBLE); setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        callback.onCustomViewHidden(); callback = null;
    }

    private void select(WebView page) {
        if (active != null && active != page) active.onPause();
        stage.removeAllViews(); active = page; stage.addView(page); page.onResume();
        count.setText(String.valueOf(tabs.size())); address.setText(page.getUrl());
        if (page.getUrl()==null) address.requestFocus(); else page.requestFocus();
        save();
    }

    private void save() {
        if (active == null) return;
        JSONArray urls = new JSONArray();
        for (WebView page : tabs) urls.put(web(page.getUrl()) ? page.getUrl() : "");
        try { library.data.put("tabs",urls).put("index",tabs.indexOf(active)); }
        catch (JSONException error) { throw new IllegalStateException(error); }
        library.save();
    }

    private void listTabs() {
        ArrayList<String> names = new ArrayList<>();
        for (WebView page : tabs) names.add(page.getTitle()!=null ? page.getTitle() : "New tab");
        dialog = new AlertDialog.Builder(this).setTitle("Tabs").setItems(names.toArray(new String[0]), (box,index)->select(tabs.get(index)))
            .setPositiveButton("+ New tab", (box,index)->select(create("")))
            .setNegativeButton("Close current", (box,index)->{
                WebView old = active; tabs.remove(old); select(tabs.isEmpty()?create(""):tabs.get(tabs.size()-1)); old.destroy();
            }).show();
    }

    private void list(String name) {
        JSONArray list = library.data.optJSONArray(name);
        String[] labels = new String[list.length()];
        for (int index=0;index<labels.length;index++) labels[index]=list.optString(labels.length-1-index);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(name.equals("saved")?"Bookmarks":"History")
            .setItems(labels,(box,index)->active.loadUrl(labels[index]));
        if (name.equals("history")) builder.setNegativeButton("Clear history",(box,index)->{
            while (list.length()>0) list.remove(list.length()-1);
            save();
        });
        dialog = builder.show();
    }

    private void menu() {
        String[] labels = {"Back", "Forward", "Reload", "Add / remove bookmark", "Bookmarks", "History", library.protectedMode()?"Lock":"Protect library"};
        dialog = new AlertDialog.Builder(this).setItems(labels, (box,index)->{
            switch(index) {
                case 0: if (active.canGoBack()) active.goBack(); break;
                case 1: if (active.canGoForward()) active.goForward(); break;
                case 2: active.reload(); break;
                case 3:
                    if (!web(active.getUrl())) return;
                    JSONArray saved = library.data.optJSONArray("saved");
                    for (int item=0;item<saved.length();item++) if (saved.optString(item).equals(active.getUrl())) {
                        saved.remove(item); save(); toast("Removed"); return;
                    }
                    saved.put(active.getUrl()); save(); toast("Saved"); break;
                case 4: list("saved"); break;
                case 5: list("history"); break;
                case 6:
                    if (library.protectedMode()) { lock(); return; }
                    EditText field = passwordField();
                    dialog = new AlertDialog.Builder(this).setTitle("Encrypt tabs, bookmarks and history")
                        .setMessage("No password recovery. Website data and downloads are not encrypted by this password.")
                        .setView(field).setNegativeButton("Cancel", null).setPositiveButton("Protect", (prompt,which)->{
                            String password = field.getText().toString();
                            if (password.length()<8) { toast("Use at least 8 characters"); return; }
                            try { library.protect(password); lock(); }
                            catch (java.security.GeneralSecurityException error) { toast("Encryption failed"); }
                        }).show();
            }
        }).show();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (web(intent.getDataString())) pending = intent.getDataString();
    }
    @Override protected void onPause() {
        pausedAt = SystemClock.elapsedRealtime(); save(); CookieManager.getInstance().flush();
        if (active != null) active.onPause();
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        if (active == null) return;
        if (library.protectedMode() && pausedAt!=0 && SystemClock.elapsedRealtime()-pausedAt>=60000) { lock(); return; }
        if (web(pending)) { select(create(pending)); pending=null; }
        active.onResume();
    }
    @Override public void onBackPressed() {
        if (movie!=null) leaveMovie();
        else if (active!=null && active.canGoBack()) active.goBack();
        else super.onBackPressed();
    }
}
