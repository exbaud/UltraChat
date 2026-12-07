package com.exbaud.ultrachat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Vector;
import javax.microedition.rms.RecordEnumeration;
import javax.microedition.rms.RecordStore;
import javax.microedition.rms.RecordStoreException;

public class Store {
    public static final String DEFAULT_PROXY_URL = "http://votre-proxy.example.com";
    public static final int MAX_CONVS = 5;
    public static final int MAX_MSGS = 30;

    private static final String RS_CFG = "UC_CFG";
    private static final String RS_HIST = "UC_HIST";

    public static final int LANG_FR = 0;
    public static final int LANG_EN = 1;

    public static final int SPEED_FAST = 0;    // 20 ms
    public static final int SPEED_SLOW = 1;    // 45 ms
    public static final int SPEED_INSTANT = 2; // 0 ms

    public static final int LEN_SHORT = 0;     // 250 chars
    public static final int LEN_MEDIUM = 1;    // 500 chars

    public static final int FONT_SMALL = 0;
    public static final int FONT_MEDIUM = 1;

    public String proxyUrl;
    public boolean configured;
    public int lang;
    public int theme;
    public int typeSpeed;
    public boolean noAccents;
    public int respLen;
    public int fontSize;
    public boolean vibrate;
    public boolean sound;

    public static class ConvEntry {
        public int recordId;
        public String title;
        public long timestamp;

        public ConvEntry(int recordId, String title, long timestamp) {
            this.recordId = recordId;
            this.title = title;
            this.timestamp = timestamp;
        }
    }

    public Store() {
        resetDefaults();
    }

    public void resetDefaults() {
        this.proxyUrl = DEFAULT_PROXY_URL;
        this.configured = false;
        this.lang = LANG_FR;
        this.theme = Theme.THEME_DARK;
        this.typeSpeed = SPEED_FAST;
        this.noAccents = false;
        this.respLen = LEN_SHORT;
        this.fontSize = FONT_SMALL;
        this.vibrate = true;
        this.sound = false;
    }

    public int getTypewriterDelayMs() {
        if (this.typeSpeed == SPEED_INSTANT) {
            return 0;
        }
        if (this.typeSpeed == SPEED_SLOW) {
            return 45;
        }
        return 20;
    }

    public int getMaxResponseLength() {
        return (this.respLen == LEN_MEDIUM) ? 500 : 250;
    }

    public boolean isEnglish() {
        return this.lang == LANG_EN;
    }

    public void loadSettings() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(RS_CFG, false);
            if (rs.getNumRecords() >= 1) {
                byte[] data = rs.getRecord(1);
                if (data != null && data.length > 0) {
                    DataInputStream dis = new DataInputStream(new ByteArrayInputStream(data));
                    this.proxyUrl = dis.readUTF();
                    this.configured = dis.readBoolean();
                    this.lang = dis.readInt();
                    this.theme = dis.readInt();
                    this.typeSpeed = dis.readInt();
                    this.noAccents = dis.readBoolean();
                    this.respLen = dis.readInt();
                    this.fontSize = dis.readInt();
                    this.vibrate = dis.readBoolean();
                    this.sound = dis.readBoolean();
                    dis.close();
                }
            }
        } catch (Throwable t) {
            // Premier lancement ou RMS indisponible : valeurs par defaut
        } finally {
            closeQuietly(rs);
        }
    }

    public boolean saveSettings() {
        RecordStore rs = null;
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            DataOutputStream dos = new DataOutputStream(baos);
            dos.writeUTF(this.proxyUrl != null ? this.proxyUrl : DEFAULT_PROXY_URL);
            dos.writeBoolean(this.configured);
            dos.writeInt(this.lang);
            dos.writeInt(this.theme);
            dos.writeInt(this.typeSpeed);
            dos.writeBoolean(this.noAccents);
            dos.writeInt(this.respLen);
            dos.writeInt(this.fontSize);
            dos.writeBoolean(this.vibrate);
            dos.writeBoolean(this.sound);
            dos.flush();
            byte[] bytes = baos.toByteArray();
            dos.close();

            rs = RecordStore.openRecordStore(RS_CFG, true);
            if (rs.getNumRecords() == 0) {
                rs.addRecord(bytes, 0, bytes.length);
            } else {
                rs.setRecord(1, bytes, 0, bytes.length);
            }
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            closeQuietly(rs);
        }
    }

    public Vector listConversations() {
        Vector list = new Vector();
        RecordStore rs = null;
        RecordEnumeration re = null;
        try {
            rs = RecordStore.openRecordStore(RS_HIST, true);
            re = rs.enumerateRecords(null, null, false);
            while (re.hasNextElement()) {
                int id = re.nextRecordId();
                byte[] data = rs.getRecord(id);
                if (data != null && data.length > 0) {
                    DataInputStream dis = new DataInputStream(new ByteArrayInputStream(data));
                    long ts = dis.readLong();
                    String title = dis.readUTF();
                    dis.close();
                    list.addElement(new ConvEntry(id, title, ts));
                }
            }
            // Tri par timestamp decroissant (le plus recent en haut)
            for (int i = 0; i < list.size() - 1; i++) {
                for (int j = i + 1; j < list.size(); j++) {
                    ConvEntry a = (ConvEntry) list.elementAt(i);
                    ConvEntry b = (ConvEntry) list.elementAt(j);
                    if (b.timestamp > a.timestamp) {
                        list.setElementAt(b, i);
                        list.setElementAt(a, j);
                    }
                }
            }
        } catch (Throwable t) {
            // RMS non disponible ou plein
        } finally {
            if (re != null) {
                try {
                    re.destroy();
                } catch (Throwable t) {
                }
            }
            closeQuietly(rs);
        }
        return list;
    }

    public int saveConversation(int existingRecordId, String title, Vector messages) {
        if (messages == null || messages.size() == 0) {
            return existingRecordId;
        }
        RecordStore rs = null;
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            DataOutputStream dos = new DataOutputStream(baos);
            dos.writeLong(System.currentTimeMillis());
            dos.writeUTF(title != null && title.length() > 0 ? title : "Conversation");

            int count = messages.size();
            if (count > MAX_MSGS) {
                count = MAX_MSGS;
            }
            int startIdx = messages.size() - count;
            dos.writeInt(count);
            for (int i = startIdx; i < messages.size(); i++) {
                Message m = (Message) messages.elementAt(i);
                dos.writeBoolean(m.isUser);
                dos.writeUTF(m.text != null ? m.text : "");
            }
            dos.flush();
            byte[] bytes = baos.toByteArray();
            dos.close();

            rs = RecordStore.openRecordStore(RS_HIST, true);
            if (existingRecordId > 0) {
                try {
                    rs.setRecord(existingRecordId, bytes, 0, bytes.length);
                    return existingRecordId;
                } catch (RecordStoreException rse) {
                    // L'enregistrement n'existe plus, on en cree un nouveau
                }
            }

            // Limiter a MAX_CONVS conversations dans RMS
            pruneOldestIfNeeded(rs);
            return rs.addRecord(bytes, 0, bytes.length);
        } catch (Throwable t) {
            return existingRecordId;
        } finally {
            closeQuietly(rs);
        }
    }

    private void pruneOldestIfNeeded(RecordStore rs) {
        RecordEnumeration re = null;
        try {
            if (rs.getNumRecords() < MAX_CONVS) {
                return;
            }
            int oldestId = -1;
            long oldestTs = Long.MAX_VALUE;
            int total = 0;

            re = rs.enumerateRecords(null, null, false);
            while (re.hasNextElement()) {
                int id = re.nextRecordId();
                byte[] data = rs.getRecord(id);
                total++;
                if (data != null && data.length >= 8) {
                    DataInputStream dis = new DataInputStream(new ByteArrayInputStream(data));
                    long ts = dis.readLong();
                    dis.close();
                    if (ts < oldestTs) {
                        oldestTs = ts;
                        oldestId = id;
                    }
                }
            }
            if (total >= MAX_CONVS && oldestId > 0) {
                rs.deleteRecord(oldestId);
            }
        } catch (Throwable t) {
        } finally {
            if (re != null) {
                try {
                    re.destroy();
                } catch (Throwable t) {
                }
            }
        }
    }

    public Vector loadConversation(int recordId) {
        Vector msgs = new Vector();
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(RS_HIST, false);
            byte[] data = rs.getRecord(recordId);
            if (data != null && data.length > 0) {
                DataInputStream dis = new DataInputStream(new ByteArrayInputStream(data));
                dis.readLong(); // timestamp
                dis.readUTF();  // title
                int count = dis.readInt();
                if (count > MAX_MSGS) {
                    count = MAX_MSGS;
                }
                for (int i = 0; i < count; i++) {
                    boolean isUser = dis.readBoolean();
                    String txt = dis.readUTF();
                    msgs.addElement(new Message(isUser, txt));
                }
                dis.close();
            }
        } catch (Throwable t) {
        } finally {
            closeQuietly(rs);
        }
        return msgs;
    }

    public boolean renameConversation(int recordId, String newTitle) {
        if (recordId <= 0 || newTitle == null) {
            return false;
        }
        String clean = TextUtil.makeTitle(newTitle);
        Vector msgs = loadConversation(recordId);
        if (msgs.size() == 0) {
            return false;
        }
        saveConversation(recordId, clean, msgs);
        return true;
    }

    public boolean deleteConversation(int recordId) {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(RS_HIST, false);
            rs.deleteRecord(recordId);
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            closeQuietly(rs);
        }
    }

    private static void closeQuietly(RecordStore rs) {
        if (rs != null) {
            try {
                rs.closeRecordStore();
            } catch (Throwable t) {
            }
        }
    }
}
