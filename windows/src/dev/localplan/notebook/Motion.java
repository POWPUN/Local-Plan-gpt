package dev.localplan.notebook;

import java.awt.Toolkit;
import javax.swing.JComponent;
import javax.swing.Timer;

/** Short, interruptible transitions on the Swing event thread. Idle controls have no timer. */
final class Motion {
    private final JComponent owner;
    private final Timer timer;
    private final boolean enabled;
    private long start;
    private int duration;
    private float from, target, value;

    Motion(JComponent owner,boolean enabled,float initial){
        this.owner=owner;this.enabled=enabled;
        value=target=initial;
        timer=new Timer(16,e->tick());
        owner.addHierarchyListener(e->{
            if(!owner.isShowing() && timer.isRunning())finish();
        });
    }
    static boolean systemDefault(){
        return !Boolean.FALSE.equals(Toolkit.getDefaultToolkit().getDesktopProperty("win.menu.animation"));
    }
    float value(){return value;}
    void to(float next,int milliseconds){
        if(next==target)return;
        from=value;target=next;duration=milliseconds;
        if(!enabled || !owner.isShowing()){finish();return;}
        start=System.nanoTime();timer.restart();
    }
    private void tick(){
        float t=Math.min(1f,(System.nanoTime()-start)/(duration*1_000_000f));
        if(t==1f){finish();return;}
        float left=1f-t;
        value=target+(from-target)*left*left*left;owner.repaint();
    }
    private void finish(){timer.stop();value=target;owner.repaint();}
}
