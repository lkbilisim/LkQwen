package com.lodoskent.lkqwen;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
import android.widget.TextView;
import android.view.Gravity;
import android.graphics.Typeface;

/** Native, low-overhead visual language from the approved LK Qwen concept. */
final class Skin {
    static final int BG=0xff07101e, PANEL=0xff0e1c2c, PANEL2=0xff112338, LINE=0xff2c425c;
    static final int WHITE=0xfff3f6fc, MUTED=0xff97a8c1, CYAN=0xff55e5fc, BLUE=0xff1188ff;
    static final int NAV=0xff0c1828, USER=0xff103465, DANGER=0xffff8f9c;
    static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable shape(Context c,int color,float radius,int stroke){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));
        if(stroke!=0)d.setStroke(Math.max(1,dp(c,1)),stroke);
        return d;
    }
    static GradientDrawable gradient(Context c,int top,int bottom,float radius,int stroke){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,bottom});
        d.setCornerRadius(dp(c,radius));if(stroke!=0)d.setStroke(Math.max(1,dp(c,1)),stroke);return d;
    }
    static Drawable ripple(Context c,Drawable inner,float radius){
        return new RippleDrawable(ColorStateList.valueOf(0x2547ddff),inner,shape(c,0xffffffff,radius,0));
    }
    static TextView text(Context c,String label,float size,int color,boolean bold){
        TextView t=new TextView(c);t.setText(label);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }
    static TextView action(Context c,String label,boolean primary){
        TextView t=text(c,label,13,primary?WHITE:CYAN,true);
        t.setGravity(Gravity.CENTER);t.setPadding(dp(c,8),dp(c,8),dp(c,8),dp(c,8));
        t.setMinHeight(dp(c,36));t.setClickable(true);t.setFocusable(true);
        t.setBackground(ripple(c,primary?gradient(c,0xff178dff,0xff0757ee,11,0xff3da8ff):shape(c,0x00101a28,10,0),11));
        return t;
    }
    /** A compact icon view using the same 24-unit outline language throughout the UI. */
    static final class Glyph extends View {
        private final String type;
        private int tint;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path[] strokes;
        private float iconDp=24;
        public Glyph(Context c){this(c,(android.util.AttributeSet)null);}
        public Glyph(Context c,android.util.AttributeSet attrs){this(c,attrs,0);}
        public Glyph(Context c,android.util.AttributeSet attrs,int defStyle){super(c,attrs,defStyle);type="info";tint=WHITE;strokes=geometry(type);init();}
        Glyph(Context c,String type,int color){super(c);this.type=type;this.tint=color;strokes=geometry(type);init();}
        private void init(){setFocusable(false);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        private static Path poly(float... xy){
            Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);return path;
        }
        private static Path[] geometry(String type){
            switch(type){
                case "gear": {
                    Path q=new Path();for(int i=0;i<32;i++){double a=Math.PI*2*i/32-Math.PI/2;float r=(i%4==0||i%4==3)?9.5f:7.2f;float x=12+(float)Math.cos(a)*r,y=12+(float)Math.sin(a)*r;if(i==0)q.moveTo(x,y);else q.lineTo(x,y);}q.close();return new Path[]{q};
                }
                case "layers":return new Path[]{poly(2,8,12,2,22,8,12,14,2,8),poly(2,12,12,18,22,12),poly(2,16,12,22,22,16)};
                case "download":return new Path[]{poly(7,9,12,14,17,9),poly(3,15,3,21,21,21,21,15)};
                case "notes":return new Path[]{poly(4,2,19,2,19,15,12,22,4,22,4,2),poly(12,22,12,15,19,15)};
                case "task":return new Path[]{poly(7,15,10,18,17,12)};
                case "chat": {
                    Path q=new Path();q.moveTo(7,3);q.cubicTo(1,3,0,12,5,15);q.lineTo(4,21);q.lineTo(11,17);q.lineTo(16,17);q.cubicTo(24,17,25,3,17,3);q.close();return new Path[]{q};
                }
                case "attachment": {
                    Path q=new Path();q.moveTo(8,12);q.lineTo(15,5);q.cubicTo(19,1,23,6,19,10);q.lineTo(9,20);q.cubicTo(3,25,-1,17,4,12);q.lineTo(13,3);return new Path[]{q,poly(8,16,16,8)};
                }
                case "send":{Path q=poly(3,3,22,12,3,21,6,13,15,12,6,11);q.close();return new Path[]{q};}
                case "clock":return new Path[]{poly(12,6,12,12,16,15)};
                case "bluetooth":return new Path[]{poly(12,2,18,8,7,18),poly(7,6,18,16,12,22,12,2)};
                case "volume":return new Path[]{poly(3,9,7,9,12,5,12,19,7,15,3,15,3,9)};
                case "trash":return new Path[]{poly(5,6,6,22,18,22,19,6),poly(9,6,9,2,15,2,15,6)};
                case "chevron":return new Path[]{poly(9,5,16,12,9,19)};
                case "check":return new Path[]{poly(4,12,10,18,20,6)};
                default:return new Path[0];
            }
        }
        Glyph size(float v){iconDp=v;return this;}
        void color(int color){tint=color;invalidate();}
        private void line(Canvas c,float x,float y,float ex,float ey){c.drawLine(x,y,ex,ey,p);}
        private void circle(Canvas c,float x,float y,float r){c.drawCircle(x,y,r,p);}
        private void round(Canvas c,float x,float y,float w,float h,float r){c.drawRoundRect(x,y,x+w,y+h,r,r,p);}
        private void path(Canvas c,int index){c.drawPath(strokes[index],p);}
        private void paths(Canvas c){for(Path q:strokes)c.drawPath(q,p);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float sz=Math.min(dp(getContext(),iconDp),Math.min(getWidth()-getPaddingLeft()-getPaddingRight(),getHeight()-getPaddingTop()-getPaddingBottom()));
            if(sz<=0)return;c.save();c.translate((getWidth()-sz)/2f,(getHeight()-sz)/2f);c.scale(sz/24f,sz/24f);
            p.setColor(tint);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            switch(type){
                case "gear": {
                    paths(c);circle(c,12,12,3.4f);break;
                }
                case "layers":paths(c);break;
                case "download":line(c,12,2,12,14);paths(c);break;
                case "phone":round(c,5,2,14,20,2.5f);line(c,9,5,15,5);line(c,10,19,14,19);break;
                case "notes":paths(c);line(c,7,6,16,6);line(c,7,10,16,10);break;
                case "task":round(c,2.5f,5,19,16,2);line(c,2.5f,10,21.5f,10);line(c,7,2,7,8);line(c,17,2,17,8);paths(c);break;
                case "chat": {
                    paths(c);p.setStyle(Paint.Style.FILL);circle(c,8,10,0.9f);circle(c,12,10,0.9f);circle(c,16,10,0.9f);break;
                }
                case "tools":for(int y=0;y<2;y++)for(int x=0;x<2;x++)round(c,3+x*10,3+y*10,7.5f,7.5f,1.5f);break;
                case "attachment": {
                    paths(c);break;
                }
                case "mic":round(c,8,2,8,13,4);c.drawArc(4,7,20,20,0,180,false,p);line(c,12,20,12,23);line(c,9,23,15,23);break;
                case "send":p.setStyle(Paint.Style.FILL);paths(c);break;
                case "stop":p.setStyle(Paint.Style.FILL);round(c,6,6,12,12,2);break;
                case "clock":circle(c,12,12,9);paths(c);break;
                case "apps":for(int y=0;y<3;y++)for(int x=0;x<3;x++){p.setStyle(Paint.Style.FILL);circle(c,5+x*7,5+y*7,1.6f);}break;
                case "wifi":c.drawArc(-1,3,25,29,225,90,false,p);c.drawArc(4,8,20,24,225,90,false,p);circle(c,12,19,1.1f);break;
                case "bluetooth":paths(c);break;
                case "search":circle(c,10,10,6.5f);line(c,15,15,21,21);break;
                case "volume":paths(c);c.drawArc(10,7,20,17,-60,120,false,p);c.drawArc(7,3,25,21,-58,116,false,p);break;
                case "trash":path(c,0);line(c,3,6,21,6);path(c,1);line(c,10,10,10,18);line(c,14,10,14,18);break;
                case "plus":line(c,12,4,12,20);line(c,4,12,20,12);break;
                case "chevron":paths(c);break;
                case "check":paths(c);break;
                case "info":circle(c,12,12,9);line(c,12,11,12,17);p.setStyle(Paint.Style.FILL);circle(c,12,7,0.9f);break;
                default:circle(c,12,12,8);break;
            }
            c.restore();
        }
    }
}
