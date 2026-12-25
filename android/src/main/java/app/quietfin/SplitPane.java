package app.quietfin;

import android.view.*;
import android.widget.*;
import android.graphics.Canvas;
import android.graphics.Paint;

final class SplitPane {
    static final int GAP_DP=6;
    final LinearLayout layout;
    final View first, second;
    final boolean stacked;
    private final View divider;
    private final Paint handle=new Paint(Paint.ANTI_ALIAS_FLAG);
    float ratio;

    SplitPane(View first, View second, boolean stacked, float ratio, Runnable save) {
        this.first=first; this.second=second; this.stacked=stacked;
        float density=first.getResources().getDisplayMetrics().density;
        int grip=Math.round(GAP_DP*density);
        layout=new LinearLayout(first.getContext()){
            private boolean resizing;
            @Override public boolean dispatchTouchEvent(MotionEvent event){
                int action=event.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){
                    float centerX=(divider.getLeft()+divider.getRight())/2f;
                    float centerY=(divider.getTop()+divider.getBottom())/2f;
                    resizing=Math.abs(event.getX()-centerX)<=24*density&&Math.abs(event.getY()-centerY)<=24*density;
                }
                if(!resizing)return super.dispatchTouchEvent(event);
                if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)resizing=false;
                return divider.dispatchTouchEvent(event);
            }
        };
        layout.setOrientation(stacked?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        layout.addView(first);
        divider=new View(first.getContext()){
            private boolean moved;
            private float start,initialRatio;
            @Override protected void onDraw(Canvas canvas){
                float centerX=getWidth()/2f,centerY=getHeight()/2f;
                float halfWidth=(stacked?18:1.5f)*density,halfHeight=(stacked?1.5f:18)*density;
                canvas.drawRoundRect(centerX-halfWidth,centerY-halfHeight,centerX+halfWidth,centerY+halfHeight,grip,grip,handle);
            }
            @Override public boolean performClick(){return super.performClick();}
            @Override public boolean onTouchEvent(MotionEvent event){
                float position=stacked?event.getRawY():event.getRawX();
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN: start=position;initialRatio=SplitPane.this.ratio;moved=false;break;
                    case MotionEvent.ACTION_MOVE:
                        if(Math.abs(position-start)>ViewConfiguration.get(getContext()).getScaledTouchSlop())moved=true;
                        if(moved){
                            int size=(stacked?layout.getHeight():layout.getWidth())-grip;
                            if(size>0)resize(initialRatio+(position-start)/size);
                        }
                        break;
                    case MotionEvent.ACTION_UP: if(!moved)performClick();else save.run();break;
                    case MotionEvent.ACTION_CANCEL: if(moved)resize(initialRatio);break;
                }
                return true;
            }
        };
        divider.setContentDescription("Resize panes. Tap to reset to equal sizes.");
        divider.setFocusable(true);
        divider.setOnClickListener(view->{resize(.5f);save.run();});
        layout.addView(divider,stacked?-1:grip,stacked?grip:-1);
        layout.addView(second);resize(ratio);
    }

    void applyTheme(Chrome chrome){
        divider.setBackgroundColor(chrome.dark?Chrome.NAVY:0xffe3e9ff);
        handle.setColor(chrome.highlight());divider.invalidate();
    }

    void resize(float value){
        ratio=Math.max(.2f,Math.min(.8f,value));
        first.setLayoutParams(new LinearLayout.LayoutParams(stacked?-1:0,stacked?0:-1,ratio));
        second.setLayoutParams(new LinearLayout.LayoutParams(stacked?-1:0,stacked?0:-1,1-ratio));
    }
}
