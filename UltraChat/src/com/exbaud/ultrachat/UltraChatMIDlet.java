package com.exbaud.ultrachat;

import java.util.Vector;
import javax.microedition.lcdui.Alert;
import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.List;
import javax.microedition.lcdui.TextBox;
import javax.microedition.lcdui.TextField;
import javax.microedition.midlet.MIDlet;

public class UltraChatMIDlet extends MIDlet implements CommandListener {
    private static final int MAX_INPUT_CHARS = 200;
    private static final int MAX_PROXY_CHARS = 200;
    private static final int MAX_TITLE_CHARS = 30;

    private Display display;
    private Store store;
    private ChatCanvas chatCanvas;
    private boolean initialized;

    // Conversation active en RMS
    private int currentConvId;
    private String currentConvTitle;
    private String lastUserMessage;
    private boolean requestInFlight;

    // Ecrans auxiliaires (TextBox & List)
    private TextBox composeBox;
    private Command cmdSend;
    private Command cmdCancelCompose;

    private TextBox proxyBox;
    private Command cmdSaveProxy;
    private Command cmdCancelProxy;

    private TextBox renameBox;
    private Command cmdSaveRename;
    private Command cmdCancelRename;

    private List mainMenuList;
    private List historyList;
    private Vector historyEntries;
    private List convActionList;
    private int actionConvIndex;
    private List themeList;
    private List settingsList;

    private Command cmdBack;

    public UltraChatMIDlet() {
        this.initialized = false;
        this.currentConvId = -1;
        this.currentConvTitle = null;
        this.lastUserMessage = null;
        this.requestInFlight = false;
    }

    protected void startApp() {
        if (!this.initialized) {
            this.display = Display.getDisplay(this);
            this.store = new Store();
            this.store.loadSettings();

            this.cmdBack = new Command(t("Retour", "Back"), Command.BACK, 1);
            this.cmdSend = new Command(t("Envoyer", "Send"), Command.OK, 1);
            this.cmdCancelCompose = new Command(t("Annuler", "Cancel"), Command.CANCEL, 2);
            this.cmdSaveProxy = new Command(t("Valider", "Save"), Command.OK, 1);
            this.cmdCancelProxy = new Command(t("Annuler", "Cancel"), Command.CANCEL, 2);
            this.cmdSaveRename = new Command(t("Valider", "Save"), Command.OK, 1);
            this.cmdCancelRename = new Command(t("Annuler", "Cancel"), Command.CANCEL, 2);

            this.chatCanvas = new ChatCanvas(this, this.store);
            this.display.setCurrent(this.chatCanvas);
            this.initialized = true;
        }
    }

    protected void pauseApp() {
    }

    protected void destroyApp(boolean unconditional) {
        if (this.chatCanvas != null) {
            this.chatCanvas.stopThread();
        }
    }

    private String t(String fr, String en) {
        String s = this.store.isEnglish() ? en : fr;
        return this.store.noAccents ? TextUtil.stripAccents(s) : s;
    }

    public void onSplashFinished() {
        this.display.callSerially(new Runnable() {
            public void run() {
                if (!store.configured) {
                    openProxyBox(true);
                }
            }
        });
    }

    public void openComposeBox(String initialText) {
        String prefill = (initialText != null) ? initialText : "";
        if (prefill.length() > MAX_INPUT_CHARS) {
            prefill = prefill.substring(0, MAX_INPUT_CHARS);
        }
        this.composeBox = new TextBox(
                t("Message", "Message"),
                prefill,
                MAX_INPUT_CHARS,
                TextField.ANY);
        this.composeBox.addCommand(this.cmdSend);
        this.composeBox.addCommand(this.cmdCancelCompose);
        this.composeBox.setCommandListener(this);
        this.display.setCurrent(this.composeBox);
    }

    public void openProxyBox(boolean firstLaunch) {
        String cur = (this.store.proxyUrl != null) ? this.store.proxyUrl : Store.DEFAULT_PROXY_URL;
        if (cur.length() > MAX_PROXY_CHARS) {
            cur = cur.substring(0, MAX_PROXY_CHARS);
        }
        this.proxyBox = new TextBox(
                firstLaunch ? t("URL du proxy", "Proxy URL") : t("Modifier proxy", "Edit Proxy"),
                cur,
                MAX_PROXY_CHARS,
                TextField.ANY);
        this.proxyBox.addCommand(this.cmdSaveProxy);
        this.proxyBox.addCommand(this.cmdCancelProxy);
        this.proxyBox.setCommandListener(this);
        this.display.setCurrent(this.proxyBox);
    }

    private void openRenameBox(String currentTitle) {
        String cur = (currentTitle != null) ? currentTitle : "";
        if (cur.length() > MAX_TITLE_CHARS) {
            cur = cur.substring(0, MAX_TITLE_CHARS);
        }
        this.renameBox = new TextBox(
                t("Renommer", "Rename"),
                cur,
                MAX_TITLE_CHARS,
                TextField.ANY);
        this.renameBox.addCommand(this.cmdSaveRename);
        this.renameBox.addCommand(this.cmdCancelRename);
        this.renameBox.setCommandListener(this);
        this.display.setCurrent(this.renameBox);
    }

    public void showMainMenu() {
        this.mainMenuList = new List("UltraChat", List.IMPLICIT);
        if (this.chatCanvas.canRetry()) {
            this.mainMenuList.append(t("Reessayer", "Retry"), null);
        }
        this.mainMenuList.append(t("Nouvelle conversation", "New chat"), null);
        this.mainMenuList.append(t("Historique", "History"), null);
        this.mainMenuList.append(t("Themes", "Themes"), null);
        this.mainMenuList.append(t("Parametres", "Settings"), null);
        if (this.chatCanvas.getMessages().size() > 0) {
            this.mainMenuList.append(t("Relire dernier msg", "Read last msg"), null);
        }
        this.mainMenuList.append(t("Effacer", "Clear"), null);
        this.mainMenuList.append(t("A propos", "About"), null);
        this.mainMenuList.append(t("Quitter", "Exit"), null);
        this.mainMenuList.addCommand(this.cmdBack);
        this.mainMenuList.setCommandListener(this);
        this.display.setCurrent(this.mainMenuList);
    }

    private void showHistoryMenu() {
        this.historyEntries = this.store.listConversations();
        if (this.historyEntries.size() == 0) {
            showAlert(t("Historique", "History"), t("Aucune conversation sauvegardee.", "No saved conversations."), AlertType.INFO);
            return;
        }
        this.historyList = new List(t("Historique", "History"), List.IMPLICIT);
        for (int i = 0; i < this.historyEntries.size(); i++) {
            Store.ConvEntry entry = (Store.ConvEntry) this.historyEntries.elementAt(i);
            String title = this.store.noAccents ? TextUtil.stripAccents(entry.title) : entry.title;
            this.historyList.append(title, null);
        }
        this.historyList.addCommand(this.cmdBack);
        this.historyList.setCommandListener(this);
        this.display.setCurrent(this.historyList);
    }

    private void showConvActions(int idx) {
        this.actionConvIndex = idx;
        Store.ConvEntry entry = (Store.ConvEntry) this.historyEntries.elementAt(idx);
        String title = this.store.noAccents ? TextUtil.stripAccents(entry.title) : entry.title;
        this.convActionList = new List(title, List.IMPLICIT);
        this.convActionList.append(t("Charger", "Load"), null);
        this.convActionList.append(t("Renommer", "Rename"), null);
        this.convActionList.append(t("Supprimer", "Delete"), null);
        this.convActionList.addCommand(this.cmdBack);
        this.convActionList.setCommandListener(this);
        this.display.setCurrent(this.convActionList);
    }

    private void showThemesMenu() {
        this.themeList = new List(t("Themes", "Themes"), List.IMPLICIT);
        boolean en = this.store.isEnglish();
        for (int i = 0; i < Theme.COUNT; i++) {
            String prefix = (this.store.theme == i) ? "* " : "  ";
            this.themeList.append(prefix + Theme.getName(i, en), null);
        }
        this.themeList.setSelectedIndex(this.store.theme, true);
        this.themeList.addCommand(this.cmdBack);
        this.themeList.setCommandListener(this);
        this.display.setCurrent(this.themeList);
    }

    private void showSettingsMenu(int selectIdx) {
        this.settingsList = new List(t("Parametres", "Settings"), List.IMPLICIT);
        this.settingsList.append(t("Langue: ", "Language: ") + (this.store.isEnglish() ? "EN" : "FR"), null);

        String speedVal;
        if (this.store.typeSpeed == Store.SPEED_INSTANT) {
            speedVal = t("Instant", "Instant");
        } else if (this.store.typeSpeed == Store.SPEED_SLOW) {
            speedVal = t("Lent", "Slow");
        } else {
            speedVal = t("Rapide", "Fast");
        }
        this.settingsList.append(t("Machine a ecrire: ", "Typewriter: ") + speedVal, null);
        this.settingsList.append(t("Sans accents: ", "No accents: ") + (this.store.noAccents ? t("Oui", "Yes") : t("Non", "No")), null);
        this.settingsList.append(t("Reponse: ", "Reply size: ") + (this.store.respLen == Store.LEN_MEDIUM ? t("Moyenne", "Medium") : t("Courte", "Short")), null);
        this.settingsList.append(t("Police: ", "Font: ") + (this.store.fontSize == Store.FONT_MEDIUM ? t("Moyenne", "Medium") : t("Petite", "Small")), null);
        this.settingsList.append(t("Vibration: ", "Vibrate: ") + (this.store.vibrate ? t("Oui", "Yes") : t("Non", "No")), null);
        this.settingsList.append(t("Son: ", "Sound: ") + (this.store.sound ? t("Oui", "Yes") : t("Non", "No")), null);
        this.settingsList.append(t("URL Proxy...", "Proxy URL..."), null);
        this.settingsList.append(t("Tester connexion", "Test connection"), null);

        if (selectIdx >= 0 && selectIdx < this.settingsList.size()) {
            this.settingsList.setSelectedIndex(selectIdx, true);
        }
        this.settingsList.addCommand(this.cmdBack);
        this.settingsList.setCommandListener(this);
        this.display.setCurrent(this.settingsList);
    }

    private void showAlert(String title, String text, AlertType type) {
        Alert a = new Alert(title, text, null, type);
        a.setTimeout(2500);
        this.display.setCurrent(a, this.chatCanvas);
    }

    private void sendUserMessage(String text, boolean isRetry) {
        if (this.requestInFlight) {
            return;
        }
        String trimmed = (text != null) ? text.trim() : "";
        if (trimmed.length() == 0) {
            return;
        }
        this.lastUserMessage = trimmed;
        this.requestInFlight = true;

        // Construire l'historique AVANT d'ajouter le nouveau message
        Vector histSnapshot = new Vector();
        Vector currentMsgs = this.chatCanvas.getMessages();
        for (int i = 0; i < currentMsgs.size(); i++) {
            histSnapshot.addElement(currentMsgs.elementAt(i));
        }

        if (!isRetry) {
            this.chatCanvas.addUserMessage(trimmed);
            if (this.currentConvTitle == null) {
                this.currentConvTitle = TextUtil.makeTitle(trimmed);
            }
            this.currentConvId = this.store.saveConversation(
                    this.currentConvId,
                    this.currentConvTitle,
                    this.chatCanvas.getMessages());
        }

        this.chatCanvas.setStatus(ChatCanvas.STATUS_THINKING, false);

        final String sentText = trimmed;
        NetClient.sendChat(
                this.store.proxyUrl,
                sentText,
                histSnapshot,
                this.store.isEnglish(),
                this.store.getMaxResponseLength(),
                new NetClient.NetListener() {
                    public void onSuccess(final String content) {
                        display.callSerially(new Runnable() {
                            public void run() {
                                requestInFlight = false;
                                chatCanvas.setStatus(ChatCanvas.STATUS_ONLINE, false);
                                chatCanvas.addAiMessage(content, true);
                                currentConvId = store.saveConversation(
                                        currentConvId,
                                        currentConvTitle,
                                        chatCanvas.getMessages());
                                notifyUserFeedback(false);
                            }
                        });
                    }

                    public void onError(final String err) {
                        display.callSerially(new Runnable() {
                            public void run() {
                                requestInFlight = false;
                                chatCanvas.setStatus(ChatCanvas.STATUS_ERROR, true);
                                chatCanvas.addErrorMessage(err);
                                notifyUserFeedback(true);
                            }
                        });
                    }
                });
    }

    public void retryLastMessage() {
        if (this.lastUserMessage != null && !this.requestInFlight) {
            sendUserMessage(this.lastUserMessage, true);
        }
    }

    private void notifyUserFeedback(boolean isError) {
        if (this.store.vibrate) {
            try {
                this.display.vibrate(isError ? 70 : 35);
            } catch (Throwable t) {
            }
        }
        if (this.store.sound) {
            try {
                AlertType type = isError ? AlertType.ERROR : AlertType.CONFIRMATION;
                type.playSound(this.display);
            } catch (Throwable t) {
            }
        }
    }

    private void startNewConversation() {
        this.currentConvId = -1;
        this.currentConvTitle = null;
        this.lastUserMessage = null;
        this.chatCanvas.setMessages(new Vector());
        this.chatCanvas.setMode(ChatCanvas.MODE_CHAT);
    }

    private void testProxyPing() {
        showAlert(t("Connexion", "Connection"), t("Test en cours...", "Testing..."), AlertType.INFO);
        NetClient.ping(this.store.proxyUrl, this.store.isEnglish(), new NetClient.NetListener() {
            public void onSuccess(String content) {
                display.callSerially(new Runnable() {
                    public void run() {
                        showAlert(t("Connexion", "Connection"), t("Proxy OK !", "Proxy OK!"), AlertType.CONFIRMATION);
                    }
                });
            }

            public void onError(final String err) {
                display.callSerially(new Runnable() {
                    public void run() {
                        showAlert(t("Erreur", "Error"), err, AlertType.ERROR);
                    }
                });
            }
        });
    }

    public void commandAction(Command c, Displayable d) {
        if (d == this.composeBox) {
            if (c == this.cmdSend) {
                String msg = this.composeBox.getString();
                this.display.setCurrent(this.chatCanvas);
                this.chatCanvas.setMode(ChatCanvas.MODE_CHAT);
                sendUserMessage(msg, false);
            } else {
                this.display.setCurrent(this.chatCanvas);
            }
            return;
        }

        if (d == this.proxyBox) {
            if (c == this.cmdSaveProxy) {
                String url = this.proxyBox.getString().trim();
                if (url.length() > 0) {
                    this.store.proxyUrl = url;
                }
                this.store.configured = true;
                this.store.saveSettings();
            } else if (!this.store.configured) {
                this.store.configured = true;
                this.store.saveSettings();
            }
            this.display.setCurrent(this.chatCanvas);
            return;
        }

        if (d == this.renameBox) {
            if (c == this.cmdSaveRename && this.actionConvIndex >= 0 && this.actionConvIndex < this.historyEntries.size()) {
                Store.ConvEntry entry = (Store.ConvEntry) this.historyEntries.elementAt(this.actionConvIndex);
                String newTitle = this.renameBox.getString().trim();
                if (newTitle.length() > 0) {
                    this.store.renameConversation(entry.recordId, newTitle);
                    if (entry.recordId == this.currentConvId) {
                        this.currentConvTitle = TextUtil.makeTitle(newTitle);
                    }
                }
            }
            showHistoryMenu();
            return;
        }

        if (c == this.cmdBack) {
            if (d == this.convActionList) {
                showHistoryMenu();
            } else {
                this.display.setCurrent(this.chatCanvas);
            }
            return;
        }

        if (d == this.mainMenuList && c == List.SELECT_COMMAND) {
            handleMainMenuSelection(this.mainMenuList.getSelectedIndex());
        } else if (d == this.historyList && c == List.SELECT_COMMAND) {
            int idx = this.historyList.getSelectedIndex();
            if (idx >= 0 && idx < this.historyEntries.size()) {
                showConvActions(idx);
            }
        } else if (d == this.convActionList && c == List.SELECT_COMMAND) {
            handleConvAction(this.convActionList.getSelectedIndex());
        } else if (d == this.themeList && c == List.SELECT_COMMAND) {
            int idx = this.themeList.getSelectedIndex();
            if (idx >= 0 && idx < Theme.COUNT) {
                this.store.theme = idx;
                this.store.saveSettings();
                this.chatCanvas.repaint();
            }
            this.display.setCurrent(this.chatCanvas);
        } else if (d == this.settingsList && c == List.SELECT_COMMAND) {
            handleSettingsSelection(this.settingsList.getSelectedIndex());
        }
    }

    private void handleMainMenuSelection(int idx) {
        int offset = 0;
        if (this.chatCanvas.canRetry()) {
            if (idx == 0) {
                this.display.setCurrent(this.chatCanvas);
                retryLastMessage();
                return;
            }
            offset = 1;
        }
        int item = idx - offset;
        boolean hasMsgs = this.chatCanvas.getMessages().size() > 0;

        if (item == 0) {
            startNewConversation();
            this.display.setCurrent(this.chatCanvas);
        } else if (item == 1) {
            showHistoryMenu();
        } else if (item == 2) {
            showThemesMenu();
        } else if (item == 3) {
            showSettingsMenu(0);
        } else if (hasMsgs && item == 4) {
            this.chatCanvas.openReader(this.chatCanvas.getMessages().size() - 1);
            this.display.setCurrent(this.chatCanvas);
        } else if ((hasMsgs && item == 5) || (!hasMsgs && item == 4)) {
            this.currentConvId = -1;
            this.currentConvTitle = null;
            this.chatCanvas.setMessages(new Vector());
            this.lastUserMessage = null;
            this.display.setCurrent(this.chatCanvas);
        } else if ((hasMsgs && item == 6) || (!hasMsgs && item == 5)) {
            this.chatCanvas.setMode(ChatCanvas.MODE_ABOUT);
            this.display.setCurrent(this.chatCanvas);
        } else {
            destroyApp(true);
            notifyDestroyed();
        }
    }

    private void handleConvAction(int actionIdx) {
        if (this.actionConvIndex < 0 || this.actionConvIndex >= this.historyEntries.size()) {
            this.display.setCurrent(this.chatCanvas);
            return;
        }
        Store.ConvEntry entry = (Store.ConvEntry) this.historyEntries.elementAt(this.actionConvIndex);
        if (actionIdx == 0) {
            // Charger
            Vector msgs = this.store.loadConversation(entry.recordId);
            this.currentConvId = entry.recordId;
            this.currentConvTitle = entry.title;
            this.lastUserMessage = null;
            this.chatCanvas.setMessages(msgs);
            this.chatCanvas.setMode(ChatCanvas.MODE_CHAT);
            this.display.setCurrent(this.chatCanvas);
        } else if (actionIdx == 1) {
            // Renommer
            openRenameBox(entry.title);
        } else if (actionIdx == 2) {
            // Supprimer
            this.store.deleteConversation(entry.recordId);
            if (entry.recordId == this.currentConvId) {
                this.currentConvId = -1;
                this.currentConvTitle = null;
            }
            showHistoryMenu();
        }
    }

    private void handleSettingsSelection(int idx) {
        if (idx < 0 || idx > 8) {
            return;
        }
        if (idx == 0) {
            this.store.lang = (this.store.lang == Store.LANG_FR) ? Store.LANG_EN : Store.LANG_FR;
        } else if (idx == 1) {
            this.store.typeSpeed = (this.store.typeSpeed + 1) % 3;
        } else if (idx == 2) {
            this.store.noAccents = !this.store.noAccents;
        } else if (idx == 3) {
            this.store.respLen = (this.store.respLen == Store.LEN_SHORT) ? Store.LEN_MEDIUM : Store.LEN_SHORT;
        } else if (idx == 4) {
            this.store.fontSize = (this.store.fontSize == Store.FONT_SMALL) ? Store.FONT_MEDIUM : Store.FONT_SMALL;
        } else if (idx == 5) {
            this.store.vibrate = !this.store.vibrate;
        } else if (idx == 6) {
            this.store.sound = !this.store.sound;
        } else if (idx == 7) {
            openProxyBox(false);
            return;
        } else if (idx == 8) {
            testProxyPing();
            return;
        }
        this.store.saveSettings();
        this.chatCanvas.applySettings();
        showSettingsMenu(idx);
    }
}
