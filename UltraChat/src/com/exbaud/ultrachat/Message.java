package com.exbaud.ultrachat;

import javax.microedition.lcdui.Font;

public class Message {
    public boolean isUser;
    public String text;
    public boolean isError;

    // Typewriter state: -1 = show all, >= 0 = visible character count
    public int visibleChars;

    // Pre-computed layout cache (never allocated during paint)
    public String[] lines;
    public int lineCount;
    public int bubbleW;
    public int bubbleH;

    public Message(boolean isUser, String text) {
        this.isUser = isUser;
        this.text = text != null ? text : "";
        this.isError = false;
        this.visibleChars = -1;
        this.lines = new String[0];
        this.lineCount = 0;
        this.bubbleW = 0;
        this.bubbleH = 0;
    }

    public void updateLayout(Font font, int maxTextW, int padX, int padY, int lineH, boolean noAccents) {
        String src = this.text;
        if (this.visibleChars >= 0 && this.visibleChars < src.length()) {
            src = src.substring(0, this.visibleChars);
        }
        if (noAccents) {
            src = TextUtil.stripAccents(src);
        }
        if (src.length() == 0) {
            src = " ";
        }
        this.lines = TextUtil.wrapText(src, font, maxTextW);
        this.lineCount = this.lines.length;

        int maxW = 0;
        for (int i = 0; i < this.lineCount; i++) {
            int lw = font.stringWidth(this.lines[i]);
            if (lw > maxW) {
                maxW = lw;
            }
        }
        if (maxW < 18) {
            maxW = 18;
        }
        this.bubbleW = maxW + (padX * 2);
        this.bubbleH = (this.lineCount * lineH) + (padY * 2);
    }
}
