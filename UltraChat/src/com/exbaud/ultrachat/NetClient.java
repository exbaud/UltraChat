package com.exbaud.ultrachat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Vector;
import javax.microedition.io.Connector;
import javax.microedition.io.HttpConnection;

public class NetClient {
    private static final int TIMEOUT_MS = 20000;
    private static final int MAX_RESP_BYTES = 2000;
    private static final int CHUNK_SIZE = 256;
    private static final String USER_AGENT = "UltraChat-J2ME/1.0 (MIDP-2.0; CLDC-1.1)";

    public interface NetListener {
        void onSuccess(String content);
        void onError(String message);
    }

    public static void sendChat(
            final String proxyUrl,
            final String message,
            final Vector history,
            final boolean isEnglish,
            final int maxLen,
            final NetListener listener) {

        Thread worker = new Thread(new Runnable() {
            public void run() {
                executeChat(proxyUrl, message, history, isEnglish, maxLen, listener);
            }
        });
        worker.start();
    }

    public static void ping(final String proxyUrl, final boolean isEnglish, final NetListener listener) {
        Thread worker = new Thread(new Runnable() {
            public void run() {
                executePing(proxyUrl, isEnglish, listener);
            }
        });
        worker.start();
    }

    private static String normalizeBaseUrl(String raw) {
        if (raw == null) {
            return "";
        }
        String url = raw.trim();
        if (url.length() == 0) {
            return "";
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "http://" + url;
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    private static String buildCompactHistory(Vector history) {
        if (history == null || history.size() == 0) {
            return "";
        }
        // Envoyer les 6 derniers echanges (12 messages max)
        int maxItems = 12;
        int start = history.size() - maxItems;
        if (start < 0) {
            start = 0;
        }
        StringBuffer sb = new StringBuffer();
        for (int i = start; i < history.size(); i++) {
            Message m = (Message) history.elementAt(i);
            if (m.isError || m.text == null || m.text.length() == 0) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\u0001');
            }
            sb.append(m.isUser ? "U:" : "A:");
            String clean = TextUtil.sanitizeSeparator(m.text.replace('\n', ' ').replace('\r', ' '));
            if (clean.length() > 220) {
                clean = clean.substring(0, 220);
            }
            sb.append(clean);
        }
        String out = sb.toString();
        if (out.length() > 1400) {
            out = out.substring(out.length() - 1400);
        }
        return out;
    }

    private static void executeChat(
            String proxyUrl,
            String message,
            Vector history,
            boolean isEnglish,
            int maxLen,
            NetListener listener) {

        String base = normalizeBaseUrl(proxyUrl);
        if (base.length() == 0) {
            listener.onError(isEnglish ? "Proxy URL missing" : "URL proxy manquante");
            return;
        }
        String endpoint = base + "/chat";

        String histStr = buildCompactHistory(history);
        StringBuffer bodyBuf = new StringBuffer();
        bodyBuf.append("m=").append(TextUtil.urlEncode(message));
        bodyBuf.append("&h=").append(TextUtil.urlEncode(histStr));
        bodyBuf.append("&l=").append(isEnglish ? "en" : "fr");
        bodyBuf.append("&n=").append(maxLen);
        byte[] postBytes = TextUtil.toUtf8Bytes(bodyBuf.toString());

        final HttpConnection[] connHolder = new HttpConnection[1];
        final InputStream[] inHolder = new InputStream[1];
        final OutputStream[] outHolder = new OutputStream[1];
        final boolean[] stateFlags = new boolean[2]; // [0] = done, [1] = timedOut

        startWatchdog(connHolder, inHolder, outHolder, stateFlags);

        try {
            HttpConnection conn = (HttpConnection) Connector.open(endpoint, Connector.READ_WRITE, true);
            connHolder[0] = conn;

            conn.setRequestMethod(HttpConnection.POST);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            conn.setRequestProperty("Content-Length", Integer.toString(postBytes.length));
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Connection", "close");

            OutputStream os = conn.openOutputStream();
            outHolder[0] = os;
            os.write(postBytes);
            os.flush();
            os.close();
            outHolder[0] = null;

            int code = conn.getResponseCode();
            InputStream is = conn.openInputStream();
            inHolder[0] = is;

            String rawResp = readStreamLimited(is);
            stateFlags[0] = true;

            if (stateFlags[1]) {
                listener.onError(isEnglish ? "Timeout (20s)" : "Delai depasse (20s)");
                return;
            }
            if (rawResp.length() == 0) {
                if (code != HttpConnection.HTTP_OK) {
                    listener.onError((isEnglish ? "HTTP error " : "Erreur HTTP ") + code);
                } else {
                    listener.onError(isEnglish ? "Empty response" : "Reponse vide");
                }
                return;
            }

            parseProtocolResponse(rawResp, code, isEnglish, listener);
        } catch (SecurityException se) {
            stateFlags[0] = true;
            listener.onError(isEnglish ? "Network permission denied" : "Acces reseau refuse");
        } catch (IOException ioe) {
            stateFlags[0] = true;
            if (stateFlags[1]) {
                listener.onError(isEnglish ? "Timeout (20s)" : "Delai depasse (20s)");
            } else {
                listener.onError(isEnglish ? "No network / connection failed" : "Pas de reseau ou serveur inaccessible");
            }
        } catch (Throwable t) {
            stateFlags[0] = true;
            listener.onError(isEnglish ? "Connection error" : "Erreur de connexion");
        } finally {
            stateFlags[0] = true;
            closeResources(connHolder, inHolder, outHolder);
        }
    }

    private static void executePing(String proxyUrl, boolean isEnglish, NetListener listener) {
        String base = normalizeBaseUrl(proxyUrl);
        if (base.length() == 0) {
            listener.onError(isEnglish ? "Proxy URL missing" : "URL proxy manquante");
            return;
        }
        String endpoint = base + "/ping";

        final HttpConnection[] connHolder = new HttpConnection[1];
        final InputStream[] inHolder = new InputStream[1];
        final OutputStream[] outHolder = new OutputStream[1];
        final boolean[] stateFlags = new boolean[2];

        startWatchdog(connHolder, inHolder, outHolder, stateFlags);

        try {
            HttpConnection conn = (HttpConnection) Connector.open(endpoint, Connector.READ, true);
            connHolder[0] = conn;
            conn.setRequestMethod(HttpConnection.GET);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Connection", "close");

            int code = conn.getResponseCode();
            InputStream is = conn.openInputStream();
            inHolder[0] = is;

            String body = readStreamLimited(is).trim();
            stateFlags[0] = true;

            if (stateFlags[1]) {
                listener.onError(isEnglish ? "Timeout (20s)" : "Delai depasse (20s)");
            } else if (code == HttpConnection.HTTP_OK && body.startsWith("OK")) {
                listener.onSuccess("OK");
            } else {
                listener.onError((isEnglish ? "Server status: " : "Statut serveur: ") + code);
            }
        } catch (SecurityException se) {
            stateFlags[0] = true;
            listener.onError(isEnglish ? "Network permission denied" : "Acces reseau refuse");
        } catch (Throwable t) {
            stateFlags[0] = true;
            if (stateFlags[1]) {
                listener.onError(isEnglish ? "Timeout (20s)" : "Delai depasse (20s)");
            } else {
                listener.onError(isEnglish ? "Cannot reach proxy" : "Proxy injoignable");
            }
        } finally {
            stateFlags[0] = true;
            closeResources(connHolder, inHolder, outHolder);
        }
    }

    private static void startWatchdog(
            final HttpConnection[] connHolder,
            final InputStream[] inHolder,
            final OutputStream[] outHolder,
            final boolean[] stateFlags) {

        Thread watchdog = new Thread(new Runnable() {
            public void run() {
                long start = System.currentTimeMillis();
                while (!stateFlags[0]) {
                    if (System.currentTimeMillis() - start >= TIMEOUT_MS) {
                        stateFlags[1] = true;
                        closeResources(connHolder, inHolder, outHolder);
                        break;
                    }
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException ie) {
                        break;
                    }
                }
            }
        });
        watchdog.start();
    }

    private static String readStreamLimited(InputStream is) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[CHUNK_SIZE];
        int total = 0;
        while (total < MAX_RESP_BYTES) {
            int maxToRead = CHUNK_SIZE;
            if (total + maxToRead > MAX_RESP_BYTES) {
                maxToRead = MAX_RESP_BYTES - total;
            }
            int n = is.read(buf, 0, maxToRead);
            if (n == -1) {
                break;
            }
            if (n > 0) {
                baos.write(buf, 0, n);
                total += n;
            }
        }
        byte[] all = baos.toByteArray();
        return TextUtil.decodeUtf8(all, all.length);
    }

    private static void parseProtocolResponse(String raw, int httpCode, boolean isEnglish, NetListener listener) {
        int nl = raw.indexOf('\n');
        String firstLine;
        String rest;
        if (nl == -1) {
            firstLine = raw.trim();
            rest = "";
        } else {
            firstLine = raw.substring(0, nl).trim();
            rest = raw.substring(nl + 1).trim();
        }
        if (firstLine.endsWith("\r")) {
            firstLine = firstLine.substring(0, firstLine.length() - 1);
        }

        if ("OK".equals(firstLine)) {
            if (rest.length() == 0) {
                listener.onError(isEnglish ? "Empty response" : "Reponse vide");
            } else {
                listener.onSuccess(rest);
            }
        } else if ("ERR".equals(firstLine)) {
            listener.onError(rest.length() > 0 ? rest : (isEnglish ? "Server error" : "Erreur serveur"));
        } else if (httpCode != HttpConnection.HTTP_OK) {
            listener.onError((isEnglish ? "Server error " : "Erreur serveur ") + httpCode);
        } else {
            listener.onError(isEnglish ? "Invalid proxy response" : "Reponse proxy invalide");
        }
    }

    private static void closeResources(
            HttpConnection[] connHolder,
            InputStream[] inHolder,
            OutputStream[] outHolder) {
        if (outHolder[0] != null) {
            try {
                outHolder[0].close();
            } catch (Throwable t) {
            }
            outHolder[0] = null;
        }
        if (inHolder[0] != null) {
            try {
                inHolder[0].close();
            } catch (Throwable t) {
            }
            inHolder[0] = null;
        }
        if (connHolder[0] != null) {
            try {
                connHolder[0].close();
            } catch (Throwable t) {
            }
            connHolder[0] = null;
        }
    }
}
