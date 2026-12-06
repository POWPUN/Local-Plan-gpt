package dev.localplan.notebook;

import org.json.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.*;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.prefs.Preferences;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.xml.parsers.DocumentBuilderFactory;

public final class DesktopNotebook {
    static final String TITLE="Local Plan GPT";
    static final String PROJECT_URL="https://github.com/POWPUN/Local-Plan-gpt";
    final JFrame frame=new JFrame(TITLE);
    final Preferences prefs;
    final Account account;
    final Vault keyVault;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Properties strings=new Properties();
    final List<String> diagnostics=new ArrayList<>(),thaiDiagnostics=new ArrayList<>();
    final List<String> ids=new ArrayList<>(), names=new ArrayList<>();
    final Image icon=new ImageIcon(getClass().getResource("/launcher_art.png")).getImage();
    private final List<JButton> actions=new ArrayList<>();
    JPanel content;
    boolean settings,animatePage,lastApiRunning;
    JSpinner portPicker;
    JLabel address;
    Navigation navigation;
    final DesktopPlatform startup=new DesktopPlatform();
    JScrollPane scroll;
    JTextArea prompt,answer;
    JComboBox<String> modelPicker;
    JLabel status,indicator;
    Surfaces theme;
    LocalApi api;
    boolean connected,busy;
    String identity="",email="",plan="",choice="",statusId="check_session",detail="";
    int port=8080;
    TrayIcon tray;
    TrayMenu trayMenu;
    static FileChannel instance;
    static boolean classic;

    public static void main(String[] args) throws Exception {
        classic=Arrays.asList(args).contains("--classic");
        Path store=DesktopPlatform.dataDir();
        Files.createDirectories(store);
        instance=FileChannel.open(store.resolve("desktop.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
        if(instance.tryLock()==null){JOptionPane.showMessageDialog(null,"Local Plan gpt is already open.");return;}
        SwingUtilities.invokeLater(()->new DesktopNotebook(store).open());
    }
    DesktopNotebook(Path store){
        this(store,Preferences.userRoot().node("dev/localplan/notebook/"+DesktopPlatform.NAME.toLowerCase(Locale.ROOT)));
    }
    DesktopNotebook(Path store,Preferences prefs){
        this.prefs=prefs;
        if(prefs.get("closeToTray",null)==null && prefs.getBoolean("background",false))
            prefs.putBoolean("closeToTray",true);
        int savedPort=prefs.getInt("port",8080);
        if(savedPort>=1 && savedPort<=65535) port=savedPort;
        account=new Account(new Vault(store.resolve("desktop-session"+DesktopPlatform.VAULT_SUFFIX),false));
        keyVault=new Vault(store.resolve("local-api-key"+DesktopPlatform.VAULT_SUFFIX),true);
    }
    void open(){
        frame.setIconImage(icon);frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        Rectangle screen=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        frame.setSize(Math.min(screen.width,Math.max(360,classic?495:prefs.getInt("width",1120))),
            Math.min(screen.height,Math.max(450,classic?850:prefs.getInt("height",760))));
        frame.setMinimumSize(new Dimension(360,450));frame.setLocationRelativeTo(null);
        frame.addWindowListener(new WindowAdapter(){
            public void windowClosing(WindowEvent e){closeWindow();}
            public void windowIconified(WindowEvent e){
                pauseBackgroundApi();
                if(prefs.getBoolean("minimizeToTray",false)) hideToTray();
            }
        });
        render();frame.setVisible(true);
        ensureTray(false);
        job("check_session",()->{
            JSONObject saved=account.vault.read();
            if(saved.has("access")){ accountInfo();loadModels(); }
            else on(()->say("sign_in_hint"));
        });
    }
    boolean thai(){return prefs.get("language","th").equals("th");}
    String t(String key){
        return switch(key){
            case "response_copied" -> local("คัดลอกคำตอบแล้ว","Response copied");
            case "model_copied" -> local("คัดลอกรหัสโมเดลแล้ว","Model ID copied");
            case "saving" -> local("กำลังบันทึกการตั้งค่า…","Saving settings…");
            case "saved" -> local("บันทึกการตั้งค่าแล้ว","Settings saved");
            default -> strings.getProperty(key,key);
        };
    }
    void localize(){
        strings.clear();
        try(InputStream in=getClass().getResourceAsStream(thai()?"/thai.xml":"/english.xml")){
            var doc=DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
            var nodes=doc.getElementsByTagName("string");
            for(int i=0;i<nodes.getLength();i++) strings.setProperty(nodes.item(i).getAttributes().getNamedItem("name").getNodeValue(),nodes.item(i).getTextContent());
            readDiagnostics(doc,diagnostics);
            if(thaiDiagnostics.isEmpty())try(InputStream th=getClass().getResourceAsStream("/thai.xml")){
                readDiagnostics(DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(th),thaiDiagnostics);
            }
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    static void readDiagnostics(org.w3c.dom.Document doc,List<String> out){
        out.clear();
        var arrays=doc.getElementsByTagName("string-array");
        for(int i=0;i<arrays.getLength();i++){
            var element=(org.w3c.dom.Element)arrays.item(i);
            if(!element.getAttribute("name").equals("diagnostics"))continue;
            var items=element.getElementsByTagName("item");
            for(int j=0;j<items.getLength();j++)out.add(items.item(j).getTextContent());
        }
    }
    boolean dark(){
        String mode=prefs.get("mode","dark");
        if(!mode.equals("system")) return mode.equals("dark");
        return systemDark;
    }
    static final boolean systemDark=DesktopPlatform.detectDark();
    static void on(Runnable r){SwingUtilities.invokeLater(r);}
    JLabel label(String text,int size,boolean bold){
        JLabel l=new JLabel();l.putClientProperty("html.disable",true);l.setText(text);
        l.setFont(Surfaces.font(size,bold));l.setForeground(theme.ink);return l;
    }
    static JPanel clear(LayoutManager layout){JPanel p=new JPanel(layout);p.setOpaque(false);return p;}
    static GridBagConstraints row(int y,double weight){
        GridBagConstraints c=new GridBagConstraints();c.gridx=0;c.gridy=y;c.weightx=1;c.weighty=weight;
        c.fill=weight>0?GridBagConstraints.BOTH:GridBagConstraints.HORIZONTAL;
        c.anchor=GridBagConstraints.NORTHWEST;c.insets=new Insets(y==0?0:8,0,0,0);return c;
    }
    JPanel card(String title){
        JPanel p=theme.card();p.setLayout(new GridBagLayout());p.setBorder(new EmptyBorder(11,16,13,16));
        JLabel heading=label(title,18,true);
        p.add(heading,row(0,0));return p;
    }
    String local(String th,String en){return thai()?th:en;}
    JButton button(String title,boolean accent,boolean enabled,Runnable action){
        JButton b=theme.button(title,accent,action);b.setEnabled(enabled&&!busy);actions.add(b);return b;
    }
    JTextArea area(String value,boolean edit){
        JTextArea area=new JTextArea(value,edit?2:3,12){
            @Override protected void paintComponent(Graphics g){
                super.paintComponent(g);
                if(getText().isEmpty() && (!edit || !isFocusOwner())){
                    g.setColor(theme.muted);g.setFont(getFont());
                    String hint=edit?t("enter")+"…":busy&&statusId.equals("receiving")?t("receiving"):local("รอส่งคำถาม","Waiting for a question");
                    g.drawString(hint,9,6+g.getFontMetrics().getAscent());
                }
            }
        };
        area.setFont(Surfaces.font(14,false));area.setLineWrap(true);area.setWrapStyleWord(true);area.setEditable(edit);
        area.setForeground(theme.ink);area.setCaretColor(theme.primary);area.setBackground(theme.field);
        area.setBorder(new EmptyBorder(6,9,6,9));area.getAccessibleContext().setAccessibleName(edit?t("enter"):local("คำตอบ","Response"));
        area.setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS,
            KeyboardFocusManager.getCurrentKeyboardFocusManager().getDefaultFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS));
        area.setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS,
            KeyboardFocusManager.getCurrentKeyboardFocusManager().getDefaultFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS));
        return area;
    }
    void bind(JComponent c,int scope,String keys,Runnable action){
        c.getInputMap(scope).put(KeyStroke.getKeyStroke(keys),keys);
        c.getActionMap().put(keys,new AbstractAction(){public void actionPerformed(ActionEvent e){action.run();}});
    }
    /** Reflows the existing controls when snapped, including while an answer is streaming. */
    final class Workspace extends JPanel implements Scrollable {
        final JComponent heading;
        final JPanel[] cards;
        boolean wide;
        final Motion entrance;
        Workspace(JComponent heading,JPanel... cards){
            super(null);
            this.heading=heading;
            this.cards=cards;
            entrance=new Motion(this,theme.motion,animatePage && theme.motion?1:0);
            setOpaque(false);
            add(heading);
            for(JPanel card:cards) add(card);
        }
        @Override protected void paintChildren(Graphics graphics){
            Graphics2D g=(Graphics2D)graphics.create();
            float progress=entrance.value();
            if(progress>0){
                g.translate(0,Math.round(7*progress));
                g.setComposite(AlphaComposite.SrcOver.derive(1f-.34f*progress));
            }
            super.paintChildren(g);g.dispose();
        }
        private int arrange(int width,boolean apply){
            int margin=width<480?8:16;
            int body=Math.max(1,Math.min(940,width-2*margin));
            int left=(width-body)/2;
            int top=12;
            int height=heading.getPreferredSize().height;
            if(apply) heading.setBounds(left,top,body,height);
            int gap=10;
            top+=height+gap;
            boolean two=!classic && body>=644;
            if(apply) wide=two;
            int columns=two?2:1;
            int firstWidth=two?(body-gap)/2:body;
            for(int i=0;i<cards.length;i+=columns){
                height=cards[i].getPreferredSize().height;
                if(two && i+1<cards.length) height=Math.max(height,cards[i+1].getPreferredSize().height);
                if(apply){
                    cards[i].setBounds(left,top,firstWidth,height);
                    if(two && i+1<cards.length)
                        cards[i+1].setBounds(left+firstWidth+gap,top,body-firstWidth-gap,height);
                }
                top+=height+gap;
            }
            return top+2;
        }
        public void doLayout(){arrange(getWidth(),true);}
        public Dimension getPreferredSize(){
            int width=getParent() instanceof JViewport v?v.getExtentSize().width:getWidth();
            return new Dimension(1,arrange(width,false));
        }
        public Dimension getPreferredScrollableViewportSize(){return getPreferredSize();}
        public boolean getScrollableTracksViewportWidth(){return true;}
        public boolean getScrollableTracksViewportHeight(){return getParent() instanceof JViewport v && v.getHeight()>=getPreferredSize().height;}
        public int getScrollableUnitIncrement(Rectangle r,int o,int d){return 24;}
        public int getScrollableBlockIncrement(Rectangle r,int o,int d){return Math.max(24,r.height-24);}
    }

    final class Navigation extends JPanel {
        final JButton run,preferences,github;
        Navigation(){
            super(new BorderLayout());
            setBackground(theme.rail);
            setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0,0,0,1,theme.border),new EmptyBorder(15,6,10,6)));
            run=navButton("Run","run",!settings,()->navigate(false));
            preferences=navButton(local("การตั้งค่า","Settings"),"settings",settings,()->navigate(true));
            github=navButton("GitHub","external",false,()->browse(PROJECT_URL));
            JPanel top=clear(new GridLayout(0,1,0,5));
            top.add(run);top.add(preferences);add(top,BorderLayout.NORTH);
            add(github,BorderLayout.SOUTH);
        }
        JButton navButton(String text,String glyph,boolean selected,Runnable action){
            JButton b=theme.button(text,false,action);
            b.setIcon(Surfaces.glyph(glyph,selected?theme.primary:theme.ink));
            b.putClientProperty("caption",text);
            b.setToolTipText(text);b.getAccessibleContext().setAccessibleName(text);
            b.setBackground(selected?theme.wave:theme.rail);
            b.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0,3,0,0,selected?theme.primary:theme.rail),new EmptyBorder(8,7,8,7)));
            b.setIconTextGap(9);
            return b;
        }
        boolean compact(){return frame.getWidth()<760;}
        public Dimension getPreferredSize(){return new Dimension(compact()?48:148,100);}
        public void doLayout(){
            for(JButton b:List.of(run,preferences,github)){
                String caption=compact()?"":(String)b.getClientProperty("caption");
                if(!caption.equals(b.getText()))b.setText(caption);
                b.setHorizontalAlignment(compact()?SwingConstants.CENTER:SwingConstants.LEFT);
            }
            super.doLayout();
        }
    }
    void navigate(boolean toSettings){
        if(settings==toSettings)return;
        settings=toSettings;animatePage=true;
        render(0);
        (settings?navigation.preferences:navigation.run).requestFocusInWindow();
    }
    void browse(String target){
        try{DesktopPlatform.browse(java.net.URI.create(target));}
        catch(IOException|UnsupportedOperationException|SecurityException e){say("usage_browser_error");}
    }
    void render(){
        render(scroll==null?0:scroll.getVerticalScrollBar().getValue());
    }
    void render(int y){
        String draft=prompt==null?"":prompt.getText(),result=answer==null?"":answer.getText();
        boolean editing=prompt!=null&&prompt.isFocusOwner();
        int caret=prompt==null?0:prompt.getCaretPosition();
        localize();theme=new Surfaces(dark(),prefs.getBoolean("motion",Motion.systemDefault()));actions.clear();
        JPanel canvas=new JPanel(new BorderLayout());
        canvas.setBackground(theme.page);
        navigation=new Navigation();canvas.add(navigation,BorderLayout.WEST);
        Workspace runPage=new Workspace(banner(),connectionCard(),questionCard(draft,result),accountCard(),modelsCard());
        content=settings?new Workspace(label(local("การตั้งค่า","Settings"),22,true),appearanceCard(),behaviorCard()):runPage;
        scroll=new JScrollPane(content,JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);scroll.getViewport().setBackground(theme.page);canvas.add(scroll);
        JPanel footer=new JPanel(new BorderLayout(7,0));footer.setBackground(theme.rail);
        footer.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1,0,0,0,theme.border),new EmptyBorder(3,10,4,10)));
        indicator=label("",12,false);indicator.setIcon(Surfaces.glyph("status",busy?theme.muted:theme.primary));
        status=label(detail.isEmpty()?t(statusId):detail,12,false);status.setToolTipText(status.getText());
        footer.add(indicator,BorderLayout.WEST);footer.add(status);canvas.add(footer,BorderLayout.SOUTH);
        frame.setContentPane(canvas);
        if(busy)showWaitCursor(canvas);
        frame.revalidate();frame.repaint();
        if(animatePage){
            ((Workspace)content).entrance.to(0,200);
            animatePage=false;
        }
        if(!settings && (api!=null)!=lastApiRunning){
            JLabel badge=(JLabel)runPage.heading.getClientProperty("statusBadge");
            badge.putClientProperty("transition",new Motion(badge,theme.motion,0));
            ((Motion)badge.getClientProperty("transition")).to(1,380);
        }
        lastApiRunning=api!=null;
        syncTray();
        bind(frame.getRootPane(),JComponent.WHEN_IN_FOCUSED_WINDOW,"ctrl ENTER",()->{if(!settings&&!busy&&!choice.isEmpty())ask();});
        bind(frame.getRootPane(),JComponent.WHEN_IN_FOCUSED_WINDOW,"ctrl L",()->{if(!settings)prompt.requestFocusInWindow();});
        prompt.setCaretPosition(Math.min(caret,draft.length()));if(editing&&!settings)prompt.requestFocusInWindow();
        if(y>0){JScrollPane current=scroll;on(()->current.getVerticalScrollBar().setValue(y));}
    }
    JLabel stateLabel(boolean active,String yes,String no){
        JLabel state=label(active?yes:no,14,true);
        state.setIcon(Surfaces.glyph("status",active?theme.live:theme.muted));
        state.setForeground(active?theme.live:theme.muted);
        return state;
    }
    JLabel apiState(){return stateLabel(api!=null,local("กำลังทำงาน","Running"),local("หยุดอยู่","Stopped"));}
    JPanel banner(){
        JPanel banner=theme.header();
        banner.setLayout(new FlowLayout(FlowLayout.LEFT,12,6));
        JLabel title=label("Local API",22,true);
        banner.add(title);
        JLabel badge=new JLabel(api==null?local("หยุดอยู่","Stopped"):local("กำลังทำงาน","Running")){
            @Override protected void paintComponent(Graphics graphics){
                Graphics2D g=(Graphics2D)graphics.create();
                Motion m=(Motion)getClientProperty("transition");
                if(m!=null)g.setComposite(AlphaComposite.SrcOver.derive(.4f+.6f*m.value()));
                super.paintComponent(g);g.dispose();
            }
        };
        badge.setForeground(api==null?theme.muted:theme.live);badge.setFont(Surfaces.font(14,true));
        badge.setIcon(Surfaces.glyph("status",api!=null?theme.live:theme.muted));
        banner.add(badge);banner.putClientProperty("statusBadge",badge);return banner;
    }
    JPanel fieldRow(String caption,JComponent control){
        JLabel title=label(caption,14,false);title.setLabelFor(control);
        JPanel line=clear(new BorderLayout(6,0));
        title.setPreferredSize(new Dimension(74,title.getPreferredSize().height));
        line.add(title,BorderLayout.WEST);line.add(control);return line;
    }
    JPanel trailing(Component... controls){
        JPanel line=clear(new FlowLayout(FlowLayout.RIGHT,4,0));
        for(Component control:controls)line.add(control);
        return line;
    }
    JPanel readout(JLabel value,JButton copy){
        JPanel panel=new JPanel(new BorderLayout(4,0));panel.setBackground(theme.field);
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(theme.border),new EmptyBorder(2,7,2,3)));
        panel.add(value);if(copy!=null)panel.add(copy,BorderLayout.EAST);return panel;
    }
    JButton copyButton(String caption,boolean enabled,Runnable action){
        JButton b=button("",false,enabled,action);
        b.setIcon(Surfaces.glyph("copy",theme.ink));b.setMargin(new Insets(2,4,2,4));
        b.setToolTipText(caption);b.getAccessibleContext().setAccessibleName(caption);return b;
    }
    String base(){return "http://127.0.0.1:"+port+"/v1";}
    JPanel connectionCard(){
        JPanel p=card(local("การเชื่อมต่อ","Connection"));
        p.add(fieldRow(local("สถานะ","Status"),apiState()),row(1,0));
        p.add(fieldRow(local("โฮสต์","Host"),readout(label("127.0.0.1",14,false),null)),row(2,0));
        portPicker=new JSpinner(new SpinnerNumberModel(port,1,65535,1));
        portPicker.setEditor(new JSpinner.NumberEditor(portPicker,"0"));
        ((JSpinner.NumberEditor)portPicker.getEditor()).getTextField().setHorizontalAlignment(JTextField.LEFT);
        portPicker.setEnabled(api==null&&!busy);
        portPicker.addChangeListener(e->{
            port=(Integer)portPicker.getValue();
            address.setText(base());address.setToolTipText(base());prefs.putInt("port",port);
        });
        p.add(fieldRow(local("พอร์ต","Port"),portPicker),row(3,0));
        address=label(base(),13,false);address.setToolTipText(base());
        p.add(fieldRow("Base URL",readout(address,copyButton(t("copy_url"),true,()->copy(base(),"url_copied")))),row(4,0));
        JLabel masked=label(api==null?"—":"••••••••••••••••••••••••",14,false);
        p.add(label("API key",14,true),row(5,0));
        p.add(readout(masked,copyButton(t("copy_key"),api!=null,()->copy(api.key,"key_copied"))),row(6,0));
        JButton toggle=button(api==null?t("start_api"):local("หยุด Local API","Stop Local API"),api==null&&connected,connected||api!=null,this::toggleApi);
        toggle.setIcon(Surfaces.glyph(api==null?"run":"stop",api==null&&connected?theme.onPrimary:theme.primary));
        if(!connected)toggle.setToolTipText(t("sign_in_hint"));
        JPanel controls=clear(new FlowLayout(FlowLayout.LEFT,3,0));controls.add(toggle);
        if(api!=null){
            LocalApi running=api;
            JButton reset=button("",false,true,()->{
                if(JOptionPane.showConfirmDialog(frame,t("confirm_reset"),t("reset_key"),JOptionPane.OK_CANCEL_OPTION)==JOptionPane.OK_OPTION)
                    job("resetting",()->{running.rotateKey();on(()->say("reset_done"));});
            });
            reset.setIcon(Surfaces.glyph("refresh",theme.muted));
            reset.setToolTipText(t("reset_key"));reset.getAccessibleContext().setAccessibleName(t("reset_key"));controls.add(reset);
        }
        p.add(controls,row(7,0));bottomSpace(p,8);return p;
    }
    void bottomSpace(JPanel p,int y){p.add(Box.createVerticalGlue(),row(y,1));}
    JPanel accountCard(){
        JPanel p=card(local("บัญชี ChatGPT","ChatGPT account"));
        p.add(fieldRow(local("สถานะบัญชี","Status"),stateLabel(connected,local("เชื่อมต่อแล้ว","Connected"),local("ยังไม่ได้เข้าสู่ระบบ","Signed out"))),row(1,0));
        String unknown=connected?local("ไม่มีข้อมูล","Unavailable"):"—";
        String profile=email.isBlank()?identity:email;
        int at=profile.lastIndexOf('@');
        String display=at>0?"••••"+profile.substring(at):profile;
        p.add(fieldRow(at>0?local("อีเมล","Email"):local("บัญชี","Account"),label(display.isBlank()?unknown:display,14,false)),row(2,0));
        JButton credits=theme.button(local("ดูเครดิต","View credits"),false,()->browse(Remote.PLAN_USAGE_URL));
        credits.setIcon(Surfaces.glyph("external",theme.primary));
        credits.setHorizontalTextPosition(SwingConstants.LEFT);
        credits.setToolTipText(local("เปิดหน้ายอดเครดิตของ ChatGPT ในเบราว์เซอร์","Open your ChatGPT credit balance in the browser"));
        p.add(fieldRow(local("เครดิต","Credits"),credits),row(3,0));
        JButton auth=button(t(connected?"sign_out":"sign_in"),!connected,api==null,this::changeAccount);
        if(api!=null)auth.setToolTipText(local("หยุด Local API ก่อนออกจากระบบ","Stop Local API before signing out"));
        p.add(trailing(auth),row(4,0));bottomSpace(p,5);return p;
    }
    void changeAccount(){
        if(!connected){job("waiting",()->{account.login(()->{});accountInfo();loadModels();});return;}
        job("signing_out",()->{try{account.logout();}finally{on(()->{
            connected=false;identity=email=plan="";ids.clear();names.clear();choice="";
            prompt.setText("");answer.setText("");say("signed_out");
        });}});
    }
    JPanel questionCard(String draft,String result){
        JPanel p=card(local("ทดสอบโมเดล","Test a model"));
        modelPicker=new JComboBox<>((names.isEmpty()?List.of(t("choose_model")):names).toArray(String[]::new));
        modelPicker.setEnabled(!ids.isEmpty()&&!busy);
        modelPicker.setPrototypeDisplayValue("Model selection");
        modelPicker.setRenderer(new DefaultListCellRenderer(){
            public Component getListCellRendererComponent(JList<?> list,Object value,int index,boolean selected,boolean focus){
                String caption=String.valueOf(value);
                if(index>=0 && index<ids.size() && !ids.get(index).equals(caption))caption+="  ·  "+ids.get(index);
                super.getListCellRendererComponent(list,caption,index,selected,focus);
                putClientProperty("html.disable",true);
                return this;
            }
        });
        if(ids.contains(choice))modelPicker.setSelectedIndex(ids.indexOf(choice));
        modelPicker.setToolTipText(choice);
        modelPicker.addActionListener(e->{int i=modelPicker.getSelectedIndex();if(!busy&&i>=0&&i<ids.size()){
            choice=ids.get(i);modelPicker.setToolTipText(choice);
        }});
        p.add(fieldRow(local("โมเดล","Model"),modelPicker),row(1,0));
        prompt=area(draft,true);answer=area(result,false);
        JLabel question=label(local("คำถาม","Question"),14,true);question.setLabelFor(prompt);
        p.add(question,row(2,0));p.add(new JScrollPane(prompt),row(3,0));
        JButton send=button(t("ask"),true,!choice.isEmpty()&&!draft.isBlank(),this::ask);
        send.setIcon(Surfaces.glyph("send",theme.onPrimary));send.setToolTipText("Ctrl + Enter");
        prompt.getDocument().addDocumentListener(new javax.swing.event.DocumentListener(){
            void update(){send.setEnabled(!busy&&!choice.isEmpty()&&!prompt.getText().isBlank());}
            public void insertUpdate(javax.swing.event.DocumentEvent e){update();}
            public void removeUpdate(javax.swing.event.DocumentEvent e){update();}
            public void changedUpdate(javax.swing.event.DocumentEvent e){update();}
        });
        p.add(trailing(send),row(4,0));
        JPanel heading=clear(new BorderLayout());heading.add(label(local("คำตอบ","Response"),14,true),BorderLayout.WEST);
        if(!result.isEmpty())heading.add(copyButton(local("คัดลอกคำตอบ","Copy response"),true,()->copy(answer.getText(),"response_copied")),BorderLayout.EAST);
        p.add(heading,row(5,0));p.add(new JScrollPane(answer),row(6,1));return p;
    }
    JPanel modelsCard(){
        JPanel p=card(t("models"));
        JButton refresh=button(t("load_models"),false,connected,()->job("loading_models",this::loadModels));
        refresh.setIcon(Surfaces.glyph("refresh",theme.primary));refresh.setIconTextGap(8);
        p.add(trailing(refresh),row(1,0));
        if(ids.isEmpty())p.add(label(connected?t("no_models"):local("เข้าสู่ระบบเพื่อดูรายชื่อโมเดล","Sign in to view available models"),13,false),row(2,0));
        else{
            JPanel list=clear(new GridLayout(0,1,0,3));
            for(String id:ids){
                JLabel value=label(id,14,false);value.setFont(new Font("Consolas",Font.PLAIN,13));value.setToolTipText(id);
                list.add(readout(value,copyButton(local("คัดลอก","Copy")+" "+id,true,()->{
                    copy(id,"model_copied");
                })));
            }
            JScrollPane catalog=new JScrollPane(list,JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            catalog.getVerticalScrollBar().setUnitIncrement(26);catalog.setBorder(null);
            catalog.getViewport().setBackground(theme.panel);
            catalog.setPreferredSize(new Dimension(40,Math.min(108,list.getPreferredSize().height)));
            p.add(catalog,row(2,0));
        }
        bottomSpace(p,3);return p;
    }
    JPanel appearanceCard(){
        JPanel p=card(local("หน้าตา","Appearance"));
        p.add(preference(t("language"),"language",new String[]{"ไทย","English"},new String[]{"th","en"},"th"),row(1,0));
        p.add(preference(local("ธีม","Theme"),"mode",new String[]{local("ตามระบบ","System"),local("สว่าง","Light"),local("มืด","Dark")},new String[]{"system","light","dark"},"dark"),row(2,0));
        p.add(settingToggle(local("แอนิเมชัน","Animations"),theme.motion,true,b->{prefs.putBoolean("motion",b);render();}),row(3,0));
        bottomSpace(p,4);return p;
    }
    JPanel preference(String caption,String key,String[] labels,String[] values,String fallback){
        JComboBox<String> picker=new JComboBox<>(labels);
        picker.setSelectedIndex(Arrays.asList(values).indexOf(prefs.get(key,fallback)));
        picker.addActionListener(e->{prefs.put(key,values[picker.getSelectedIndex()]);render();});
        return fieldRow(caption,picker);
    }
    JPanel behaviorCard(){
        JPanel p=card(local("ลักษณะการทำงาน","Behavior"));
        p.add(settingToggle(local("ทำงานเบื้องหลัง","Keep API running in background"),prefs.getBoolean("background",false),true,b->prefs.putBoolean("background",b)),row(1,0));
        p.add(settingToggle(local("เปิดเมื่อเริ่ม "+DesktopPlatform.NAME,"Start with "+DesktopPlatform.NAME),startup.enabled(),startup.available()&&!busy,
            b->job("saving",()->{startup.setEnabled(b);on(()->say("saved"));})),row(2,0));
        p.add(settingToggle(local("ย่อหน้าต่างไปที่ถาดระบบ","Minimize to system tray"),prefs.getBoolean("minimizeToTray",false),SystemTray.isSupported(),
            b->prefs.putBoolean("minimizeToTray",b)),row(3,0));
        p.add(settingToggle(local("ปิดหน้าต่างไปที่ถาดระบบ","Close to system tray"),closeToTray(),SystemTray.isSupported(),
            b->prefs.putBoolean("closeToTray",b)),row(4,0));
        bottomSpace(p,5);return p;
    }
    JPanel settingToggle(String caption,boolean value,boolean enabled,java.util.function.Consumer<Boolean> changed){
        JPanel line=clear(new BorderLayout(6,0));
        JCheckBox toggle=new JCheckBox();toggle.setOpaque(false);toggle.setSelected(value);toggle.setEnabled(enabled);
        Motion slide=new Motion(toggle,theme.motion,value?1:0);
        toggle.setIcon(theme.switchIcon(slide));toggle.setSelectedIcon(toggle.getIcon());
        toggle.addItemListener(e->slide.to(toggle.isSelected()?1:0,150));
        toggle.getAccessibleContext().setAccessibleName(caption);toggle.addActionListener(e->changed.accept(toggle.isSelected()));
        JLabel title=label(caption,14,false);title.setLabelFor(toggle);
        title.addMouseListener(new MouseAdapter(){public void mouseClicked(MouseEvent e){if(toggle.isEnabled())toggle.doClick();}});
        line.add(title);line.add(toggle,BorderLayout.EAST);return line;
    }
    void copy(String value,String msg){Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(value),null);say(msg);}
interface Job {void run() throws Exception;}
    // Editors and buttons have their own cursors. Cover them without intercepting mouse input.
    private static void showWaitCursor(Component component){
        component.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        if(component instanceof Container parent){
            for(Component child:parent.getComponents())showWaitCursor(child);
        }
    }
    void job(String msg,Job work){
        if(busy)return;busy=true;say(msg);indicator.setIcon(Surfaces.glyph("status",theme.muted));actions.forEach(b->b.setEnabled(false));modelPicker.setEnabled(false);portPicker.setEnabled(false);
        syncTray();
        frame.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        showWaitCursor(frame.getContentPane());
        worker.submit(()->{try{work.run();}catch(Exception e){on(()->{
            detail=e instanceof IOException && e.getMessage()!=null?e.getMessage():t("failed")+e.getClass().getSimpleName()+")";
            for(int i=0;i<Math.min(diagnostics.size(),thaiDiagnostics.size());i++)detail=detail.replace(thaiDiagnostics.get(i),diagnostics.get(i));
            status.setText(detail);
            status.setToolTipText(detail);
        });}finally{on(()->{
            busy=false;
            frame.setCursor(Cursor.getDefaultCursor());
            render();
        });}});
    }
    void accountInfo() throws Exception {
        String name=account.displayName();
        JSONObject saved=account.vault.read();
        on(()->{connected=true;identity=name;email=saved.optString("email");plan=saved.optString("plan");});
    }
    void say(String key){detail="";statusId=key;status.setText(t(key));status.setToolTipText(status.getText());}
    void loadModels() throws Exception{
        JSONArray models=Remote.json(Remote.API+"/models",account.token(),null).getJSONArray("models");
        List<String> values=new ArrayList<>(),labels=new ArrayList<>();
        for(int i=0;i<models.length();i++){
            JSONObject m=models.getJSONObject(i);if(!"list".equals(m.optString("visibility")))continue;
            values.add(m.getString("slug"));labels.add(m.optString("display_name",m.getString("slug")));
        }
        on(()->{ids.clear();ids.addAll(values);names.clear();names.addAll(labels);
            if(!ids.contains(choice))choice=ids.isEmpty()?"":ids.get(0);say(ids.isEmpty()?"no_models":"ready");});
    }
    void toggleApi(){
        if(api!=null){api.close();api=null;say("stopped");render();return;}
        try{portPicker.commitEdit();}catch(java.text.ParseException e){
            JOptionPane.showMessageDialog(frame,local("ใส่พอร์ตระหว่าง 1 ถึง 65535","Enter a port between 1 and 65535"));return;
        }
        int requestedPort=port;
        job("starting",()->{
            LocalApi opened;
            try{opened=new LocalApi(account,keyVault,requestedPort);}
            catch(java.net.BindException conflict){
                int[] next={0};
                SwingUtilities.invokeAndWait(()->{if(inBackground())restore();String value=JOptionPane.showInputDialog(frame,
                    thai()?"พอร์ตนี้มีโปรแกรมใช้อยู่ เลือกพอร์ตอื่น":"Port already in use. Choose another port:",String.valueOf(port+1));
                    if(value!=null)try{next[0]=Integer.parseInt(value);}catch(NumberFormatException ignored){}});
                if(next[0]<1||next[0]>65535){on(()->say("stopped"));return;}
                opened=new LocalApi(account,keyVault,next[0]);on(()->{port=next[0];prefs.putInt("port",port);});
            }
            LocalApi running=opened;on(()->{
                api=running;say("api_ready");
                if(inBackground())pauseBackgroundApi();
            });
        });
    }
    void ask(){
        String question=prompt.getText().trim(),model=choice;if(question.isEmpty()){say("empty");return;}
        answer.setText("");job("receiving",()->{
            Remote.ask(account.token(),model,question,delta->on(()->answer.append(delta)));on(()->say("done"));
        });
    }
        boolean closeToTray(){return prefs.getBoolean("closeToTray",false);}
    void pauseBackgroundApi(){
        if(api!=null && !prefs.getBoolean("background",false)){
            api.close();api=null;say("stopped");render();
        }
    }
    void closeWindow(){
        if(frame.getExtendedState()==Frame.NORMAL){
            prefs.putInt("width",frame.getWidth());prefs.putInt("height",frame.getHeight());
        }
        if(closeToTray() && SystemTray.isSupported()){
            if(hideToTray())pauseBackgroundApi();
        }else exit();
    }
    boolean hideToTray(){
        if(!ensureTray(true))return false;
        frame.setVisible(false);
        return true;
    }
    boolean inBackground(){
        return !frame.isVisible() || (frame.getExtendedState()&Frame.ICONIFIED)!=0;
    }
    boolean ensureTray(boolean reportFailure){
        if(tray!=null)return true;
        if(!SystemTray.isSupported())return false;
        try{
            TrayIcon entry=new TrayIcon(icon,TITLE);
            entry.setImageAutoSize(true);entry.addActionListener(e->restore());
            entry.addMouseListener(new MouseAdapter(){
                public void mouseReleased(MouseEvent event){
                    if(event.getButton()!=MouseEvent.BUTTON3 || trayMenu==null)return;
                    PointerInfo pointer=MouseInfo.getPointerInfo();
                    if(pointer!=null)trayMenu.show(pointer.getLocation(),pointer.getDevice().getDefaultConfiguration());
                }
            });
            SystemTray.getSystemTray().add(entry);tray=entry;
            trayMenu=new TrayMenu(this);syncTray();
            return true;
        }catch(AWTException|SecurityException e){
            if(reportFailure){restore();JOptionPane.showMessageDialog(frame,e.getMessage());}
            return false;
        }
    }
    void syncTray(){
        if(tray==null)return;
        trayMenu.refresh();
        tray.setToolTip(TITLE+" · Local API "+(api==null?local("หยุดอยู่","stopped"):local("กำลังทำงาน","running")));
    }
    void restore(){
        if(trayMenu!=null)trayMenu.dismiss();
        frame.setExtendedState(frame.getExtendedState() & ~Frame.ICONIFIED);
        frame.setVisible(true);frame.toFront();frame.requestFocus();
    }
    void exit(){account.cancel();if(api!=null)api.close();if(tray!=null)SystemTray.getSystemTray().remove(tray);if(trayMenu!=null)trayMenu.window.dispose();worker.shutdownNow();frame.dispose();System.exit(0);}
}

