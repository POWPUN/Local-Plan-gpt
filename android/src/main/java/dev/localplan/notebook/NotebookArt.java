package dev.localplan.notebook;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class NotebookArt extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape=new Path();
    private final int surface, upperWave, lowerWave;

    NotebookArt(Context context,int surface,int upperWave,int lowerWave){
        super(context);
        this.surface=surface;
        this.upperWave=upperWave;
        this.lowerWave=lowerWave;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas c){
            c.scale(getWidth()/400f,getHeight()/800f);
            c.drawColor(surface);
            paint.setColor(upperWave);
            shape.reset();shape.moveTo(38,0);shape.cubicTo(165,95,193,-22,251,30);
            shape.cubicTo(296,88,354,41,400,92);shape.lineTo(400,0);shape.close();c.drawPath(shape,paint);
            paint.setColor(lowerWave);
            shape.reset();shape.moveTo(0,747);shape.cubicTo(123,691,177,839,292,756);
            shape.quadTo(346,713,400,731);shape.lineTo(400,800);shape.lineTo(0,800);shape.close();c.drawPath(shape,paint);
        }
}
