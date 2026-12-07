package com.exbaud.ultrachat;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import java.util.Vector;

public class ChatCanvas extends Canvas implements Runnable {
    public static final int MODE_SPLASH = 0;
    public static final int MODE_CHAT = 1;
    public static final int MODE_READER = 2;
    public static final int MODE_ABOUT = 3;

    public static final int STATUS_ONLINE = 0;
    public static final int STATUS_THINKING = 1;
    public static final int STATUS_ERROR = 2;

    private static final String[] THINK_DOTS = { ".", "..", "..." };
    private static final int SPLASH_DURATION_MS = 2000;

    private final UltraChatMIDlet midlet;
    private final Store store;

    private int mode;
    private int status;
    private boolean canRetry;

    private Vector messages;
    private int[] msgY;
    private int selectedIdx;

    private Image offscreen;
    private Font bodyFont;
    private Font boldFont;
    private Font smallFont;

    private int width;
    private int height;
    private int topBarH;
    private int bottomBarH;
    private int chatY;
    private int chatH;
    private int padX;
    private int padY;
    private int lineH;
    private int bubbleGap;
    private int bubbleMaxW;

    private int scrollY;
    private int targetScrollY;
    private int totalContentH;
    private int maxScrollY;

    // Retry button bounds for pointer hit-testing
    private int retryBtnX;
    private int retryBtnY;
    private int retryBtnW;
    private int retryBtnH;

    // Splash & Animation state
    private long splashStartMs;
    private int splashPercent;
    private int dotPhase;
    private long lastDotMs;
    private Message typingMsg;
    private long lastTypeMs;
    private boolean running;
    private final Object animLock = new Object();

    // Reader / About pre-wrapped lines
    private int readerMsgIdx;
    private String readerHeader;
    private String[] readerLines;
    private int readerScrollY;
    private int readerMaxScroll;

    private String[] aboutLines;
    private int aboutScrollY;
    private int aboutMaxScroll;

    private String[] emptyHintLines;
    private String statusText;
    private String leftKeyText;
    private String rightKeyText;
    private String retryBtnText;

    // Touch state
    private int pointerDownX;
    private int pointerDownY;
    private int lastPointerY;
    private boolean pointerDragging;

    public ChatCanvas(UltraChatMIDlet midlet, Store store) {
        this.midlet = midlet;
        this.store = store;
        this.mode = MODE_SPLASH;
        this.status = STATUS_ONLINE;
        this.canRetry = false;
        this.messages = new Vector();
        this.msgY = new int[Store.MAX_MSGS];
        this.selectedIdx = -1;
        this.readerLines = new String[0];
        this.aboutLines = new String[0];
        this.emptyHintLines = new String[0];

        setFullScreenMode(true);
        this.splashStartMs = System.currentTimeMillis();
        this.splashPercent = 0;

        applySettings();
        this.running = true;
        Thread animThread = new Thread(this);
        animThread.start();
    }

    public void stopThread() {
        this.running = false;
        synchronized (this.animLock) {
            this.animLock.notifyAll();
        }
    }

    public void applySettings() {
        int size = (this.store.fontSize == Store.FONT_MEDIUM) ? Font.SIZE_MEDIUM : Font.SIZE_SMALL;
        this.bodyFont = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, size);
        this.boldFont = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_BOLD, size);
        this.smallFont = Font.getFont(Font.FACE_PROPORTIONAL, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        updateLabels();
        recomputeLayout();
        if (this.mode == MODE_READER) {
            prepareReaderLines();
        } else if (this.mode == MODE_ABOUT) {
            prepareAboutLines();
        }
        repaint();
    }

    private void updateLabels() {
        boolean en = this.store.isEnglish();
        boolean noAcc = this.store.noAccents;
        if (this.status == STATUS_THINKING) {
            this.statusText = en ? "Thinking..." : (noAcc ? "Reflexion..." : "R\u00e9flexion...");
        } else if (this.status == STATUS_ERROR) {
            this.statusText = en ? "Error" : "Erreur";
        } else {
            this.statusText = en ? "Online" : "En ligne";
        }

        if (this.mode == MODE_READER) {
            this.leftKeyText = en ? "Reuse" : (noAcc ? "Reutiliser" : "R\u00e9utiliser");
            this.rightKeyText = en ? "Back" : "Retour";
        } else if (this.mode == MODE_ABOUT) {
            this.leftKeyText = "";
            this.rightKeyText = en ? "Back" : "Retour";
        } else {
            this.leftKeyText = en ? "Write" : "Ecrire";
            this.rightKeyText = "Menu";
        }

        this.retryBtnText = en ? "[5] Retry" : (noAcc ? "[5] Reessayer" : "[5] R\u00e9essayer");
    }

    public void setMode(int newMode) {
        this.mode = newMode;
        if (newMode == MODE_ABOUT) {
            this.aboutScrollY = 0;
            prepareAboutLines();
        }
        updateLabels();
        wakeAnimator();
        repaint();
    }

    public int getMode() {
        return this.mode;
    }

    public void openReader(int index) {
        if (this.messages.size() == 0) {
            return;
        }
        if (index < 0 || index >= this.messages.size()) {
            index = this.messages.size() - 1;
        }
        this.readerMsgIdx = index;
        this.readerScrollY = 0;
        this.mode = MODE_READER;
        prepareReaderLines();
        updateLabels();
        repaint();
    }

    private void prepareReaderLines() {
        if (this.messages.size() == 0 || this.readerMsgIdx < 0 || this.readerMsgIdx >= this.messages.size()) {
            this.readerHeader = "";
            this.readerLines = new String[0];
            this.readerMaxScroll = 0;
            return;
        }
        Message m = (Message) this.messages.elementAt(this.readerMsgIdx);
        boolean en = this.store.isEnglish();
        String who = m.isUser ? (en ? "You" : "Vous") : "UltraChat";
        this.readerHeader = who + " (" + (this.readerMsgIdx + 1) + "/" + this.messages.size() + ")";
        String txt = this.store.noAccents ? TextUtil.stripAccents(m.text) : m.text;
        int w = this.width > 0 ? this.width : getWidth();
        this.readerLines = TextUtil.wrapText(txt, this.bodyFont, w - 16);
        int contentH = this.readerLines.length * this.lineH + 12;
        this.readerMaxScroll = contentH - this.chatH;
        if (this.readerMaxScroll < 0) {
            this.readerMaxScroll = 0;
        }
        if (this.readerScrollY > this.readerMaxScroll) {
            this.readerScrollY = this.readerMaxScroll;
        }
    }

    private void prepareAboutLines() {
        boolean en = this.store.isEnglish();
        String raw;
        if (en) {
            raw = "UltraChat v1.0.0\n"
                + "By ExBaud\n"
                + "MIDP 2.0 / CLDC 1.1\n\n"
                + "Controls:\n"
                + "- Left key: Write message\n"
                + "- Right key: Menu\n"
                + "- Up/Down (2/8): Scroll\n"
                + "- Left/Right (4/6): Select msg\n"
                + "- OK / 5: Skip typing, Retry, or Read full screen\n\n"
                + "History keeps up to 30 messages in RAM and 5 chats in RMS.";
        } else {
            raw = "UltraChat v1.0.0\n"
                + "Par ExBaud\n"
                + "MIDP 2.0 / CLDC 1.1\n\n"
                + "Commandes:\n"
                + "- Touche gauche: Ecrire\n"
                + "- Touche droite: Menu\n"
                + "- Haut/Bas (2/8): Defiler\n"
                + "- Gauche/Droite (4/6): Choisir msg\n"
                + "- OK / 5: Tout afficher, Reessayer ou Lire plein ecran\n\n"
                + "Historique: 30 messages en RAM, 5 conversations en RMS.";
        }
        if (this.store.noAccents) {
            raw = TextUtil.stripAccents(raw);
        }
        int w = this.width > 0 ? this.width : getWidth();
        this.aboutLines = TextUtil.wrapText(raw, this.bodyFont, w - 16);
        int contentH = this.aboutLines.length * this.lineH + 12;
        this.aboutMaxScroll = contentH - this.chatH;
        if (this.aboutMaxScroll < 0) {
            this.aboutMaxScroll = 0;
        }
    }

    public void setStatus(int newStatus, boolean retryAvailable) {
        this.status = newStatus;
        this.canRetry = retryAvailable;
        if (newStatus == STATUS_THINKING) {
            this.dotPhase = 0;
            this.lastDotMs = System.currentTimeMillis();
        }
        updateLabels();
        recomputePositionsOnly();
        if (newStatus == STATUS_THINKING || retryAvailable) {
            scrollToBottom();
        }
        wakeAnimator();
        repaint();
    }

    public boolean canRetry() {
        return this.canRetry;
    }

    public Vector getMessages() {
        return this.messages;
    }

    public void setMessages(Vector newMessages) {
        this.messages.removeAllElements();
        if (newMessages != null) {
            int start = 0;
            if (newMessages.size() > Store.MAX_MSGS) {
                start = newMessages.size() - Store.MAX_MSGS;
            }
            for (int i = start; i < newMessages.size(); i++) {
                this.messages.addElement(newMessages.elementAt(i));
            }
        }
        this.typingMsg = null;
        this.selectedIdx = this.messages.size() - 1;
        this.canRetry = false;
        this.status = STATUS_ONLINE;
        updateLabels();
        recomputeLayout();
        scrollToBottomImmediate();
        repaint();
    }

    public void addUserMessage(String text) {
        finishTypewriterImmediate();
        Message m = new Message(true, text);
        appendMessage(m);
    }

    public void addAiMessage(String text, boolean useTypewriter) {
        finishTypewriterImmediate();
        Message m = new Message(false, text);
        int delay = this.store.getTypewriterDelayMs();
        if (useTypewriter && delay > 0 && text.length() > 1) {
            m.visibleChars = 1;
            this.typingMsg = m;
            this.lastTypeMs = System.currentTimeMillis();
        } else {
            m.visibleChars = -1;
            this.typingMsg = null;
        }
        appendMessage(m);
        wakeAnimator();
    }

    public void addErrorMessage(String text) {
        finishTypewriterImmediate();
        Message m = new Message(false, text);
        m.isError = true;
        m.visibleChars = -1;
        appendMessage(m);
    }

    private void appendMessage(Message m) {
        if (this.messages.size() >= Store.MAX_MSGS) {
            this.messages.removeElementAt(0);
        }
        this.messages.addElement(m);
        this.selectedIdx = this.messages.size() - 1;

        int maxTextW = this.bubbleMaxW - (this.padX * 2);
        m.updateLayout(this.bodyFont, maxTextW, this.padX, this.padY, this.lineH, this.store.noAccents);
        recomputePositionsOnly();
        scrollToBottom();
        repaint();
    }

    public void finishTypewriterImmediate() {
        if (this.typingMsg != null) {
            this.typingMsg.visibleChars = -1;
            int maxTextW = this.bubbleMaxW - (this.padX * 2);
            this.typingMsg.updateLayout(this.bodyFont, maxTextW, this.padX, this.padY, this.lineH, this.store.noAccents);
            this.typingMsg = null;
            recomputePositionsOnly();
            scrollToBottom();
            repaint();
        }
    }

    public boolean isTypewriting() {
        return this.typingMsg != null;
    }

    public void scrollToBottom() {
        this.targetScrollY = this.maxScrollY;
        wakeAnimator();
    }

    private void scrollToBottomImmediate() {
        this.targetScrollY = this.maxScrollY;
        this.scrollY = this.maxScrollY;
    }

    protected void sizeChanged(int w, int h) {
        this.offscreen = null;
        recomputeLayout();
        if (this.mode == MODE_READER) {
            prepareReaderLines();
        } else if (this.mode == MODE_ABOUT) {
            prepareAboutLines();
        }
        repaint();
    }

    private void recomputeLayout() {
        this.width = getWidth();
        this.height = getHeight();
        if (this.width <= 0 || this.height <= 0) {
            return;
        }

        if (!isDoubleBuffered() && (this.offscreen == null
                || this.offscreen.getWidth() != this.width
                || this.offscreen.getHeight() != this.height)) {
            try {
                this.offscreen = Image.createImage(this.width, this.height);
            } catch (Throwable t) {
                this.offscreen = null;
            }
        }

        this.lineH = this.bodyFont.getHeight() + 2;
        this.topBarH = this.boldFont.getHeight() + 6;
        if (this.topBarH < 18) {
            this.topBarH = 18;
        }
        this.bottomBarH = this.boldFont.getHeight() + 6;
        if (this.bottomBarH < 18) {
            this.bottomBarH = 18;
        }
        this.chatY = this.topBarH;
        this.chatH = this.height - this.topBarH - this.bottomBarH;
        if (this.chatH < 20) {
            this.chatH = 20;
        }

        this.padX = (this.width <= 140) ? 5 : 7;
        this.padY = (this.width <= 140) ? 3 : 5;
        this.bubbleGap = (this.width <= 140) ? 4 : 6;
        this.bubbleMaxW = (this.width * 78) / 100;
        if (this.bubbleMaxW < 60) {
            this.bubbleMaxW = 60;
        }

        int maxTextW = this.bubbleMaxW - (this.padX * 2);
        for (int i = 0; i < this.messages.size(); i++) {
            Message m = (Message) this.messages.elementAt(i);
            m.updateLayout(this.bodyFont, maxTextW, this.padX, this.padY, this.lineH, this.store.noAccents);
        }

        boolean en = this.store.isEnglish();
        String hint = en
                ? "Press Write to chat with AI."
                : (this.store.noAccents
                    ? "Appuyez sur Ecrire pour discuter."
                    : "Appuyez sur Ecrire pour discuter.");
        this.emptyHintLines = TextUtil.wrapText(hint, this.bodyFont, this.width - 20);

        recomputePositionsOnly();
    }

    private void recomputePositionsOnly() {
        int y = this.bubbleGap;
        int count = this.messages.size();
        for (int i = 0; i < count; i++) {
            Message m = (Message) this.messages.elementAt(i);
            this.msgY[i] = y;
            y += m.bubbleH + this.bubbleGap;
        }
        if (this.status == STATUS_THINKING) {
            y += this.lineH + (this.padY * 2) + this.bubbleGap;
        }
        if (this.status == STATUS_ERROR && this.canRetry) {
            this.retryBtnW = this.boldFont.stringWidth(this.retryBtnText) + 14;
            this.retryBtnH = this.boldFont.getHeight() + 8;
            this.retryBtnX = (this.width - this.retryBtnW) / 2;
            this.retryBtnY = y;
            y += this.retryBtnH + this.bubbleGap;
        } else {
            this.retryBtnW = 0;
        }

        this.totalContentH = y;
        this.maxScrollY = this.totalContentH - this.chatH;
        if (this.maxScrollY < 0) {
            this.maxScrollY = 0;
        }
        if (this.scrollY > this.maxScrollY) {
            this.scrollY = this.maxScrollY;
        }
        if (this.targetScrollY > this.maxScrollY) {
            this.targetScrollY = this.maxScrollY;
        }
    }

    private void wakeAnimator() {
        synchronized (this.animLock) {
            this.animLock.notifyAll();
        }
    }

    public void run() {
        while (this.running) {
            boolean needsRepaint = false;
            long now = System.currentTimeMillis();

            if (this.mode == MODE_SPLASH) {
                long elapsed = now - this.splashStartMs;
                int pct = (int) ((elapsed * 100L) / SPLASH_DURATION_MS);
                if (pct > 100) {
                    pct = 100;
                }
                if (pct != this.splashPercent) {
                    this.splashPercent = pct;
                    needsRepaint = true;
                }
                if (elapsed >= SPLASH_DURATION_MS) {
                    this.mode = MODE_CHAT;
                    this.midlet.onSplashFinished();
                    needsRepaint = true;
                }
            } else {
                if (this.status == STATUS_THINKING && (now - this.lastDotMs) >= 350) {
                    this.dotPhase = (this.dotPhase + 1) % 3;
                    this.lastDotMs = now;
                    needsRepaint = true;
                }

                if (this.typingMsg != null) {
                    int delay = this.store.getTypewriterDelayMs();
                    if (delay <= 0) {
                        finishTypewriterImmediate();
                        needsRepaint = true;
                    } else if ((now - this.lastTypeMs) >= delay) {
                        int step = (delay <= 20) ? 2 : 1;
                        this.typingMsg.visibleChars += step;
                        this.lastTypeMs = now;
                        if (this.typingMsg.visibleChars >= this.typingMsg.text.length()) {
                            this.typingMsg.visibleChars = -1;
                            int maxTextW = this.bubbleMaxW - (this.padX * 2);
                            this.typingMsg.updateLayout(this.bodyFont, maxTextW, this.padX, this.padY, this.lineH, this.store.noAccents);
                            this.typingMsg = null;
                        } else {
                            int maxTextW = this.bubbleMaxW - (this.padX * 2);
                            this.typingMsg.updateLayout(this.bodyFont, maxTextW, this.padX, this.padY, this.lineH, this.store.noAccents);
                        }
                        recomputePositionsOnly();
                        this.targetScrollY = this.maxScrollY;
                        needsRepaint = true;
                    }
                }

                if (this.scrollY != this.targetScrollY) {
                    int diff = this.targetScrollY - this.scrollY;
                    int delta = diff / 3;
                    if (delta == 0) {
                        delta = (diff > 0) ? 1 : -1;
                    }
                    this.scrollY += delta;
                    needsRepaint = true;
                }
            }

            if (needsRepaint) {
                repaint();
            }

            try {
                if (this.mode == MODE_SPLASH
                        || this.typingMsg != null
                        || this.scrollY != this.targetScrollY) {
                    Thread.sleep(20);
                } else if (this.status == STATUS_THINKING) {
                    Thread.sleep(100);
                } else {
                    synchronized (this.animLock) {
                        this.animLock.wait(500);
                    }
                }
            } catch (InterruptedException ie) {
                break;
            }
        }
    }

    protected void paint(Graphics screenG) {
        if (this.width <= 0 || this.height <= 0) {
            recomputeLayout();
            if (this.width <= 0 || this.height <= 0) {
                return;
            }
        }

        Graphics g = (this.offscreen != null) ? this.offscreen.getGraphics() : screenG;
        Theme th = Theme.get(this.store.theme);

        if (this.mode == MODE_SPLASH) {
            paintSplash(g, th);
        } else if (this.mode == MODE_READER) {
            paintReader(g, th);
        } else if (this.mode == MODE_ABOUT) {
            paintAbout(g, th);
        } else {
            paintChat(g, th);
        }

        if (this.offscreen != null) {
            screenG.drawImage(this.offscreen, 0, 0, Graphics.TOP | Graphics.LEFT);
        }
    }

    private void paintSplash(Graphics g, Theme th) {
        int w = this.width;
        int h = this.height;

        g.setColor(th.bg);
        g.fillRect(0, 0, w, h);

        // Logo "UltraChat" dessine en code (bulle + etincelle)
        int iconSize = (w < 160) ? 34 : 46;
        int cx = w / 2;
        int cy = (h / 2) - 24;
        int bx = cx - (iconSize / 2);
        int by = cy - (iconSize / 2);

        g.setColor(th.accent);
        g.fillRoundRect(bx, by, iconSize, iconSize - 6, 10, 10);
        g.fillTriangle(
            bx + 8, by + iconSize - 8,
            bx + 18, by + iconSize - 8,
            bx + 6, by + iconSize + 3
        );

        // Motif etincelle / AI a l'interieur de la bulle
        g.setColor(th.userBubbleFg);
        int scx = cx;
        int scy = by + ((iconSize - 6) / 2);
        int r = iconSize / 5;
        g.drawLine(scx - r, scy, scx + r, scy);
        g.drawLine(scx, scy - r, scx, scy + r);
        g.fillRect(scx - 2, scy - 2, 5, 5);

        // Titre "UltraChat"
        g.setFont(this.boldFont);
        g.setColor(th.topBarFg);
        int titleY = by + iconSize + 10;
        g.drawString("UltraChat", cx, titleY, Graphics.TOP | Graphics.HCENTER);

        g.setFont(this.smallFont);
        g.setColor(th.muted);
        g.drawString("AI Assistant", cx, titleY + this.boldFont.getHeight() + 2, Graphics.TOP | Graphics.HCENTER);

        // Barre de chargement animee
        int barW = (w * 64) / 100;
        if (barW < 70) {
            barW = 70;
        }
        int barH = 6;
        int barX = (w - barW) / 2;
        int barY = h - 28;
        g.setColor(th.barBorder);
        g.drawRoundRect(barX, barY, barW, barH, 4, 4);
        int fillW = ((barW - 2) * this.splashPercent) / 100;
        if (fillW > 0) {
            g.setColor(th.accent);
            g.fillRect(barX + 1, barY + 1, fillW, barH - 1);
        }
    }

    private void paintChat(Graphics g, Theme th) {
        int w = this.width;
        int h = this.height;

        // Fond global
        g.setColor(th.bg);
        g.fillRect(0, 0, w, h);

        // Zone de messages (clippee)
        g.setClip(0, this.chatY, w, this.chatH);
        g.setFont(this.bodyFont);

        int count = this.messages.size();
        if (count == 0 && this.status != STATUS_THINKING) {
            int startY = this.chatY + (this.chatH / 2) - ((this.emptyHintLines.length * this.lineH) / 2);
            g.setColor(th.muted);
            for (int i = 0; i < this.emptyHintLines.length; i++) {
                g.drawString(this.emptyHintLines[i], w / 2, startY + (i * this.lineH), Graphics.TOP | Graphics.HCENTER);
            }
        } else {
            int marginSide = 6;
            int scrollOffset = this.scrollY;
            for (int i = 0; i < count; i++) {
                Message m = (Message) this.messages.elementAt(i);
                int by = this.chatY + this.msgY[i] - scrollOffset;
                int bh = m.bubbleH;
                if (by + bh < this.chatY || by > this.chatY + this.chatH) {
                    continue;
                }

                int bw = m.bubbleW;
                int bx = m.isUser ? (w - marginSide - bw - 3) : marginSide;

                if (m.isError) {
                    g.setColor(th.errBubbleBg);
                } else if (m.isUser) {
                    g.setColor(th.userBubbleBg);
                } else {
                    g.setColor(th.aiBubbleBg);
                }
                g.fillRoundRect(bx, by, bw, bh, 8, 8);

                if (i == this.selectedIdx && count > 0) {
                    g.setColor(th.accent);
                    g.drawRoundRect(bx, by, bw, bh, 8, 8);
                } else if (!m.isUser && !m.isError) {
                    g.setColor(th.aiBubbleBorder);
                    g.drawRoundRect(bx, by, bw, bh, 8, 8);
                }

                if (m.isError) {
                    g.setColor(th.errBubbleFg);
                } else if (m.isUser) {
                    g.setColor(th.userBubbleFg);
                } else {
                    g.setColor(th.aiBubbleFg);
                }

                int tx = bx + this.padX;
                int ty = by + this.padY;
                for (int l = 0; l < m.lineCount; l++) {
                    g.drawString(m.lines[l], tx, ty + (l * this.lineH), Graphics.TOP | Graphics.LEFT);
                }
            }

            // Bulle d'animation "..." pendant l'attente
            if (this.status == STATUS_THINKING) {
                String dots = THINK_DOTS[this.dotPhase];
                int dbw = this.bodyFont.stringWidth("...") + (this.padX * 2) + 4;
                int dbh = this.lineH + (this.padY * 2);
                int dby = this.chatY + this.totalContentH - dbh - this.bubbleGap - scrollOffset;
                if (dby + dbh >= this.chatY && dby <= this.chatY + this.chatH) {
                    g.setColor(th.aiBubbleBg);
                    g.fillRoundRect(marginSide, dby, dbw, dbh, 8, 8);
                    g.setColor(th.aiBubbleBorder);
                    g.drawRoundRect(marginSide, dby, dbw, dbh, 8, 8);
                    g.setColor(th.accent);
                    g.drawString(dots, marginSide + this.padX, dby + this.padY, Graphics.TOP | Graphics.LEFT);
                }
            }

            // Bouton Reessayer en cas d'erreur
            if (this.status == STATUS_ERROR && this.canRetry && this.retryBtnW > 0) {
                int rby = this.chatY + this.retryBtnY - scrollOffset;
                if (rby + this.retryBtnH >= this.chatY && rby <= this.chatY + this.chatH) {
                    g.setColor(th.accent);
                    g.fillRoundRect(this.retryBtnX, rby, this.retryBtnW, this.retryBtnH, 8, 8);
                    g.setFont(this.boldFont);
                    g.setColor(th.userBubbleFg);
                    g.drawString(this.retryBtnText, this.retryBtnX + (this.retryBtnW / 2), rby + 4, Graphics.TOP | Graphics.HCENTER);
                }
            }

            // Barre de defilement discrete a droite
            if (this.maxScrollY > 0) {
                int trackX = w - 3;
                int thumbH = (this.chatH * this.chatH) / this.totalContentH;
                if (thumbH < 10) {
                    thumbH = 10;
                }
                int thumbY = this.chatY + ((this.scrollY * (this.chatH - thumbH)) / this.maxScrollY);
                g.setColor(th.barBorder);
                g.fillRect(trackX, this.chatY + 2, 2, this.chatH - 4);
                g.setColor(th.accent);
                g.fillRect(trackX, thumbY, 2, thumbH);
            }
        }

        // Retablir le clip complet pour les barres haut/bas
        g.setClip(0, 0, w, h);
        paintTopBar(g, th);
        paintBottomBar(g, th);
    }

    private void paintReader(Graphics g, Theme th) {
        int w = this.width;
        int h = this.height;

        g.setColor(th.bg);
        g.fillRect(0, 0, w, h);

        g.setClip(0, this.chatY, w, this.chatH);
        g.setFont(this.boldFont);
        g.setColor(th.accent);
        int y = this.chatY + 6 - this.readerScrollY;
        g.drawString(this.readerHeader, 8, y, Graphics.TOP | Graphics.LEFT);
        y += this.lineH + 4;

        g.setFont(this.bodyFont);
        g.setColor(th.aiBubbleFg);
        for (int i = 0; i < this.readerLines.length; i++) {
            int ly = y + (i * this.lineH);
            if (ly + this.lineH >= this.chatY && ly <= this.chatY + this.chatH) {
                g.drawString(this.readerLines[i], 8, ly, Graphics.TOP | Graphics.LEFT);
            }
        }

        if (this.readerMaxScroll > 0) {
            int trackX = w - 3;
            int totalH = this.readerMaxScroll + this.chatH;
            int thumbH = (this.chatH * this.chatH) / totalH;
            if (thumbH < 10) {
                thumbH = 10;
            }
            int thumbY = this.chatY + ((this.readerScrollY * (this.chatH - thumbH)) / this.readerMaxScroll);
            g.setColor(th.accent);
            g.fillRect(trackX, thumbY, 2, thumbH);
        }

        g.setClip(0, 0, w, h);
        paintTopBar(g, th);
        paintBottomBar(g, th);
    }

    private void paintAbout(Graphics g, Theme th) {
        int w = this.width;
        int h = this.height;

        g.setColor(th.bg);
        g.fillRect(0, 0, w, h);

        g.setClip(0, this.chatY, w, this.chatH);
        g.setFont(this.bodyFont);
        g.setColor(th.aiBubbleFg);
        int y = this.chatY + 6 - this.aboutScrollY;
        for (int i = 0; i < this.aboutLines.length; i++) {
            int ly = y + (i * this.lineH);
            if (ly + this.lineH >= this.chatY && ly <= this.chatY + this.chatH) {
                g.drawString(this.aboutLines[i], 8, ly, Graphics.TOP | Graphics.LEFT);
            }
        }

        g.setClip(0, 0, w, h);
        paintTopBar(g, th);
        paintBottomBar(g, th);
    }

    private void paintTopBar(Graphics g, Theme th) {
        int w = this.width;
        g.setColor(th.topBarBg);
        g.fillRect(0, 0, w, this.topBarH);
        g.setColor(th.barBorder);
        g.drawLine(0, this.topBarH - 1, w, this.topBarH - 1);

        int textY = (this.topBarH - this.boldFont.getHeight()) / 2;
        g.setFont(this.boldFont);
        g.setColor(th.topBarFg);
        g.drawString("UltraChat", 6, textY, Graphics.TOP | Graphics.LEFT);

        // Indicateur reseau (3 barres) tout a droite
        int sigX = w - 16;
        int sigBaseY = this.topBarH - 5;
        int dotColor = th.statusOk;
        if (this.status == STATUS_THINKING) {
            dotColor = th.statusWait;
        } else if (this.status == STATUS_ERROR) {
            dotColor = th.statusErr;
        }
        g.setColor(dotColor);
        g.fillRect(sigX, sigBaseY - 3, 2, 3);
        g.fillRect(sigX + 4, sigBaseY - 6, 2, 6);
        if (this.status == STATUS_ERROR) {
            g.setColor(th.muted);
        }
        g.fillRect(sigX + 8, sigBaseY - 9, 2, 9);

        // Pastille d'etat
        int dotX = sigX - 8;
        int dotY = (this.topBarH - 6) / 2;
        g.setColor(dotColor);
        g.fillArc(dotX, dotY, 6, 6, 0, 360);

        // Texte d'etat si largeur suffisante
        int titleRight = 6 + this.boldFont.stringWidth("UltraChat") + 6;
        g.setFont(this.smallFont);
        int stW = this.smallFont.stringWidth(this.statusText);
        if (dotX - 4 - stW >= titleRight) {
            g.setColor(th.muted);
            int stY = (this.topBarH - this.smallFont.getHeight()) / 2;
            g.drawString(this.statusText, dotX - 4, stY, Graphics.TOP | Graphics.RIGHT);
        }
    }

    private void paintBottomBar(Graphics g, Theme th) {
        int w = this.width;
        int h = this.height;
        int y = h - this.bottomBarH;

        g.setColor(th.bottomBarBg);
        g.fillRect(0, y, w, this.bottomBarH);
        g.setColor(th.barBorder);
        g.drawLine(0, y, w, y);

        int textY = y + ((this.bottomBarH - this.boldFont.getHeight()) / 2);
        g.setFont(this.boldFont);
        g.setColor(th.bottomBarFg);
        if (this.leftKeyText.length() > 0) {
            g.drawString(this.leftKeyText, 6, textY, Graphics.TOP | Graphics.LEFT);
        }
        if (this.rightKeyText.length() > 0) {
            g.drawString(this.rightKeyText, w - 6, textY, Graphics.TOP | Graphics.RIGHT);
        }
    }

    private void scrollBy(int delta) {
        if (this.mode == MODE_CHAT) {
            this.targetScrollY += delta;
            if (this.targetScrollY < 0) {
                this.targetScrollY = 0;
            }
            if (this.targetScrollY > this.maxScrollY) {
                this.targetScrollY = this.maxScrollY;
            }
            wakeAnimator();
        } else if (this.mode == MODE_READER) {
            this.readerScrollY += delta;
            if (this.readerScrollY < 0) {
                this.readerScrollY = 0;
            }
            if (this.readerScrollY > this.readerMaxScroll) {
                this.readerScrollY = this.readerMaxScroll;
            }
            repaint();
        } else if (this.mode == MODE_ABOUT) {
            this.aboutScrollY += delta;
            if (this.aboutScrollY < 0) {
                this.aboutScrollY = 0;
            }
            if (this.aboutScrollY > this.aboutMaxScroll) {
                this.aboutScrollY = this.aboutMaxScroll;
            }
            repaint();
        }
    }

    protected void keyPressed(int keyCode) {
        if (this.mode == MODE_SPLASH) {
            this.mode = MODE_CHAT;
            this.midlet.onSplashFinished();
            repaint();
            return;
        }

        // Softkeys (Nokia, SE, Samsung, Motorola, Siemens) + * / #
        if (isLeftSoftKey(keyCode)) {
            triggerLeftAction();
            return;
        }
        if (isRightSoftKey(keyCode)) {
            triggerRightAction();
            return;
        }

        int gameAction = 0;
        try {
            gameAction = getGameAction(keyCode);
        } catch (Throwable t) {
        }

        int step = this.lineH * 2;
        if (gameAction == UP || keyCode == KEY_NUM2) {
            scrollBy(-step);
        } else if (gameAction == DOWN || keyCode == KEY_NUM8) {
            scrollBy(step);
        } else if (gameAction == LEFT || keyCode == KEY_NUM4) {
            moveSelection(-1);
        } else if (gameAction == RIGHT || keyCode == KEY_NUM6) {
            moveSelection(1);
        } else if (gameAction == FIRE || keyCode == KEY_NUM5) {
            triggerFireAction();
        }
    }

    protected void keyRepeated(int keyCode) {
        if (this.mode == MODE_SPLASH) {
            return;
        }
        int gameAction = 0;
        try {
            gameAction = getGameAction(keyCode);
        } catch (Throwable t) {
        }
        int step = this.lineH * 2;
        if (gameAction == UP || keyCode == KEY_NUM2) {
            scrollBy(-step);
        } else if (gameAction == DOWN || keyCode == KEY_NUM8) {
            scrollBy(step);
        }
    }

    private void moveSelection(int dir) {
        if (this.mode == MODE_CHAT && this.messages.size() > 0) {
            this.selectedIdx += dir;
            if (this.selectedIdx < 0) {
                this.selectedIdx = 0;
            }
            if (this.selectedIdx >= this.messages.size()) {
                this.selectedIdx = this.messages.size() - 1;
            }
            ensureSelectedVisible();
            repaint();
        } else if (this.mode == MODE_READER && this.messages.size() > 0) {
            int next = this.readerMsgIdx + dir;
            if (next >= 0 && next < this.messages.size()) {
                openReader(next);
            }
        }
    }

    private void ensureSelectedVisible() {
        if (this.selectedIdx < 0 || this.selectedIdx >= this.messages.size()) {
            return;
        }
        Message m = (Message) this.messages.elementAt(this.selectedIdx);
        int top = this.msgY[this.selectedIdx];
        int bot = top + m.bubbleH;
        if (top < this.targetScrollY) {
            this.targetScrollY = top - this.bubbleGap;
        } else if (bot > this.targetScrollY + this.chatH) {
            this.targetScrollY = bot - this.chatH + this.bubbleGap;
        }
        if (this.targetScrollY < 0) {
            this.targetScrollY = 0;
        }
        if (this.targetScrollY > this.maxScrollY) {
            this.targetScrollY = this.maxScrollY;
        }
        wakeAnimator();
    }

    private void triggerLeftAction() {
        if (this.mode == MODE_CHAT) {
            this.midlet.openComposeBox("");
        } else if (this.mode == MODE_READER) {
            if (this.readerMsgIdx >= 0 && this.readerMsgIdx < this.messages.size()) {
                Message m = (Message) this.messages.elementAt(this.readerMsgIdx);
                this.midlet.openComposeBox(m.text);
            }
        }
    }

    private void triggerRightAction() {
        if (this.mode == MODE_CHAT) {
            this.midlet.showMainMenu();
        } else if (this.mode == MODE_READER || this.mode == MODE_ABOUT) {
            setMode(MODE_CHAT);
        }
    }

    private void triggerFireAction() {
        if (this.mode == MODE_CHAT) {
            if (isTypewriting()) {
                finishTypewriterImmediate();
            } else if (this.status == STATUS_ERROR && this.canRetry) {
                this.midlet.retryLastMessage();
            } else if (this.messages.size() > 0) {
                int idx = (this.selectedIdx >= 0 && this.selectedIdx < this.messages.size())
                        ? this.selectedIdx
                        : (this.messages.size() - 1);
                openReader(idx);
            } else {
                this.midlet.openComposeBox("");
            }
        } else if (this.mode == MODE_READER) {
            scrollBy(this.lineH * 3);
        } else if (this.mode == MODE_ABOUT) {
            scrollBy(this.lineH * 3);
        }
    }

    private boolean isLeftSoftKey(int keyCode) {
        return keyCode == -6 || keyCode == -21 || keyCode == 21 || keyCode == -1 || keyCode == KEY_STAR;
    }

    private boolean isRightSoftKey(int keyCode) {
        return keyCode == -7 || keyCode == -22 || keyCode == 22 || keyCode == -4 || keyCode == KEY_POUND;
    }

    protected void pointerPressed(int x, int y) {
        if (!hasPointerEvents()) {
            return;
        }
        this.pointerDownX = x;
        this.pointerDownY = y;
        this.lastPointerY = y;
        this.pointerDragging = false;
    }

    protected void pointerDragged(int x, int y) {
        if (!hasPointerEvents()) {
            return;
        }
        int dy = this.lastPointerY - y;
        if (Math.abs(y - this.pointerDownY) > 6 || Math.abs(x - this.pointerDownX) > 6) {
            this.pointerDragging = true;
        }
        if (this.pointerDragging && dy != 0) {
            scrollBy(dy);
            if (this.mode == MODE_CHAT) {
                this.scrollY = this.targetScrollY;
            }
            this.lastPointerY = y;
        }
    }

    protected void pointerReleased(int x, int y) {
        if (!hasPointerEvents() || this.pointerDragging) {
            return;
        }
        if (this.mode == MODE_SPLASH) {
            this.mode = MODE_CHAT;
            this.midlet.onSplashFinished();
            repaint();
            return;
        }

        // Barre de softkeys en bas
        if (y >= this.height - this.bottomBarH) {
            if (x < this.width / 2) {
                triggerLeftAction();
            } else {
                triggerRightAction();
            }
            return;
        }

        if (this.mode == MODE_CHAT && y >= this.chatY && y < this.height - this.bottomBarH) {
            // Bouton Reessayer
            if (this.status == STATUS_ERROR && this.canRetry && this.retryBtnW > 0) {
                int rby = this.chatY + this.retryBtnY - this.scrollY;
                if (x >= this.retryBtnX && x <= this.retryBtnX + this.retryBtnW
                        && y >= rby && y <= rby + this.retryBtnH) {
                    this.midlet.retryLastMessage();
                    return;
                }
            }

            // Tap sur une bulle -> ouvrir lecteur plein ecran
            int contentY = y - this.chatY + this.scrollY;
            for (int i = 0; i < this.messages.size(); i++) {
                Message m = (Message) this.messages.elementAt(i);
                if (contentY >= this.msgY[i] && contentY <= this.msgY[i] + m.bubbleH) {
                    this.selectedIdx = i;
                    openReader(i);
                    return;
                }
            }
        }
    }
}
