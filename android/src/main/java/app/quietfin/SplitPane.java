package app.quietfin;

import android.view.*;
import android.webkit.WebView;
import android.widget.*;
import java.util.function.Consumer;

final class SplitPane {
    final LinearLayout layout;
    final WebView first, second;
    final boolean stacked;
    private final TextView divider;
    float ratio;

    SplitPane(WebView first, WebView second, boolean stacked, float ratio, Consumer<WebView> activate, Runnable save) {
        this.first=first; this.second=second; this.stacked=stacked;
        layout=new LinearLayout(first.getContext()){
            @Override public boolean dispatchTouchEvent(MotionEvent event){
                if(event.getActionMasked()==MotionEvent.ACTION_DOWN){
                    if(first.getRight()>event.getX()&&first.getBottom()>event.getY())activate.accept(first);
                    else if(second.getLeft()<=event.getX()&&second.getTop()<=event.getY())activate.accept(second);
                }
                return super.dispatchTouchEvent(event);
            }
        };
        layout.setOrientation(stacked?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        int grip=Math.round(28*layout.getResources().getDisplayMetrics().density);
        layout.addView(first);
        divider=new TextView(first.getContext()){
            private boolean moved;
            private float start;
            @Override public boolean performClick(){return super.performClick();}
            @Override public boolean onTouchEvent(MotionEvent event){
                float position=stacked?event.getRawY():event.getRawX();
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN: start=position;moved=false;break;
                    case MotionEvent.ACTION_MOVE:
                        if(Math.abs(position-start)>ViewConfiguration.get(getContext()).getScaledTouchSlop())moved=true;
                        if(moved){
                            int[] origin=new int[2];layout.getLocationOnScreen(origin);
                            int size=(stacked?layout.getHeight():layout.getWidth())-grip;
                            if(size>0)resize((position-origin[stacked?1:0]-grip/2f)/size);
                        }
                        break;
                    case MotionEvent.ACTION_UP: if(!moved)performClick();else save.run();break;
                }
                return true;
            }
        };
        divider.setGravity(Gravity.CENTER);
        divider.setText(stacked?"━":"┃");
        divider.setBackgroundColor(Chrome.INK);divider.setTextColor(Chrome.MINT);
        divider.setContentDescription("Resize panes. Tap to reset to equal sizes.");
        divider.setFocusable(true);
        divider.setOnClickListener(view->{resize(.5f);save.run();});
        layout.addView(divider,stacked?-1:grip,stacked?grip:-1);
        layout.addView(second);resize(ratio);
    }

    void resize(float value){
        ratio=Math.max(.2f,Math.min(.8f,value));
        first.setLayoutParams(new LinearLayout.LayoutParams(stacked?-1:0,stacked?0:-1,ratio));
        second.setLayoutParams(new LinearLayout.LayoutParams(stacked?-1:0,stacked?0:-1,1-ratio));
    }
}
