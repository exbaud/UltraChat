package com.exbaud.ultrachat;

import java.io.ByteArrayOutputStream;
import java.io.UnsupportedEncodingException;
import java.util.Vector;
import javax.microedition.lcdui.Font;

public class TextUtil {
    private static final char[] HEX = {
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'A', 'B', 'C', 'D', 'E', 'F'
    };

    public static String stripAccents(String s) {
        if (s == null || s.length() == 0) {
            return "";
        }
        int len = s.length();
        boolean needsStrip = false;
        for (int i = 0; i < len; i++) {
            if (s.charAt(i) >= 128) {
                needsStrip = true;
                break;
            }
        }
        if (!needsStrip) {
            return s;
        }

        StringBuffer sb = new StringBuffer(len);
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            if (c < 128) {
                sb.append(c);
            } else {
                sb.append(mapChar(c));
            }
        }
        return sb.toString();
    }

    private static String mapChar(char c) {
        switch (c) {
            case '\u00e0': case '\u00e1': case '\u00e2': case '\u00e3': case '\u00e4': case '\u00e5':
                return "a";
            case '\u00c0': case '\u00c1': case '\u00c2': case '\u00c3': case '\u00c4': case '\u00c5':
                return "A";
            case '\u00e6':
                return "ae";
            case '\u00c6':
                return "AE";
            case '\u00e7':
                return "c";
            case '\u00c7':
                return "C";
            case '\u00e8': case '\u00e9': case '\u00ea': case '\u00eb':
                return "e";
            case '\u00c8': case '\u00c9': case '\u00ca': case '\u00cb':
                return "E";
            case '\u00ec': case '\u00ed': case '\u00ee': case '\u00ef':
                return "i";
            case '\u00cc': case '\u00cd': case '\u00ce': case '\u00cf':
                return "I";
            case '\u00f1':
                return "n";
            case '\u00d1':
                return "N";
            case '\u00f2': case '\u00f3': case '\u00f4': case '\u00f5': case '\u00f6': case '\u00f8':
                return "o";
            case '\u00d2': case '\u00d3': case '\u00d4': case '\u00d5': case '\u00d6': case '\u00d8':
                return "O";
            case '\u0153':
                return "oe";
            case '\u0152':
                return "OE";
            case '\u00f9': case '\u00fa': case '\u00fb': case '\u00fc':
                return "u";
            case '\u00d9': case '\u00da': case '\u00db': case '\u00dc':
                return "U";
            case '\u00fd': case '\u00ff':
                return "y";
            case '\u00dd':
                return "Y";
            case '\u00df':
                return "ss";
            case '\u2018': case '\u2019': case '\u201a':
                return "'";
            case '\u201c': case '\u201d': case '\u00ab': case '\u00bb':
                return "\"";
            case '\u2013': case '\u2014':
                return "-";
            case '\u2026':
                return "...";
            case '\u20ac':
                return "EUR";
            case '\u00a0':
                return " ";
            default:
                return "?";
        }
    }

    public static byte[] toUtf8Bytes(String s) {
        if (s == null) {
            return new byte[0];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(s.length());
        int len = s.length();
        for (int i = 0; i < len; i++) {
            int c = s.charAt(i);
            if (c < 0x80) {
                out.write(c);
            } else if (c < 0x800) {
                out.write(0xC0 | (c >> 6));
                out.write(0x80 | (c & 0x3F));
            } else {
                out.write(0xE0 | (c >> 12));
                out.write(0x80 | ((c >> 6) & 0x3F));
                out.write(0x80 | (c & 0x3F));
            }
        }
        return out.toByteArray();
    }

    public static String urlEncode(String s) {
        if (s == null || s.length() == 0) {
            return "";
        }
        byte[] bytes = toUtf8Bytes(s);
        StringBuffer sb = new StringBuffer(bytes.length * 2);
        for (int i = 0; i < bytes.length; i++) {
            int b = bytes[i] & 0xFF;
            if ((b >= 'a' && b <= 'z')
                    || (b >= 'A' && b <= 'Z')
                    || (b >= '0' && b <= '9')
                    || b == '-' || b == '_' || b == '.' || b == '~') {
                sb.append((char) b);
            } else if (b == ' ') {
                sb.append('+');
            } else {
                sb.append('%');
                sb.append(HEX[(b >> 4) & 0x0F]);
                sb.append(HEX[b & 0x0F]);
            }
        }
        return sb.toString();
    }

    public static String decodeUtf8(byte[] data, int len) {
        if (data == null || len <= 0) {
            return "";
        }
        try {
            return new String(data, 0, len, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            try {
                // Repli manuel UTF-8 si l'appareil ne supporte pas "UTF-8"
                return manualDecodeUtf8(data, len);
            } catch (Throwable t) {
                try {
                    return new String(data, 0, len, "ISO-8859-1");
                } catch (UnsupportedEncodingException e2) {
                    return new String(data, 0, len);
                }
            }
        }
    }

    private static String manualDecodeUtf8(byte[] data, int len) {
        StringBuffer sb = new StringBuffer(len);
        int i = 0;
        while (i < len) {
            int b1 = data[i++] & 0xFF;
            if ((b1 & 0x80) == 0) {
                sb.append((char) b1);
            } else if ((b1 & 0xE0) == 0xC0 && i < len) {
                int b2 = data[i++] & 0xFF;
                sb.append((char) (((b1 & 0x1F) << 6) | (b2 & 0x3F)));
            } else if ((b1 & 0xF0) == 0xE0 && i + 1 < len) {
                int b2 = data[i++] & 0xFF;
                int b3 = data[i++] & 0xFF;
                sb.append((char) (((b1 & 0x0F) << 12) | ((b2 & 0x3F) << 6) | (b3 & 0x3F)));
            } else {
                sb.append((char) b1);
            }
        }
        return sb.toString();
    }

    public static String[] wrapText(String text, Font font, int maxWidth) {
        if (text == null || text.length() == 0) {
            return new String[] { "" };
        }
        if (maxWidth < 20) {
            maxWidth = 20;
        }

        Vector lines = new Vector();
        int len = text.length();
        int start = 0;

        while (start <= len) {
            int nl = text.indexOf('\n', start);
            String paragraph;
            if (nl == -1) {
                paragraph = text.substring(start);
                start = len + 1;
            } else {
                paragraph = text.substring(start, nl);
                start = nl + 1;
            }
            // Nettoyer \r eventuel
            if (paragraph.length() > 0 && paragraph.charAt(paragraph.length() - 1) == '\r') {
                paragraph = paragraph.substring(0, paragraph.length() - 1);
            }
            wrapParagraph(paragraph, font, maxWidth, lines);
        }

        if (lines.size() == 0) {
            return new String[] { "" };
        }
        String[] result = new String[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            result[i] = (String) lines.elementAt(i);
        }
        return result;
    }

    private static void wrapParagraph(String p, Font font, int maxWidth, Vector out) {
        if (p.length() == 0) {
            out.addElement("");
            return;
        }
        int len = p.length();
        int pos = 0;
        StringBuffer line = new StringBuffer();

        while (pos < len) {
            // Sauter les espaces au debut d'une nouvelle ligne
            if (line.length() == 0) {
                while (pos < len && p.charAt(pos) == ' ') {
                    pos++;
                }
                if (pos >= len) {
                    break;
                }
            }

            int spaceIdx = p.indexOf(' ', pos);
            String word;
            if (spaceIdx == -1) {
                word = p.substring(pos);
                pos = len;
            } else {
                word = p.substring(pos, spaceIdx);
                pos = spaceIdx + 1;
            }

            if (word.length() == 0) {
                continue;
            }

            if (line.length() == 0) {
                if (font.stringWidth(word) <= maxWidth) {
                    line.append(word);
                } else {
                    // Mot plus large que la bulle : decoupe caractere par caractere
                    breakLongWord(word, font, maxWidth, line, out);
                }
            } else {
                String candidate = line.toString() + " " + word;
                if (font.stringWidth(candidate) <= maxWidth) {
                    line.append(' ');
                    line.append(word);
                } else {
                    out.addElement(line.toString());
                    line.setLength(0);
                    if (font.stringWidth(word) <= maxWidth) {
                        line.append(word);
                    } else {
                        breakLongWord(word, font, maxWidth, line, out);
                    }
                }
            }
        }

        if (line.length() > 0) {
            out.addElement(line.toString());
        }
    }

    private static void breakLongWord(String word, Font font, int maxWidth, StringBuffer currentLine, Vector out) {
        int wLen = word.length();
        for (int i = 0; i < wLen; i++) {
            char c = word.charAt(i);
            String test = currentLine.toString() + c;
            if (currentLine.length() > 0 && font.stringWidth(test) > maxWidth) {
                out.addElement(currentLine.toString());
                currentLine.setLength(0);
            }
            currentLine.append(c);
        }
    }

    public static String makeTitle(String firstMsg) {
        if (firstMsg == null) {
            return "Conversation";
        }
        String clean = firstMsg.replace('\n', ' ').replace('\r', ' ').trim();
        if (clean.length() == 0) {
            return "Conversation";
        }
        if (clean.length() > 30) {
            return clean.substring(0, 30);
        }
        return clean;
    }

    public static String sanitizeSeparator(String s) {
        if (s == null) {
            return "";
        }
        return s.replace('\u0001', ' ');
    }
}
