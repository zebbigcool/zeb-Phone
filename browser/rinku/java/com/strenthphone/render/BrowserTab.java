package com.strenthphone.render;

import de.keksuccino.rinku.Rinku;
import de.keksuccino.rinku.RinkuBrowser;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.handler.CefDisplayHandlerAdapter;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** One Chromium page whose frames are kept as a Java2D image for the phone screen. */
final class BrowserTab extends RinkuBrowser {
    private BufferedImage page;
    private BufferedImage popup;
    private Rectangle popupAt;
    private int frames;
    /** Set from the page: a text box has focus. */
    volatile boolean textFocused;
    /** Set from the page: how far the current document has got, from 0 to 1. */
    volatile float documentProgress;
    private static boolean listening;

    /** Reports, through the console, whether the page's focused element takes text. */
    static final String WATCH_FOCUS = "(function(){if(window.__zebKb)return;window.__zebKb=1;var last=null,sent=0;"
            + "setInterval(function(){var s=document.readyState,p=0,i=document.images,n=0,k;"
            + "if(s==='complete')p=95;else if(s==='interactive'){for(k=0;k<i.length;k++)if(i[k].complete)n++;"
            + "p=Math.round(50+(i.length?40*n/i.length:20))}"
            + "if(p!==sent){sent=p;console.log('__zebload:'+p)}"
            + "var e=document.activeElement;"
            + "while(e&&e.shadowRoot&&e.shadowRoot.activeElement)e=e.shadowRoot.activeElement;"
            + "var on=!!e&&(e.isContentEditable||e.tagName==='TEXTAREA'||(e.tagName==='INPUT'"
            + "&&!/^(button|checkbox|radio|range|submit|reset|file|image|color)$/i.test(e.type)));"
            + "if(on!==last){last=on;console.log('__zebkb:'+(on?1:0))}},150)})()";

    private static void listen() {
        if (listening) {
            return;
        }
        listening = true;
        Rinku.getClient().addDisplayHandler(new CefDisplayHandlerAdapter() {
            @Override
            public boolean onConsoleMessage(CefBrowser browser, CefSettings.LogSeverity level, String message,
                                            String source, int line) {
                if (browser instanceof BrowserTab tab && message.startsWith("__zebload:")) {
                    try {
                        tab.documentProgress = Math.min(1f, Integer.parseInt(message.substring(10)) / 100f);
                    } catch (NumberFormatException ignored) {
                        // A page wrote its own message with our prefix.
                    }
                    return true;
                }
                if (browser instanceof BrowserTab tab && message.startsWith("__zebkb:")) {
                    tab.textFocused = message.endsWith("1");
                    return true;
                }
                return false;
            }
        });
    }

    private BrowserTab(String url) {
        super(Rinku.getClient(), url, false);
    }

    static boolean ready() {
        return Rinku.isInitialized();
    }

    static BrowserTab open(String url, int width, int height) {
        listen();
        BrowserTab tab = new BrowserTab(url);
        // The default listener shows the OS cursor, which would undo the phone's mouse lock.
        tab.setCursorChangeListener(id -> {});
        tab.useBrowserControls(false);
        tab.setCloseAllowed();
        tab.createImmediately();
        tab.resize(width, height);
        return tab;
    }

    @Override
    public synchronized void onPaint(CefBrowser browser, boolean isPopup, Rectangle[] dirty, ByteBuffer buffer, int width, int height) {
        BufferedImage target = isPopup ? popup : page;
        if (target == null || target.getWidth() != width || target.getHeight() != height) {
            target = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            if (isPopup) {
                popup = target;
            } else {
                page = target;
            }
        }
        int[] pixels = ((DataBufferInt) target.getRaster().getDataBuffer()).getData();
        buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(pixels, 0, width * height);
        frames++;
    }

    @Override
    public synchronized void onPopupShow(CefBrowser browser, boolean show) {
        if (!show) {
            popup = null;
            popupAt = null;
            frames++;
        }
    }

    @Override
    public synchronized void onPopupSize(CefBrowser browser, Rectangle size) {
        popupAt = size;
    }

    synchronized int frames() {
        return frames;
    }

    synchronized void paint(Graphics2D g, int x, int y) {
        if (page != null) {
            g.drawImage(page, x, y, null);
        }
        if (popup != null && popupAt != null) {
            g.drawImage(popup, x + popupAt.x, y + popupAt.y, null);
        }
    }

    /** A copy of what is on screen now, for tab cards and page transitions. */
    synchronized BufferedImage snapshot() {
        if (page == null) {
            return null;
        }
        BufferedImage copy = new BufferedImage(page.getWidth(), page.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(page, 0, 0, null);
        g.dispose();
        return copy;
    }
}
