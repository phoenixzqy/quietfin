package app.quietfin;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.widget.*;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class Downloads {
    private final Activity activity;
    private final Chrome chrome;
    private final DownloadManager manager;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final LinearLayout rows;
    private final AlertDialog dialog;

    Downloads(Activity activity,Chrome chrome) {
        this.chrome=chrome;
        this.activity = activity;
        manager = activity.getSystemService(DownloadManager.class);
        ScrollView scroll = new ScrollView(activity);
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        rows.setPadding(padding, 0, padding, padding);
        scroll.addView(rows);
        dialog = new AlertDialog.Builder(activity,chrome.dialogTheme()).setTitle("Downloads").setView(scroll)
            .setNegativeButton("Done", null).setPositiveButton("System downloads", (box, which) -> {
                try { activity.startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)); }
                catch (ActivityNotFoundException error) { Toast.makeText(activity,"Downloads unavailable",Toast.LENGTH_SHORT).show(); }
            }).create();
        dialog.setOnDismissListener(box -> {
            main.removeCallbacksAndMessages(null);
            worker.shutdownNow();
        });
    }

    AlertDialog show() {
        dialog.show();
        refresh();
        return dialog;
    }

    private void refresh() {
        if (!dialog.isShowing()) return;
        worker.execute(() -> {
            ArrayList<String> labels = new ArrayList<>();
            ArrayList<Integer> progress = new ArrayList<>();
            try (Cursor cursor = manager.query(new DownloadManager.Query())) {
                if (cursor == null) throw new IllegalStateException();
                int title = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE);
                int state = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS);
                int received = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR);
                int size = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES);
                while (cursor.moveToNext() && labels.size() < 100) {
                    long bytes = cursor.getLong(received), total = cursor.getLong(size);
                    int status = cursor.getInt(state);
                    String label;
                    switch (status) {
                        case DownloadManager.STATUS_SUCCESSFUL: label="Completed"; break;
                        case DownloadManager.STATUS_FAILED: label="Failed"; break;
                        case DownloadManager.STATUS_PAUSED: label="Paused"; break;
                        case DownloadManager.STATUS_RUNNING: label="Downloading"; break;
                        default: label="Waiting";
                    }
                    boolean finished = status==DownloadManager.STATUS_SUCCESSFUL || status==DownloadManager.STATUS_FAILED;
                    int percent = total>0 ? (int)Math.min(100, 100.0*bytes/total) : -1;
                    String amount = Formatter.formatShortFileSize(activity, bytes);
                    if (total>0 && !finished) amount += " of "+Formatter.formatShortFileSize(activity,total)+" · "+percent+"%";
                    labels.add(cursor.getString(title)+"\n"+label+" · "+amount);
                    progress.add(finished ? null : percent);
                }
            } catch (RuntimeException error) {
                main.post(() -> display(new ArrayList<>(),new ArrayList<>(),"Downloads unavailable"));
                return;
            }
            main.post(() -> display(labels,progress,"No downloads yet"));
        });
    }

    private void display(ArrayList<String> labels, ArrayList<Integer> progress, String empty) {
        if (!dialog.isShowing()) return;
        boolean running = false;
        if (labels.isEmpty()) { labels.add(empty); progress.add(null); }
        for (int index=0;index<labels.size();index++) {
            if (rows.getChildCount()<=index*2) {
                TextView text = new TextView(activity);
                text.setTextColor(chrome.foreground());
                text.setTextSize(16);text.setPadding(0,20,0,6);
                rows.addView(text);
                rows.addView(new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal),-1,-2);
            }
            TextView text=(TextView)rows.getChildAt(index*2);
            text.setText(labels.get(index));
            ProgressBar bar=(ProgressBar)rows.getChildAt(index*2+1);
            Integer value=progress.get(index);
            bar.setVisibility(value==null?ProgressBar.GONE:ProgressBar.VISIBLE);
            if (value!=null) {
                running=true;bar.setIndeterminate(value<0);
                if (value>=0) bar.setProgress(value);
            }
        }
        while(rows.getChildCount()>labels.size()*2) rows.removeViewAt(rows.getChildCount()-1);
        if (running) main.postDelayed(this::refresh,1000);
    }
}
