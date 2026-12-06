package dev.localplan.notebook;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.*;
import java.awt.geom.Path2D;
import javax.swing.*;
import javax.swing.plaf.FontUIResource;

final class Surfaces {
    final Color page, rail, panel, ink, muted, secondary, primary, onPrimary, border, field, wave, live;
    private static Boolean installedDark;
    final boolean dark,motion;
    Surfaces(boolean dark,boolean motion){
        this.dark=dark;this.motion=motion;
        page=c(dark?0x171221:0xf5f4fa); rail=c(dark?0x1d1728:0xf0edf7);panel=c(dark?0x262031:0xffffff);
        ink=c(dark?0xf2eef8:0x292533); muted=c(dark?0xc0b9cd:0x625d70);
        secondary=c(dark?0x35303f:0xf0edf7); primary=c(dark?0xcfb9ff:0x684ba1);
        onPrimary=c(dark?0x2e1b49:0xffffff); border=c(dark?0x45414e:0xdad6e2);
        field=c(dark?0x1e1929:0xfaf9fc); wave=c(dark?0x47315f:0xe9e0f7);live=c(dark?0x92e6aa:0x247045);
        if(installedDark==null || installedDark!=dark){
            if(dark)FlatDarkLaf.setup();else FlatLightLaf.setup();
            UIManager.put("defaultFont",new FontUIResource(font(14,false)));
            UIManager.put("Component.focusColor",primary);
            UIManager.put("Button.arc",10);UIManager.put("Component.arc",10);
            UIManager.put("TitlePane.background",rail);UIManager.put("TitlePane.foreground",ink);
            UIManager.put("ComboBox.background",field);UIManager.put("Spinner.background",field);
            UIManager.put("TextField.background",field);UIManager.put("Component.borderColor",border);
            for(String key:new String[]{"Panel.background","OptionPane.background","PopupMenu.background","MenuItem.background"})UIManager.put(key,panel);
            installedDark=dark;
            for(Window window:Window.getWindows())if(window.isDisplayable())SwingUtilities.updateComponentTreeUI(window);
        }
    }
    static Color c(int rgb){return new Color(rgb);}
    static Font font(int size,boolean bold){
        return new Font(DesktopPlatform.FONT,bold?Font.BOLD:Font.PLAIN,size);
    }
    static Color mix(Color a,Color b,float t){
        return new Color(Math.round(a.getRed()+(b.getRed()-a.getRed())*t),
            Math.round(a.getGreen()+(b.getGreen()-a.getGreen())*t),
            Math.round(a.getBlue()+(b.getBlue()-a.getBlue())*t));
    }
    JPanel header(){
        JPanel p=new JPanel(){
            @Override protected void paintComponent(Graphics g){
                Graphics2D art=(Graphics2D)g.create();
                art.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                int w=getWidth(),h=getHeight();
                art.setPaint(new GradientPaint(0,0,panel,w,h,wave));
                art.fillRoundRect(0,0,w-1,h-1,14,14);
                art.setColor(border);art.drawRoundRect(0,0,w-1,h-1,14,14);
                art.dispose();
            }
        };
        p.setOpaque(false);return p;
    }
    JPanel card(){
        JPanel p=new JPanel(){
            @Override protected void paintComponent(Graphics g){
                Graphics2D art=(Graphics2D)g.create();art.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                art.setColor(panel);art.fillRoundRect(0,0,getWidth()-1,getHeight()-1,18,18);
                art.setColor(border);art.drawRoundRect(0,0,getWidth()-1,getHeight()-1,18,18);art.dispose();
            }
        };
        p.setOpaque(false);return p;
    }
    JButton button(String text,boolean accent,Runnable action){
        JButton b=new JButton(text){
            final Motion hover=new Motion(this,motion,0);
            {
                setRolloverEnabled(true);
                getModel().addChangeListener(e->hover.to(isEnabled()&&getModel().isRollover()?1:0,140));
            }
            @Override protected void paintComponent(Graphics graphics){
                Graphics2D g=(Graphics2D)graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                super.paintComponent(graphics);
                if(hover.value()>0){
                    g.setComposite(AlphaComposite.SrcOver.derive(hover.value()*.12f));
                    g.setColor(primary);g.fillRoundRect(1,1,getWidth()-2,getHeight()-2,10,10);
                }
                g.dispose();
            }
        };
        b.setBackground(accent?primary:secondary);b.setForeground(accent?onPrimary:ink);
        b.setFont(font(14,accent));b.setMargin(new Insets(3,9,3,9));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e->action.run());return b;
    }
    Icon switchIcon(Motion slide){
        return new Icon(){
            public int getIconWidth(){return 34;}
            public int getIconHeight(){return 22;}
            public void paintIcon(Component c,Graphics graphics,int x,int y){
                Graphics2D g=(Graphics2D)graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                float position=slide.value();
                g.setColor(mix(border,primary,position));g.fillRoundRect(x+1,y+3,32,16,16,16);
                g.setColor(mix(ink,onPrimary,position));g.fillOval(x+4+Math.round(14*position),y+5,12,12);
                if(c.isFocusOwner()){g.setColor(primary);g.drawRoundRect(x,y,33,21,18,18);}
                g.dispose();
            }
        };
    }
    static Icon glyph(String name,Color color){
        return glyph(name,color,18);
    }
    static Icon glyph(String name,Color color,int size){
        return new Icon(){
            public int getIconWidth(){return size;}
            public int getIconHeight(){return size;}
            public void paintIcon(Component c,Graphics graphics,int x,int y){
                Graphics2D g=(Graphics2D)graphics.create();g.translate(x,y);
                g.scale(size/18.0,size/18.0);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(c.isEnabled()?color:Color.GRAY);g.setStroke(new BasicStroke(1.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                switch(name){
                    case "run" -> g.fillPolygon(new int[]{4,15,4},new int[]{2,9,16},3);
                    case "stop" -> g.fillRoundRect(3,3,12,12,3,3);
                    case "external" -> {g.drawRoundRect(2,7,10,9,2,2);g.drawLine(7,11,16,2);g.drawLine(10,2,16,2);g.drawLine(16,2,16,8);}
                    case "refresh" -> {g.drawArc(3,3,12,12,45,275);g.drawLine(15,2,15,7);g.drawLine(10,7,15,7);}
                    case "send" -> {Path2D path=new Path2D.Float();path.moveTo(1,7);path.lineTo(17,1);path.lineTo(12,17);path.lineTo(8,11);path.lineTo(14,4);path.lineTo(6,9);path.closePath();g.fill(path);}
                    case "copy" -> {g.drawRoundRect(6,6,9,10,2,2);g.drawLine(3,2,11,2);g.drawLine(2,3,2,12);}
                    case "settings" -> {g.drawLine(2,5,16,5);g.drawLine(2,13,16,13);g.fillOval(5,2,6,6);g.fillOval(10,10,6,6);}
                    case "api" -> {g.drawPolyline(new int[]{5,2,5},new int[]{5,9,13},3);g.drawPolyline(new int[]{13,16,13},new int[]{5,9,13},3);g.drawLine(10,3,8,15);}
                    case "account" -> {g.drawOval(6,2,6,6);g.drawArc(2,9,14,12,10,160);}
                    case "chat" -> {g.drawRoundRect(2,2,14,11,4,4);g.drawLine(5,13,5,16);g.drawLine(5,16,9,13);}
                    case "status" -> g.fillOval(5,5,8,8);
                }
                g.dispose();
            }
        };
    }
}
