package dev.localplan.notebook;

import java.awt.*;
import java.awt.event.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** A focusable tray menu. Swing uses the same Unicode font pipeline as the main window. */
final class TrayMenu {
    private final DesktopNotebook ui;
    final JDialog window=new JDialog((Frame)null);
    private final JPanel rows=new JPanel();
    final JButton run,api,copyUrl,copyKey,credits,settings,quit;

    TrayMenu(DesktopNotebook ui){
        this.ui=ui;
        window.setUndecorated(true);window.setType(Window.Type.UTILITY);window.setAlwaysOnTop(true);
        rows.setLayout(new BoxLayout(rows,BoxLayout.Y_AXIS));window.setContentPane(rows);
        run=item(()->openPage(false));
        api=item(this::toggleApi);
        copyUrl=item(()->ui.copy(ui.base(),"url_copied"));
        copyKey=item(()->{if(ui.api!=null)ui.copy(ui.api.key,"key_copied");});
        separator();
        credits=item(()->ui.browse(Remote.PLAN_USAGE_URL));
        settings=item(()->openPage(true));
        separator();
        quit=item(ui::exit);
        window.addWindowFocusListener(new WindowAdapter(){
            public void windowLostFocus(WindowEvent e){dismiss();}
        });
        ui.bind(window.getRootPane(),JComponent.WHEN_IN_FOCUSED_WINDOW,"ESCAPE",this::dismiss);
        refresh();
    }

    private JButton item(Runnable action){
        JButton button=new JButton();
        button.setFont(Surfaces.font(15,false));
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE,36));
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setMargin(new Insets(4,12,4,12));
        button.putClientProperty("JButton.buttonType","borderless");
        button.addActionListener(e->{dismiss();action.run();});
        ui.bind(button,JComponent.WHEN_FOCUSED,"ENTER",button::doClick);
        ui.bind(button,JComponent.WHEN_FOCUSED,"DOWN",button::transferFocus);
        ui.bind(button,JComponent.WHEN_FOCUSED,"UP",button::transferFocusBackward);
        rows.add(button);
        return button;
    }

    private void separator(){
        JSeparator divider=new JSeparator();
        divider.setMaximumSize(new Dimension(Integer.MAX_VALUE,1));
        divider.setAlignmentX(Component.LEFT_ALIGNMENT);
        rows.add(divider);
    }

    void show(Point at,GraphicsConfiguration screen){
        refresh();
        rows.setBackground(ui.theme.panel);
        rows.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(ui.theme.border),new EmptyBorder(4,4,4,4)));
        window.pack();
        Rectangle bounds=screen.getBounds();
        Insets edge=Toolkit.getDefaultToolkit().getScreenInsets(screen);
        int right=bounds.x+bounds.width-edge.right;
        int bottom=bounds.y+bounds.height-edge.bottom;
        int y=at.y+window.getHeight()>bottom?at.y-window.getHeight():at.y;
        window.setLocation(Math.max(bounds.x+edge.left,Math.min(at.x,right-window.getWidth())),
            Math.max(bounds.y+edge.top,Math.min(y,bottom-window.getHeight())));
        window.setVisible(true);window.toFront();window.requestFocus();run.requestFocusInWindow();
    }

    void dismiss(){window.setVisible(false);}

    private void openPage(boolean settings){
        ui.restore();
        ui.navigate(settings);
    }

    private void toggleApi(){
        if(ui.busy)return;
        if(ui.api==null && !ui.connected){
            openPage(false);
            ui.changeAccount();
            return;
        }
        if(ui.api==null && ui.inBackground() && !ui.prefs.getBoolean("background",false))
            openPage(false);
        ui.toggleApi();
    }

    void refresh(){
        run.setText(ui.local("เปิดหน้า Run","Open Run"));
        api.setText(ui.api!=null?ui.t("stop_api"):ui.connected?ui.t("start_api"):ui.t("sign_in"));
        api.setEnabled(!ui.busy);
        copyUrl.setText(ui.t("copy_url"));
        copyKey.setText(ui.t("copy_key"));
        copyKey.setEnabled(ui.api!=null && !ui.busy);
        credits.setText(ui.local("ดูเครดิต","View credits"));
        settings.setText(ui.local("การตั้งค่า","Settings"));
        quit.setText(ui.t("close_app"));
    }
}
